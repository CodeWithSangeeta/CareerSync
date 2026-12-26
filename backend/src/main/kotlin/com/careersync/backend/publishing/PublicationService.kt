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
internal data class LinkTarget(val kind: String, val scope: UUID, val expected: UUID)
internal data class LinkState(val kind: String, val scope: UUID, val versionId: UUID, val originalVersionId: UUID)
internal data class PublicationEvent(val versionId: UUID, val action: String, val changedAt: String,
    val previousVersionId: UUID?, val note: String?)
internal data class RecruiterState(val updated: String, val note: String?, val original: Boolean)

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
        reserve(owner, resume, version, hash, pdf.size)
        return checkNotNull(transactions.execute {
            lockOwner(owner)
            val existing = lookup(owner, kind, scope)
            if (existing != null && (existing.resume != resume || existing.version != version || existing.revoked))
                reject(HttpStatus.CONFLICT)
            ensureVersion(owner, resume, version, pdf, hash)
            if (existing != null) return@execute existing.response(base)
            val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
            jdbc.update(
                """INSERT INTO careersync.resume_link
                   (owner_id,link_kind,scope_id,resume_id,original_version_id,current_version_id,capability)
                   VALUES (?,?,?,?,?,?,?)""", owner, kind, scope, resume, version, version, token,
            )
            record(owner, kind, scope, resume, null, version, "publish", null)
            Link(token, resume, version, false).response(base)
        })
    }

    private fun reserve(owner: UUID, resume: UUID, version: UUID, hash: String, size: Int) {
        // Reserve the random object key before S3 work so interrupted operations remain recoverable.
        jdbc.update(
            """INSERT INTO careersync.published_version (owner_id,resume_id,version_id,object_key,sha256,byte_count)
               VALUES (?,?,?,?,?,?) ON CONFLICT (owner_id,resume_id,version_id) DO NOTHING""",
            owner, resume, version, "published/${UUID.randomUUID()}.pdf", hash, size,
        )
    }

    private fun ensureVersion(owner: UUID, resume: UUID, version: UUID, pdf: ByteArray, hash: String) {
        val saved = jdbc.query(
            """SELECT object_key,sha256,ready FROM careersync.published_version
               WHERE owner_id=? AND resume_id=? AND version_id=?""",
            { rs, _ -> Version(rs.getString(1), rs.getString(2), rs.getBoolean(3)) }, owner, resume, version,
        ).single()
        if (saved.hash != hash) reject(HttpStatus.CONFLICT)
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

    fun links(owner: UUID, resume: UUID): List<LinkState> = jdbc.query(
        """SELECT link_kind,scope_id,current_version_id,original_version_id FROM careersync.resume_link
           WHERE owner_id=? AND resume_id=? AND NOT revoked ORDER BY link_kind,scope_id""",
        { rs, _ -> LinkState(rs.getString(1), rs.getObject(2, UUID::class.java),
            rs.getObject(3, UUID::class.java), rs.getObject(4, UUID::class.java)) }, owner, resume,
    )

    fun history(owner: UUID, kind: String, scope: UUID): List<PublicationEvent> {
        lookup(owner, kind, scope) ?: reject(HttpStatus.NOT_FOUND)
        return jdbc.query(
            """SELECT version_id,action,changed_at,previous_version_id,public_note FROM careersync.publication_event
               WHERE owner_id=? AND link_kind=? AND scope_id=? ORDER BY event_id DESC""",
            { rs, _ -> PublicationEvent(rs.getObject(1, UUID::class.java), rs.getString(2),
                rs.getTimestamp(3).toInstant().toString(), rs.getObject(4, UUID::class.java), rs.getString(5)) },
            owner, kind, scope,
        )
    }

    fun change(owner: UUID, resume: UUID, version: UUID, targets: List<LinkTarget>, note: String?,
        rollback: Boolean, read: (() -> ByteArray)?) {
        if (targets.isEmpty() || targets.size > 100 || targets.map { it.kind to it.scope }.distinct().size != targets.size ||
            (note?.length ?: 0) > 300 || (rollback && targets.size != 1)) reject(HttpStatus.BAD_REQUEST)
        if (!validators.tryAcquire()) reject(HttpStatus.SERVICE_UNAVAILABLE)
        try {
            val pdf = read?.invoke()?.also(::validate)
            val hash = pdf?.let { HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(it)) }
            if (pdf != null) reserve(owner, resume, version, checkNotNull(hash), pdf.size)
            transactions.executeWithoutResult {
                lockOwner(owner)
                val selected = targets.map { target ->
                    val link = lookup(owner, target.kind, target.scope)
                        ?.takeIf { it.resume == resume && !it.revoked } ?: reject(HttpStatus.NOT_FOUND)
                    if (link.version != target.expected && link.version != version) reject(HttpStatus.CONFLICT)
                    target to link
                }
                if (rollback && history(owner, targets.single().kind, targets.single().scope).none { it.versionId == version })
                    reject(HttpStatus.CONFLICT)
                if (pdf != null) ensureVersion(owner, resume, version, pdf, checkNotNull(hash))
                else if (jdbc.queryForObject(
                        """SELECT EXISTS (SELECT 1 FROM careersync.published_version
                           WHERE owner_id=? AND resume_id=? AND version_id=? AND ready)""",
                        Boolean::class.java, owner, resume, version,
                    ) != true) reject(HttpStatus.NOT_FOUND)
                selected.filter { it.second.version != version }.forEach { (target, link) ->
                    jdbc.update(
                        """UPDATE careersync.resume_link SET current_version_id=?
                           WHERE owner_id=? AND link_kind=? AND scope_id=?""", version, owner, target.kind, target.scope,
                    )
                    record(owner, target.kind, target.scope, resume, link.version, version,
                        if (rollback) "rollback" else "update", note?.trim()?.ifEmpty { null })
                }
            }
        } finally {
            validators.release()
        }
    }

    private fun record(owner: UUID, kind: String, scope: UUID, resume: UUID, previous: UUID?,
        version: UUID, action: String, note: String?) {
        jdbc.update(
            """INSERT INTO careersync.publication_event
               (owner_id,link_kind,scope_id,resume_id,previous_version_id,version_id,action,public_note)
               VALUES (?,?,?,?,?,?,?,?)""", owner, kind, scope, resume, previous, version, action, note,
        )
    }

    fun recruiter(token: String): RecruiterState = jdbc.query(
        """SELECT e.changed_at,e.public_note,l.link_kind='application'
           FROM careersync.resume_link l JOIN LATERAL (
               SELECT changed_at,public_note FROM careersync.publication_event
               WHERE owner_id=l.owner_id AND link_kind=l.link_kind AND scope_id=l.scope_id
               ORDER BY event_id DESC LIMIT 1
           ) e ON true WHERE l.capability=? AND NOT l.revoked""",
        { rs, _ -> RecruiterState(rs.getTimestamp(1).toInstant().toString(), rs.getString(2), rs.getBoolean(3)) }, token,
    ).singleOrNull() ?: reject(HttpStatus.NOT_FOUND)

    fun open(token: String, original: Boolean = false): PublicPdf {
        val objectRef = resolvePdf(token, original)
        val stream = try { storage.open(objectRef.first) } catch (_: Exception) { reject(HttpStatus.SERVICE_UNAVAILABLE) }
        return PublicPdf(stream, objectRef.second)
    }

    private val thumbnails = PdfThumbnails()

    fun thumbnail(token: String): ByteArray? {
        val (key, length) = resolvePdf(token, false)
        return thumbnails.render(key, length) { storage.open(key) }
    }

    private fun resolvePdf(token: String, original: Boolean): Pair<String, Int> {
        if (!token.matches(Regex("[A-Za-z0-9_-]{43}"))) reject(HttpStatus.NOT_FOUND)
        return jdbc.query(
            """SELECT v.object_key,v.byte_count FROM careersync.resume_link l
               JOIN careersync.published_version v ON v.owner_id=l.owner_id AND v.resume_id=l.resume_id
                AND v.version_id=CASE WHEN ? THEN l.original_version_id ELSE l.current_version_id END
               WHERE l.capability=? AND NOT l.revoked AND v.ready AND (NOT ? OR l.link_kind='application')""",
            { rs, _ -> rs.getString(1) to rs.getInt(2) }, original, token, original,
        ).singleOrNull() ?: reject(HttpStatus.NOT_FOUND)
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
