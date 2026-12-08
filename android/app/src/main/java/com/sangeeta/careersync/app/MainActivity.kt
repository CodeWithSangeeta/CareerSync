package com.sangeeta.careersync.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.sangeeta.careersync.app.auth.AccountApi
import com.sangeeta.careersync.app.auth.AuthState
import com.sangeeta.careersync.app.auth.AuthViewModel
import com.sangeeta.careersync.app.auth.permitsBackendUrl
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import java.net.URI

class MainActivity : ComponentActivity() {
    private val credentials by lazy { CredentialManager.create(this) }
    private val webClientId by lazy {
        resources.getIdentifier("default_web_client_id", "string", packageName)
            .takeIf { it != 0 }?.let(::getString)
    }
    private val model by viewModels<AuthViewModel> {
        viewModelFactory {
            initializer {
                val firebase = webClientId?.let { FirebaseApp.initializeApp(applicationContext) }
                val endpoint = runCatching { URI(BuildConfig.BACKEND_URL) }.getOrNull()
                val api = endpoint?.takeIf { permitsBackendUrl(it, BuildConfig.DEBUG, Build.VERSION.SDK_INT) }
                    ?.let(::AccountApi)
                AuthViewModel(firebase?.let(FirebaseAuth::getInstance), api)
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface {
                    val state by model.state.collectAsState()
                    Column(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    ) {
                        Text(getString(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                        when (val current = state) {
                            AuthState.SetupRequired -> Text("Firebase or the backend URL needs configuration.")
                            AuthState.SigningIn, AuthState.SigningOut, AuthState.CheckingAccount ->
                                CircularProgressIndicator()
                            AuthState.SignedOut, AuthState.SignInFailed, AuthState.SignOutCleanupFailed -> {
                                if (current == AuthState.SignInFailed) Text("Google sign-in could not be completed.")
                                if (current == AuthState.SignOutCleanupFailed) {
                                    Text("Signed out of Firebase. Google credential state could not be cleared.")
                                }
                                Button(onClick = { model.signIn(::googleToken) }) { Text("Sign in with Google") }
                            }
                            is AuthState.SignedIn, AuthState.VerificationFailed -> {
                                if (current is AuthState.SignedIn) Text("CareerSync account: ${current.accountId}")
                                else {
                                    Text("CareerSync could not verify your account. You are still signed in.")
                                    Button(onClick = model::retry) { Text("Retry") }
                                }
                                Button(onClick = {
                                    model.signOut { credentials.clearCredentialState(ClearCredentialStateRequest()) }
                                }) { Text("Sign out") }
                            }
                        }
                    }
                }
            }
        }
    }
}
