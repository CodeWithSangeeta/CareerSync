package com.sangeeta.careersync.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sangeeta.careersync.app.auth.LocalAccount
import com.sangeeta.careersync.app.auth.SessionGateway
import com.sangeeta.careersync.app.auth.SessionViewModel
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.data.local.WorkspaceStore
import com.sangeeta.careersync.app.navigation.CareerNavigation
import com.sangeeta.careersync.app.navigation.WorkspaceViewModel
import com.sangeeta.careersync.app.ui.theme.CareerTheme
import java.io.IOException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CareerFlowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val gateway = FakeSession()
    private val store = FakeStore()
    private lateinit var session: SessionViewModel
    private lateinit var workspace: WorkspaceViewModel

    @After
    fun releaseModels() {
        if (::session.isInitialized) session.viewModelScope.cancel()
        if (::workspace.isInitialized) workspace.viewModelScope.cancel()
    }

    @Test
    fun onboardingRestoresProgressAndSystemBackGoesToPreviousPage() {
        val restore = launch()
        click("Next")
        shown("Know what you sent")
        restore.emulateSavedInstanceStateRestore()
        shown("Know what you sent")
        back()
        shown("The right resume for each role")
        click("Next")
        click("Next")
        shown("Updates apply to the browser link. A downloaded PDF stays as it was downloaded.")
        click("Get started")
        shown("Sign in with Google")
    }

    @Test
    fun signedInWorkspaceWorksOfflineAndRestoresTabAndBackStack() {
        val restore = launch()
        click("Skip onboarding")
        click("Sign in with Google")
        shown("Make it yours")
        compose.onNodeWithText("Name").performTextInput("Synthetic")
        click("Save profile")
        shown("Welcome, Synthetic")
        click("View resumes")
        shown("No resumes yet")
        restore.emulateSavedInstanceStateRestore()
        shown("No resumes yet")
        back()
        shown("Welcome, Synthetic")
        click("Applications")
        shown("No applications yet")
        click("Profile")
        shown("The backend is unavailable. Your local workspace is available.")
        click("Retry verification")
        shown("The backend is unavailable. Your local workspace is available.")
        click("Edit profile")
        shown("Edit profile")
        back()
        shown("Account connection")
        click("Sign out")
        shown("Sign in with Google")
        click("Sign in with Google")
        shown("Welcome, Synthetic")
    }

    @Test
    fun compactLargeTextProfileRemainsNavigable() {
        launch(compact = true)
        click("Skip onboarding")
        click("Sign in with Google")
        shown("Make it yours")
        shown("Target job role")
        val role = compose.onNodeWithText("Target job role")
        role.performClick()
        role.performTextInput("Synthetic")
        click("Save profile")
        shown("Target role: Synthetic")
        click("Applications")
        shown("No applications yet")
        click("Profile")
        shown("The backend is unavailable. Your local workspace is available.")
    }

    private fun launch(compact: Boolean = false): StateRestorationTester {
        compose.runOnUiThread {
            session = SessionViewModel(gateway) { throw IOException("Synthetic outage") }
            workspace = WorkspaceViewModel(store, session.state)
        }
        return StateRestorationTester(compose).also { restore ->
            restore.setContent {
                CareerTheme {
                    if (compact) {
                        val density = Density(LocalDensity.current.density, 1.6f)
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = 320.dp).heightIn(max = 568.dp)) {
                                CompositionLocalProvider(LocalDensity provides density) {
                                    CareerNavigation(session, workspace, { "synthetic" }, {})
                                }
                            }
                        }
                    } else {
                        CareerNavigation(session, workspace, { "synthetic" }, {})
                    }
                }
            }
        }
    }

    private fun shown(text: String) {
        compose.waitUntil(7_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        val node = compose.onAllNodesWithText(text)[0]
        if (runCatching { node.assertIsDisplayed() }.isFailure) node.performScrollTo().assertIsDisplayed()
    }

    private fun click(text: String) {
        val node = compose.onNode(hasText(text) and hasClickAction())
        compose.waitUntil(7_000) { compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().size == 1 }
        if (runCatching { node.assertIsDisplayed() }.isFailure) node.performScrollTo()
        node.performClick()
    }

    private fun back() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private class FakeSession : SessionGateway {
        override val accounts = MutableStateFlow<LocalAccount?>(null)
        override suspend fun signIn(googleToken: String) { accounts.value = LocalAccount("synthetic", null) }
        override suspend fun token(uid: String, refresh: Boolean) = "synthetic"
        override fun signOut() { accounts.value = null }
    }

    private class FakeStore : WorkspaceStore {
        override val onboardingComplete = MutableStateFlow(false)
        private val profiles = MutableStateFlow(emptyMap<String, LocalProfile>())
        override fun profile(uid: String) = profiles.map { it[uid] ?: LocalProfile() }
        override suspend fun completeOnboarding() { onboardingComplete.value = true }
        override suspend fun saveProfile(uid: String, profile: LocalProfile) {
            profiles.value = profiles.value + (uid to profile.copy(complete = true))
        }
    }
}
