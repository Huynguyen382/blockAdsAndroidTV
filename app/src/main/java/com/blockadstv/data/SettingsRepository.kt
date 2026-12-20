package com.blockadstv.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.blockadstv.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.blockAdsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "blockadstv_settings"
)

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.blockAdsDataStore)

    val settingsFlow: Flow<AppSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> prefs.toAppSettings() }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setSponsorBlockEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_SPONSOR_BLOCK_ENABLED] = enabled }
    }

    suspend fun setToastEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_TOAST_ENABLED] = enabled }
    }

    suspend fun setSbCategories(categories: Set<String>) {
        dataStore.edit { it[KEY_SB_CATEGORIES] = categories }
    }

    suspend fun setCategoryEnabled(category: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = (prefs[KEY_SB_CATEGORIES] ?: AppSettings.DEFAULT_SB_CATEGORIES).toMutableSet()
            if (enabled) {
                current.add(category)
            } else {
                current.remove(category)
            }
            prefs[KEY_SB_CATEGORIES] = current
        }
    }

    suspend fun setCustomUserAgent(userAgent: String) {
        dataStore.edit { it[KEY_CUSTOM_USER_AGENT] = userAgent.trim() }
    }

    suspend fun updateSettings(settings: AppSettings) {
        dataStore.edit { prefs ->
            prefs[KEY_AD_BLOCK_ENABLED] = settings.adBlockEnabled
            prefs[KEY_SPONSOR_BLOCK_ENABLED] = settings.sponsorBlockEnabled
            prefs[KEY_TOAST_ENABLED] = settings.toastEnabled
            prefs[KEY_SB_CATEGORIES] = settings.sbCategories
            prefs[KEY_CUSTOM_USER_AGENT] = settings.customUserAgent
        }
    }

    suspend fun resetToDefaults() {
        dataStore.edit { it.clear() }
    }

    private fun Preferences.toAppSettings(): AppSettings {
        val storedCategories = this[KEY_SB_CATEGORIES]
        return AppSettings(
            adBlockEnabled = this[KEY_AD_BLOCK_ENABLED] ?: true,
            sponsorBlockEnabled = this[KEY_SPONSOR_BLOCK_ENABLED] ?: true,
            toastEnabled = this[KEY_TOAST_ENABLED] ?: true,
            sbCategories = storedCategories?.toSet() ?: AppSettings.DEFAULT_SB_CATEGORIES,
            customUserAgent = this[KEY_CUSTOM_USER_AGENT] ?: ""
        )
    }

    companion object {
        val KEY_AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
        val KEY_SPONSOR_BLOCK_ENABLED = booleanPreferencesKey("sponsor_block_enabled")
        val KEY_TOAST_ENABLED = booleanPreferencesKey("toast_enabled")
        val KEY_SB_CATEGORIES = stringSetPreferencesKey("sb_categories")
        val KEY_CUSTOM_USER_AGENT = stringPreferencesKey("custom_user_agent")
    }
}
