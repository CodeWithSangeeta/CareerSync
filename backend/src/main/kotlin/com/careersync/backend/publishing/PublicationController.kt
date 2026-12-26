package com.careersync.backend.publishing

import com.careersync.backend.identity.AccountIdentityService
import jakarta.servlet.http.HttpServletRequest
import java.security.Principal
import java.util.UUID
import org.springframework.core.io.InputStreamResource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import org.springframework.web.server.ResponseStatusException
import org.springframework.web.util.HtmlUtils
import org.springframework.core.io.ClassPathResource

@RestController
internal class PublicationController(private val publications: PublicationService, private val accounts: AccountIdentityService) {
    @PostMapping("/api/publications/{kind}/{scope}", consumes = [MediaType.APPLICATION_PDF_VALUE])
    fun publish(@PathVariable kind: String, @PathVariable scope: UUID, @RequestParam resumeId: UUID,
        @RequestParam versionId: UUID, principal: Principal, request: HttpServletRequest): ResponseEntity<Publication> {
        val owner = owner(principal)
        if (request.contentLengthLong > publications.limit) reject(HttpStatus.PAYLOAD_TOO_LARGE)
        val result = publications.publish(owner, kind, scope, resumeId, versionId) {
            request.inputStream.readNBytes(publications.limit + 1)
        }
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(result)
    }

    @GetMapping("/api/publications/{kind}/{scope}")
    fun status(@PathVariable kind: String, @PathVariable scope: UUID, principal: Principal) =
        ResponseEntity.ok().header("Cache-Control", "no-store").body(publications.status(owner(principal), kind, scope))

