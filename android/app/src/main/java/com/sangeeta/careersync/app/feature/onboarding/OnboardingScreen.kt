package com.sangeeta.careersync.app.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Modifier
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.FeaturePanel
import com.sangeeta.careersync.app.ui.components.Panel
import com.sangeeta.careersync.app.ui.components.PrimaryAction
import com.sangeeta.careersync.app.ui.components.ScreenColumn
import com.sangeeta.careersync.app.ui.components.ScreenTitle
import com.sangeeta.careersync.app.ui.components.StatusMessage

private data class Page(val glyph: Glyph, val title: String, val text: String, val detail: String)

private val pages = listOf(
    Page(Glyph.Resume, "The right resume for each role",
        "Keep multiple resume versions so you can tailor what you send to each company.",
        "Private resumes and drafts stay on your device."),
    Page(Glyph.Applications, "Know what you sent",
        "Keep applications and the submitted resume together, so you can pick up where you left off.",
        "Your application history stays on your device."),
    Page(Glyph.Link, "Update the links you choose",
        "Share a permanent resume link and choose which companies receive a published update.",
        "Updates apply to the browser link. A downloaded PDF stays as it was downloaded."),
)

@Composable
internal fun OnboardingScreen(saving: Boolean, failed: Boolean, finish: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(step > 0 && !saving) { step-- }
    val page = pages[step]
    ScreenColumn {
        Text("CareerSync", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Step ${step + 1} of ${pages.size}", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FeaturePanel(page.glyph) { ScreenTitle(page.title, page.text) }
        Panel { Text(page.detail, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (failed) StatusMessage("Progress could not be saved. Try again.", error = true)
        PrimaryAction(
            label = if (saving) "Saving…" else if (step == pages.lastIndex) "Get started" else "Next",
            enabled = !saving,
        ) { if (step == pages.lastIndex) finish() else step++ }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { step-- }, enabled = step > 0 && !saving) { Text("Back") }
            TextButton(onClick = finish, enabled = !saving) { Text("Skip onboarding") }
        }
    }
}
