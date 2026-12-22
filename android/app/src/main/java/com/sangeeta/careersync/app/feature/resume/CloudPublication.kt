package com.sangeeta.careersync.app.feature.resume

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.material3.AlertDialog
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
) {
    val auth by session.state.collectAsStateWithLifecycle()
    val allowed = auth.accountScope == visit.owner && auth.backend is BackendStatus.Verified
    val label = if (applicationId == null) "General permanent link" else "Application permanent link"
    var expanded by remember(visit, versionId, applicationId, allowed) { mutableStateOf(false) }
    TextButton(enabled = allowed, onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide link options" else label)
    }
    if (!allowed) {
        StatusMessage("Open Profile and verify your CareerSync account to publish a permanent link.")
        return
    }
    if (expanded) PublicationActions(session, visit, model, versionId, applicationId)
}

@Composable
private fun PublicationActions(session: SessionViewModel, visit: ResumeVisit, model: ResumeDetailsViewModel,
    versionId: String, applicationId: String?) {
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
        TextButton(onClick = { action("GET") }, enabled = !busy) { Text("Refresh publication status") }
    }
    val current = link
    if (current == null) {
        TextButton(onClick = { confirmation = "POST" }, enabled = loaded && !busy && error == null) {
            Text("Publish PDF and generate permanent link")
        }
    }
    if (current?.revoked == true) StatusMessage("Link revoked.")
    current?.url?.let { url ->
        StatusMessage(if (current.version == versionId) "Link is active." else "Link is active for another version.")
        TextButton(enabled = !busy, onClick = {
            if (active()) {
                val clip = ClipData.newPlainText("CareerSync resume link", url)
                if (Build.VERSION.SDK_INT >= 24) clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
            }
        }) { Text("Copy link") }
        TextButton(enabled = !busy, onClick = {
            if (active()) runCatching {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }, null))
            }
        }) { Text("Share link") }
        TextButton(onClick = { confirmation = "DELETE" }, enabled = !busy) { Text("Revoke link") }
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
                connection.readTimeout = 65000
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
