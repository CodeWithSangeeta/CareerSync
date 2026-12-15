package com.sangeeta.careersync.app

import android.net.Uri
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sangeeta.careersync.app.auth.LocalAccount
import com.sangeeta.careersync.app.auth.SessionState
import com.sangeeta.careersync.app.data.resume.PdfSource
import com.sangeeta.careersync.app.data.resume.ResumeDetails
import com.sangeeta.careersync.app.data.resume.ResumeRepository
import com.sangeeta.careersync.app.data.resume.ResumeSummary
import com.sangeeta.careersync.app.feature.resume.ResumeViewModel
import java.io.ByteArrayInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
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
class ResumeViewModelDeviceTest {
    @Test
    fun cancelledPickerAndRepeatedSaveCannotLeakAcrossAccounts() = runBlocking {
        withTimeout(6_000) {
            val started = CompletableDeferred<String>()
            val stopped = CompletableDeferred<Unit>()
            var attempts = 0
            val repository = object : ResumeRepository {
                override fun library(owner: String) = flowOf(emptyList<ResumeSummary>())
                override fun count(owner: String) = flowOf(0)
                override suspend fun import(
                    owner: String, document: PdfSource, details: ResumeDetails, stillActive: () -> Boolean,
                ) {
                    attempts++
                    started.complete(owner)
                    try {
                        awaitCancellation()
                    } finally {
                        stopped.complete(Unit)
                    }
                }
            }
            val model = ResumeViewModel(repository) {
                PdfSource("synthetic.pdf", null) { ByteArrayInputStream(byteArrayOf()) }
            }
            val session = MutableStateFlow(SessionState(false, LocalAccount("first", null)))
            try {
                withContext(Dispatchers.Main) { model.observeSession(session) }
                model.state.first { it.owner == "first" }
                withContext(Dispatchers.Main) {
                    assertTrue(model.beginPicker())
                    model.selectionResult(null)
                    assertNull(model.state.value.selection)
                    assertTrue(model.beginPicker())
                    model.selectionResult(Uri.parse("content://fixture/synthetic.pdf"))
                }
                model.state.first { it.selection != null }
                withContext(Dispatchers.Main) {
                    model.save("Synthetic", "")
                    model.save("Duplicate", "")
                }
                assertEquals("first", started.await())
                session.value = SessionState(false, LocalAccount("second", null))
                stopped.await()
                val second = model.state.first { it.owner == "second" }
                assertNull(second.selection)
                assertFalse(second.saving)
                assertTrue(second.items.isEmpty())
                assertEquals(1, attempts)
            } finally {
                model.viewModelScope.cancel()
            }
        }
    }
}
