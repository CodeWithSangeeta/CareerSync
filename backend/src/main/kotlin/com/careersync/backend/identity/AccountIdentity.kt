package com.careersync.backend.identity

import jakarta.persistence.Entity
import jakarta.persistence.Column
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.util.UUID

@Entity
@Table(name = "account_identity")
open class AccountIdentity {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    open var id: UUID? = null
        protected set

    @Column(name = "firebase_uid", length = 128)
    open var firebaseUid: String? = null
        protected set
}
