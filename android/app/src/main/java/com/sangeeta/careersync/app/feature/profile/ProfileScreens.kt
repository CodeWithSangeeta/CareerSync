package com.sangeeta.careersync.app.feature.profile

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.sangeeta.careersync.app.auth.BackendStatus
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.IconTile
import com.sangeeta.careersync.app.ui.components.StatusBadge
import com.sangeeta.careersync.app.ui.components.LineIcon
import com.sangeeta.careersync.app.ui.components.Panel
import com.sangeeta.careersync.app.ui.components.PrimaryAction
import com.sangeeta.careersync.app.ui.components.ScreenColumn
import com.sangeeta.careersync.app.ui.components.ScreenTitle
import com.sangeeta.careersync.app.ui.components.StatusMessage

private val stages = listOf("Student", "Early career", "Mid career", "Experienced", "Career transition")

@Composable
internal fun ProfileForm(
    initial: LocalProfile,
    setup: Boolean,
    saving: Boolean,
    failed: Boolean,
    save: (LocalProfile) -> Unit,
    cancel: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var stage by remember { mutableStateOf(initial.stage) }
    var role by remember { mutableStateOf(initial.targetRole) }
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    ScreenColumn {
        IconTile(Glyph.Profile)
        ScreenTitle(if (setup) "Make it yours" else "Edit profile",
            "These details personalize CareerSync on this device. All fields are optional.")
        OutlinedTextField(
            name, { name = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Name") },
            singleLine = true, enabled = !saving,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        Box {
            OutlinedButton(onClick = { focus.clearFocus(); expanded = true }, enabled = !saving,
                modifier = Modifier.fillMaxWidth()) {
                Text(if (stage.isBlank()) "Choose career stage" else "Career stage: $stage")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                for (choice in stages + "Prefer not to say") {
                    DropdownMenuItem(text = { Text(choice) }, onClick = {
                        stage = if (choice == "Prefer not to say") "" else choice
                        expanded = false
                    })
                }
            }
        }
        OutlinedTextField(
            role, { role = it.take(100) }, Modifier.fillMaxWidth(), label = { Text("Target job role") },
            singleLine = true, enabled = !saving,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        )
        if (failed) StatusMessage("Your profile could not be saved. Try again.", true)
        PrimaryAction(if (saving) "Saving…" else "Save profile", !saving) {
            focus.clearFocus()
            save(LocalProfile(name, stage, role))
        }
        TextButton(onClick = { focus.clearFocus(); cancel() }, enabled = !saving) {
            Text(if (setup) "Skip for now" else "Cancel")
        }
    }
}

@Composable
internal fun ProfileScreen(profile: LocalProfile, backend: BackendStatus,
    edit: () -> Unit, retry: () -> Unit, signOut: () -> Unit) {
    ScreenColumn {
        ScreenTitle("Profile")
        Panel {
            IconTile(Glyph.Profile)
            Text(profile.name.ifBlank { "Your local profile" }, style = MaterialTheme.typography.titleLarge)
            StatusMessage(profile.stage.ifBlank { "Career stage not set" })
            StatusMessage(profile.targetRole.ifBlank { "Target role not set" })
            TextButton(onClick = edit) {
                LineIcon(Glyph.Edit, 18.dp)
                Text("Edit profile", modifier = Modifier.padding(start = 8.dp))
            }
        }
        Panel {
            Text("Account connection", style = MaterialTheme.typography.titleLarge)
            Text("Signed in with Google", color = MaterialTheme.colorScheme.primary)
            val message = when (backend) {
                BackendStatus.Idle -> "Waiting to verify the CareerSync account."
                BackendStatus.Checking -> "Verifying your CareerSync account…"
                BackendStatus.Unconfigured -> "The backend is not configured for this build. Your local workspace is available."
                BackendStatus.Unavailable -> "The backend is unavailable. Your local workspace is available."
                BackendStatus.Rejected -> "The backend rejected the refreshed token. Local access remains available."
                is BackendStatus.Verified -> "CareerSync account verified."
            }
            if (backend is BackendStatus.Verified) StatusBadge(message)
            else StatusMessage(message, backend == BackendStatus.Rejected)
            if (backend == BackendStatus.Unavailable || backend == BackendStatus.Rejected || backend == BackendStatus.Idle) {
                TextButton(onClick = retry) {
                    LineIcon(Glyph.Refresh, 18.dp)
                    Text("Retry verification", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        OutlinedButton(onClick = signOut) { Text("Sign out") }
    }
}
