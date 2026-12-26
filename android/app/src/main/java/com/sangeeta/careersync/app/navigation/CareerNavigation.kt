package com.sangeeta.careersync.app.navigation

import androidx.compose.foundation.layout.padding
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.sangeeta.careersync.app.auth.SessionViewModel
import com.sangeeta.careersync.app.auth.accountScope
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.feature.onboarding.OnboardingScreen
import com.sangeeta.careersync.app.feature.profile.ProfileForm
import com.sangeeta.careersync.app.feature.profile.ProfileScreen
import com.sangeeta.careersync.app.feature.signin.SignInScreen
import com.sangeeta.careersync.app.feature.workspace.ApplicationsScreen
import com.sangeeta.careersync.app.feature.workspace.HomeScreen
import com.sangeeta.careersync.app.feature.application.*
import com.sangeeta.careersync.app.data.application.dashboard
import com.sangeeta.careersync.app.feature.resume.ResumeLibraryState
import com.sangeeta.careersync.app.feature.resume.ResumeViewModel
import com.sangeeta.careersync.app.feature.resume.ResumesScreen
import com.sangeeta.careersync.app.feature.resume.ResumeDetailsScreen
import com.sangeeta.careersync.app.feature.resume.ResumeDetailsViewModel
import com.sangeeta.careersync.app.feature.resume.ResumeDetailState
import com.sangeeta.careersync.app.feature.resume.ResumeVisit
import com.sangeeta.careersync.app.feature.resume.CloudPublication
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.LineIcon
import com.sangeeta.careersync.app.ui.components.LoadingState
import com.sangeeta.careersync.app.ui.components.PrimaryAction
import com.sangeeta.careersync.app.ui.components.ScreenColumn
import com.sangeeta.careersync.app.ui.components.ScreenTitle

private enum class WorkspaceTab(val route: String, val label: String, val icon: Glyph) {
    Home("home", "Home", Glyph.Home),
    Resumes("resumes", "Resumes", Glyph.Resume),
    Applications("applications", "Applications", Glyph.Applications),
    Profile("profile", "Profile", Glyph.Profile),
}

private const val EDIT_PROFILE = "edit-profile"
private const val RESUME_DETAILS = "resume/{resumeId}"

