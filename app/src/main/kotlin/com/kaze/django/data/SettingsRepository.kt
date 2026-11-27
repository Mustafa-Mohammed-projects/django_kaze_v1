package com.kaze.django.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val languageChosen: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val port: Int = 8000,
    val lan: Boolean = false,
    val activeProjectId: String? = null,
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val LANGUAGE_CHOSEN = booleanPreferencesKey("language_chosen")
        val THEME = stringPreferencesKey("theme")
        val PORT = intPreferencesKey("port")
        val LAN = booleanPreferencesKey("lan")
        val ACTIVE = stringPreferencesKey("active_project")
    }

    val settings: Flow<Settings> = context.dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }

    suspend fun markLanguageChosen() = edit { it[Keys.LANGUAGE_CHOSEN] = true }
    suspend fun setTheme(mode: ThemeMode) = edit { it[Keys.THEME] = mode.name }
    suspend fun setPort(port: Int) = edit { it[Keys.PORT] = port }
    suspend fun setLan(lan: Boolean) = edit { it[Keys.LAN] = lan }

    suspend fun setActiveProject(id: String?) = edit {
        if (id == null) {
            it.remove(Keys.ACTIVE)
        } else {
            it[Keys.ACTIVE] = id
        }
        Unit
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }

    private fun Preferences.toSettings() = Settings(
        languageChosen = this[Keys.LANGUAGE_CHOSEN] ?: false,
        theme = ThemeMode.entries.firstOrNull { it.name == this[Keys.THEME] } ?: ThemeMode.SYSTEM,
        port = this[Keys.PORT] ?: 8000,
        lan = this[Keys.LAN] ?: false,
        activeProjectId = this[Keys.ACTIVE],
    )
}
