package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.waslDataStore by preferencesDataStore(name = "wasl_preferences")

class WaslPreferences(private val context: Context) {
    private val themeModeKey = stringPreferencesKey("theme_mode")
    private val wallpaperStyleKey = stringPreferencesKey("wallpaper_style")
    private val notificationSoundKey = booleanPreferencesKey("notification_sound_enabled")

    val themeMode: Flow<ThemeMode> = context.waslDataStore.data.map { prefs ->
        safeEnumValueOf(prefs[themeModeKey], ThemeMode.LIGHT)
    }

    val wallpaperStyle: Flow<WallpaperStyle> = context.waslDataStore.data.map { prefs ->
        safeEnumValueOf(prefs[wallpaperStyleKey], WallpaperStyle.ARABESQUE)
    }

    val notificationSoundEnabled: Flow<Boolean> = context.waslDataStore.data.map { prefs ->
        prefs[notificationSoundKey] ?: true
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.waslDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.name
        }
    }

    suspend fun setWallpaperStyle(style: WallpaperStyle) {
        context.waslDataStore.edit { prefs ->
            prefs[wallpaperStyleKey] = style.name
        }
    }

    suspend fun setNotificationSoundEnabled(enabled: Boolean) {
        context.waslDataStore.edit { prefs ->
            prefs[notificationSoundKey] = enabled
        }
    }
}
