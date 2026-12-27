package com.sangeeta.careersync.app.feature.resume

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.IconAction
import com.sangeeta.careersync.app.ui.components.StatusBadge
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sangeeta.careersync.app.BuildConfig
import com.sangeeta.careersync.app.auth.BackendStatus
import com.sangeeta.careersync.app.auth.SessionViewModel
import com.sangeeta.careersync.app.auth.accountScope
import com.sangeeta.careersync.app.auth.permitsBackendUrl
import com.sangeeta.careersync.app.ui.components.StatusMessage
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray

private const val MAX_PUBLICATION_BYTES = 25_000_000L
private data class CloudLink(val url: String?, val version: String, val revoked: Boolean)
private class PublicationFailure(val status: Int) : Exception()

@Composable
internal fun CloudPublication(
    session: SessionViewModel,
    visit: ResumeVisit,
    model: ResumeDetailsViewModel,
    versionId: String,
    applicationId: String? = null,
    applicationNames: Map<String, String> = emptyMap(),
) {
    val auth by session.state.collectAsStateWithLifecycle()
    val allowed = auth.accountScope == visit.owner && auth.backend is BackendStatus.Verified
    val label = if (applicationId == null) "General permanent link" else "Application permanent link"
    var expanded by remember(visit, versionId, applicationId, allowed) { mutableStateOf(false) }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = allowed, onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide link options" else label)
    }
    if (!allowed) {
        StatusMessage("Open Profile and verify your CareerSync account to publish a permanent link.")
        return
    }
    if (expanded) PublicationActions(session, visit, model, versionId, applicationId, applicationNames)
}

@Composable
private fun PublicationActions(session: SessionViewModel, visit: ResumeVisit, model: ResumeDetailsViewModel,
    versionId: String, applicationId: String?, applicationNames: Map<String, String>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var link by remember(visit, versionId, applicationId) { mutableStateOf<CloudLink?>(null) }
    var busy by remember(visit, versionId, applicationId) { mutableStateOf(false) }
    var loaded by remember(visit, versionId, applicationId) { mutableStateOf(false) }
    var error by remember(visit, versionId, applicationId) { mutableStateOf<String?>(null) }
    var confirmation by remember(visit, versionId, applicationId) { mutableStateOf<String?>(null) }
    val api = remember(visit, applicationId) { PublicationApi(applicationId, visit.resumeId) }

    fun active() = session.canPublish(visit.owner) && model.isCurrentVisit(visit)
    fun action(method: String) {
        if (busy || !active()) return
        busy = true
        error = null
        scope.launch {
            try {
                val token = session.publicationToken(visit.owner)
                val file = if (method == "POST") model.publicationFile(visit, versionId) else null
                val result = api.request(method, token, versionId, file, ::active)
                if (active()) {
                    link = if (method == "DELETE") CloudLink(null, versionId, true) else result
                    loaded = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (active()) error = when ((failure as? PublicationFailure)?.status) {
                    401, 403 -> "Your account could not be verified for publishing."
                    409 -> "This link is already assigned or revoked."
                    413 -> "The PDF exceeds the publication size limit."
                    else -> "Publishing is unavailable. Check your connection and try again."
                }
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(api) { action("GET") }
    if (busy) StatusMessage("Contacting CareerSync…")
    error?.let {
        StatusMessage(it, error = true)
        IconAction(Glyph.Refresh, "Refresh publication status", !busy) { action("GET") }
    }
    val current = link
    if (applicationId == null || (current != null && !current.revoked)) {
        UpdateLinks(session, visit, model, versionId, applicationId, applicationNames)
    }
    if (current == null) {
        Button(modifier = Modifier.fillMaxWidth(), onClick = { confirmation = "POST" }, enabled = loaded && !busy && error == null) {
            Text("Publish PDF and create permanent link")
        }
    }
    if (current?.revoked == true) StatusMessage("Link revoked.")
    current?.url?.let { url ->
        StatusMessage("Share this link with your PDF. Recruiters can view the latest shared version without signing in.")
        StatusBadge(if (current.version == versionId) "Sharing this version" else "Sharing another version")
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconAction(Glyph.Copy, "Copy link", !busy) {
                if (active()) {
                    val clip = ClipData.newPlainText("CareerSync resume link", url)
                    if (Build.VERSION.SDK_INT >= 24) clip.description.extras = PersistableBundle().apply {
                        putBoolean("android.content.extra.IS_SENSITIVE", true)
                    }
                    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
                }
            }
            IconAction(Glyph.Share, "Share link", !busy) {
                if (active()) runCatching {
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, url)
                    }, null))
                }
            }
            TextButton(onClick = { confirmation = "DELETE" }, enabled = !busy) {
                Text("Revoke link", color = if (busy) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error)
            }
        }
    }

    confirmation?.let { operation ->
        val publish = operation == "POST"
        AlertDialog(onDismissRequest = { confirmation = null },
            title = { Text(if (publish) "Publish this version?" else "Revoke this link?") },
            text = { Text(if (publish) "This PDF will be uploaded. Anyone with the link can view it."
                else "People with this link will lose access. Existing downloaded copies can still be kept.") },
            confirmButton = { TextButton(onClick = { confirmation = null; action(operation) }) {
                Text(if (publish) "Publish PDF" else "Revoke")
            } },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text("Cancel") } })
    }
}

