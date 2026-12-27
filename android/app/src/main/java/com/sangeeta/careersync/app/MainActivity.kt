package com.sangeeta.careersync.app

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
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.sangeeta.careersync.app.auth.SessionViewModel
import com.sangeeta.careersync.app.feature.resume.ResumeViewModel
import com.sangeeta.careersync.app.feature.resume.ResumeDetailsViewModel
import com.sangeeta.careersync.app.feature.application.JobsViewModel
import com.sangeeta.careersync.app.navigation.CareerNavigation
import com.sangeeta.careersync.app.navigation.Stage
import com.sangeeta.careersync.app.navigation.WorkspaceViewModel
import com.sangeeta.careersync.app.ui.theme.CareerTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val credentials by lazy { CredentialManager.create(this) }
    private val webClientId by lazy {
        resources.getIdentifier("default_web_client_id", "string", packageName)
            .takeIf { it != 0 }?.let(::getString)?.takeIf(String::isNotBlank)
    }

    private val session by viewModels<SessionViewModel>()
    private val resumes by viewModels<ResumeViewModel>()
    private val resumeDetails by viewModels<ResumeDetailsViewModel>()
    private val jobs by viewModels<JobsViewModel>()

    private val workspace by viewModels<WorkspaceViewModel>(extrasProducer = {
        defaultViewModelCreationExtras.withCreationCallback<WorkspaceViewModel.Factory> {
            it.create(session.state)
        }
    })

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(11, 21, 27)),
        )
        val startup = workspace.startup
        resumes.observeSession(session.state)
        resumeDetails.observeSession(session.state)
        jobs.observeSession(session.state)
        splash.setKeepOnScreenCondition { startup.value.stage == Stage.Loading }
        setContent {
            CareerTheme {
                CareerNavigation(
                    session, workspace, ::googleToken,
                    clearGoogleState = { credentials.clearCredentialState(ClearCredentialStateRequest()) },
                    resumes = resumes,
                    details = resumeDetails,
                    jobs = jobs,
                )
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