@Composable
internal fun CareerNavigation(
    session: SessionViewModel,
    workspace: WorkspaceViewModel,
    requestGoogleToken: suspend () -> String,
    clearGoogleState: suspend () -> Unit,
    resumes: ResumeViewModel? = null,
    details: ResumeDetailsViewModel? = null,
    jobs: JobsViewModel? = null,
) {
    val current by session.state.collectAsStateWithLifecycle()
    val startup by workspace.startup.collectAsStateWithLifecycle()
    val write by workspace.writeState.collectAsStateWithLifecycle()
    val uid = current.account?.uid
    val scope = current.accountScope
    val resumeState = resumes?.state?.collectAsStateWithLifecycle()
    val jobState = jobs?.state?.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        resumes?.selectionResult(it)
    }
    val versionPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        details?.versionResult(it)
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) {
        details?.downloadResult(it)
    }
    val stage = if (startup.uid == uid || startup.stage == Stage.StorageError) startup.stage else Stage.Loading

    // A change of Firebase account or onboarding phase disposes of the previous graph and its view state.
    key(stage, scope) {
        val navigation = rememberNavController()
        val entry by navigation.currentBackStackEntryAsState()
        val route = entry?.destination?.route
        Scaffold(
            bottomBar = {
                if (stage == Stage.Workspace && WorkspaceTab.entries.any { it.route == route }) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        WorkspaceTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = route == tab.route,
                                onClick = { if (route != tab.route) navigation.selectTab(tab) },
                                icon = { LineIcon(tab.icon) },
                                label = { Text(tab.label, maxLines = 2) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = navigation,
                startDestination = if (stage == Stage.Workspace) WorkspaceTab.Home.route else stage.name,
                modifier = Modifier.padding(padding),
            ) {
                when (stage) {
                    Stage.Loading -> composable(stage.name) { LoadingState("Opening CareerSync…") }
                    Stage.StorageError -> composable(stage.name) {
                        ScreenColumn {
                            ScreenTitle("Couldn’t open CareerSync", "Local preferences could not be read.")
                            PrimaryAction("Try again", action = workspace::reload)
                        }
                    }
                    Stage.Onboarding -> composable(stage.name) {
                        OnboardingScreen(
                            write == WriteState.Saving(null), write == WriteState.Failed(null), workspace::finishOnboarding,
                        )
                    }
                    Stage.SignIn -> composable(stage.name) {
                        SignInScreen(current.signIn) { session.signIn(requestGoogleToken) }
                    }
                    Stage.Setup -> composable(stage.name) {
                        if (uid != null) {
                            ProfileForm(
                                initial = LocalProfile(name = current.account?.displayName.orEmpty()),
                                setup = true, saving = write == WriteState.Saving(uid),
                                failed = write == WriteState.Failed(uid),
                                save = { workspace.saveProfile(uid, it) },
                                cancel = { workspace.saveProfile(uid, LocalProfile()) },
                            )
                        }
                    }
                    Stage.Workspace -> {
                        if (uid != null) {
                            composable(WorkspaceTab.Home.route) {
                                val count = resumeState?.value?.takeIf { it.scope == scope }?.count
                                HomeScreen(startup.profile ?: LocalProfile(), count,
                                    jobState?.value?.takeIf { it.scope == scope }?.rows?.dashboard()) {
                                    navigation.selectTab(WorkspaceTab.Resumes)
                                }
                            }
                            composable(WorkspaceTab.Resumes.route) {
                                val library = resumeState?.value?.takeIf { it.scope == scope }
                                    ?: ResumeLibraryState(count = if (resumes == null) 0 else null)
                                ResumesScreen(
                                    library,
                                    openPicker = {
                                        if (resumes?.beginPicker() == true) {
                                            try {
                                                picker.launch(arrayOf("application/pdf"))
                                            } catch (_: android.content.ActivityNotFoundException) {
                                                resumes.pickerUnavailable()
                                            }
                                        }
                                    },
                                    save = { name, role -> resumes?.save(name, role) },
                                    cancel = { resumes?.cancel() },
                                    retry = { resumes?.retryLibrary() },
                                    openResume = { resumeId ->
                                        if (details != null) navigation.navigate("resume/$resumeId") { launchSingleTop = true }
                                    },
                                )
                            }
                            if (details != null && scope != null) composable(RESUME_DETAILS) { entry ->
                                val id = entry.arguments?.getString("resumeId") ?: return@composable
                                val visit = remember(scope, id) { ResumeVisit(scope, id) }
                                DisposableEffect(visit) {
                                    details.enter(visit)
                                    onDispose { details.leave(visit) }
                                }
                                val state by details.state.collectAsStateWithLifecycle()
                                ResumeDetailsScreen(
                                    state.takeIf { it.visit === visit } ?: ResumeDetailState(), visit, details,
                                    cloud = { versionId ->
                                        val applicationNames = jobState?.value?.takeIf { it.scope == scope }?.rows.orEmpty()
                                            .associate { it.job.applicationId to "${it.job.fields.company} · ${it.job.fields.title}" }
                                        CloudPublication(session, visit, details, versionId, applicationNames = applicationNames)
                                    },
                                    back = { navigation.popBackStack() },
                                    add = {
                                        if (details.beginVersion(visit)) {
                                            try {
                                                versionPicker.launch(arrayOf("application/pdf"))
                                            } catch (_: android.content.ActivityNotFoundException) {
                                                details.pickerUnavailable(download = false)
                                            }
                                        }
                                    },
                                    download = { versionId ->
                                        details.beginDownload(visit, versionId)?.let { filename ->
                                            try {
                                                exportPicker.launch(filename)
                                            } catch (_: android.content.ActivityNotFoundException) {
                                                details.pickerUnavailable(download = true)
                                            }
                                        }
                                    },
                                )
                            }
                            composable(WorkspaceTab.Applications.route) {
                                if (jobs == null || scope == null) ApplicationsScreen() else {
                                    JobList(jobState?.value?.takeIf { it.scope == scope } ?: JobsState(),
                                        add = { navigation.navigate("add-job") { launchSingleTop = true } },
                                        open = { navigation.navigate("job/$it") { launchSingleTop = true } },
                                        retry = { jobs.reload(scope) })
                                }
                            }
                            if (jobs != null && scope != null) {
                                composable("add-job") {
                                    AddJob(jobState?.value?.takeIf { it.scope == scope } ?: JobsState(),
                                        scope, jobs) { navigation.popBackStack() }
                                }
                                composable("job/{id}") { entry ->
                                    val id = entry.arguments?.getString("id") ?: return@composable
                                    JobDetails(jobState?.value?.takeIf { it.scope == scope } ?: JobsState(),
                                        scope, id, jobs, details, back = { navigation.popBackStack() },
                                        cloud = { visit, version ->
                                            if (details != null) CloudPublication(session, visit, details, version, id)
                                        },
                                        download = { visit, version ->
                                            details?.beginDownload(visit, version)?.let { filename ->
                                                try {
                                                    exportPicker.launch(filename)
                                                } catch (_: android.content.ActivityNotFoundException) {
                                                    details.pickerUnavailable(download = true)
                                                }
                                            }
                                        })
                                }
                            }
                            composable(WorkspaceTab.Profile.route) {
                                ProfileScreen(startup.profile ?: LocalProfile(), current.backend,
                                    edit = { workspace.dismissWrite(); navigation.navigate(EDIT_PROFILE) { launchSingleTop = true } },
                                    retry = session::retry,
                                    signOut = { session.signOut(clearGoogleState) },
                                )
                            }
                            composable(EDIT_PROFILE) {
                                LaunchedEffect(write) {
                                    if (write == WriteState.Saved(uid)) {
                                        workspace.dismissWrite()
                                        navigation.popBackStack()
                                    }
                                }
                                ProfileForm(startup.profile ?: LocalProfile(), false, write == WriteState.Saving(uid),
                                    write == WriteState.Failed(uid),
                                    save = { workspace.saveProfile(uid, it) },
                                    cancel = { navigation.popBackStack() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun NavHostController.selectTab(tab: WorkspaceTab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
