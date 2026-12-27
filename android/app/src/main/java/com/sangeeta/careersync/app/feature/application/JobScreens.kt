package com.sangeeta.careersync.app.feature.application

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sangeeta.careersync.app.auth.AccountScope
import com.sangeeta.careersync.app.data.application.*
import com.sangeeta.careersync.app.feature.resume.*
import com.sangeeta.careersync.app.ui.components.*
import java.text.DateFormat
import java.util.Date
import java.util.UUID

@Composable
internal fun JobList(state: JobsState, add: () -> Unit, open: (String) -> Unit, retry: () -> Unit) {
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<JobStatus?>(null) }
    var archived by remember { mutableStateOf(false) }
    ScreenColumn {
        ScreenTitle("Applications")
        PrimaryAction("Add application", !state.busy, add)
        TextButton(onClick = { archived = !archived }) { Text(if (archived) "Show active" else "Show archived") }
        Field("Search company or job title", search) { search = it }
        Choice(filter?.label ?: "All statuses", listOf(null) + JobStatus.entries,
            { it?.label ?: "All statuses" }) { filter = it }
        state.error?.let { StatusMessage(it, true); TextButton(onClick = retry) { Text("Retry") } }
        val rows = state.rows
        if (rows == null) {
            if (state.error == null) StatusMessage("Loading applications…")
        } else {
            val query = search.trim()
            val filtered = rows.matching(query, filter, archived)
            if (filtered.isEmpty()) StatusMessage(if (query.isEmpty() && filter == null)
                if (archived) "No archived applications." else "No applications yet." else "No matching applications.")
            filtered.forEach { row ->
                Panel(Modifier.clickable { open(row.job.applicationId) }) {
                    Text(row.job.fields.company, style = MaterialTheme.typography.titleLarge)
                    Text(row.job.fields.title)
                    StatusBadge(statusLabel(row.job.status))
                    row.job.appliedDate?.let { Text(it) }
                    row.submittedNumber?.let { Text("Submitted ${row.resumeName} · Version $it") }
                    if (row.newer) StatusBadge("Newer local resume available", false)
                }
            }
        }
    }
}

@Composable
internal fun AddJob(state: JobsState, scope: AccountScope, model: JobsViewModel, back: () -> Unit) {
    val id = remember { UUID.randomUUID().toString() }
    JobForm(state, null, back) { fields, status, version, date ->
        model.create(scope, id, fields, status, version, date, back)
    }
}

