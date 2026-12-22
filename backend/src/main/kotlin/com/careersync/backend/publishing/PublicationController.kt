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

    @GetMapping("/p/{token}")
    fun view(@PathVariable token: String) = serve(token, "inline")

    @GetMapping("/p/{token}/download")
    fun download(@PathVariable token: String) = serve(token, "attachment")

    private fun serve(token: String, disposition: String): ResponseEntity<InputStreamResource> {
        val pdf = publications.open(token)
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).contentLength(pdf.length.toLong())
            .header("Content-Disposition", "$disposition; filename=\"resume.pdf\"")
            .header("Cache-Control", "private, no-store")
            .header("Referrer-Policy", "no-referrer")
            .header("X-Content-Type-Options", "nosniff")
            .header("X-Robots-Tag", "noindex, nofollow, noarchive")
            .body(InputStreamResource(pdf.stream))
    }

    @ExceptionHandler(ResponseStatusException::class)
    fun rejected(error: ResponseStatusException) =
        ResponseEntity.status(error.statusCode).header("Cache-Control", "no-store").build<Void>()

    private fun owner(principal: Principal) = accounts.find(principal.name) ?: reject(HttpStatus.FORBIDDEN)
}
