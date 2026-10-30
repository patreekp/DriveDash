package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences
import com.patreek.drivedash.core.theme.ThemeMode

/**
 * Preferenza di tema: chiaro/scuro fissi, oppure AUTO_SUN (calcolato da alba/tramonto in base
 * alla posizione — vedi AutoThemeResolver, nessuna rete coinvolta). Il valore RISOLTO (quello
 * effettivo da passare ad AppCompatDelegate.setDefaultNightMode) va sempre calcolato tramite
 * AutoThemeResolver.resolveNightMode, mai letto direttamente da qui.
 */
class ThemePreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getThemeMode(): ThemeMode = when (prefs.getString(KEY_THEME_MODE, null)) {
        "dark" -> ThemeMode.DARK
        "auto_sun" -> ThemeMode.AUTO_SUN
        else -> ThemeMode.LIGHT
    }

    fun setThemeMode(mode: ThemeMode) {
        val value = when (mode) {
            ThemeMode.LIGHT -> "light"
            ThemeMode.DARK -> "dark"
            ThemeMode.AUTO_SUN -> "auto_sun"
        }
        prefs.edit().putString(KEY_THEME_MODE, value).apply()
    }

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_THEME_MODE = "pref_theme_mode"
    }
}
