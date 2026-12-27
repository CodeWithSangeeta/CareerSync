package com.sangeeta.careersync.app

import com.sangeeta.careersync.app.auth.ApiResult
import com.sangeeta.careersync.app.auth.accountReadTimeout
import com.sangeeta.careersync.app.auth.permitsBackendUrl
import com.sangeeta.careersync.app.auth.verifyAccount
import java.io.IOException
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountApiTest {
    @Test
    fun httpsAllowsColdStartWhileLocalVerificationFailsFast() {
        assertEquals(90_000, accountReadTimeout(URI("https://example.test/api/me")))
        assertEquals(8_000, accountReadTimeout(URI("http://localhost:8080/api/me")))
    }

    @Test
    fun insecureBackendIsLimitedToDebugLocalhostOnApi24OrLater() {
        val localhost = URI("http://localhost:8080/api/me")
        assertFalse(permitsBackendUrl(localhost, debug = true, apiLevel = 23))
        assertFalse(permitsBackendUrl(localhost, debug = false, apiLevel = 23))
        assertFalse(permitsBackendUrl(localhost, debug = false, apiLevel = 35))
        assertTrue(permitsBackendUrl(localhost, debug = true, apiLevel = 24))
        assertFalse(permitsBackendUrl(URI("http://192.168.1.2:8080/api/me"), debug = true, apiLevel = 35))
        assertTrue(permitsBackendUrl(URI("https://api.example.com/api/me"), debug = false, apiLevel = 23))
    }

    @Test
    fun unauthorizedResponseRefreshesOnlyOnce() = runBlocking {
        val refreshes = mutableListOf<Boolean>()
        val account = ApiResult.Account(UUID.randomUUID())
        val result = verifyAccount(
            token = { refresh -> refreshes.add(refresh); if (refresh) "fresh" else "cached" },
            request = { if (it == "cached") ApiResult.Unauthorized else account },
        )
        assertEquals(account, result)
        assertEquals(listOf(false, true), refreshes)
    }

    @Test
    fun temporaryFailureDoesNotRefreshToken() = runBlocking {
        val refreshes = mutableListOf<Boolean>()
        val outcome = runCatching {
            verifyAccount(
                token = { refresh -> refreshes.add(refresh); "synthetic" },
                request = { throw IOException("unavailable") },
            )
        }
        assertTrue(outcome.exceptionOrNull() is IOException)
        assertEquals(listOf(false), refreshes)
    }
}
