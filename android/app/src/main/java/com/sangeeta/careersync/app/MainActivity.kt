package com.sangeeta.careersync.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.sangeeta.careersync.app.auth.AccountApi
import com.sangeeta.careersync.app.auth.FirebaseSessionGateway
import com.sangeeta.careersync.app.auth.SessionViewModel
import com.sangeeta.careersync.app.auth.permitsBackendUrl
import com.sangeeta.careersync.app.data.local.PreferencesWorkspaceStore
import com.sangeeta.careersync.app.data.local.workspacePreferences
import com.sangeeta.careersync.app.navigation.CareerNavigation
import com.sangeeta.careersync.app.navigation.Stage
import com.sangeeta.careersync.app.navigation.WorkspaceViewModel
import com.sangeeta.careersync.app.ui.theme.CareerTheme
import java.net.URI

class MainActivity : ComponentActivity() {
    private val credentials by lazy { CredentialManager.create(this) }
    private val webClientId by lazy {
        resources.getIdentifier("default_web_client_id", "string", packageName)
            .takeIf { it != 0 }?.let(::getString)?.takeIf(String::isNotBlank)
    }

    private val session by viewModels<SessionViewModel> {
        viewModelFactory {
            initializer {
                val firebase = webClientId?.let { FirebaseApp.initializeApp(applicationContext) }
                    ?.let(FirebaseAuth::getInstance)?.let(::FirebaseSessionGateway)
                val api = runCatching { URI(BuildConfig.BACKEND_URL) }.getOrNull()
                    ?.takeIf { permitsBackendUrl(it, BuildConfig.DEBUG, Build.VERSION.SDK_INT) }
                    ?.let(::AccountApi)
                SessionViewModel(firebase, api?.let { it::currentAccount })
            }
        }
    }

    private val workspace by viewModels<WorkspaceViewModel> {
        viewModelFactory {
            initializer {
                val store = PreferencesWorkspaceStore(applicationContext.workspacePreferences)
                WorkspaceViewModel(store, session.state)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(16, 24, 39)),
        )
        val startup = workspace.startup
        splash.setKeepOnScreenCondition { startup.value.stage == Stage.Loading }
        setContent {
            CareerTheme {
                CareerNavigation(session, workspace, ::googleToken) {
                    credentials.clearCredentialState(ClearCredentialStateRequest())
                }
            }
        }
    }

    private suspend fun googleToken(): String {
        val option = GetSignInWithGoogleOption.Builder(checkNotNull(webClientId)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = credentials.getCredential(this, request).credential
        check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        return GoogleIdTokenCredential.createFrom(credential.data).idToken
    }
}
