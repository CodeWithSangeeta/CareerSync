package com.sangeeta.careersync.app.feature.application

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sangeeta.careersync.app.auth.AccountScope
import com.sangeeta.careersync.app.auth.SessionState
import com.sangeeta.careersync.app.auth.accountScope
import com.sangeeta.careersync.app.data.application.*
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal data class JobsState(
    val scope: AccountScope? = null, val rows: List<JobRow>? = null,
    val options: List<JobResumeOption> = emptyList(), val busy: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
internal class JobsViewModel @Inject constructor(private val repository: JobRepository) : ViewModel() {
    private val mutable = MutableStateFlow(JobsState())
    val state = mutable.asStateFlow()
    private var session: StateFlow<SessionState>? = null
    private var loading: Job? = null
    private var saving: Job? = null

    fun observeSession(source: StateFlow<SessionState>) {
        if (session === source) return
        session = source
        viewModelScope.launch {
            source.map { it.accountScope }.distinctUntilChanged().collect { scope ->
                saving?.cancel()
                loading?.cancel()
                mutable.value = JobsState(scope)
                if (scope != null) reload(scope)
            }
        }
    }

    fun reload(scope: AccountScope) {
        if (!active(scope)) return
        loading?.cancel()
        mutable.update { it.copy(error = null) }
        loading = viewModelScope.launch {
            combine(repository.observe(scope.uid), repository.options(scope.uid), ::Pair)
                .catch { if (active(scope)) mutable.update { it.copy(error = "Could not load local applications.") } }
                .collect { (rows, options) ->
                    if (active(scope)) mutable.update { it.copy(rows = rows, options = options) }
                }
        }
    }

    private fun active(scope: AccountScope) = session?.value?.accountScope == scope && state.value.scope == scope

    fun history(scope: AccountScope, id: String) = repository.history(scope.uid, id).map {
        if (active(scope)) it else emptyList()
    }.catch { emit(emptyList()) }

    fun create(scope: AccountScope, id: String, fields: JobFields, status: JobStatus, version: VersionRef?,
        date: String?, done: () -> Unit) = work(scope, done) { active ->
        repository.create(scope.uid, id, fields, status, version.takeIf { status == JobStatus.Saved },
            if (status == JobStatus.Saved) null else Submission(version, date), active)
    }

    fun edit(scope: AccountScope, id: String, fields: JobFields, planned: VersionRef?, appliedDate: String?, done: () -> Unit) =
        work(scope, done) { repository.edit(scope.uid, id, fields, planned, appliedDate, it) }

    fun status(scope: AccountScope, id: String, status: JobStatus, submission: Submission?, done: () -> Unit) =
        work(scope, done) { repository.status(scope.uid, id, status, submission, it) }

    fun archive(scope: AccountScope, id: String, archived: Boolean) =
        work(scope, {}) { repository.archive(scope.uid, id, archived, it) }

    private fun work(scope: AccountScope, done: () -> Unit, action: suspend (() -> Boolean) -> Unit) {
        if (!active(scope) || state.value.busy) return
        mutable.update { it.copy(busy = true, error = null) }
        saving = viewModelScope.launch {
            try {
                action { active(scope) }
                if (active(scope)) done()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalArgumentException) {
                if (active(scope)) mutable.update { it.copy(error = "Check required fields, URL and date (YYYY-MM-DD).") }
            } catch (_: Exception) {
                if (active(scope)) mutable.update { it.copy(error = "Could not save this application. Try again.") }
            } finally {
                if (active(scope)) mutable.update { it.copy(busy = false) }
            }
        }
    }
}
