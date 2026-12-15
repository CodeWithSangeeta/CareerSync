package com.sangeeta.careersync.app.data.resume

import java.io.File
import java.io.InputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal const val MAX_PDF_BYTES = 25L * 1024 * 1024

internal enum class ImportIssue(val message: String) {
    Unreadable("Could not read this file. Select it again."),
    Empty("This file is empty."),
    TooLarge("Choose a PDF no larger than 25 MiB."),
    Invalid("This file is not a readable PDF."),
    Protected("Choose a PDF that does not require a password and uses supported encryption."),
    ValidationUnavailable("The PDF could not be checked. Try again."),
    Storage("Could not save the resume. Check available storage and try again."),
}

internal class ImportFailure(val issue: ImportIssue) : Exception()

internal data class PdfSource(val displayName: String, val sizeHint: Long?, val open: () -> InputStream)
internal data class ResumeDetails(val name: String, val role: String?)

internal fun interface PdfValidator {
    suspend fun validate(file: File)
}

internal interface ResumeRepository {
    fun library(owner: String): Flow<List<ResumeSummary>>
    fun count(owner: String): Flow<Int>
    suspend fun import(
        owner: String,
        document: PdfSource,
        details: ResumeDetails,
        stillActive: () -> Boolean,
    )
}

internal class LocalResumeRepository(
    private val dao: ResumeDao,
    private val storage: ResumeStorage,
    private val validator: PdfValidator,
) : ResumeRepository {
    private val filesLock = Mutex()
    private var recovered = false

    override fun library(owner: String) = dao.observeLibrary(owner).onStart { recoverOnce() }
    override fun count(owner: String) = dao.observeCount(owner).onStart { recoverOnce() }

    private suspend fun recoverOnce() = withContext(Dispatchers.IO) {
        filesLock.withLock { recoverLocked() }
    }

    private suspend fun recoverLocked() {
        if (!recovered) {
            storage.reconcile(dao.allReferencedPaths().toSet())
            recovered = true
        }
    }

    override suspend fun import(owner: String, document: PdfSource, details: ResumeDetails, stillActive: () -> Boolean) {
        require(owner.isNotBlank() && details.name.isNotBlank())
        withContext(Dispatchers.IO) {
            filesLock.withLock {
                recoverLocked()
                if (!stillActive()) throw CancellationException()
                val resumeId = UUID.randomUUID().toString()
                val versionId = UUID.randomUUID().toString()
                val relativePath = storage.path(owner, resumeId, versionId)
                val final = storage.file(relativePath)
                val staging = File(final.parentFile, "$versionId.part")
                var finalized = false
                try {
                    if (!staging.createNewFile()) throw ImportFailure(ImportIssue.Storage)
                    val size = copyPdf(document, staging)
                    validator.validate(staging)
                    currentCoroutineContext().ensureActive()
                    if (!stillActive()) throw CancellationException()
                    if (final.exists() || !staging.renameTo(final)) throw ImportFailure(ImportIssue.Storage)
                    finalized = true
                    val time = System.currentTimeMillis()
                    dao.insertInitialVersion(
                        ResumeEntity(owner, resumeId, details.name.trim(), details.role?.trim()?.ifEmpty { null }, time, time),
                        ResumeVersionEntity(owner, resumeId, versionId, 1, relativePath, document.displayName, size, time),
                    )
                } catch (error: Exception) {
                    if (finalized) {
                        // A cancelled transaction can still have committed. Only delete a confirmed orphan.
                        withContext(NonCancellable) {
                            val referenced = runCatching { dao.references(owner, relativePath) }.getOrNull()
                            if (referenced == false) final.delete()
                        }
                    }
                    throw error
                } finally {
                    staging.delete()
                    storage.removeEmptyParents(final)
                }
            }
        }
    }
}

internal suspend fun copyPdf(document: PdfSource, staging: File): Long {
    val input = try {
        document.open()
    } catch (_: Exception) {
        throw ImportFailure(ImportIssue.Unreadable)
    }
    input.use { source ->
        staging.outputStream().use { destination ->
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            val signature = "%PDF-".encodeToByteArray()
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = try {
                    source.read(buffer)
                } catch (_: IOException) {
                    throw ImportFailure(ImportIssue.Unreadable)
                }
                if (read < 0) break
                if (read == 0) throw ImportFailure(ImportIssue.Unreadable)
                if (total + read > MAX_PDF_BYTES) throw ImportFailure(ImportIssue.TooLarge)
                for (index in 0 until minOf(read, (signature.size - total).coerceAtLeast(0).toInt())) {
                    if (buffer[index] != signature[total.toInt() + index]) throw ImportFailure(ImportIssue.Invalid)
                }
                destination.write(buffer, 0, read)
                total += read
            }
            if (total == 0L) throw ImportFailure(ImportIssue.Empty)
            if (total < signature.size) throw ImportFailure(ImportIssue.Invalid)
            destination.fd.sync()
            return total
        }
    }
}

internal class ResumeStorage(root: File) {
    private val root = root.canonicalFile
    private val accountPattern = Regex("[0-9a-f]{64}")
    private val uuidPattern = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
    private val managedFilename = Regex("${uuidPattern.pattern}\\.(pdf|part)")

    fun path(owner: String, resumeId: String, versionId: String): String {
        require(uuidPattern.matches(resumeId) && uuidPattern.matches(versionId))
        val scope = MessageDigest.getInstance("SHA-256").digest(owner.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
        return "$scope/$resumeId/$versionId.pdf"
    }

    fun file(relativePath: String): File {
        val target = File(root, relativePath)
        check(target.canonicalFile == target && target.path.startsWith(root.path + File.separator))
        val parent = checkNotNull(target.parentFile)
        if (!parent.isDirectory && !parent.mkdirs()) throw ImportFailure(ImportIssue.Storage)
        return target
    }

    fun reconcile(references: Set<String>) {
        for (account in managedDirectories(root, accountPattern)) {
            for (resume in managedDirectories(account, uuidPattern)) {
                for (file in resume.listFiles().orEmpty()) {
                    val relative = "${account.name}/${resume.name}/${file.name}"
                    if (managedFilename.matches(file.name) && file.isFile && file.canonicalFile == file &&
                        relative !in references) file.delete()
                }
                resume.delete()
            }
            account.delete()
        }
    }

    private fun managedDirectories(parent: File, pattern: Regex): List<File> =
        parent.listFiles().orEmpty().filter { pattern.matches(it.name) && it.isDirectory && it.canonicalFile == it }

    fun removeEmptyParents(file: File) {
        file.parentFile?.delete()
        file.parentFile?.parentFile?.delete()
    }
}
