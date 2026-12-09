package com.sangeeta.careersync.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.MessageDigest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal val Context.workspacePreferences by preferencesDataStore("career_workspace")

internal data class LocalProfile(
    val name: String = "",
    val stage: String = "",
    val targetRole: String = "",
    val complete: Boolean = false,
)

internal interface WorkspaceStore {
    val onboardingComplete: Flow<Boolean>
    fun profile(uid: String): Flow<LocalProfile>
    suspend fun completeOnboarding()
    suspend fun saveProfile(uid: String, profile: LocalProfile)
}

internal class PreferencesWorkspaceStore(private val dataStore: DataStore<Preferences>) : WorkspaceStore {
    private val onboarded = booleanPreferencesKey("onboarding_complete")

    override val onboardingComplete = dataStore.data.map { it[onboarded] == true }.distinctUntilChanged()

    override fun profile(uid: String): Flow<LocalProfile> {
        val keys = ProfileKeys(uid)
        return dataStore.data.map {
            LocalProfile(it[keys.name].orEmpty(), it[keys.stage].orEmpty(), it[keys.role].orEmpty(),
                it[keys.complete] == true)
        }.distinctUntilChanged()
    }

    override suspend fun completeOnboarding() {
        dataStore.edit { it[onboarded] = true }
    }

    override suspend fun saveProfile(uid: String, profile: LocalProfile) {
        val keys = ProfileKeys(uid)
        dataStore.edit {
            it[keys.name] = profile.name.trim()
            it[keys.stage] = profile.stage.trim()
            it[keys.role] = profile.targetRole.trim()
            it[keys.complete] = true
        }
    }

    private class ProfileKeys(uid: String) {
        private val scope = MessageDigest.getInstance("SHA-256").digest(uid.toByteArray())
            .joinToString("") { "%02x".format(it) }
        val name = stringPreferencesKey("${scope}_name")
        val stage = stringPreferencesKey("${scope}_stage")
        val role = stringPreferencesKey("${scope}_role")
        val complete = booleanPreferencesKey("${scope}_complete")
    }
}
