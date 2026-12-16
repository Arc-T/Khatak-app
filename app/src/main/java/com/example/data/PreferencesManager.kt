package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ThemePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "khatak_prefs")

class PreferencesManager(private val context: Context) {

  private object Keys {
    val THEME = stringPreferencesKey("theme_preference")
    val AUTO_ROTATE = booleanPreferencesKey("auto_rotate_default")
    val SHOW_HUD_GRID = booleanPreferencesKey("show_hud_grid")
  }

  val themePreference: Flow<ThemePreference> = context.dataStore.data.map { prefs ->
    when (prefs[Keys.THEME]) {
      ThemePreference.DARK.name -> ThemePreference.DARK
      ThemePreference.LIGHT.name -> ThemePreference.LIGHT
      else -> ThemePreference.LIGHT // Default Light Gallery theme matching the crisp white/black KHATAK logo
    }
  }

  val autoRotateDefault: Flow<Boolean> = context.dataStore.data.map { prefs ->
    prefs[Keys.AUTO_ROTATE] ?: true
  }

  val showHudGrid: Flow<Boolean> = context.dataStore.data.map { prefs ->
    prefs[Keys.SHOW_HUD_GRID] ?: true
  }

  suspend fun setThemePreference(pref: ThemePreference) {
    context.dataStore.edit { it[Keys.THEME] = pref.name }
  }

  suspend fun setAutoRotateDefault(enabled: Boolean) {
    context.dataStore.edit { it[Keys.AUTO_ROTATE] = enabled }
  }

  suspend fun setShowHudGrid(enabled: Boolean) {
    context.dataStore.edit { it[Keys.SHOW_HUD_GRID] = enabled }
  }
}
