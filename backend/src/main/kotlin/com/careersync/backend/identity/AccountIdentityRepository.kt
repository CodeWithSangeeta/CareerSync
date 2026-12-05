package com.careersync.backend.identity

import java.util.UUID
import org.springframework.data.jpa.repository.JpaRepository

interface AccountIdentityRepository : JpaRepository<AccountIdentity, UUID>
