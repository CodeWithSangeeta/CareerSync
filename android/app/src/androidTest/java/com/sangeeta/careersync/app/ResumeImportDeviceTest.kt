package com.sangeeta.careersync.app

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.pdf.PdfDocument
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sangeeta.careersync.app.data.resume.*
import java.io.ByteArrayInputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResumeImportDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun realRoomAndIsolatedParserImportOriginalPdfAndRestoreOwnersAfterReopen() = runBlocking {
        val work = File(context.cacheDir, "resume-test-${UUID.randomUUID()}").apply { check(mkdir()) }
        val dbName = "${work.name}.db"
        val fixture = File(work, "synthetic.pdf")
        createPdf(fixture)
        val original = fixture.readBytes()
        val storage = ResumeStorage(File(work, "private"))
        try {
            withDatabase(dbName) { database ->
                val dao = database.resumes()
                val repository = LocalResumeRepository(dao, storage, IsolatedPdfValidator(context))
                assertEquals(0, repository.count("alpha").first())
                val observed = CompletableDeferred<Unit>()
                val counts = async {
                    repository.count("alpha").onEach { observed.complete(Unit) }.take(2).toList()
                }
                observed.await()
                repository.import("alpha", source(original), ResumeDetails("Alpha resume", "Engineer")) { true }
                assertEquals(listOf(0, 1), withTimeout(3_000) { counts.await() })
                repository.import("beta", source(original), ResumeDetails("Beta resume", null)) { true }
                assertEquals("Alpha resume", repository.library("alpha").first().single().name)
                assertEquals("Beta resume", repository.library("beta").first().single().name)
                val paths = dao.allReferencedPaths()
                assertEquals(2, paths.size)
                for (path in paths) assertArrayEquals(original, storage.file(path).readBytes())

                val conflict = storage.path("gamma", UUID.randomUUID().toString(), UUID.randomUUID().toString())
                val id = conflict.split('/')[1]
                val failed = runCatching {
                    dao.insertInitialVersion(
                        ResumeEntity("gamma", id, "Conflicting", null, 1, 1),
                        ResumeVersionEntity("gamma", id, UUID.randomUUID().toString(), 1, paths.first(), "fixture.pdf", 1, 1),
                    )
                }
                assertTrue(failed.isFailure)
                assertEquals(0, dao.observeCount("gamma").first())

                val corrupt = source("%PDF-1.4\ncorrupt fixture".encodeToByteArray())
                val rejected = runCatching {
                    repository.import("alpha", corrupt, ResumeDetails("Corrupt", null)) { true }
                }
                assertEquals(ImportIssue.Invalid, (rejected.exceptionOrNull() as? ImportFailure)?.issue)
                val locked = android.util.Base64.decode(passwordFixture, android.util.Base64.DEFAULT)
                val passwordRequired = runCatching {
                    repository.import("alpha", source(locked), ResumeDetails("Password fixture", null)) { true }
                }
                assertEquals(ImportIssue.Protected, (passwordRequired.exceptionOrNull() as? ImportFailure)?.issue)
                assertEquals(1, repository.count("alpha").first())
                assertEquals(2, dao.allReferencedPaths().size)
                assertEquals(2, File(work, "private").walk().count(File::isFile))
            }
            withDatabase(dbName) { reopened ->
                val repository = LocalResumeRepository(reopened.resumes(), storage, IsolatedPdfValidator(context))
                assertEquals(1, repository.count("alpha").first())
                assertEquals(1, repository.count("beta").first())
                assertTrue(repository.library("gamma").first().isEmpty())
            }
        } finally {
            context.deleteDatabase(dbName)
            work.deleteRecursively()
        }
    }

    @Test
    fun missingReplyTimesOutAndDisconnectStopsWaiting() = runBlocking {
        val file = File.createTempFile("pdf-timeout-", ".pdf", context.cacheDir)
        try {
            for (disconnect in listOf(false, true)) {
                val binding = UnresponsiveBinding(context, disconnect)
                val outcome = withTimeout(3_000) {
                    runCatching { withContext(Dispatchers.IO) { IsolatedPdfValidator(binding, 150).validate(file) } }
                }
                assertEquals(ImportIssue.ValidationUnavailable, (outcome.exceptionOrNull() as? ImportFailure)?.issue)
                assertEquals(1, binding.unbinds)
                val descriptors = File("/proc/self/fd").listFiles().orEmpty()
                assertFalse(descriptors.any { fd ->
                    runCatching { android.system.Os.readlink(fd.path).endsWith("/${file.name}") }
                        .getOrDefault(false)
                })
            }
        } finally {
            file.delete()
        }
    }

    private class UnresponsiveBinding(context: Context, private val disconnect: Boolean) : ContextWrapper(context) {
        var unbinds = 0
        override fun bindService(service: Intent, connection: ServiceConnection, flags: Int): Boolean {
            if (disconnect) connection.onServiceDisconnected(checkNotNull(service.component))
            return true
        }

        override fun unbindService(connection: ServiceConnection) { unbinds++ }
    }

    private fun source(bytes: ByteArray) = PdfSource("synthetic.pdf", null) { ByteArrayInputStream(bytes) }

    // One blank page with the PDF Standard security handler and a synthetic nonempty user password.
    private val passwordFixture =
        "JVBERi0xLjQKMSAwIG9iago8PCAvVHlwZSAvQ2F0YWxvZyAvUGFnZXMgMiAwIFIgPj4KZW5kb2JqCjIgMCBvYmoKPDwgL1R5" +
        "cGUgL1BhZ2VzIC9LaWRzIFszIDAgUl0gL0NvdW50IDEgPj4KZW5kb2JqCjMgMCBvYmoKPDwgL1R5cGUgL1BhZ2UgL1BhcmVu" +
        "dCAyIDAgUiAvTWVkaWFCb3ggWzAgMCAyMDAgMjAwXSAvUmVzb3VyY2VzIDw8ID4+ID4+CmVuZG9iago0IDAgb2JqCjw8IC9G" +
        "aWx0ZXIgL1N0YW5kYXJkIC9WIDEgL1IgMiAvTyA8OTVmZTFmNDIxY2FjMTc0Yzc4MWZjZTA4MTQ3M2E0YzU1NzRmMzFhYTcx" +
        "NzUyYWIxYzYzZWVlMTI5NmE2NzdlZj4gL1UgPGJiODE0NjgzMDM3Yzk5NjBlYzFiMDNlNTgyMGZmNmRiZDM0NjUyZjE5N2U1" +
        "ZjYzZGQwZDIwZmI0ZjlmZDcxNWM+IC9QIC00ID4+CmVuZG9iagp4cmVmCjAgNQowMDAwMDAwMDAwIDY1NTM1IGYgCjAwMDAw" +
        "MDAwMDkgMDAwMDAgbiAKMDAwMDAwMDA1OCAwMDAwMCBuIAowMDAwMDAwMTE1IDAwMDAwIG4gCjAwMDAwMDAyMDMgMDAwMDAg" +
        "biAKdHJhaWxlcgo8PCAvU2l6ZSA1IC9Sb290IDEgMCBSIC9FbmNyeXB0IDQgMCBSIC9JRCBbPDdiZTk2ZTlkNDc0N2JiMWY5" +
        "OWZjOWVlNzA5ODQ4Zjk1PiA8N2JlOTZlOWQ0NzQ3YmIxZjk5ZmM5ZWU3MDk4NDhmOTU+XSA+PgpzdGFydHhyZWYKMzk4CiUl" +
        "RU9GCg=="

    private suspend fun withDatabase(name: String, check: suspend (ResumeDatabase) -> Unit) {
        val database = Room.databaseBuilder(context, ResumeDatabase::class.java, name).build()
        try {
            check(database)
        } finally {
            database.close()
        }
    }

    private fun createPdf(file: File) {
        val pdf = PdfDocument()
        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(180, 220, 1).create())
            page.canvas.drawText("Synthetic test document", 12f, 30f, android.graphics.Paint())
            pdf.finishPage(page)
            file.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
    }
}
