package com.sangeeta.careersync.app.feature.resume

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sangeeta.careersync.app.auth.AccountScope
import com.sangeeta.careersync.app.auth.SessionState
import com.sangeeta.careersync.app.auth.accountScope
import com.sangeeta.careersync.app.data.resume.ImportFailure
import com.sangeeta.careersync.app.data.resume.PdfDocuments
import com.sangeeta.careersync.app.data.resume.PdfSource
import com.sangeeta.careersync.app.data.resume.ResumeDetails
import com.sangeeta.careersync.app.data.resume.ResumeExports
import com.sangeeta.careersync.app.data.resume.ResumeVersionRow
import com.sangeeta.careersync.app.data.resume.ResumeVersions
import com.sangeeta.careersync.app.data.resume.exportFilename
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal class ResumeVisit(val owner: AccountScope, val resumeId: String)
internal data class SelectedVersion(val visit: ResumeVisit, val versionId: String, val filename: String)

internal data class ResumeDetailState(
    val visit: ResumeVisit? = null,
    val rows: List<ResumeVersionRow>? = null,
    val selection: PdfSource? = null,
    val preview: SelectedVersion? = null,
    val busy: Boolean = false,
    val message: String? = null,
    val failed: Boolean = false,
    val loadFailed: Boolean = false,
)

