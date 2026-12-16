package com.sangeeta.careersync.app.feature.resume

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sangeeta.careersync.app.auth.SessionState
import com.sangeeta.careersync.app.auth.AccountScope
import com.sangeeta.careersync.app.auth.accountScope
import com.sangeeta.careersync.app.data.resume.ImportFailure
import com.sangeeta.careersync.app.data.resume.ImportIssue
import com.sangeeta.careersync.app.data.resume.PdfDocuments
import com.sangeeta.careersync.app.data.resume.PdfSource
import com.sangeeta.careersync.app.data.resume.ResumeDetails
import com.sangeeta.careersync.app.data.resume.ResumeRepository
import com.sangeeta.careersync.app.data.resume.ResumeSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal data class ResumeLibraryState(
    val owner: String? = null,
    val scope: AccountScope? = null,
    val items: List<ResumeSummary> = emptyList(),
    val count: Int? = null,
    val loadFailed: Boolean = false,
    val selection: PdfSource? = null,
    val readingSelection: Boolean = false,
    val saving: Boolean = false,
    val issue: ImportIssue? = null,
    val imported: Boolean = false,
)

@HiltViewModel
internal class ResumeViewModel @Inject constructor(
    private val repository: ResumeRepository,
    private val documents: PdfDocuments,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ResumeLibraryState())
    val state = mutableState.asStateFlow()
    private var session: StateFlow<SessionState>? = null
    private var libraryJob: Job? = null
    private var operation: Job? = null
    private var pickerOwner: AccountScope? = null

    fun observeSession(source: StateFlow<SessionState>) {
        if (session === source) return
        check(session == null)
        session = source
        viewModelScope.launch {
            source.map { it.accountScope }.distinctUntilChanged().collect { scope ->
                operation?.cancel()
                libraryJob?.cancel()
                mutableState.value = ResumeLibraryState(owner = scope?.uid, scope = scope)
                if (scope != null) load(scope)
            }
        }
    }

    private fun isActive(scope: AccountScope): Boolean =
        session?.value?.accountScope == scope && state.value.scope == scope

    private fun load(owner: AccountScope) {
        libraryJob?.cancel()
        mutableState.value = state.value.copy(loadFailed = false)
        libraryJob = viewModelScope.launch {
            try {
                combine(repository.library(owner.uid), repository.count(owner.uid)) { list, count -> list to count }
                    .collect { (list, count) ->
                        if (isActive(owner)) mutableState.value = state.value.copy(items = list, count = count)
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isActive(owner)) mutableState.value = state.value.copy(loadFailed = true)
            }
        }
    }

    fun retryLibrary() {
        state.value.scope?.takeIf(::isActive)?.let(::load)
    }

    fun beginPicker(): Boolean {
        val owner = state.value.scope ?: return false
        if (!isActive(owner) || pickerOwner != null || state.value.saving || state.value.readingSelection) return false
        pickerOwner = owner
        mutableState.value = state.value.copy(issue = null, imported = false)
        return true
    }

    fun selectionResult(uri: Uri?) {
        val owner = pickerOwner ?: return
        pickerOwner = null
        if (uri == null || !isActive(owner)) return
        mutableState.value = state.value.copy(readingSelection = true)
        operation = viewModelScope.launch {
            try {
                val document = documents.read(uri)
                if (isActive(owner)) mutableState.value = state.value.copy(
                    selection = document, readingSelection = false, issue = null,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (isActive(owner)) mutableState.value = state.value.copy(
                    readingSelection = false, issue = ImportIssue.Unreadable,
                )
            }
        }
    }

    fun pickerUnavailable() {
        val owner = pickerOwner
        pickerOwner = null
        if (owner != null && isActive(owner)) {
            mutableState.value = state.value.copy(issue = ImportIssue.Unreadable)
        }
    }

    fun save(name: String, role: String) {
        val owner = state.value.scope ?: return
        val document = state.value.selection ?: return
        if (!isActive(owner) || state.value.saving || name.isBlank()) return
        mutableState.value = state.value.copy(saving = true, issue = null)
        operation = viewModelScope.launch {
            try {
                repository.import(owner.uid, document, ResumeDetails(name, role)) { isActive(owner) }
                if (isActive(owner)) mutableState.value = state.value.copy(
                    saving = false, selection = null, imported = true,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: ImportFailure) {
                if (isActive(owner)) mutableState.value = state.value.copy(saving = false, issue = failure.issue)
            } catch (_: Exception) {
                if (isActive(owner)) mutableState.value = state.value.copy(saving = false, issue = ImportIssue.Storage)
            }
        }
    }

    fun cancel() {
        operation?.cancel()
        mutableState.value = state.value.copy(
            selection = null, readingSelection = false, saving = false, issue = null, imported = false,
        )
    }
}
