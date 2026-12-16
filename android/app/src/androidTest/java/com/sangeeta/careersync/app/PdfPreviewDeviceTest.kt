package com.sangeeta.careersync.app

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Color
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sangeeta.careersync.app.auth.AccountScope
import com.sangeeta.careersync.app.data.resume.PdfPreviewSession
import com.sangeeta.careersync.app.feature.resume.PdfPreviewScreen
import com.sangeeta.careersync.app.feature.resume.ResumeVisit
import com.sangeeta.careersync.app.feature.resume.SelectedVersion
import com.sangeeta.careersync.app.ui.theme.CareerTheme
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PdfPreviewDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val compose = createComposeRule()

    @Test
    fun isolatedRendererOpensAndRendersOnDemandThenCloses() = runBlocking {
        val file = File.createTempFile("preview-render", ".pdf", context.cacheDir)
        try {
            buildPdf(file, 1)
            withContext(Dispatchers.Main) {
                PdfPreviewSession(context).use { session ->
                    assertEquals(1, session.open(file))
                    val bitmap = session.render(0, 4000)
                    try {
                        assertTrue(bitmap.width <= 2048 && bitmap.height <= 2048)
                        assertTrue(bitmap.width.toLong() * bitmap.height <= 2_000_000)
                        assertEquals(Color.BLUE, bitmap.getPixel(bitmap.width / 2, bitmap.height / 2))
                    } finally {
                        bitmap.recycle()
                    }
                    assertTrue(runCatching { session.render(2, 400) }.exceptionOrNull() is IOException)
                }
                assertTrue(runCatching {
                    PdfPreviewSession(context).use { it.open(File(file.parentFile, "missing.pdf")) }
                }.isFailure)
                file.writeText("%PDF-invalid")
                assertTrue(runCatching { PdfPreviewSession(context).use { it.open(file) } }.isFailure)
            }
            assertFalse(File("/proc/self/fd").listFiles().orEmpty().any {
                runCatching { android.system.Os.readlink(it.path).endsWith("/${file.name}") }.getOrDefault(false)
            })
        } finally {
            file.delete()
        }
    }

    @Test
    fun stalledAndDisconnectedBindingsHaveBoundedWaitAndUnbind() = runBlocking {
        val file = File.createTempFile("preview-stall", ".pdf", context.cacheDir)
        try {
            withContext(Dispatchers.Main) {
                for (disconnect in listOf(false, true)) {
                    val binding = object : ContextWrapper(context) {
                        var unbinds = 0
                        override fun bindService(intent: Intent, connection: ServiceConnection, flags: Int): Boolean {
                            if (disconnect) connection.onServiceDisconnected(checkNotNull(intent.component))
                            return true
                        }
                        override fun unbindService(connection: ServiceConnection) { unbinds++ }
                    }
                    assertTrue(runCatching {
                        PdfPreviewSession(binding, 150).use { it.open(file) }
                    }.exceptionOrNull() is IOException)
                    assertEquals(1, binding.unbinds)
                }
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun malformedAndStalledFramesTerminateWithoutAllocatingUnboundedBitmaps() = runBlocking {
        withContext(Dispatchers.IO) {
            PdfPreviewSession(context).use { session ->
                val (reader, writer) = ParcelFileDescriptor.createPipe()
                ParcelFileDescriptor.AutoCloseOutputStream(writer).use {
                    it.write(ByteBuffer.allocate(8).putInt(Int.MAX_VALUE).putInt(Int.MAX_VALUE).array())
                }
                reader.use {
                    assertTrue(runCatching { session.readPage(it) }.exceptionOrNull() is IOException)
                }
                val (silentReader, silentWriter) = ParcelFileDescriptor.createPipe()
                silentReader.use {
                    silentWriter.use {
                        assertNull(withTimeoutOrNull(150) { session.readPage(silentReader) })
                    }
                }
            }
        }
    }

    @Test
    fun realPreviewScrollsAndZoomsAcrossMultiplePages() {
        val file = File.createTempFile("preview-scroll", ".pdf", context.cacheDir)
        try {
            buildPdf(file, 8)
            val request = SelectedVersion(ResumeVisit(AccountScope("synthetic", 1), "resume"), "version", "sample-v1.pdf")
            compose.setContent { CareerTheme { PdfPreviewScreen(request, { file }, { true }, {}) } }
            pageIsRendered(1)
            compose.onNodeWithText("Zoom in").performClick()
            pageIsRendered(1)
            compose.onNodeWithTag("pdf-pages").performScrollToIndex(7)
            pageIsRendered(8)
            // The preceding page can still be partly visible when the last page enters the viewport.
            compose.onNodeWithText("of 8", substring = true).assertExists()
            compose.onNodeWithText("Zoom out").performClick()
            compose.onNodeWithTag("pdf-pages").performScrollToIndex(3)
            pageIsRendered(4)
        } finally {
            file.delete()
        }
    }

    private fun pageIsRendered(page: Int) {
        compose.waitUntil(8_000) {
            compose.onAllNodesWithContentDescription("PDF page $page").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasContentDescription("PDF page $page")).assertIsDisplayed()
    }
}
