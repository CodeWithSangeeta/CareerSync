package com.sangeeta.careersync.app.data.resume

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.Closeable
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.sqrt

private const val OPEN = 1
private const val PAGE = 2
private const val DESCRIPTOR = "descriptor"
private const val PREVIEW_TIMEOUT_MS = 8_000L
private const val MAX_EDGE = 2048
private const val MAX_PIXELS = 2_000_000
internal const val PREVIEW_CACHE_BYTES = 16 * 1024 * 1024

private fun validSize(width: Int, height: Int) =
    width in 1..MAX_EDGE && height in 1..MAX_EDGE && width.toLong() * height <= MAX_PIXELS

@Suppress("DEPRECATION")
private fun Message.descriptor(): ParcelFileDescriptor? = data.getParcelable(DESCRIPTOR)

class PdfPreviewService : Service() {
    private val worker = Executors.newSingleThreadExecutor()
    private val busy = AtomicBoolean()
    private var renderer: PdfRenderer? = null
    private val endpoint = Messenger(Handler(Looper.getMainLooper()) { message ->
        val descriptor = message.descriptor() ?: return@Handler true
        val command = message.what
        val index = message.arg1
        val width = message.arg2
        val reply = message.replyTo
        if ((command != OPEN && command != PAGE) || !busy.compareAndSet(false, true)) {
            descriptor.close()
            return@Handler true
        }
        worker.execute {
            try {
                if (command == OPEN) {
                    val count = try {
                        open(descriptor)
                        renderer?.pageCount ?: 0
                    } finally {
                        busy.set(false)
                    }
                    runCatching { reply?.send(Message.obtain(null, OPEN, count, 0)) }
                } else {
                    DataOutputStream(ParcelFileDescriptor.AutoCloseOutputStream(descriptor)).use { output ->
                        try {
                            draw(index, width, output)
                        } finally {
                            busy.set(false)
                        }
                    }
                }
            } catch (_: IOException) {
                // A cancelled client can close the read end during the final write.
            }
        }
        true
    })

    override fun onBind(intent: Intent): IBinder = endpoint.binder

    override fun onDestroy() {
        if (busy.get()) {
            // Native parsing and a stalled pipe write may ignore thread interruption.
            Process.killProcess(Process.myPid())
        } else {
            worker.execute { renderer?.close() }
            worker.shutdown()
        }
        super.onDestroy()
    }

    private fun open(descriptor: ParcelFileDescriptor) {
        renderer?.close()
        renderer = try {
            PdfRenderer(descriptor)
        } catch (_: Exception) {
            descriptor.close()
            null
        }
    }

    private fun draw(index: Int, requestedWidth: Int, output: DataOutputStream) {
        try {
            val document = renderer ?: return
            if (index !in 0 until document.pageCount) return
            document.openPage(index).use { page ->
                val ratio = page.height.toDouble() / page.width
                if (!ratio.isFinite() || ratio <= 0) return
                val width = minOf(
                    requestedWidth.coerceIn(1, MAX_EDGE).toDouble(), MAX_EDGE / ratio,
                    sqrt(MAX_PIXELS / ratio),
                ).toInt().coerceAtLeast(1)
                val height = (width * ratio).coerceIn(1.0, minOf(MAX_EDGE, MAX_PIXELS / width).toDouble()).toInt()
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    output.writeInt(width)
                    output.writeInt(height)
                    val pixels = IntArray(width)
                    val row = ByteBuffer.allocate(width * 4).order(ByteOrder.nativeOrder())
                    for (y in 0 until height) {
                        bitmap.getPixels(pixels, 0, width, 0, y, width, 1)
                        row.asIntBuffer().put(pixels)
                        output.write(row.array())
                    }
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (_: Exception) {
            // The client treats EOF or a truncated frame as a failed page.
        }
    }
}

internal class PdfPreviewSession(
    private val context: Context,
    private val timeoutMillis: Long = PREVIEW_TIMEOUT_MS,
) : Closeable {
    private val connectionResult = CompletableDeferred<IBinder>()
    private val opened = CompletableDeferred<Int>()
    private val requests = Mutex()
    private val closed = AtomicBoolean()
    private val disconnected = AtomicBoolean()
    private var binding = false
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            connectionResult.complete(binder)
        }

        override fun onServiceDisconnected(name: ComponentName) = lostService()
        override fun onBindingDied(name: ComponentName) = lostService()
        override fun onNullBinding(name: ComponentName) = lostService()
    }

