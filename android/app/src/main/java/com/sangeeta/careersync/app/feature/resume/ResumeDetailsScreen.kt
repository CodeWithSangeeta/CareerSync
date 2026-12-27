package com.sangeeta.careersync.app.feature.resume

import android.graphics.Bitmap
import android.text.format.Formatter
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.sangeeta.careersync.app.data.resume.PREVIEW_CACHE_BYTES
import com.sangeeta.careersync.app.data.resume.PdfPreviewSession
import com.sangeeta.careersync.app.data.resume.ResumeVersionRow
import com.sangeeta.careersync.app.ui.components.Glyph
import com.sangeeta.careersync.app.ui.components.IconAction
import com.sangeeta.careersync.app.ui.components.StatusBadge
import com.sangeeta.careersync.app.ui.components.LineIcon
import com.sangeeta.careersync.app.ui.components.Panel
import com.sangeeta.careersync.app.ui.components.PrimaryAction
import com.sangeeta.careersync.app.ui.components.ScreenColumn
import com.sangeeta.careersync.app.ui.components.ScreenTitle
import com.sangeeta.careersync.app.ui.components.StatusMessage
import java.text.DateFormat
import java.io.File
import java.util.Date
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.conflate

@Composable
internal fun ResumeDetailsScreen(
    state: ResumeDetailState,
    visit: ResumeVisit,
    model: ResumeDetailsViewModel,
    back: () -> Unit,
    add: () -> Unit,
    download: (String) -> Unit,
    cloud: @Composable (String) -> Unit = {},
) {
    val context = LocalContext.current
    val preview = state.preview
    if (preview != null) {
        PdfPreviewScreen(preview, model::resolvePreview, model::previewActive) { model.closePreview(visit) }
        return
    }
    val rows = state.rows
    val latest = rows?.firstOrNull()
    var editing by rememberSaveable { mutableStateOf(false) }
    BackHandler(editing || state.selection != null) {
        if (editing) editing = false else model.cancelVersion(visit)
    }
    ScreenColumn {
        IconAction(Glyph.Back, "Back to resumes", onClick = back)
        if (state.loadFailed || latest == null) {
            ScreenTitle("Resume details")
            StatusMessage(when {
                state.loadFailed -> "Could not load this resume."
                rows == null -> "Loading resume…"
                else -> "This resume is unavailable."
            }, error = state.loadFailed || rows != null)
            return@ScreenColumn
        }
        ScreenTitle(latest.name, latest.targetRole)
        val dates = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
        Text("Created ${dates.format(Date(latest.resumeCreatedAt))}")
        Text("Updated ${dates.format(Date(latest.modifiedAt))}")
        Text("Version ${latest.version.number} · ${rows.size} ${if (rows.size == 1) "version" else "versions"}")
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.message?.let { StatusMessage(it, error = state.failed) }

        if (editing) {
            var name by rememberSaveable { mutableStateOf(latest.name) }
            var role by rememberSaveable { mutableStateOf(latest.targetRole.orEmpty()) }
            Panel {
                OutlinedTextField(name, { name = it.take(100) }, Modifier.fillMaxWidth(), enabled = !state.busy,
                    label = { Text("Resume name") }, singleLine = true)
                OutlinedTextField(role, { role = it.take(100) }, Modifier.fillMaxWidth(), enabled = !state.busy,
                    label = { Text("Target role (optional)") }, singleLine = true)
                PrimaryAction("Save details", name.isNotBlank() && !state.busy) {
                    model.edit(visit, name, role) { editing = false }
                }
                TextButton(onClick = { editing = false }, enabled = !state.busy) { Text("Cancel") }
            }
        } else if (state.selection != null) {
            val document = state.selection
            var notes by remember(document) { mutableStateOf("") }
            Panel {
                Text(document.displayName, style = MaterialTheme.typography.titleLarge)
                document.sizeHint?.let { Text(Formatter.formatFileSize(context, it)) }
                OutlinedTextField(notes, { notes = it.take(500) }, Modifier.fillMaxWidth(), enabled = !state.busy,
                    label = { Text("Version notes (optional)") })
                PrimaryAction("Save new version", !state.busy) { model.saveVersion(visit, notes) }
                TextButton(onClick = { model.cancelVersion(visit) }) { Text("Cancel") }
            }
        } else {
            Text(latest.version.originalFilename)
            Text(Formatter.formatFileSize(context, latest.version.sizeBytes))
            PrimaryAction("Preview resume", !state.busy) { model.preview(visit, latest.version.versionId) }
            PrimaryAction("Add new version", !state.busy, add)
            IconAction(Glyph.Edit, "Edit resume details", !state.busy) { editing = true }
            Text("Version history", style = MaterialTheme.typography.titleLarge)
            rows.forEachIndexed { index, row ->
                VersionPanel(row, index == 0, dates, !state.busy,
                    preview = { model.preview(visit, row.version.versionId) },
                    share = { model.share(visit, row.version.versionId, context::startActivity) },
                    download = { download(row.version.versionId) },
                    cloud = { cloud(row.version.versionId) },
                )
            }
        }
    }
}

