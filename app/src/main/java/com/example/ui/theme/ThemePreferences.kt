package com.example.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * User-selectable appearance mode for VJ Agency.
 * Defaults to [SYSTEM] so the app automatically matches the device's system dark/light theme.
 */
enum class ThemeMode(
    val label: String,
    val storageValue: String
) {
    SYSTEM(label = "System", storageValue = "system"),
    LIGHT(label = "Light", storageValue = "light"),
    DARK(label = "Dark", storageValue = "dark");

    companion object {
        fun fromStorageValue(raw: String?): ThemeMode {
            return entries.firstOrNull { it.storageValue.equals(raw, ignoreCase = true) } ?: SYSTEM
        }
    }
}

/**
 * Lightweight persisted preference store for [ThemeMode].
 * Backed by local SharedPreferences with an immediate reactive [StateFlow] for zero-lag switching.
 */
object ThemePreferenceManager {
    private const val PREFS_NAME = "vj_agency_theme_prefs"
    private const val KEY_THEME_MODE = "theme_mode"

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun initialize(context: Context) {
        val persisted = runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ThemeMode.fromStorageValue(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.storageValue))
        }.getOrDefault(ThemeMode.SYSTEM)
        _themeMode.value = persisted
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        _themeMode.value = mode
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString(KEY_THEME_MODE, mode.storageValue).apply()
        }
    }

    fun setThemeModeInMemory(mode: ThemeMode) {
        _themeMode.value = mode
    }
}
