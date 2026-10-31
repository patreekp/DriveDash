package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences

/**
 * "Tema icone automatico": se attivo, le icone assegnate dal pacchetto integrato che hanno una
 * variante scura abbinata (vedi IconPackCatalog) seguono il tema chiaro/scuro risolto dell'app
 * invece di restare fisse sulla variante scelta al momento dell'assegnazione. Default
 * disattivato: non cambia il comportamento per chi ha già assegnato icone prima di questa
 * funzione.
 */
class IconThemePreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isAutoIconThemeEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_ICON_THEME, false)

    fun setAutoIconThemeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_ICON_THEME, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_AUTO_ICON_THEME = "pref_auto_icon_theme_enabled"
    }
}
