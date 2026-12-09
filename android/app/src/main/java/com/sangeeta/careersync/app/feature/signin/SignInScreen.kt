package com.sangeeta.careersync.app.feature.signin

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.sangeeta.careersync.app.auth.SignInStatus
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.FeaturePanel
import com.sangeeta.careersync.app.ui.components.Panel
import com.sangeeta.careersync.app.ui.components.PrimaryAction
import com.sangeeta.careersync.app.ui.components.ScreenColumn
import com.sangeeta.careersync.app.ui.components.ScreenTitle
import com.sangeeta.careersync.app.ui.components.StatusMessage

@Composable
internal fun SignInScreen(status: SignInStatus, signIn: () -> Unit) {
    ScreenColumn {
        Text("CareerSync", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        FeaturePanel(Glyph.Profile) {
            ScreenTitle("Your career workspace", "Sign in to get back to your resumes and applications.")
        }
        Panel {
            Text("Private by default", style = MaterialTheme.typography.titleMedium)
            StatusMessage("Your profile and private career records stay on this device.")
        }
        when (status) {
            SignInStatus.Cancelled -> StatusMessage("Sign-in cancelled. You can try again.")
            SignInStatus.Failed -> StatusMessage("Google sign-in failed. Check your connection and try again.", true)
            SignInStatus.SessionExpired -> StatusMessage("Your Google session ended. Sign in again.", true)
            SignInStatus.CredentialCleanupFailed -> StatusMessage("Signed out. The Google account chooser could not be reset.", true)
            SignInStatus.SetupRequired -> StatusMessage("Google Sign-In is unavailable in this build.", true)
            else -> Unit
        }
        PrimaryAction(
            label = when (status) {
                SignInStatus.SigningIn -> "Signing in…"
                SignInStatus.SigningOut -> "Signing out…"
                else -> "Sign in with Google"
            },
            enabled = status !in setOf(SignInStatus.SigningIn, SignInStatus.SigningOut, SignInStatus.SetupRequired),
            action = signIn,
        )
    }
}
