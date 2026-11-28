package com.example.data.repository

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.TurnServerConfig
import com.example.localization.AppLanguage
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mamunPrefsDataStore by preferencesDataStore(name = "mamun_talk_prefs")

data class AppPreferences(
    val language: AppLanguage = AppLanguage.EN,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val notificationsEnabled: Boolean = true,
    val callVibrationEnabled: Boolean = true,
    val turnConfig: TurnServerConfig = TurnServerConfig()
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val NOTIFICATIONS = booleanPreferencesKey("notifications_enabled")
        val CALL_VIBRATION = booleanPreferencesKey("call_vibration_enabled")
        val TURN_URL = stringPreferencesKey("turn_url")
        val TURN_USER = stringPreferencesKey("turn_user")
        val TURN_CRED = stringPreferencesKey("turn_cred")
    }

    val preferencesFlow: Flow<AppPreferences> = context.mamunPrefsDataStore.data.map { prefs ->
        val lang = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] } ?: AppLanguage.EN
        val theme = AppThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: AppThemeMode.SYSTEM
        AppPreferences(
            language = lang,
            themeMode = theme,
            notificationsEnabled = prefs[Keys.NOTIFICATIONS] ?: true,
            callVibrationEnabled = prefs[Keys.CALL_VIBRATION] ?: true,
            turnConfig = TurnServerConfig(
                url = prefs[Keys.TURN_URL] ?: "",
                username = prefs[Keys.TURN_USER] ?: "",
                credential = prefs[Keys.TURN_CRED] ?: ""
            )
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.mamunPrefsDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.mamunPrefsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.mamunPrefsDataStore.edit { it[Keys.NOTIFICATIONS] = enabled }
    }

    suspend fun setCallVibrationEnabled(enabled: Boolean) {
        context.mamunPrefsDataStore.edit { it[Keys.CALL_VIBRATION] = enabled }
    }

    suspend fun setTurnConfig(config: TurnServerConfig) {
        context.mamunPrefsDataStore.edit {
            it[Keys.TURN_URL] = config.url.trim()
            it[Keys.TURN_USER] = config.username.trim()
            it[Keys.TURN_CRED] = config.credential.trim()
        }
    }
}