@Composable
internal fun JobDetails(
    state: JobsState, scope: AccountScope, id: String, model: JobsViewModel, pdf: ResumeDetailsViewModel?,
    back: () -> Unit, download: (ResumeVisit, String) -> Unit,
    cloud: @Composable (ResumeVisit, String) -> Unit = { _, _ -> },
) {
    val row = state.rows?.firstOrNull { it.job.applicationId == id }
    val app = row?.job
    var editing by remember { mutableStateOf(false) }
    var changingStatus by remember { mutableStateOf(false) }
    val submitted = app?.submitted
    val visit = remember(scope, submitted) { submitted?.let { ResumeVisit(scope, it.resumeId) } }
    if (visit != null && pdf != null) {
        DisposableEffect(visit) {
            pdf.enter(visit)
            onDispose { pdf.leave(visit) }
        }
    }
    val pdfState = pdf?.state?.collectAsStateWithLifecycle()?.value?.takeIf { it.visit === visit }
    val preview = pdfState?.preview
    if (preview != null && visit != null) {
        PdfPreviewScreen(preview, pdf::resolvePreview, pdf::previewActive) { pdf.closePreview(visit) }
        return
    }
    BackHandler(editing || changingStatus || state.busy) {
        if (!state.busy) { editing = false; changingStatus = false }
    }
    if (editing && app != null) {
        JobForm(state, app, { editing = false }) { fields, _, version, date ->
            model.edit(scope, id, fields, version, date) { editing = false }
        }
        return
    }
    val historyFlow = remember(scope, id) { model.history(scope, id) }
    val history by historyFlow.collectAsStateWithLifecycle(emptyList())
    val context = LocalContext.current
    var linkUnavailable by remember { mutableStateOf(false) }
    ScreenColumn {
        IconAction(Glyph.Back, "Back to applications", !state.busy, back)
        state.error?.let { StatusMessage(it, true) }
        if (app == null) {
            StatusMessage(if (state.rows == null) "Loading application…" else "Application unavailable.")
            return@ScreenColumn
        }
        ScreenTitle(app.fields.company, app.fields.title)
        StatusBadge(statusLabel(app.status))
        if (app.archivedAt != null) Text("Archived")
        app.appliedDate?.let { Text("Application date · $it") }
        app.fields.location?.let { Text(it) }
        app.fields.postingUrl?.takeIf(::validPostingUrl)?.let { url ->
            TextButton(onClick = {
                linkUnavailable = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isFailure
            }) { Text("Open job posting") }
        }
        if (linkUnavailable) StatusMessage("No browser could open the job posting.", true)
        app.fields.description?.let { Panel { Text("Job description"); Text(it) } }
        app.fields.notes?.let { Panel { Text("Notes"); Text(it) } }
        if (app.submissionRecordedAt == null) {
            StatusMessage("Application permanent link requires a confirmed submission with a resume version.")
            val planned = state.options.firstOrNull { it.resumeId == app.plannedResumeId && it.versionId == app.plannedVersionId }
            Text(planned?.let { "Planned · ${it.name} · Version ${it.number}" } ?: "No planned resume")
        } else if (submitted == null) {
            StatusMessage("Application permanent link unavailable because no submitted resume version was recorded.")
            Text("Submission recorded without a known resume.")
        } else {
            StatusBadge("Originally submitted · ${row.resumeName} · Version ${row.submittedNumber}", false)
            if (row.newer) Text("Newer local version available · Version ${row.latestNumber}")
            if (visit != null && pdf != null) {
                val ready = pdfState?.rows?.any { it.version.versionId == submitted.versionId } == true
                val enabled = ready && pdfState?.busy == false
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconAction(Glyph.Preview, "Preview submitted PDF", enabled) { pdf.preview(visit, submitted.versionId) }
                    IconAction(Glyph.Share, "Share submitted PDF", enabled) {
                        pdf.share(visit, submitted.versionId, context::startActivity)
                    }
                    IconAction(Glyph.Download, "Download submitted PDF", enabled) { download(visit, submitted.versionId) }
                }
                if (ready) cloud(visit, submitted.versionId)
                else StatusMessage("Application permanent link requires access to the original submitted PDF.")
                pdfState?.message?.let { StatusMessage(it, pdfState.failed) }
                if (pdfState?.loadFailed == true || (pdfState != null && pdfState.rows != null && !ready)) {
                    StatusMessage("The submitted resume version is unavailable.", true)
                }
            }
        }
        if (changingStatus) {
            var status by remember { mutableStateOf(JobStatus.entries.first { it.code == app.status }) }
            var date by remember { mutableStateOf("") }
            var version by remember { mutableStateOf(app.planned) }
            Choice(status.label, JobStatus.entries, { it.label }) { status = it }
            val confirm = app.submissionRecordedAt == null && status != JobStatus.Saved
            if (confirm) {
                StatusMessage("Confirm the exact resume version you sent, if known. This record is kept with the application.")
                VersionChoice(state.options, version) { version = it }
                Field("Application date (YYYY-MM-DD, optional)", date) { date = it }
            }
            PrimaryAction(if (confirm) "Confirm submission" else "Save status", !state.busy) {
                model.status(scope, id, status, if (confirm) Submission(version, date) else null) { changingStatus = false }
            }
            TextButton(onClick = { changingStatus = false }, enabled = !state.busy) { Text("Cancel") }
        } else {
            TextButton(onClick = { changingStatus = true }, enabled = !state.busy) { Text("Change status") }
            IconAction(Glyph.Edit, "Edit application", !state.busy) { editing = true }
            TextButton(onClick = { model.archive(scope, id, app.archivedAt == null) }, enabled = !state.busy) {
                Text(if (app.archivedAt == null) "Archive application" else "Restore application")
            }
        }
        Text("Status history", style = MaterialTheme.typography.titleLarge)
        val stamp = remember { DateFormat.getDateTimeInstance() }
        history.forEach { Text("${statusLabel(it.status)} · ${stamp.format(Date(it.changedAt))}") }
    }
}