@Composable
private fun VersionPanel(
    row: ResumeVersionRow,
    latest: Boolean,
    dates: DateFormat,
    enabled: Boolean,
    preview: () -> Unit,
    share: () -> Unit,
    download: () -> Unit,
    cloud: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val version = row.version
    Panel {
        StatusBadge("Version ${version.number}" + if (latest) " · Latest" else "", latest)
        Text(version.originalFilename, style = MaterialTheme.typography.titleMedium)
        StatusMessage("${dates.format(Date(version.createdAt))} · ${Formatter.formatFileSize(context, version.sizeBytes)}")
        version.notes?.let { Text(it) }
        cloud()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconAction(Glyph.Preview, "Preview version ${version.number}", enabled, preview)
            IconAction(Glyph.Share, "Share version ${version.number}", enabled, share)
            IconAction(Glyph.Download, "Download version ${version.number}", enabled, download)
        }
    }
}

private data class PageKey(val index: Int, val width: Int)

@Composable
internal fun PdfPreviewScreen(
    selection: SelectedVersion,
    resolve: suspend (SelectedVersion) -> File,
    active: (SelectedVersion) -> Boolean,
    back: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val list = rememberLazyListState()
    var count by remember(selection) { mutableStateOf(0) }
    var failure by remember(selection) { mutableStateOf(false) }
    var zoom by rememberSaveable { mutableStateOf(1) }
    var frames by remember(selection) { mutableStateOf(emptyMap<PageKey, Bitmap>()) }
    val cache = remember(selection) {
        object : LruCache<PageKey, Bitmap>(PREVIEW_CACHE_BYTES) {
            override fun sizeOf(key: PageKey, value: Bitmap) = value.allocationByteCount
        }
    }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        if (failure) {
            StatusMessage("This PDF preview could not be rendered. Return to details to try again.", error = true)
        } else if (count == 0) {
            StatusMessage("Opening PDF…")
        }
        val finalPageVisible = !list.canScrollForward &&
            list.layoutInfo.visibleItemsInfo.lastOrNull()?.index == count - 1
        val currentPage = if (finalPageVisible) count else list.firstVisibleItemIndex + 1
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Glyph.Back, "Back to resume details", onClick = back)
            Text(if (count > 0) "Page $currentPage of $count" else "PDF preview",
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            TextButton(modifier = Modifier.weight(1f), enabled = zoom > 1, onClick = { zoom-- }, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
                LineIcon(Glyph.Minus, 18.dp)
                Text("Zoom out", style = MaterialTheme.typography.labelMedium)
            }
            TextButton(modifier = Modifier.weight(1f), enabled = zoom < 3, onClick = { zoom++ }, contentPadding = androidx.compose.foundation.layout.PaddingValues(4.dp)) {
                LineIcon(Glyph.Plus, 18.dp)
                Text("Zoom in", style = MaterialTheme.typography.labelMedium)
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val pageWidth = maxWidth * (1f + (zoom - 1) * 0.5f)
            val pixels = with(LocalDensity.current) { pageWidth.roundToPx() }.coerceIn(1, 2048)
            val latestWidth = androidx.compose.runtime.rememberUpdatedState(pixels)
            LaunchedEffect(selection) {
                PdfPreviewSession(context).use { session ->
                    try {
                        count = session.open(resolve(selection))
                        snapshotFlow {
                            val width = latestWidth.value
                            list.layoutInfo.visibleItemsInfo.take(4).map { PageKey(it.index, width) }
                        }.conflate().collect { visible ->
                            for (page in visible) {
                                if (page.width != latestWidth.value ||
                                    list.layoutInfo.visibleItemsInfo.none { it.index == page.index }) break
                                if (!active(selection)) throw CancellationException()
                                if (cache.get(page) == null) {
                                    val image = session.render(page.index, page.width)
                                    if (!active(selection)) {
                                        image.recycle()
                                        throw CancellationException()
                                    }
                                    if (page.width != latestWidth.value) {
                                        image.recycle()
                                        break
                                    }
                                    cache.put(page, image)
                                }
                                frames = cache.snapshot()
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failure = true
                    } finally {
                        frames = emptyMap()
                        cache.evictAll()
                    }
                }
            }
            if (!failure) {
                Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                    LazyColumn(state = list, modifier = Modifier.width(pageWidth).testTag("pdf-pages"),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(count) { index ->
                            // Keep the same page visible at its previous resolution while zoom settles.
                            val frame = frames[PageKey(index, pixels)]
                                ?: frames.entries.lastOrNull { it.key.index == index }?.value
                            val height = pageWidth * (frame?.let { it.height.toFloat() / it.width } ?: 1.32f)
                            Box(Modifier.fillMaxWidth().height(height.coerceIn(100.dp, 4000.dp))
                                .background(Color.White),
                                contentAlignment = Alignment.Center) {
                                if (frame == null) Text("Loading page ${index + 1}…", color = Color.DarkGray)
                                else Image(frame.asImageBitmap(), "PDF page ${index + 1}", Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
    }
}
