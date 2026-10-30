package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences
import com.patreek.drivedash.home.carplay.BuiltInApp

/**
 * Icona custom opzionale per le 3 tile built-in della home CarPlay (Mappa/Musica/Calendario) —
 * di default usano il drawable dell'app (BuiltInApp.iconRes). Il path salvato punta a un file
 * su storage interno scritto da IconImportHelper (vedi CarPlayHomeFragment).
 */
class BuiltInTileIconPreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getIconPath(app: BuiltInApp): String? = prefs.getString(keyFor(app), null)

    fun setIconPath(app: BuiltInApp, path: String) {
        prefs.edit().putString(keyFor(app), path).apply()
    }

    fun clearIconPath(app: BuiltInApp) {
        prefs.edit().remove(keyFor(app)).apply()
    }

    private fun keyFor(app: BuiltInApp) = "pref_builtin_tile_icon_${app.name}"

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
    }
}