@Composable
private fun JobForm(state: JobsState, app: JobApplication?, cancel: () -> Unit,
    save: (JobFields, JobStatus, VersionRef?, String?) -> Unit) {
    var fields by remember { mutableStateOf(app?.fields ?: JobFields("", "")) }
    var status by remember { mutableStateOf(JobStatus.Saved) }
    var date by remember { mutableStateOf(app?.appliedDate.orEmpty()) }
    var version by remember { mutableStateOf(app?.planned) }
    BackHandler(state.busy) { }
    ScreenColumn {
        ScreenTitle(if (app == null) "Add application" else "Edit application")
        state.error?.let { StatusMessage(it, true) }
        Field("Company", fields.company) { fields = fields.copy(company = it) }
        Field("Job title", fields.title) { fields = fields.copy(title = it) }
        Field("Location (optional)", fields.location.orEmpty()) { fields = fields.copy(location = it) }
        Field("Posting URL (optional)", fields.postingUrl.orEmpty()) { fields = fields.copy(postingUrl = it) }
        Field("Job description (optional)", fields.description.orEmpty(), false) { fields = fields.copy(description = it) }
        Field("Notes (optional)", fields.notes.orEmpty(), false) { fields = fields.copy(notes = it) }
        if (app == null) Choice(status.label, JobStatus.entries, { it.label }) { status = it }
        if (app?.submissionRecordedAt == null) {
            if (app == null && status != JobStatus.Saved) {
                StatusMessage("Select the version you originally sent, if known.")
                Field("Application date (YYYY-MM-DD, optional)", date) { date = it }
            } else Text("Planned resume (optional)")
            VersionChoice(state.options, version) { version = it }
    } else {
        Field("Application date (YYYY-MM-DD, optional)", date) { date = it }
        }
        PrimaryAction("Save application", !state.busy && fields.company.isNotBlank() && fields.title.isNotBlank()) {
            save(fields, status, version, date)
        }
        TextButton(onClick = cancel, enabled = !state.busy) { Text("Cancel") }
    }
}

@Composable
private fun VersionChoice(options: List<JobResumeOption>, value: VersionRef?, select: (VersionRef?) -> Unit) {
    val latest = remember(options) { options.groupBy { it.resumeId }.mapValues { (_, rows) -> rows.maxOf { it.number } } }
    val current = value?.let { reference ->
        options.firstOrNull { it.resumeId == reference.resumeId && it.versionId == reference.versionId }
    }
    var resumeId by remember { mutableStateOf(value?.resumeId) }
    val resumes = remember(options) { options.distinctBy { it.resumeId } }
    val resume = resumes.firstOrNull { it.resumeId == resumeId }
    Choice(resume?.name ?: "No resume", listOf(null) + resumes, { it?.name ?: "No resume" }) {
        resumeId = it?.resumeId
        select(null)
    }
    if (resume != null) {
        Choice(current?.let { "Version ${it.number}" } ?: "Choose version", listOf(null) + options.filter { it.resumeId == resumeId },
            { it?.let { row -> "Version ${row.number}" + if (latest[row.resumeId] == row.number) " · Latest" else "" } ?: "No version" }) {
            select(it?.let { row -> VersionRef(row.resumeId, row.versionId) })
        }
    }
}

@Composable
private fun <T> Choice(label: String, options: List<T>, title: (T) -> String, select: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        OutlinedButton(onClick = { open = true }) { Text(label) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { item -> DropdownMenuItem(text = { Text(title(item)) }, onClick = { open = false; select(item) }) }
        }
    }
}

@Composable
private fun Field(label: String, value: String, single: Boolean = true, change: (String) -> Unit) {
    OutlinedTextField(value, change, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = single, maxLines = if (single) 1 else 6)
}

private fun statusLabel(code: String) = JobStatus.entries.firstOrNull { it.code == code }?.label ?: "Unknown status"
