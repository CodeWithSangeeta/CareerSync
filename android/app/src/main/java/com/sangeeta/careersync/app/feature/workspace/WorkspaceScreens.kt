package com.sangeeta.careersync.app.feature.workspace

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.data.application.JobCounts
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.FeaturePanel
import com.sangeeta.careersync.app.ui.components.IconTile
import com.sangeeta.careersync.app.ui.components.Panel
import com.sangeeta.careersync.app.ui.components.PrimaryAction
import com.sangeeta.careersync.app.ui.components.ScreenColumn
import com.sangeeta.careersync.app.ui.components.ScreenTitle
import com.sangeeta.careersync.app.ui.components.StatusMessage
import com.sangeeta.careersync.app.ui.theme.Space

@Composable
internal fun HomeScreen(profile: LocalProfile, resumeCount: Int?, jobs: JobCounts? = null, openResumes: () -> Unit) {
    ScreenColumn {
        Text("CareerSync", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        ScreenTitle(profile.name.takeIf { it.isNotBlank() }?.let { "Welcome, $it" } ?: "Welcome to CareerSync",
            profile.targetRole.takeIf { it.isNotBlank() }?.let { "Target role: $it" })
        FeaturePanel(Glyph.Resume) {
            Text("Your resume workspace", style = MaterialTheme.typography.titleLarge)
            StatusMessage("Import and organize PDFs that stay on this device.")
            PrimaryAction("View resumes", action = openResumes)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 328.dp && LocalDensity.current.fontScale <= 1.3f) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.small)) {
                    CountPanel("Resumes", resumeCount, Modifier.weight(1f))
                    CountPanel("Applications", jobs?.total, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.small)) {
                    CountPanel("Resumes", resumeCount)
                    CountPanel("Applications", jobs?.total)
                }
            }
        }
        Panel {
            Text("Application status", style = MaterialTheme.typography.titleMedium)
            Text("In progress · ${jobs?.inProgress ?: "—"}")
            Text("Newer local resume available · ${jobs?.newer ?: "—"}")
        }
        Panel {
            Text("Resume updates", style = MaterialTheme.typography.titleMedium)
            StatusMessage("No published updates.")
        }
        Panel {
            Text("Recent activity", style = MaterialTheme.typography.titleMedium)
            StatusMessage("Your workspace activity will appear here.")
        }
    }
}

@Composable
private fun CountPanel(label: String, count: Int?, modifier: Modifier = Modifier) {
    Panel(modifier) {
        Text(count?.toString() ?: "—", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineMedium)
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun ApplicationsScreen() {
    ScreenColumn {
        ScreenTitle("Applications")
        Panel {
            IconTile(Glyph.Applications)
            Text("No applications yet", style = MaterialTheme.typography.titleLarge)
            StatusMessage("Application tracking is planned for a later update. Your records and submitted resumes will appear here.")
        }
    }
}
