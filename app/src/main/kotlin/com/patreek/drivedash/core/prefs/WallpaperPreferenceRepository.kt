package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences

enum class WallpaperKind { NONE, CUSTOM, BUILTIN }

/**
 * Sfondo della pagina home (valido SOLO per pagina 1, qualunque sia la home attiva — CarPlay o
 * Android Auto). La pagina 2 (dashboard OBD) non lo usa: ha sfondi dedicati propri.
 *
 * Due sorgenti possibili: CUSTOM (immagine scelta dal dispositivo, vedi WallpaperImportHelper,
 * stessa immagine indipendentemente dal tema) o BUILTIN (uno sfondo del catalogo CarPlay
 * integrato nell'app, vedi CarPlayWallpaperCatalog — in questo caso si salva solo l'id, e la
 * variante light/dark giusta viene risolta a runtime in base al tema attivo corrente).
 */
class WallpaperPreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getKind(): WallpaperKind = when (prefs.getString(KEY_KIND, null)) {
        "custom" -> WallpaperKind.CUSTOM
        "builtin" -> WallpaperKind.BUILTIN
        else -> WallpaperKind.NONE
    }

    fun getCustomPath(): String? = prefs.getString(KEY_CUSTOM_PATH, null)

    fun getBuiltinWallpaperId(): String? = prefs.getString(KEY_BUILTIN_ID, null)

    fun setCustomWallpaper(path: String) {
        prefs.edit().putString(KEY_KIND, "custom").putString(KEY_CUSTOM_PATH, path).apply()
    }

    fun setBuiltinWallpaper(id: String) {
        prefs.edit().putString(KEY_KIND, "builtin").putString(KEY_BUILTIN_ID, id).apply()
    }

    fun clearWallpaper() {
        prefs.edit()
            .putString(KEY_KIND, "none")
            .remove(KEY_CUSTOM_PATH)
            .remove(KEY_BUILTIN_ID)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_KIND = "pref_home_wallpaper_kind"
        private const val KEY_CUSTOM_PATH = "pref_home_wallpaper_path"
        private const val KEY_BUILTIN_ID = "pref_home_wallpaper_builtin_id"
    }
}
