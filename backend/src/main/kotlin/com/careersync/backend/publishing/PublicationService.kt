package com.careersync.backend.publishing

import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.HexFormat
import java.util.UUID
import java.util.concurrent.Semaphore
import org.apache.pdfbox.Loader
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.server.ResponseStatusException

internal const val MAX_PUBLISHED_BYTES = 25_000_000

internal data class Publication(val url: String?, val versionId: UUID, val revoked: Boolean)
internal data class PublicPdf(val stream: InputStream, val length: Int)
private data class Version(val key: String, val hash: String, val ready: Boolean)
private data class Link(val capability: String, val resume: UUID, val version: UUID, val revoked: Boolean)

@Service
internal class PublicationService(
    private val jdbc: JdbcTemplate,
    private val transactions: TransactionTemplate,
    private val storage: ResumeStorage,
    @param:Value("\${CAREERSYNC_PUBLIC_BASE_URL:}") private val publicBaseUrl: String,
    @param:Value("\${CAREERSYNC_STORAGE_MAX_BYTES:25000000}") storageLimit: Int,
) {
    val limit = minOf(storageLimit, MAX_PUBLISHED_BYTES)
    private val random = SecureRandom()
    private val validators = Semaphore(2)

    init {
        require(storageLimit > 0)
    }

    fun publish(owner: UUID, kind: String, scope: UUID, resume: UUID, version: UUID, read: () -> ByteArray): Publication {
        checkKind(kind, scope, resume)
        val base = baseUrl()
        if (!validators.tryAcquire()) reject(HttpStatus.SERVICE_UNAVAILABLE)
        try {
            val pdf = read().also(::validate)
            val hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(pdf))
            return publishValidated(owner, kind, scope, resume, version, pdf, hash, base)
        } finally {
            validators.release()
        }
    }

    private fun publishValidated(owner: UUID, kind: String, scope: UUID, resume: UUID, version: UUID,
        pdf: ByteArray, hash: String, base: String): Publication {
        // Reserve the random object key before S3 work so interrupted operations remain recoverable.
        jdbc.update(
            """INSERT INTO careersync.published_version (owner_id,resume_id,version_id,object_key,sha256,byte_count)
               VALUES (?,?,?,?,?,?) ON CONFLICT (owner_id,resume_id,version_id) DO NOTHING""",
            owner, resume, version, "published/${UUID.randomUUID()}.pdf", hash, pdf.size,
        )
        return checkNotNull(transactions.execute {
            lockOwner(owner)
            val saved = jdbc.query(
                """SELECT object_key,sha256,ready FROM careersync.published_version
                   WHERE owner_id=? AND resume_id=? AND version_id=?""",
                { rs, _ -> Version(rs.getString(1), rs.getString(2), rs.getBoolean(3)) }, owner, resume, version,
            ).single()
            if (saved.hash != hash) reject(HttpStatus.CONFLICT)
            val existing = lookup(owner, kind, scope)
            if (existing != null && (existing.resume != resume || existing.version != version || existing.revoked))
                reject(HttpStatus.CONFLICT)
            if (existing != null) return@execute existing.response(base)
            if (!saved.ready) {
                try {
                    storage.upload(saved.key, pdf)
                } catch (_: Exception) {
                    // Only this owner transaction can operate on the still-unpublished reservation.
                    runCatching { storage.delete(saved.key) }
                    reject(HttpStatus.SERVICE_UNAVAILABLE)
                }
                jdbc.update(
                    """UPDATE careersync.published_version SET ready=true
                       WHERE owner_id=? AND resume_id=? AND version_id=?""", owner, resume, version,
                )
            }
            val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
            jdbc.update(
                """INSERT INTO careersync.resume_link
                   (owner_id,link_kind,scope_id,resume_id,original_version_id,current_version_id,capability)
                   VALUES (?,?,?,?,?,?,?)""", owner, kind, scope, resume, version, version, token,
            )
            Link(token, resume, version, false).response(base)
        })
    }

    fun status(owner: UUID, kind: String, scope: UUID): Publication {
        checkKind(kind, scope, scope)
        val link = lookup(owner, kind, scope) ?: reject(HttpStatus.NOT_FOUND)
        return link.response(if (link.revoked) "" else baseUrl())
    }

    fun revoke(owner: UUID, kind: String, scope: UUID) {
        checkKind(kind, scope, scope)
        transactions.executeWithoutResult {
            lockOwner(owner)
            if (jdbc.update("UPDATE careersync.resume_link SET revoked=true WHERE owner_id=? AND link_kind=? AND scope_id=?",
                    owner, kind, scope) == 0) reject(HttpStatus.NOT_FOUND)
        }
    }

    fun open(token: String): PublicPdf {
        if (!token.matches(Regex("[A-Za-z0-9_-]{43}"))) reject(HttpStatus.NOT_FOUND)
        val objectRef = jdbc.query(
            """SELECT v.object_key,v.byte_count FROM careersync.resume_link l
               JOIN careersync.published_version v ON v.owner_id=l.owner_id AND v.resume_id=l.resume_id
                AND v.version_id=l.current_version_id WHERE l.capability=? AND NOT l.revoked AND v.ready""",
            { rs, _ -> rs.getString(1) to rs.getInt(2) }, token,
        ).singleOrNull() ?: reject(HttpStatus.NOT_FOUND)
        val stream = try { storage.open(objectRef.first) } catch (_: Exception) { reject(HttpStatus.SERVICE_UNAVAILABLE) }
        return PublicPdf(stream, objectRef.second)
    }

    private fun lookup(owner: UUID, kind: String, scope: UUID) = jdbc.query(
        """SELECT capability,resume_id,current_version_id,revoked FROM careersync.resume_link
           WHERE owner_id=? AND link_kind=? AND scope_id=?""",
        { rs, _ -> Link(rs.getString(1), rs.getObject(2, UUID::class.java), rs.getObject(3, UUID::class.java), rs.getBoolean(4)) },
        owner, kind, scope,
    ).singleOrNull()

    private fun lockOwner(owner: UUID) {
        jdbc.queryForObject("SELECT id FROM careersync.account_identity WHERE id=? FOR UPDATE", UUID::class.java, owner)
    }

    private fun validate(pdf: ByteArray) {
        if (pdf.size > limit) reject(HttpStatus.PAYLOAD_TOO_LARGE)
        if (!pdf.take(5).toByteArray().contentEquals("%PDF-".encodeToByteArray())) reject(HttpStatus.BAD_REQUEST)
        val readable = try {
            Loader.loadPDF(pdf).use { !it.isEncrypted && it.numberOfPages > 0 && it.getPage(0).mediaBox.width > 0 }
        } catch (_: Exception) { false }
        if (!readable) reject(HttpStatus.BAD_REQUEST)
    }

    private fun baseUrl(): String {
        val uri = runCatching { URI(publicBaseUrl) }.getOrNull() ?: reject(HttpStatus.SERVICE_UNAVAILABLE)
        val local = uri.scheme == "http" && uri.host in setOf("127.0.0.1", "localhost")
        if (uri.host == null || uri.userInfo != null || uri.query != null || uri.fragment != null ||
            (!local && uri.scheme != "https")) reject(HttpStatus.SERVICE_UNAVAILABLE)
        return uri.toASCIIString().trimEnd('/')
    }

    private fun checkKind(kind: String, scope: UUID, resume: UUID) {
        if (kind !in setOf("general", "application") || (kind == "general" && scope != resume))
            reject(HttpStatus.BAD_REQUEST)
    }

    private fun Link.response(base: String) = Publication(if (revoked) null else "$base/p/$capability", version, revoked)
}

internal fun reject(status: HttpStatus): Nothing = throw ResponseStatusException(status)
