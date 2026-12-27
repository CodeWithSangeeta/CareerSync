package com.sangeeta.careersync.app.feature.resume

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.IconTile
import com.sangeeta.careersync.app.ui.components.Panel
import com.sangeeta.careersync.app.ui.components.PrimaryAction
import com.sangeeta.careersync.app.ui.components.ScreenColumn
import com.sangeeta.careersync.app.ui.components.ScreenTitle
import com.sangeeta.careersync.app.ui.components.StatusMessage
import java.text.DateFormat
import java.util.Date

@Composable
internal fun ResumesScreen(
    state: ResumeLibraryState,
    openPicker: () -> Unit,
    save: (String, String) -> Unit,
    cancel: () -> Unit,
    retry: () -> Unit,
    openResume: (String) -> Unit,
) {
    val selected = state.selection
    val context = LocalContext.current
    BackHandler(selected != null || state.readingSelection) { cancel() }
    ScreenColumn {
        ScreenTitle("Resumes")
        if (selected == null) {
            PrimaryAction("Import resume", !state.readingSelection, openPicker)
        }
        if (state.readingSelection || state.saving) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            StatusMessage(if (state.saving) "Checking and saving your PDF…" else "Opening document…")
        }
        if (state.imported) StatusMessage("Resume saved on this device.")
        state.issue?.let { StatusMessage(it.message, error = true) }
        if (selected != null) {
            var name by remember(selected) {
                mutableStateOf(selected.displayName.replace(Regex("(?i)\\.pdf$"), "").trim().take(100))
            }
            var role by remember(selected) { mutableStateOf("") }
            Panel {
                Text(selected.displayName, style = MaterialTheme.typography.titleLarge)
                selected.sizeHint?.let { Text(Formatter.formatFileSize(context, it)) }
                OutlinedTextField(name, { name = it.take(100) }, Modifier.fillMaxWidth(), enabled = !state.saving,
                    label = { Text("Resume name") }, singleLine = true)
                OutlinedTextField(role, { role = it.take(100) }, Modifier.fillMaxWidth(), enabled = !state.saving,
                    label = { Text("Target role (optional)") }, singleLine = true)
                PrimaryAction("Save", name.isNotBlank() && !state.saving) { save(name, role) }
                TextButton(onClick = cancel) { Text("Cancel") }
            }
        } else if (state.loadFailed) {
            StatusMessage("Could not load your resumes.", error = true)
            TextButton(onClick = retry) { Text("Try again") }
        } else if (state.count == null && !state.readingSelection) {
            StatusMessage("Loading resumes…")
        } else if (state.items.isEmpty() && state.count != null) {
            Panel {
                IconTile(Glyph.Resume)
                Text("No resumes yet", style = MaterialTheme.typography.titleLarge)
                StatusMessage("Import a PDF to keep a private copy on this device.")
            }
        } else {
            val dates = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
            for (resume in state.items) {
                Panel(Modifier.clickable { openResume(resume.resumeId) }) {
                    IconTile(Glyph.Resume)
                    Text(resume.name, style = MaterialTheme.typography.titleLarge)
                    resume.targetRole?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    val size = Formatter.formatFileSize(context, resume.sizeBytes)
                    StatusMessage("${dates.format(Date(resume.createdAt))} · $size")
                }
            }
        }
    }
}
