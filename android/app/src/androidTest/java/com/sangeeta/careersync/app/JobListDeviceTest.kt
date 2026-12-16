package com.sangeeta.careersync.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sangeeta.careersync.app.data.application.JobApplication
import com.sangeeta.careersync.app.data.application.JobFields
import com.sangeeta.careersync.app.data.application.JobRow
import com.sangeeta.careersync.app.feature.application.JobList
import com.sangeeta.careersync.app.feature.application.JobsState
import com.sangeeta.careersync.app.ui.theme.CareerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class JobListDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun searchFilterOpenAndArchiveViewUseRealListUi() {
        val active = JobApplication("synthetic", "open", JobFields("Fixture Studio", "Engineer"), "saved",
            null, null, null, null, null, null, 1, 1)
        val archived = active.copy(applicationId = "archive", fields = JobFields("Archive Fixture", "Writer"), archivedAt = 2)
        val rows = listOf(JobRow(active, null, null, null), JobRow(archived, null, null, null))
        var opened: String? = null
        compose.setContent { CareerTheme { JobList(JobsState(rows = rows), {}, { opened = it }, {}) } }
        compose.onNodeWithText("Fixture Studio").performClick()
        compose.runOnIdle { assertEquals("open", opened) }
        compose.onNodeWithText("All statuses").performClick()
        compose.onNodeWithText("Applied").performClick()
        compose.onNodeWithText("No matching applications.").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("archive")
        compose.onNodeWithText("Applied").performClick()
        compose.onNodeWithText("All statuses").performClick()
        compose.onNodeWithText("Show archived").performClick()
        compose.onNodeWithText("Archive Fixture").assertExists()
        compose.onNodeWithText("Fixture Studio").assertDoesNotExist()
    }
}
