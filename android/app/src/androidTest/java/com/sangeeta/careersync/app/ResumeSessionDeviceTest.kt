package com.sangeeta.careersync.app

import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sangeeta.careersync.app.auth.LocalAccount
import com.sangeeta.careersync.app.auth.SessionState
import com.sangeeta.careersync.app.auth.accountScope
import com.sangeeta.careersync.app.data.resume.*
import com.sangeeta.careersync.app.feature.resume.ResumeDetailsViewModel
import com.sangeeta.careersync.app.feature.resume.ResumeVisit
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResumeSessionDeviceTest {
    @Test
    fun stalePickerPreviewAndDestinationAreRejectedEvenAfterReturningToSameUid() = runBlocking {
        withTimeout(5_000) {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val session = MutableStateFlow(SessionState(false, LocalAccount("alpha", null), accountGeneration = 1))
            val row = ResumeVersionRow(ResumeVersionEntity("alpha", "resume", "version", 1,
                "synthetic", "file.pdf", 20, 1), "Synthetic", null, 1, 1)
            var fileReads = 0
            var pickerReads = 0
            val versions = object : ResumeVersions {
                override fun history(owner: String, resumeId: String) =
                    flowOf(if (owner == "alpha" && resumeId == "resume") listOf(row) else emptyList())
                override suspend fun file(owner: String, resumeId: String, versionId: String): File {
                    fileReads++
                    error("A stale result must never resolve a file")
                }
                override suspend fun append(
                    owner: String, resumeId: String, document: PdfSource, notes: String, active: () -> Boolean,
                ) = error("Unexpected write")
                override suspend fun edit(owner: String, resumeId: String, details: ResumeDetails, active: () -> Boolean) =
                    error("Unexpected edit")
            }
            val model = ResumeDetailsViewModel(versions, PdfDocuments {
                pickerReads++
                error("A stale result must never open a document")
            }, ResumeExports(context))
            try {
                withContext(Dispatchers.Main) {
                    model.observeSession(session)
                    val first = ResumeVisit(checkNotNull(session.value.accountScope), "resume")
                    model.enter(first)
                    model.state.first { !it.rows.isNullOrEmpty() }
                    model.preview(first, "version")
                    val preview = checkNotNull(model.state.value.preview)
                    assertEquals("Synthetic-v1.pdf", model.beginDownload(first, "version"))
                    session.value = SessionState(false, LocalAccount("beta", null), accountGeneration = 2)
                    // No collector is required to observe the intermediate value to reject the old request.
                    session.value = SessionState(false, LocalAccount("alpha", null), accountGeneration = 3)
                    assertFalse(model.previewActive(preview))
                    model.downloadResult(Uri.parse("content://synthetic/download"))
                    val second = ResumeVisit(checkNotNull(session.value.accountScope), "resume")
                    model.enter(second)
                    model.state.first { !it.rows.isNullOrEmpty() }
                    assertTrue(model.beginVersion(second))
                    session.value = SessionState(false, LocalAccount("alpha", null), accountGeneration = 5)
                    val third = ResumeVisit(checkNotNull(session.value.accountScope), "resume")
                    model.enter(third)
                    assertFalse(model.beginVersion(third))
                    model.versionResult(Uri.parse("content://synthetic/old"))
                    assertTrue(model.beginVersion(third))
                    model.versionResult(null)
                    assertEquals(0, fileReads)
                    assertEquals(0, pickerReads)
                    assertNull(model.state.value.selection)
                    assertNull(model.state.value.preview)
                }
            } finally {
                model.viewModelScope.cancel()
            }
        }
    }
}
