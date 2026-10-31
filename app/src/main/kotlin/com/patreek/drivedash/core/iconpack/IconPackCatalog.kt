package com.patreek.drivedash.core.iconpack

import android.content.Context

/** [darkAssetPath] è null se questa icona non ha una variante scura abbinata (tutte quelle di
 * "iOS 27" ce l'hanno, ma il catalogo resta generico per pacchetti futuri senza varianti). */
data class IconPackEntry(val id: String, val label: String, val assetPath: String, val darkAssetPath: String?)

data class IconPackStyle(val id: String, val label: String, val icons: List<IconPackEntry>)

/**
 * Catalogo delle icone preselezionabili integrate nell'app (assets/launcher_icons — file già
 * piccoli/quadrati, 198x198, nessuna elaborazione necessaria). File nominati "<stile>_<nome>.png"
 * (es. "ios27_calendar.png"), con un "<stile>_<nome>_dark.png" opzionale per la variante scura
 * abbinata — usata quando "tema icone automatico" è attivo nelle Impostazioni (vedi
 * IconThemePreferenceRepository). Lo stile si ricava dal prefisso, nessun manifest JSON
 * necessario. Caricato una sola volta e cachato in memoria.
 */
object IconPackCatalog {
    private const val ASSET_DIR = "launcher_icons"
    private const val DARK_SUFFIX = "_dark"

    private val STYLE_ORDER = listOf("ios27")
    private val STYLE_LABELS = mapOf("ios27" to "iOS 27")

    @Volatile private var cached: List<IconPackStyle>? = null

    fun load(context: Context): List<IconPackStyle> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val files = context.assets.list(ASSET_DIR)?.toList().orEmpty()
            val byStyle = files.mapNotNull { fileName ->
                val baseName = fileName.removeSuffix(".png")
                val separatorIndex = baseName.indexOf('_')
                if (separatorIndex <= 0) return@mapNotNull null
                val styleId = baseName.substring(0, separatorIndex)
                val iconId = baseName.substring(separatorIndex + 1)
                Triple(styleId, iconId, fileName)
            }.groupBy({ it.first }, { it.second to it.third })

            val styles = STYLE_ORDER.mapNotNull { styleId ->
                val entries = byStyle[styleId] ?: return@mapNotNull null
                val (darkEntries, lightEntries) = entries.partition { (iconId, _) -> iconId.endsWith(DARK_SUFFIX) }
                val darkByBaseId = darkEntries.associate { (iconId, fileName) ->
                    iconId.removeSuffix(DARK_SUFFIX) to "$ASSET_DIR/$fileName"
                }
                val icons = lightEntries.sortedBy { it.first }.map { (iconId, fileName) ->
                    IconPackEntry(
                        id = "${styleId}_$iconId",
                        label = humanize(iconId),
                        assetPath = "$ASSET_DIR/$fileName",
                        darkAssetPath = darkByBaseId[iconId]
                    )
                }
                IconPackStyle(id = styleId, label = STYLE_LABELS[styleId] ?: styleId, icons = icons)
            }
            cached = styles
            return styles
        }
    }

    private fun humanize(name: String): String =
        name.split("_").joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
}
