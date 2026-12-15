package com.sangeeta.careersync.app.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import com.sangeeta.careersync.app.auth.SessionState
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.data.local.WorkspaceStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal enum class Stage { Loading, StorageError, Onboarding, SignIn, Setup, Workspace }

internal data class StartupState(
    val stage: Stage = Stage.Loading,
    val uid: String? = null,
    val profile: LocalProfile? = null,
)

internal fun chooseStage(onboarded: Boolean?, session: SessionState, profile: LocalProfile?): Stage = when {
    onboarded == null || session.restoring -> Stage.Loading
    !onboarded -> Stage.Onboarding
    session.account == null -> Stage.SignIn
    profile == null -> Stage.Loading
    !profile.complete -> Stage.Setup
    else -> Stage.Workspace
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel(assistedFactory = WorkspaceViewModel.Factory::class)
internal class WorkspaceViewModel @AssistedInject constructor(
    private val store: WorkspaceStore,
    @Assisted private val session: StateFlow<SessionState>,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(session: StateFlow<SessionState>): WorkspaceViewModel
    }

    private val reload = MutableStateFlow(0)
    val writeState = MutableStateFlow<WriteState>(WriteState.Idle)

    val startup = reload.flatMapLatest {
        combine(store.onboardingComplete, session) { onboarded, current ->
            onboarded to current
        }.map { (onboarded, current) ->
            // Backend and UI status changes must not restart profile observation.
            Triple(onboarded, current.restoring, current.account?.uid)
        }.distinctUntilChanged().flatMapLatest { (onboarded, restoring, uid) ->
            val stageSession = SessionState(restoring, uid?.let { com.sangeeta.careersync.app.auth.LocalAccount(it, null) })
            val stage = chooseStage(onboarded, stageSession, null)
            if (uid == null || !onboarded || restoring) flowOf(StartupState(stage, uid))
            else store.profile(uid).map { profile ->
                StartupState(chooseStage(onboarded, stageSession, profile), uid, profile)
            }.onStart { emit(StartupState(Stage.Loading, uid)) }
        }.catch { emit(StartupState(Stage.StorageError)) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, StartupState())

    fun reload() { reload.value++ }

    fun finishOnboarding() = write(null, store::completeOnboarding)

    fun saveProfile(uid: String, profile: LocalProfile) = write(uid) {
        store.saveProfile(uid, profile)
    }

    fun dismissWrite() { if (writeState.value !is WriteState.Saving) writeState.value = WriteState.Idle }

    private fun write(uid: String?, action: suspend () -> Unit) {
        if (writeState.value is WriteState.Saving) return
        if (uid != null && uid != session.value.account?.uid) return
        writeState.value = WriteState.Saving(uid)
        viewModelScope.launch {
            writeState.value = try {
                action()
                WriteState.Saved(uid)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                WriteState.Failed(uid)
            }
        }
    }
}

internal sealed interface WriteState {
    data object Idle : WriteState
    data class Saving(val uid: String?) : WriteState
    data class Saved(val uid: String?) : WriteState
    data class Failed(val uid: String?) : WriteState
}