    @DeleteMapping("/api/publications/{kind}/{scope}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun revoke(@PathVariable kind: String, @PathVariable scope: UUID, principal: Principal) =
        publications.revoke(owner(principal), kind, scope)

    @GetMapping("/api/publications/resume/{resume}/links")
    fun links(@PathVariable resume: UUID, principal: Principal) =
        ResponseEntity.ok().header("Cache-Control", "no-store").body(publications.links(owner(principal), resume))

    @GetMapping("/api/publications/{kind}/{scope}/history")
    fun history(@PathVariable kind: String, @PathVariable scope: UUID, principal: Principal) =
        ResponseEntity.ok().header("Cache-Control", "no-store").body(publications.history(owner(principal), kind, scope))

    @PostMapping("/api/publications/resume/{resume}/change")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun change(@PathVariable resume: UUID, @RequestParam versionId: UUID, @RequestParam target: List<String>,
        @RequestHeader(name = "X-Publication-Note", required = false) note: String?,
        @RequestParam(defaultValue = "false") rollback: Boolean,
        principal: Principal, request: HttpServletRequest) {
        val targets = target.map {
            val parts = it.split(':')
            if (parts.size != 3) reject(HttpStatus.BAD_REQUEST)
            try { LinkTarget(parts[0], UUID.fromString(parts[1]), UUID.fromString(parts[2])) }
            catch (_: IllegalArgumentException) { reject(HttpStatus.BAD_REQUEST) }
        }
        if (request.contentLengthLong > publications.limit) reject(HttpStatus.PAYLOAD_TOO_LARGE)
        val read: (() -> ByteArray)? = when {
            request.contentType == MediaType.APPLICATION_PDF_VALUE && !rollback ->
                { { request.inputStream.readNBytes(publications.limit + 1) } }
            request.contentLengthLong == 0L || (request.contentLengthLong < 0 && request.contentType == null &&
                request.getHeader("Transfer-Encoding") == null) -> null
            else -> reject(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
        }
        val decodedNote = try { note?.let { java.net.URLDecoder.decode(it, Charsets.UTF_8) } }
        catch (_: IllegalArgumentException) { reject(HttpStatus.BAD_REQUEST) }
        publications.change(owner(principal), resume, versionId, targets, decodedNote, rollback, read)
    }

    @GetMapping("/p/{token}")
    fun view(@PathVariable token: String, request: HttpServletRequest): ResponseEntity<*> {
        if (request.getHeader("Accept")?.contains("text/html") != true) return serve(token, "inline")
        if (!token.matches(Regex("[A-Za-z0-9_-]{43}"))) return unavailable(HttpStatus.NOT_FOUND)
        val state = try { publications.recruiter(token) } catch (error: ResponseStatusException) {
            return unavailable(if (error.statusCode.value() == 404) HttpStatus.NOT_FOUND else HttpStatus.SERVICE_UNAVAILABLE)
        } catch (_: org.springframework.dao.DataAccessException) {
            return unavailable(HttpStatus.SERVICE_UNAVAILABLE)
        }
        val original = if (state.original) """
            <section><h2>Originally submitted resume</h2>
            <a href="$token/original">View originally submitted resume</a></section>
        """.trimIndent() else ""
        val displayDate = java.time.format.DateTimeFormatter.ofPattern("d MMMM uuuu, h:mm a 'UTC'", java.util.Locale.ENGLISH)
            .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.parse(state.updated))
        return page(HttpStatus.OK, template.replace("{{date}}", HtmlUtils.htmlEscape(state.updated))
            .replace("{{displayDate}}", displayDate)
            .replace("{{token}}", token).replace("{{original}}", original)
            .replace("{{note}}", HtmlUtils.htmlEscape(state.note.orEmpty())))
    }

    @GetMapping("/p/{token}/pdf")
    fun pdf(@PathVariable token: String) = serve(token, "inline")

    @GetMapping("/p/{token}/thumbnail")
    fun thumbnail(@PathVariable token: String): ResponseEntity<ByteArray> {
        val image = publications.thumbnail(token)
        val fallback = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 310">
            <rect width="240" height="310" fill="#eff5f2"/>
            <path d="M65 78H139L175 114V232H65Z" stroke="#174c44" fill="white" stroke-width="3"/>
            <path d="M139 78V114H175" fill="none" stroke="#174c44" stroke-width="3"/>
            <text x="120" y="174" fill="#174c44" text-anchor="middle" font-family="sans-serif" font-size="28" font-weight="bold">PDF</text>
        </svg>"""
        return ResponseEntity.ok().contentType(if (image == null) MediaType.parseMediaType("image/svg+xml") else MediaType.IMAGE_JPEG)
            .header("Cache-Control", "private, no-store").header("Referrer-Policy", "no-referrer")
            .header("X-Robots-Tag", "noindex, noarchive").header("Content-Security-Policy", "default-src 'none'")
            .body(image ?: fallback.encodeToByteArray())
    }

    @GetMapping("/p/{token}/original")
    fun original(@PathVariable token: String) = serve(token, "inline", true)

    @GetMapping("/p/{token}/download")
    fun download(@PathVariable token: String) = serve(token, "attachment")

    private fun serve(token: String, disposition: String, original: Boolean = false): ResponseEntity<InputStreamResource> {
        val pdf = publications.open(token, original)
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).contentLength(pdf.length.toLong())
            .header("Content-Disposition", "$disposition; filename=\"resume.pdf\"")
            .header("Cache-Control", "private, no-store")
            .header("Referrer-Policy", "no-referrer")
            .header("X-Content-Type-Options", "nosniff")
            .header("X-Robots-Tag", "noindex, nofollow, noarchive")
            .body(InputStreamResource(pdf.stream))
    }

    private val template by lazy {
        ClassPathResource("recruiter/resume.html").inputStream.bufferedReader().use { it.readText() }
    }

    private fun unavailable(status: HttpStatus) = page(status,
        "<!doctype html><html lang=\"en\"><meta charset=\"utf-8\"><title>CareerSync</title><main><h1>" +
            (if (status == HttpStatus.NOT_FOUND) "Resume link unavailable" else "Resume temporarily unavailable") +
            "</h1><p>Contact the sender or try again later.</p></main></html>")

    private fun page(status: HttpStatus, html: String) = ResponseEntity.status(status)
        .contentType(MediaType("text", "html", Charsets.UTF_8))
        .header("Cache-Control", "private, no-store").header("Referrer-Policy", "no-referrer")
        .header("Vary", "Accept").header("X-Robots-Tag", "noindex, nofollow, noarchive")
        .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; img-src 'self'; frame-ancestors 'none'; base-uri 'none'")
        .body(html)

    @ExceptionHandler(ResponseStatusException::class)
    fun rejected(error: ResponseStatusException) =
        ResponseEntity.status(error.statusCode).header("Cache-Control", "no-store").build<Void>()

    private fun owner(principal: Principal) = accounts.find(principal.name) ?: reject(HttpStatus.FORBIDDEN)
}
