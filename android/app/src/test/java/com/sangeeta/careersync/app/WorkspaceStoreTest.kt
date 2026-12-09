package com.sangeeta.careersync.app

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.sangeeta.careersync.app.data.local.LocalProfile
import com.sangeeta.careersync.app.data.local.PreferencesWorkspaceStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceStoreTest {
    @Test
    fun preferencesSeparateProfilesAndPersistCompletionFlags() = runBlocking {
        val data = MemoryPreferences()
        val first = PreferencesWorkspaceStore(data)
        assertFalse(first.onboardingComplete.first())
        first.completeOnboarding()
        first.saveProfile("user-a", LocalProfile(" Synthetic ", "Student", " Engineer "))
        first.saveProfile("user-b", LocalProfile())

        val reopened = PreferencesWorkspaceStore(data)
        assertTrue(reopened.onboardingComplete.first())
        assertEquals(LocalProfile("Synthetic", "Student", "Engineer", true), reopened.profile("user-a").first())
        assertEquals(LocalProfile(complete = true), reopened.profile("user-b").first())
        assertEquals(LocalProfile(), reopened.profile("new-user").first())
    }

    private class MemoryPreferences : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }
}