    private fun lostService() {
        disconnected.set(true)
        val failure = IOException("Preview service unavailable")
        connectionResult.completeExceptionally(failure)
        opened.completeExceptionally(failure)
    }

    suspend fun open(file: File): Int = timed {
        binding = context.bindService(Intent(context, PdfPreviewService::class.java), connection, Context.BIND_AUTO_CREATE)
        if (!binding) throw IOException("Preview service unavailable")
        val binder = connectionResult.await()
        val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.what == OPEN) opened.complete(message.arg1)
            true
        })
        withContext(Dispatchers.IO) {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use {
                send(binder, OPEN, it, reply = reply)
            }
        }
        opened.await().takeIf { it > 0 } ?: throw IOException("PDF cannot be opened")
    }

    suspend fun render(index: Int, width: Int): Bitmap = requests.withLock {
        var completed: Bitmap? = null
        try {
            timed {
                withContext(Dispatchers.IO) {
                    val binder = connectionResult.await()
                    val (reader, writer) = ParcelFileDescriptor.createPipe()
                    reader.use {
                        writer.use { send(binder, PAGE, it, index, width) }
                        readPage(reader).also { completed = it }
                    }
                }
            }
        } catch (failure: Throwable) {
            // A completed frame can race with cancellation during dispatch back to the caller.
            completed?.recycle()
            throw failure
        }
    }

    private fun send(
        binder: IBinder, command: Int, descriptor: ParcelFileDescriptor, index: Int = 0, width: Int = 0,
        reply: Messenger? = null,
    ) {
        if (closed.get() || disconnected.get()) throw IOException("Preview closed")
        Messenger(binder).send(Message.obtain(null, command, index, width).apply {
            replyTo = reply
            data = Bundle().apply { putParcelable(DESCRIPTOR, descriptor) }
        })
    }

    internal suspend fun readPage(reader: ParcelFileDescriptor): Bitmap {
        val header = ByteArray(8)
        readFully(reader, header)
        val dimensions = ByteBuffer.wrap(header)
        val width = dimensions.int
        val height = dimensions.int
        if (!validSize(width, height)) throw IOException("Invalid preview frame")
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val bytes = ByteArray(width * 4)
            val row = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
            val pixels = IntArray(width)
            for (y in 0 until height) {
                readFully(reader, bytes)
                row.asIntBuffer().get(pixels)
                bitmap.setPixels(pixels, 0, width, 0, y, width, 1)
            }
            val end = ByteArray(1)
            if (readSome(reader, end, 0) != 0) throw IOException("Invalid preview frame trailer")
            return bitmap
        } catch (failure: Throwable) {
            bitmap.recycle()
            throw failure
        }
    }

    private suspend fun readFully(reader: ParcelFileDescriptor, bytes: ByteArray) {
        var offset = 0
        while (offset < bytes.size) {
            val count = readSome(reader, bytes, offset)
            if (count <= 0) throw IOException("Incomplete preview frame")
            offset += count
        }
    }

    private suspend fun readSome(reader: ParcelFileDescriptor, bytes: ByteArray, offset: Int): Int {
        val poll = StructPollfd().apply {
            fd = reader.fileDescriptor
            events = OsConstants.POLLIN.toShort()
        }
        while (true) {
            currentCoroutineContext().ensureActive()
            if (closed.get() || disconnected.get()) throw IOException("Preview disconnected")
            if (Os.poll(arrayOf(poll), 100) == 0) continue
            return Os.read(reader.fileDescriptor, bytes, offset, bytes.size - offset)
        }
    }

    private suspend fun <T : Any> timed(block: suspend () -> T): T =
        withTimeoutOrNull(timeoutMillis) { block() } ?: throw IOException("Preview timed out")

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        lostService()
        if (binding) context.unbindService(connection)
    }
}
