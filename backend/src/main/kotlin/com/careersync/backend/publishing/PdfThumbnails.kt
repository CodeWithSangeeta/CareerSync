package com.careersync.backend.publishing

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.Semaphore
import javax.imageio.ImageIO
import org.apache.pdfbox.Loader
import org.apache.pdfbox.rendering.ImageType
import org.apache.pdfbox.rendering.PDFRenderer

internal class PdfThumbnails {
    private val rendering = Semaphore(1)
    private val cache = object : LinkedHashMap<String, ByteArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>) = size > 16
    }

    fun render(key: String, length: Int, open: () -> InputStream): ByteArray? {
        synchronized(cache) { cache[key] }?.let { return it }
        if (length !in 1..MAX_PUBLISHED_BYTES || !rendering.tryAcquire()) return null
        try {
            val bytes = open().use { it.readNBytes(length + 1) }
            if (bytes.size != length) return null
            val jpeg = Loader.loadPDF(bytes).use { document ->
                val page = document.getPage(0).cropBox
                val longest = maxOf(page.width, page.height)
                if (!longest.isFinite() || minOf(page.width, page.height) <= 0f || longest > 14400f) return null
                val renderer = PDFRenderer(document).apply { isSubsamplingAllowed = true }
                val image = renderer.renderImage(0, 1000f / longest, ImageType.RGB)
                try {
                    val output = ByteArrayOutputStream()
                    if (!ImageIO.write(image, "jpeg", output) || output.size() > 512 * 1024) return null
                    output.toByteArray()
                } finally {
                    image.flush()
                }
            }
            synchronized(cache) { cache[key] = jpeg }
            return jpeg
        } catch (_: Exception) {
            return null
        } finally {
            rendering.release()
        }
    }
}