@HiltViewModel
internal class ResumeDetailsViewModel @Inject constructor(
    private val versions: ResumeVersions,
    private val documents: PdfDocuments,
    private val exports: ResumeExports,
) : ViewModel() {
    private val mutable = MutableStateFlow(ResumeDetailState())
    val state = mutable.asStateFlow()
    private var session: StateFlow<SessionState>? = null
    private var observer: Job? = null
    private var operation: Job? = null
    // Keep the old request occupied until its callback is drained, including across A → B → A.
    private var picker: ResumeVisit? = null
    private var destination: SelectedVersion? = null

    fun observeSession(source: StateFlow<SessionState>) {
        if (session === source) return
        check(session == null)
        session = source
        viewModelScope.launch {
            source.map { it.accountScope }.distinctUntilChanged().collect { scope ->
                state.value.visit?.takeIf { it.owner != scope }?.let(::leave)
            }
        }
        viewModelScope.launch { runCatching { exports.removeExpired() } }
    }

    fun enter(visit: ResumeVisit) {
        if (session?.value?.accountScope != visit.owner) return
        state.value.visit?.let(::leave)
        mutable.value = ResumeDetailState(visit = visit)
        observer = viewModelScope.launch {
            try {
                versions.history(visit.owner.uid, visit.resumeId).collect { rows ->
                    if (active(visit)) mutable.value = state.value.copy(rows = rows)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (active(visit)) mutable.value = state.value.copy(loadFailed = true)
            }
        }
    }

    fun leave(visit: ResumeVisit) {
        if (state.value.visit !== visit) return
        mutable.value = ResumeDetailState()
        observer?.cancel()
        operation?.cancel()
    }

    private fun active(visit: ResumeVisit) =
        state.value.visit === visit && session?.value?.accountScope == visit.owner

    fun isCurrentVisit(visit: ResumeVisit): Boolean = active(visit)

    suspend fun publicationFile(visit: ResumeVisit, versionId: String): File {
        val selected = select(visit, versionId) ?: throw CancellationException()
        return resolve(selected) { active(visit) }
    }

    fun beginVersion(visit: ResumeVisit): Boolean {
        if (!active(visit) || state.value.busy || picker != null || destination != null) return false
        picker = visit
        mutable.value = state.value.copy(message = null, failed = false)
        return true
    }

    fun versionResult(uri: Uri?) {
        val visit = picker ?: return
        picker = null
        if (!active(visit) || uri == null) return
        work(visit, "Could not open this document.") {
            val document = documents.read(uri)
            if (active(visit)) mutable.value = state.value.copy(selection = document)
        }
    }

    fun cancelVersion(visit: ResumeVisit) {
        if (!active(visit)) return
        operation?.cancel()
        mutable.value = state.value.copy(selection = null, busy = false, message = null)
    }

    fun saveVersion(visit: ResumeVisit, notes: String) {
        val document = state.value.selection ?: return
        work(visit, "Could not save this version.") {
            versions.append(visit.owner.uid, visit.resumeId, document, notes) { active(visit) }
            if (active(visit)) mutable.value = state.value.copy(selection = null, message = "Version saved on this device.")
        }
    }

    fun edit(visit: ResumeVisit, name: String, role: String, onSaved: () -> Unit) {
        if (name.isBlank()) return
        work(visit, "Could not save the resume details.") {
            versions.edit(visit.owner.uid, visit.resumeId, ResumeDetails(name, role)) { active(visit) }
            if (active(visit)) {
                mutable.value = state.value.copy(message = "Resume details saved.")
                onSaved()
            }
        }
    }

    private fun select(visit: ResumeVisit, versionId: String): SelectedVersion? {
        if (!active(visit) || state.value.busy) return null
        val row = state.value.rows?.firstOrNull { it.version.versionId == versionId } ?: return null
        return SelectedVersion(visit, versionId, exportFilename(row.name, row.version.number))
    }

    fun preview(visit: ResumeVisit, versionId: String) {
        val selection = select(visit, versionId) ?: return
        mutable.value = state.value.copy(preview = selection)
    }

    fun closePreview(visit: ResumeVisit) {
        if (active(visit)) mutable.value = state.value.copy(preview = null)
    }

    fun previewActive(selection: SelectedVersion): Boolean =
        active(selection.visit) && state.value.preview === selection

    suspend fun resolvePreview(selection: SelectedVersion): File = resolve(selection) { previewActive(selection) }

    fun share(visit: ResumeVisit, versionId: String, launch: (Intent) -> Unit) {
        val selection = select(visit, versionId) ?: return
        work(visit, "Could not share this PDF.") {
            val file = resolve(selection) { active(visit) }
            exports.share(file, selection.filename, { active(visit) }, launch)
        }
    }

    fun beginDownload(visit: ResumeVisit, versionId: String): String? {
        if (destination != null || picker != null) return null
        val selection = select(visit, versionId) ?: return null
        destination = selection
        return selection.filename
    }

    fun downloadResult(uri: Uri?) {
        val selection = destination ?: return
        destination = null
        val visit = selection.visit
        if (!active(visit) || uri == null) return
        work(visit, "Could not finish saving the PDF. Check the selected destination.") {
            val file = resolve(selection) { active(visit) }
            exports.download(file, uri) { active(visit) }
            if (active(visit)) mutable.value = state.value.copy(message = "PDF saved to the selected location.")
        }
    }

    fun pickerUnavailable(download: Boolean) {
        val visit = if (download) destination?.visit else picker
        if (download) destination = null else picker = null
        if (visit != null && active(visit)) {
            mutable.value = state.value.copy(message = "No document picker is available.", failed = true)
        }
    }

    private suspend fun resolve(selection: SelectedVersion, allowed: () -> Boolean): File {
        if (!allowed()) throw CancellationException()
        return versions.file(selection.visit.owner.uid, selection.visit.resumeId, selection.versionId).also {
            if (!allowed()) throw CancellationException()
        }
    }

    private fun work(visit: ResumeVisit, failure: String, action: suspend () -> Unit) {
        if (!active(visit) || state.value.busy) return
        mutable.value = state.value.copy(busy = true, message = null, failed = false)
        operation = viewModelScope.launch {
            try {
                action()
                if (active(visit)) mutable.value = state.value.copy(busy = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (active(visit)) {
                    mutable.value = state.value.copy(
                        busy = false, failed = true, message = (error as? ImportFailure)?.issue?.message ?: failure,
                    )
                }
            }
        }
    }
}
