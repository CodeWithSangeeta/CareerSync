package com.careersync.backend.identity

import java.util.UUID
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface AccountIdentityRepository : JpaRepository<AccountIdentity, UUID> {
    fun findByFirebaseUid(firebaseUid: String): AccountIdentity?

    @Modifying
    @Query(
        value = """
            INSERT INTO careersync.account_identity (id, firebase_uid)
            VALUES (:id, :uid)
            ON CONFLICT (firebase_uid) DO NOTHING
        """,
        nativeQuery = true,
    )
    fun insertIdentity(id: UUID, uid: String): Int
}
