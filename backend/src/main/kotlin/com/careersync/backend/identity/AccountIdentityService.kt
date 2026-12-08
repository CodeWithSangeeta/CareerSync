package com.careersync.backend.identity

import java.util.UUID
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional

data class ProvisionedIdentity(val id: UUID, val created: Boolean)

@Service
open class AccountIdentityService(private val accounts: AccountIdentityRepository) {
    open fun find(uid: String): UUID? = accounts.findByFirebaseUid(uid)?.id

    @Transactional(isolation = Isolation.READ_COMMITTED)
    open fun provision(uid: String): ProvisionedIdentity {
        val created = accounts.insertIdentity(UUID.randomUUID(), uid) == 1
        return ProvisionedIdentity(checkNotNull(find(uid)), created)
    }
}
