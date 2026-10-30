package com.patreek.drivedash.core.wallpaper

import android.content.Context
import org.json.JSONObject

data class CarPlayWallpaperEntry(
    val id: String,
    val label: String,
    val light: String,
    val dark: String,
    val thumbLight: String,
    val thumbDark: String,
    val paired: Boolean
)

data class CarPlayWallpaperVersion(
    val id: String,
    val label: String,
    val wallpapers: List<CarPlayWallpaperEntry>
)

/**
 * Catalogo degli sfondi CarPlay integrati nell'app (assets/wallpapers/carplay_manifest.json,
 * generato offline da assets/CarPlay/ sorgente — immagini ridimensionate/ricompresse e HEIC
 * convertiti in JPG per compatibilità universale). Organizzato per versione iOS, con varianti
 * light/dark già accoppiate per nome dove l'originale le forniva (vedi campo "paired"); quando
 * assenti, light e dark puntano allo stesso file. Caricato una sola volta e cachato in memoria.
 */
object CarPlayWallpaperCatalog {
    private const val MANIFEST_PATH = "wallpapers/carplay_manifest.json"

    @Volatile private var cached: List<CarPlayWallpaperVersion>? = null

    fun load(context: Context): List<CarPlayWallpaperVersion> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val json = context.assets.open(MANIFEST_PATH).bufferedReader().use { it.readText() }
            val root = JSONObject(json)
            val versionsArray = root.getJSONArray("versions")
            val versions = buildList {
                for (i in 0 until versionsArray.length()) {
                    val v = versionsArray.getJSONObject(i)
                    val wallpapersArray = v.getJSONArray("wallpapers")
                    val wallpapers = buildList {
                        for (j in 0 until wallpapersArray.length()) {
                            val w = wallpapersArray.getJSONObject(j)
                            add(
                                CarPlayWallpaperEntry(
                                    id = w.getString("id"),
                                    label = w.getString("label"),
                                    light = w.getString("light"),
                                    dark = w.getString("dark"),
                                    thumbLight = w.getString("thumbLight"),
                                    thumbDark = w.getString("thumbDark"),
                                    paired = w.getBoolean("paired")
                                )
                            )
                        }
                    }
                    add(CarPlayWallpaperVersion(id = v.getString("id"), label = v.getString("label"), wallpapers = wallpapers))
                }
            }
            cached = versions
            return versions
        }
    }

    fun findEntry(context: Context, id: String): CarPlayWallpaperEntry? =
        load(context).asSequence().flatMap { it.wallpapers.asSequence() }.firstOrNull { it.id == id }
}
