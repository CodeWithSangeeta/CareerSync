package com.sangeeta.careersync.app.data.resume

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun interface PdfDocuments {
    suspend fun read(uri: Uri): PdfSource
}

internal class ContentPdfDocuments(private val resolver: ContentResolver) : PdfDocuments {
    override suspend fun read(uri: Uri): PdfSource = withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw ImportFailure(ImportIssue.Unreadable)
        val metadata = try {
            metadata(uri)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: RuntimeException) {
            // A provider can expose a readable stream without supporting metadata queries.
            null
        }
        val name = metadata?.first.orEmpty().filterNot(Char::isISOControl).trim().take(160)
            .ifEmpty { "Selected PDF" }
        PdfSource(name, metadata?.second?.takeIf { it >= 0 }) {
            resolver.openInputStream(uri) ?: throw ImportFailure(ImportIssue.Unreadable)
        }
    }

    private fun metadata(uri: Uri): Pair<String?, Long?>? =
        resolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
            val name = if (nameColumn >= 0) cursor.getString(nameColumn) else null
            val size = if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) cursor.getLong(sizeColumn) else null
            name to size
        }
}
