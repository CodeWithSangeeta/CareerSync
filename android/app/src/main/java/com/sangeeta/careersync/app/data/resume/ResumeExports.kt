package com.sangeeta.careersync.app.data.resume

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val PDF = "application/pdf"
private const val SHARE_TTL_MS = 24 * 60 * 60 * 1_000L

class ResumeShareProvider : FileProvider()

internal fun exportFilename(name: String, version: Int): String {
    val stem = name.trim().replace(Regex("(?i)\\.pdf$"), "")
        .replace(Regex("[^\\p{L}\\p{N} _-]"), "_")
        .take(60).trim(' ', '_', '-').ifBlank { "Resume" }
    return "$stem-v$version.pdf"
}

@Singleton
internal class ResumeExports @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val root = context.cacheDir.resolve("resume-share").canonicalFile

    suspend fun removeExpired() = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - SHARE_TTL_MS
        root.listFiles().orEmpty().forEach { folder ->
            if (folder.isDirectory && folder.canonicalFile == folder &&
                runCatching { UUID.fromString(folder.name).toString() == folder.name }.getOrDefault(false) &&
                folder.lastModified() in 1 until cutoff) {
                folder.listFiles().orEmpty().filter { it.isFile && it.canonicalFile == it }.forEach { it.delete() }
                folder.delete()
            }
        }
    }

    suspend fun share(source: File, filename: String, active: () -> Boolean, launch: (Intent) -> Unit) {
        val folder = root.resolve(UUID.randomUUID().toString())
        val target = folder.resolve(filename)
        var handedOff = false
        try {
            withContext(Dispatchers.IO) {
                removeExpired()
                checkActive(active)
                if (!folder.mkdirs()) throw IOException("Share cache unavailable")
                target.outputStream().use { stream(source, it, active) }
            }
            checkActive(active)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.resume-share", target)
            launch(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = PDF
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(filename, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, null))
            handedOff = true
        } finally {
            if (!handedOff) {
                target.delete()
                folder.delete()
            }
        }
    }

    suspend fun download(source: File, uri: Uri, active: () -> Boolean) = withContext(Dispatchers.IO) {
        if (uri.scheme != "content") throw IOException("Invalid export destination")
        checkActive(active)
        val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("Destination unavailable")
        output.use { stream(source, it, active) }
    }

    private suspend fun stream(source: File, output: OutputStream, active: () -> Boolean) {
        source.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkActive(active)
                val size = input.read(buffer)
                if (size < 0) break
                checkActive(active)
                output.write(buffer, 0, size)
            }
        }
        checkActive(active)
    }

    private suspend fun checkActive(active: () -> Boolean) {
        currentCoroutineContext().ensureActive()
        if (!active()) throw CancellationException()
    }
}
