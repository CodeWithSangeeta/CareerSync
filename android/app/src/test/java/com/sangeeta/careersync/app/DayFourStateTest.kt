package com.sangeeta.careersync.app

import androidx.lifecycle.viewModelScope
import com.sangeeta.careersync.app.auth.ApiResult
import com.sangeeta.careersync.app.auth.BackendStatus
import com.sangeeta.careersync.app.auth.InvalidLocalSession
import com.sangeeta.careersync.app.auth.LocalAccount
import com.sangeeta.careersync.app.auth.SessionGateway
import com.sangeeta.careersync.app.auth.SessionState
import com.sangeeta.careersync.app.auth.SessionViewModel
import com.sangeeta.careersync.app.auth.SignInStatus
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.navigation.Stage
import com.sangeeta.careersync.app.navigation.chooseStage
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DayFourStateTest {
    @Test
    fun routesFirstLaunchAndReturningUsersIndependentlyOfBackend() {
        val signedOut = SessionState(restoring = false)
        val local = signedOut.copy(account = LocalAccount("synthetic", null), backend = BackendStatus.Unavailable)
        assertEquals(Stage.Loading, chooseStage(null, signedOut, null))
        assertEquals(Stage.Onboarding, chooseStage(false, signedOut, null))
        assertEquals(Stage.SignIn, chooseStage(true, signedOut, null))
        assertEquals(Stage.Loading, chooseStage(true, local, null))
        assertEquals(Stage.Setup, chooseStage(true, local, LocalProfile()))
        assertEquals(Stage.Workspace, chooseStage(true, local, LocalProfile(complete = true)))
    }

    @Test
    fun restoredSessionSurvivesOutageRejectionAndMissingConfiguration() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = FakeGateway()
        var outage = true
        val model = SessionViewModel(gateway) {
            if (outage) throw IOException("Synthetic outage")
            ApiResult.Unauthorized
        }
        val unconfigured = SessionViewModel(gateway, null)
        try {
            advanceUntilIdle()
            assertEquals("first", model.state.value.account?.uid)
            assertEquals(BackendStatus.Unavailable, model.state.value.backend)
            assertEquals(BackendStatus.Unconfigured, unconfigured.state.value.backend)
            outage = false
            model.retry()
            advanceUntilIdle()
            assertEquals(BackendStatus.Rejected, model.state.value.backend)
            assertEquals("first", model.state.value.account?.uid)
            assertEquals(listOf(false, false, true), gateway.refreshes)
        } finally {
            model.viewModelScope.cancel()
            unconfigured.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun switchingAccountDiscardsOldVerificationAndSignOutClearsCredentialState() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = FakeGateway()
        val first = CompletableDeferred<ApiResult>()
        val secondId = UUID.randomUUID()
        val model = SessionViewModel(gateway) { token ->
            if (token == "first") first.await() else ApiResult.Account(secondId)
        }
        try {
            runCurrent()
            assertEquals(BackendStatus.Checking, model.state.value.backend)
            gateway.accounts.value = LocalAccount("second", null)
            advanceUntilIdle()
            first.complete(ApiResult.Account(UUID.randomUUID()))
            advanceUntilIdle()
            assertEquals("second", model.state.value.account?.uid)
            assertEquals(BackendStatus.Verified(secondId), model.state.value.backend)
            var cleared = false
            model.signOut { cleared = true }
            assertNull(model.state.value.account)
            assertEquals(BackendStatus.Idle, model.state.value.backend)
            advanceUntilIdle()
            assertTrue(cleared)
            assertEquals(SignInStatus.Ready, model.state.value.signIn)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun firebaseInvalidUserEndsLocalSession() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val gateway = FakeGateway().apply { invalid = true }
        val model = SessionViewModel(gateway) { error("Invalid Firebase sessions never reach the backend") }
        try {
            advanceUntilIdle()
            assertNull(model.state.value.account)
            assertEquals(SignInStatus.SessionExpired, model.state.value.signIn)
            assertEquals(BackendStatus.Idle, model.state.value.backend)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private class FakeGateway : SessionGateway {
        override val accounts = MutableStateFlow<LocalAccount?>(LocalAccount("first", null))
        val refreshes = mutableListOf<Boolean>()
        var invalid = false
        override suspend fun signIn(googleToken: String) = Unit
        override suspend fun token(uid: String, refresh: Boolean): String {
            if (invalid) throw InvalidLocalSession()
            refreshes.add(refresh)
            return uid
        }
        override fun signOut() { accounts.value = null }
    }
}