private data class ManagedLink(val kind: String, val scope: String, val version: String, val original: String)

@Composable
private fun UpdateLinks(session: SessionViewModel, visit: ResumeVisit, model: ResumeDetailsViewModel,
    versionId: String, applicationId: String?, applicationNames: Map<String, String>) {
    val scope = rememberCoroutineScope()
    var links by remember { mutableStateOf<List<ManagedLink>?>(null) }
    var selected by remember { mutableStateOf(setOf<ManagedLink>()) }
    var history by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val resume = UUID.fromString(visit.resumeId)
    val route = "/api/publications/resume/$resume"
    val rows by model.state.collectAsStateWithLifecycle()
    fun label(id: String) = rows.rows?.firstOrNull { it.version.versionId == id }
        ?.let { "Version ${it.version.number}" } ?: id.take(8)
    fun active() = session.canPublish(visit.owner) && model.isCurrentVisit(visit)
    fun run(action: suspend (String) -> Unit) {
        if (busy || !active()) return
        busy = true
        message = null
        scope.launch {
            try { action(session.publicationToken(visit.owner)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { if (active()) message = "Could not finish. Refresh link status and retry." }
            finally { busy = false }
        }
    }
    suspend fun refresh(token: String) {
        val array = JSONArray(linkExchange("$route/links", token, null, false, ::active))
        val current = List(array.length()) { i ->
            val j = array.getJSONObject(i)
            ManagedLink(j.getString("kind"), j.getString("scope"), j.getString("versionId"), j.getString("originalVersionId"))
        }
        if (!active()) return
        links = if (applicationId == null) current else current.filter { it.kind == "application" && it.scope == applicationId }
        selected = emptySet()
        val managed = links?.firstOrNull { applicationId != null || it.kind == "general" }
        if (managed != null) {
            val events = JSONArray(linkExchange("/api/publications/${managed.kind}/${managed.scope}/history", token, null, false, ::active))
            if (active()) history = List(events.length()) { events.getJSONObject(it) }
        }
    }
    fun change(target: String, rollback: Boolean) = run { token ->
        val chosen = if (rollback) setOf(checkNotNull(links?.firstOrNull { applicationId != null || it.kind == "general" }))
            else selected
        val query = chosen.joinToString("") { "&target=${it.kind}:${it.scope}:${it.version}" }
        val publicNote = java.net.URLEncoder.encode(note, "UTF-8")
        val path = "$route/change?versionId=$target&rollback=$rollback$query"
        val file = if (rollback) null else model.publicationFile(visit, target)
        linkExchange(path, token, file, true, ::active, publicNote)
        refresh(token)
        if (active()) message = if (rollback) "Previous version restored." else "Selected links updated."
    }
    TextButton(enabled = !busy, onClick = { run { refresh(it) } }) { Text("Manage live resume") }
    if (busy) StatusMessage("Contacting CareerSync…")
    message?.let { StatusMessage(it) }
    links?.let { available ->
        if (available.isEmpty()) StatusMessage("Create an active permanent link before publishing an update.")
        if (applicationId == null && available.isNotEmpty()) {
            Text("Publish ${label(versionId)} to selected links", style = MaterialTheme.typography.titleMedium)
            available.forEach { link ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()
                    .background(if (link in selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.small)
                    .padding(4.dp)) {
                    Checkbox(link in selected, { checked ->
                        selected = if (checked) selected + link else selected - link
                    }, enabled = !busy)
                    Text((if (link.kind == "general") "General link"
                        else applicationNames[link.scope] ?: "Application ${link.scope.take(8)}") +
                        " · ${label(link.version)}")
                }
            }
            OutlinedTextField(note, { note = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Recruiter-visible note (optional)") })
            Button(modifier = Modifier.fillMaxWidth(), enabled = selected.isNotEmpty() && !busy, onClick = { confirm = versionId }) {
                Text("Publish update")
            }
        }
        available.firstOrNull { applicationId != null || it.kind == "general" }?.takeIf { history.isNotEmpty() }?.let { link ->
            StatusBadge("Currently shared · ${label(link.version)}")
            if (link.kind == "application") Text("Originally submitted · ${label(link.original)}")
            Text("Publication history", style = MaterialTheme.typography.titleMedium)
            history.forEach { event ->
                val id = event.getString("versionId")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("●", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp))
                    Column {
                        Text("${event.getString("action").replaceFirstChar { it.uppercase() }} · ${label(id)}",
                            style = MaterialTheme.typography.titleMedium)
                        val timestamp = event.getString("changedAt")
                        Text(timestamp.replace('T', ' '), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            history.map { it.getString("versionId") }.distinct().filter { it != link.version }.forEach { id ->
                TextButton(enabled = !busy, onClick = { confirm = "rollback:$id" }) { Text("Roll back to ${label(id)}") }
            }
        }
    }
    confirm?.let { selection ->
        val rollback = selection.startsWith("rollback:")
        val target = selection.removePrefix("rollback:")
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text(if (rollback) "Restore ${label(target)}?" else "Publish ${label(target)}?") },
            text = { Text(if (rollback) "This link will serve the earlier PDF." else "Update ${selected.size} selected links without changing their URLs.") },
            confirmButton = { TextButton(onClick = { confirm = null; change(target, rollback) }) { Text("Confirm") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } })
    }
}

private suspend fun linkExchange(path: String, token: String, file: File?, post: Boolean, active: () -> Boolean,
    publicNote: String? = null) =
    withContext(Dispatchers.IO) {
        val base = URI(BuildConfig.BACKEND_URL)
        check(permitsBackendUrl(base, BuildConfig.DEBUG, Build.VERSION.SDK_INT))
        if (!active()) throw CancellationException()
        val connection = base.resolve(path).toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = if (post) "POST" else "GET"
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8000
            connection.readTimeout = 90_000
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (publicNote != null) connection.setRequestProperty("X-Publication-Note", publicNote)
            if (file != null) {
                val length = file.length()
                if (length !in 1..MAX_PUBLICATION_BYTES) throw PublicationFailure(413)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/pdf")
                connection.setFixedLengthStreamingMode(length)
                file.inputStream().use { input ->
                    connection.outputStream.use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            if (!active()) throw CancellationException()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
            val status = connection.responseCode
            if (status !in 200..299) throw PublicationFailure(status)
            if (status == 204) "" else connection.inputStream.bufferedReader().use { it.readText() }
        } finally { connection.disconnect() }
    }

private class PublicationApi(private val applicationId: String?, private val resumeId: String) {
    suspend fun request(method: String, token: String, versionId: String, file: File?, active: () -> Boolean): CloudLink? =
        withContext(Dispatchers.IO) {
            val endpoint = URI(BuildConfig.BACKEND_URL)
            check(permitsBackendUrl(endpoint, BuildConfig.DEBUG, Build.VERSION.SDK_INT))
            val kind = if (applicationId == null) "general" else "application"
            val key = UUID.fromString(applicationId ?: resumeId)
            val params = if (method == "POST") "?resumeId=${UUID.fromString(resumeId)}&versionId=${UUID.fromString(versionId)}" else ""
            val url = endpoint.resolve("/api/publications/$kind/$key$params").toURL()
            if (!active()) throw CancellationException()
            val connection = url.openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 8000
                connection.readTimeout = 90_000
                connection.setRequestProperty("Authorization", "Bearer $token")
                if (file != null) {
                    val size = file.length()
                    if (size !in 1..MAX_PUBLICATION_BYTES) throw PublicationFailure(413)
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/pdf")
                    connection.setFixedLengthStreamingMode(size)
                    file.inputStream().use { input ->
                        connection.outputStream.use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                if (!active()) throw CancellationException()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                }
                when (val status = connection.responseCode) {
                    200 -> {
                        val raw = connection.inputStream.bufferedReader().use { reader ->
                            val buffer = CharArray(4096)
                            var size = 0
                            while (size < buffer.size) {
                                val n = reader.read(buffer, size, buffer.size - size)
                                if (n < 0) break
                                size += n
                            }
                            check(size < buffer.size)
                            String(buffer, 0, size)
                        }
                        val result = JSONObject(raw)
                        val link = if (result.isNull("url")) null else result.getString("url").also {
                            val uri = URI(it)
                            if (!BuildConfig.DEBUG) {
                                check(uri.host.equals(endpoint.host, ignoreCase = true) &&
                                    (uri.port == -1 || uri.port == 443) && uri.path.startsWith("/p/"))
                            }
                            check(uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null &&
                                (uri.scheme == "https" || (BuildConfig.DEBUG && uri.scheme == "http" &&
                                    uri.host in setOf("127.0.0.1", "localhost"))))
                        }
                        CloudLink(link, result.getString("versionId"), result.getBoolean("revoked"))
                    }
                    204 -> null
                    404 -> if (method == "GET") null else throw PublicationFailure(status)
                    else -> throw PublicationFailure(status)
                }
            } finally {
                connection.disconnect()
            }
        }
}
