package com.sangeeta.careersync.app

import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sangeeta.careersync.app.data.application.JobMigration2To3
import com.sangeeta.careersync.app.data.resume.IsolatedPdfValidator
import com.sangeeta.careersync.app.data.resume.LocalResumeRepository
import com.sangeeta.careersync.app.data.resume.MissingResume
import com.sangeeta.careersync.app.data.resume.PdfSource
import com.sangeeta.careersync.app.data.resume.ResumeDatabase
import com.sangeeta.careersync.app.data.resume.ResumeDetails
import com.sangeeta.careersync.app.data.resume.ResumeExports
import com.sangeeta.careersync.app.data.resume.ResumeMigration1To2
import com.sangeeta.careersync.app.data.resume.ResumeStorage
import com.sangeeta.careersync.app.data.resume.exportFilename
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResumeVersionsDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun exportedV1UpgradePreservesBytesAndConcurrentAppendsKeepOneResume() = runBlocking {
        val token = UUID.randomUUID().toString()
        val work = context.cacheDir.resolve("versions-$token").apply { mkdir() }
        val databasePath = context.getDatabasePath("versions-$token.db")
        val store = ResumeStorage(work.resolve("pdfs"))
        val owner = "synthetic-alpha"
        val resume = UUID.randomUUID().toString()
        val version = UUID.randomUUID().toString()
        val original = work.resolve("original.pdf").apply { buildPdf(this, 1) }.readBytes()
        val updated = work.resolve("updated.pdf").apply { buildPdf(this, 2) }.readBytes()
        val oldPath = store.path(owner, resume, version)
        store.file(oldPath).writeBytes(original)
        try {
            createV1(databasePath, owner, resume, version, oldPath, original.size)
            val database = Room.databaseBuilder(context, ResumeDatabase::class.java, databasePath.name)
                .addMigrations(ResumeMigration1To2, JobMigration2To3).build()
            try {
                val repository = LocalResumeRepository(database.resumes(), store, IsolatedPdfValidator(context))
                val secondWriter = LocalResumeRepository(database.resumes(), store, IsolatedPdfValidator(context))
                // Complete reconciliation before exercising independent writers. Production has one shared lock.
                repository.count(owner).first()
                secondWriter.count(owner).first()
                val migrated = repository.history(owner, resume).first().single()
                assertNull(migrated.version.notes)
                assertArrayEquals(original, repository.file(owner, resume, version).readBytes())
                assertTrue(repository.history("synthetic-beta", resume).first().isEmpty())
                assertTrue(runCatching { repository.file("synthetic-beta", resume, version) }.exceptionOrNull() is MissingResume)

                listOf(
                    async { repository.append(owner, resume, pdfSource(updated), "Second fixture") { true } },
                    async { secondWriter.append(owner, resume, pdfSource(original), "Third fixture") { true } },
                ).awaitAll()
                val rows = repository.history(owner, resume).first()
                assertEquals(listOf(3, 2, 1), rows.map { it.version.number })
                assertTrue(rows.first().modifiedAt > migrated.modifiedAt)
                assertEquals(1, repository.count(owner).first())
                assertEquals(rows.first().version.sizeBytes, repository.library(owner).first().single().sizeBytes)
                assertEquals(setOf("Second fixture", "Third fixture"), rows.take(2).map { it.version.notes }.toSet())
                rows.forEach {
                    val expected = if (it.version.notes == "Second fixture") updated else original
                    assertArrayEquals(expected, repository.file(owner, resume, it.version.versionId).readBytes())
                }
                assertTrue(runCatching {
                    repository.append(owner, resume, pdfSource("%PDF-broken".encodeToByteArray()), "") { true }
                }.isFailure)
                assertEquals(3, work.resolve("pdfs").walk().count(File::isFile))
                repository.edit(owner, resume, ResumeDetails("Updated name", "Engineer")) { true }
                assertEquals("Updated name", repository.history(owner, resume).first().first().name)
                assertEquals(rows.map { it.version }, repository.history(owner, resume).first().map { it.version })
            } finally {
                database.close()
            }
            val reopened = Room.databaseBuilder(context, ResumeDatabase::class.java, databasePath.name)
                .addMigrations(ResumeMigration1To2, JobMigration2To3).build()
            try {
                val repository = LocalResumeRepository(reopened.resumes(), store, IsolatedPdfValidator(context))
                assertEquals(3, repository.history(owner, resume).first().size)
                assertArrayEquals(original, repository.file(owner, resume, version).readBytes())
                store.file(oldPath).delete()
                assertTrue(runCatching { repository.file(owner, resume, version) }.exceptionOrNull() is IOException)
            } finally {
                reopened.close()
            }
        } finally {
            context.deleteDatabase(databasePath.name)
            work.deleteRecursively()
        }
    }

    @Test
    fun shareAndDownloadUseSelectedBytesWithReadOnlyChooserGrant() = runBlocking {
        val file = File.createTempFile("selected-version", ".pdf", context.cacheDir)
        buildPdf(file, 1)
        val original = file.readBytes()
        val filename = exportFilename("../Synthetic resume.pdf", 1)
        val exports = ResumeExports(context)
        val authority = "${context.packageName}.resume-share"
        val destination = context.cacheDir.resolve("resume-share/${UUID.randomUUID()}/download.pdf")
        destination.parentFile?.mkdirs()
        var sharedFolder: File? = null
        try {
            assertTrue(runCatching { FileProvider.getUriForFile(context, authority, file) }.isFailure)
            withContext(Dispatchers.Main) {
                exports.share(file, filename, { true }) { chooser ->
                    @Suppress("DEPRECATION")
                    val intent = checkNotNull(chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT))
                    assertEquals("application/pdf", intent.type)
                    assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
                    assertEquals(0, intent.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    val uri = checkNotNull(intent.clipData).getItemAt(0).uri
                    assertEquals(filename, uri.lastPathSegment)
                    assertArrayEquals(original, context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
                    sharedFolder = context.cacheDir.resolve("resume-share/${uri.pathSegments[1]}")
                }
            }
            val uri = FileProvider.getUriForFile(context, authority, destination)
            exports.download(file, uri) { true }
            assertArrayEquals(original, destination.readBytes())
            assertTrue(runCatching { exports.download(file, uri) { false } }.isFailure)
            assertArrayEquals(original, destination.readBytes())
            assertTrue(runCatching { exports.download(file, android.net.Uri.parse("file:///invalid")) { true } }.isFailure)
            assertTrue(sharedFolder?.isDirectory == true)
        } finally {
            sharedFolder?.deleteRecursively()
            destination.parentFile?.deleteRecursively()
            file.delete()
        }
    }

    private fun createV1(file: File, owner: String, resume: String, version: String, path: String, size: Int) {
        file.parentFile?.mkdirs()
        val schema = instrumentation.context.assets
            .open("com.sangeeta.careersync.app.data.resume.ResumeDatabase/1.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val entities = schema.getJSONArray("entities")
            repeat(entities.length()) { index ->
                val entity = entities.getJSONObject(index)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.getJSONArray("indices")
                repeat(indices.length()) {
                    db.execSQL(indices.getJSONObject(it).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            repeat(setup.length()) { db.execSQL(setup.getString(it)) }
            db.execSQL("INSERT INTO resumes VALUES (?, ?, 'Existing', NULL, 1, 1)", arrayOf(owner, resume))
            db.execSQL("INSERT INTO resume_versions VALUES (?, ?, ?, 1, ?, 'original.pdf', ?, 1)",
                arrayOf<Any>(owner, resume, version, path, size))
            db.version = 1
        }
    }
}

internal fun pdfSource(bytes: ByteArray) = PdfSource("synthetic.pdf", bytes.size.toLong()) { bytes.inputStream() }

internal fun buildPdf(file: File, pages: Int) {
    val pdf = PdfDocument()
    try {
        repeat(pages) { index ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 420, index + 1).create())
            page.canvas.drawColor(if (index % 2 == 0) Color.BLUE else Color.GREEN)
            pdf.finishPage(page)
        }
        file.outputStream().use { pdf.writeTo(it) }
    } finally {
        pdf.close()
    }
}
