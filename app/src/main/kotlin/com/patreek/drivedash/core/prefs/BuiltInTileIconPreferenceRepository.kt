package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences
import com.patreek.drivedash.home.carplay.BuiltInApp

/**
 * Icona custom opzionale per le 4 tile built-in della home CarPlay (Mappa/Musica/Calendario/
 * Impostazioni) — di default usano il drawable dell'app (BuiltInApp.iconRes). Il path salvato
 * punta a un file su storage interno scritto da IconImportHelper (vedi CarPlayHomeFragment).
 * Il path "dark" è opzionale (solo se l'icona scelta dal pacchetto integrato ha una variante
 * scura abbinata) — usato quando "tema icone automatico" è attivo (vedi
 * IconThemePreferenceRepository), altrimenti ignorato.
 */
class BuiltInTileIconPreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getIconPath(app: BuiltInApp): String? = prefs.getString(keyFor(app), null)
    fun getIconPathDark(app: BuiltInApp): String? = prefs.getString(keyForDark(app), null)

    fun setIconPath(app: BuiltInApp, path: String, darkPath: String?) {
        prefs.edit().apply {
            putString(keyFor(app), path)
            if (darkPath != null) putString(keyForDark(app), darkPath) else remove(keyForDark(app))
        }.apply()
    }

    fun clearIconPath(app: BuiltInApp) {
        prefs.edit().remove(keyFor(app)).remove(keyForDark(app)).apply()
    }

    private fun keyFor(app: BuiltInApp) = "pref_builtin_tile_icon_${app.name}"
    private fun keyForDark(app: BuiltInApp) = "pref_builtin_tile_icon_dark_${app.name}"

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
    }
}
