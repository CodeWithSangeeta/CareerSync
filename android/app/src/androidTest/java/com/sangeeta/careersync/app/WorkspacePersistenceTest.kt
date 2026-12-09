package com.sangeeta.careersync.app

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.data.local.PreferencesWorkspaceStore
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspacePersistenceTest {
    @Test
    fun onboardingAndProfileSurviveReopeningAndroidDataStore() = runBlocking {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File(cache, "day4-test-${UUID.randomUUID()}.preferences_pb")
        try {
            val writeScope = Job()
            try {
                val store = open(file, writeScope)
                store.completeOnboarding()
                store.saveProfile("first", LocalProfile("Synthetic", "Student", "Engineer"))
                store.saveProfile("second", LocalProfile())
            } finally {
                writeScope.cancelAndJoin()
            }
            val readScope = Job()
            try {
                val reopened = open(file, readScope)
                assertTrue(reopened.onboardingComplete.first())
                assertEquals(LocalProfile("Synthetic", "Student", "Engineer", true), reopened.profile("first").first())
                assertEquals(LocalProfile(complete = true), reopened.profile("second").first())
                assertEquals(LocalProfile(), reopened.profile("third").first())
            } finally {
                readScope.cancelAndJoin()
            }
        } finally {
            file.delete()
        }
    }

    private fun open(file: File, scope: Job) = PreferencesWorkspaceStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(scope)) { file },
    )
}
