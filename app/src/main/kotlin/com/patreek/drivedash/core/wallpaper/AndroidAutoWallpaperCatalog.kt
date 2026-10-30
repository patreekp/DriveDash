package com.patreek.drivedash.core.wallpaper

import android.content.Context

data class AndroidAutoWallpaperEntry(
    val id: String,
    val label: String,
    val assetPath: String,
    val thumbAssetPath: String
)

/**
 * Catalogo degli sfondi Android Auto integrati nell'app (assets/wallpapers/androidauto, copiati
 * da assets/AndroidAuto — immagini singole, nessuna variante light/dark come nel catalogo
 * CarPlay). Caricato una sola volta e cachato in memoria.
 */
object AndroidAutoWallpaperCatalog {
    private const val ASSET_DIR = "wallpapers/androidauto"
    private const val THUMB_DIR = "wallpapers/androidauto/thumbs"

    @Volatile private var cached: List<AndroidAutoWallpaperEntry>? = null

    fun load(context: Context): List<AndroidAutoWallpaperEntry> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val files = context.assets.list(ASSET_DIR)?.filter { it.endsWith(".jpg") }?.sorted().orEmpty()
            val entries = files.map { fileName ->
                val baseName = fileName.removePrefix("wallpaper_").removeSuffix(".jpg")
                AndroidAutoWallpaperEntry(
                    id = "aa_$baseName",
                    label = baseName.replaceFirstChar(Char::uppercaseChar),
                    assetPath = "$ASSET_DIR/$fileName",
                    thumbAssetPath = "$THUMB_DIR/$fileName"
                )
            }
            cached = entries
            return entries
        }
    }

    fun findEntry(context: Context, id: String): AndroidAutoWallpaperEntry? =
        load(context).firstOrNull { it.id == id }
}
