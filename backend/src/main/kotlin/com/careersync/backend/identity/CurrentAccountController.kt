package com.careersync.backend.identity

import java.util.UUID
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.Authentication
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

data class CurrentAccount(val accountId: UUID)

@RestController
@RequestMapping("/api/me")
class CurrentAccountController(private val accounts: AccountIdentityService) {
    @GetMapping
    fun get(authentication: Authentication): ResponseEntity<CurrentAccount> {
        val id = accounts.find(authentication.name)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND).cacheControl(CacheControl.noStore()).build()
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(CurrentAccount(id))
    }

    @PostMapping
    fun provision(authentication: Authentication): ResponseEntity<CurrentAccount> {
        val identity = accounts.provision(authentication.name)
        val status = if (identity.created) HttpStatus.CREATED else HttpStatus.OK
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(CurrentAccount(identity.id))
    }
}
