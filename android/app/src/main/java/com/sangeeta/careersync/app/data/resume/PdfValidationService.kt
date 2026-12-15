package com.sangeeta.careersync.app.data.resume

import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.RemoteException
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val CHECK_PDF = 1
private const val VALID = 2
private const val INVALID = 3
private const val PROTECTED = 4
private const val UNAVAILABLE = 5
private const val DOCUMENT = "document"
private const val VALIDATION_TIMEOUT_MS = 8_000L

internal class IsolatedPdfValidator(
    private val context: Context,
    private val timeoutMillis: Long = VALIDATION_TIMEOUT_MS,
) : PdfValidator {
    override suspend fun validate(file: File) {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
            val status = withContext(Dispatchers.Main.immediate) { requestCheck(descriptor) }
            when (status) {
                VALID -> Unit
                INVALID -> throw ImportFailure(ImportIssue.Invalid)
                PROTECTED -> throw ImportFailure(ImportIssue.Protected)
                else -> throw ImportFailure(ImportIssue.ValidationUnavailable)
            }
        }
    }

    private suspend fun requestCheck(descriptor: ParcelFileDescriptor): Int? {
        val result = CompletableDeferred<Int>()
        val reply = Messenger(Handler(Looper.getMainLooper()) {
            result.complete(it.what)
            true
        })
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (result.isCompleted) return
                val message = Message.obtain(null, CHECK_PDF).apply {
                    replyTo = reply
                    data = Bundle().apply { putParcelable(DOCUMENT, descriptor) }
                }
                try {
                    Messenger(binder).send(message)
                } catch (_: RemoteException) {
                    result.complete(UNAVAILABLE)
                }
            }

            override fun onServiceDisconnected(name: ComponentName) { result.complete(UNAVAILABLE) }
            override fun onBindingDied(name: ComponentName) { result.complete(UNAVAILABLE) }
            override fun onNullBinding(name: ComponentName) { result.complete(UNAVAILABLE) }
        }
        val binding = Intent(context, PdfValidationService::class.java)
        if (!context.bindService(binding, connection, Context.BIND_AUTO_CREATE)) {
            context.unbindService(connection)
            return UNAVAILABLE
        }
        try {
            return withTimeoutOrNull(timeoutMillis) { result.await() }
        } finally {
            result.cancel()
            context.unbindService(connection)
        }
    }
}

class PdfValidationService : Service() {
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var parsing = false
    private val messenger by lazy {
        Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.what != CHECK_PDF) return@Handler false
            @Suppress("DEPRECATION")
            val descriptor = message.data.getParcelable<ParcelFileDescriptor>(DOCUMENT)
            val reply = message.replyTo
            if (descriptor != null) {
                parsing = true
                worker.execute {
                    val status = try {
                        inspectPdf(descriptor)
                    } finally {
                        parsing = false
                    }
                    try {
                        reply?.send(Message.obtain(null, status))
                    } catch (_: RemoteException) {
                        // The caller may have cancelled or timed out.
                    }
                }
            } else {
                try {
                    reply?.send(Message.obtain(null, INVALID))
                } catch (_: RemoteException) {
                    // The caller may have cancelled or timed out.
                }
            }
            true
        })
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
        // Terminate native parsing after an abandoned request. Completed requests can reuse the process.
        if (parsing) Process.killProcess(Process.myPid())
    }

    private fun inspectPdf(descriptor: ParcelFileDescriptor): Int {
        val renderer = try {
            PdfRenderer(descriptor)
        } catch (_: SecurityException) {
            descriptor.close()
            return PROTECTED
        } catch (_: IOException) {
            descriptor.close()
            return INVALID
        } catch (_: RuntimeException) {
            descriptor.close()
            return INVALID
        }
        return renderer.use { if (it.pageCount > 0) VALID else INVALID }
    }
}
