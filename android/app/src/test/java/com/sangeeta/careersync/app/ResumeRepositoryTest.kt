package com.sangeeta.careersync.app

import com.sangeeta.careersync.app.data.resume.*
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ResumeRepositoryTest {
    @get:Rule val folder = TemporaryFolder()
    private val bytes = "%PDF-1.4\nsynthetic bytes".encodeToByteArray()

    @Test
    fun importsOriginalBytesAndPublishesOwnerScopedCount() = runBlocking {
        val dao = FakeDao()
        val storage = ResumeStorage(folder.root)
        val repository = LocalResumeRepository(dao, storage) { }
        repository.import("first", source(bytes), ResumeDetails("Example", "Engineer")) { true }
        val version = dao.rows.value.single().second
        assertArrayEquals(bytes, storage.file(version.relativePath).readBytes())
        assertEquals("fixture.pdf", version.originalFilename)
        assertEquals(bytes.size.toLong(), version.sizeBytes)
        assertEquals(1, repository.count("first").first())
        assertEquals("Example", repository.library("first").first().single().name)
        assertEquals(0, repository.count("second").first())
        assertTrue(repository.library("second").first().isEmpty())
    }

    @Test
    fun rejectsEmptyInvalidAndOversizedUnknownSize() = runBlocking {
        val output = folder.newFile()
        assertIssue(ImportIssue.Empty) { copyPdf(source(byteArrayOf()), output) }
        assertIssue(ImportIssue.Invalid) { copyPdf(source("fake.pdf".encodeToByteArray()), output) }
        val oversized = PdfSource("unknown.pdf", null) {
            object : InputStream() {
                private var position = 0L
                override fun read(): Int {
                    if (position > MAX_PDF_BYTES) return -1
                    val index = position++
                    return if (index < 5) bytes[index.toInt()].toInt() else 32
                }
            }
        }
        assertIssue(ImportIssue.TooLarge) { copyPdf(oversized, output) }
    }

    @Test
    fun validationCopyAndFailedTransactionDoNotLeaveVisibleOrStoredFiles() = runBlocking {
        val dao = FakeDao()
        val storage = ResumeStorage(folder.root)
        val details = ResumeDetails("Example", null)
        val good = LocalResumeRepository(dao, storage) { }
        val corrupt = LocalResumeRepository(dao, storage) { throw ImportFailure(ImportIssue.Invalid) }
        val broken = PdfSource("broken.pdf", null) {
            object : InputStream() { override fun read(): Int = throw IOException() }
        }
        assertIssue(ImportIssue.Unreadable) { good.import("first", broken, details) { true } }
        assertIssue(ImportIssue.Invalid) { corrupt.import("first", source(bytes), details) { true } }
        dao.failWrite = true
        assertTrue(runCatching { good.import("first", source(bytes), details) { true } }.exceptionOrNull() is IOException)
        assertTrue(folder.root.walk().none(File::isFile))
        assertEquals(0, good.count("first").first())
    }

    @Test
    fun recoveryPreservesReferencedFilesAndWaitsForActiveImport() = runBlocking {
        val dao = FakeDao()
        val storage = ResumeStorage(folder.root)
        val original = LocalResumeRepository(dao, storage) { }
        original.import("first", source(bytes), ResumeDetails("Keep", null)) { true }
        val saved = storage.file(dao.rows.value.single().second.relativePath)
        val orphan = storage.file(storage.path("second", UUID.randomUUID().toString(), UUID.randomUUID().toString()))
        orphan.writeBytes(bytes)
        val abandoned = File(orphan.parentFile, "${UUID.randomUUID()}.part")
        abandoned.writeBytes(bytes)
        val validating = CompletableDeferred<File>()
        val finish = CompletableDeferred<Unit>()
        val repository = LocalResumeRepository(dao, storage) { file ->
            validating.complete(file)
            finish.await()
        }
        val import = async { repository.import("second", source(bytes), ResumeDetails("New", null)) { true } }
        val active = validating.await()
        assertFalse(orphan.exists())
        assertFalse(abandoned.exists())
        assertTrue(saved.exists())
        val observation = async { repository.count("second").first() }
        assertTrue(active.exists())
        finish.complete(Unit)
        import.await()
        assertEquals(1, observation.await())
        assertTrue(saved.exists())
    }

    @Test
    fun accountChangeBeforeCommitLeavesNoRecordOrFile() = runBlocking {
        val dao = FakeDao()
        var active = true
        val repository = LocalResumeRepository(dao, ResumeStorage(folder.root)) { active = false }
        val result = runCatching { repository.import("first", source(bytes), ResumeDetails("Example", null)) { active } }
        assertTrue(result.exceptionOrNull() is CancellationException)
        assertTrue(folder.root.walk().none(File::isFile))
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun uncertainCommitPreservesReferencedFile() = runBlocking {
        val dao = FakeDao().apply { failAfterWrite = true }
        val storage = ResumeStorage(folder.root)
        val repository = LocalResumeRepository(dao, storage) { }
        assertTrue(runCatching {
            repository.import("first", source(bytes), ResumeDetails("Example", null)) { true }
        }.exceptionOrNull() is IOException)
        val path = dao.rows.value.single().second.relativePath
        assertArrayEquals(bytes, storage.file(path).readBytes())
    }

    private fun source(bytes: ByteArray) = PdfSource("fixture.pdf", null) { ByteArrayInputStream(bytes) }

    private suspend fun assertIssue(expected: ImportIssue, block: suspend () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertEquals(expected, (error as? ImportFailure)?.issue)
    }

    private class FakeDao : ResumeDao() {
        override fun observeVersions(owner: String, resumeId: String) =
            kotlinx.coroutines.flow.flowOf(emptyList<com.sangeeta.careersync.app.data.resume.ResumeVersionRow>())
        override suspend fun version(owner: String, resumeId: String, versionId: String): ResumeVersionEntity? = null
        override suspend fun latestNumber(owner: String, resumeId: String): Int? = error("Use transaction")
        override suspend fun touch(owner: String, resumeId: String, time: Long): Int = error("Use transaction")
        override suspend fun edit(owner: String, resumeId: String, name: String, role: String?, time: Long): Int =
            error("Unexpected edit")
        val rows = MutableStateFlow(emptyList<Pair<ResumeEntity, ResumeVersionEntity>>())
        var failWrite = false
        var failAfterWrite = false
        override fun observeLibrary(owner: String) = rows.map { entries ->
            entries.filter { it.first.ownerUid == owner }.map { (resume, version) ->
                ResumeSummary(resume.resumeId, resume.name, resume.targetRole, resume.createdAt, version.sizeBytes)
            }
        }
        override fun observeCount(owner: String) = rows.map { entries -> entries.count { it.first.ownerUid == owner } }
        override suspend fun allReferencedPaths() = rows.value.map { it.second.relativePath }
        override suspend fun references(owner: String, path: String) =
            rows.value.any { it.second.ownerUid == owner && it.second.relativePath == path }

        override suspend fun insertResume(resume: ResumeEntity) = error("Use transaction")
        override suspend fun insertVersion(version: ResumeVersionEntity) = error("Use transaction")
        override suspend fun insertInitialVersion(resume: ResumeEntity, version: ResumeVersionEntity) {
            if (failWrite) throw IOException()
            rows.value = rows.value + (resume to version)
            if (failAfterWrite) throw IOException()
        }
    }
}
