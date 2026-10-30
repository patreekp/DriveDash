package com.patreek.drivedash.core.iconpack

import android.content.Context

data class IconPackEntry(val id: String, val label: String, val assetPath: String)

data class IconPackStyle(val id: String, val label: String, val icons: List<IconPackEntry>)

/**
 * Catalogo delle icone preselezionabili integrate nell'app (assets/launcher_icons, copiate da
 * assets/icons — file già piccoli/quadrati, nessuna elaborazione necessaria). File nominati
 * "<stile>_<nome>.png" (es. "ios17_spotify.png"): lo stile si ricava dal prefisso, nessun
 * manifest JSON necessario. Caricato una sola volta e cachato in memoria.
 */
object IconPackCatalog {
    private const val ASSET_DIR = "launcher_icons"

    private val STYLE_ORDER = listOf("ios14", "ios15", "ios16", "ios17", "ios18", "ios26", "tp")
    private val STYLE_LABELS = mapOf(
        "ios14" to "iOS 14",
        "ios15" to "iOS 15",
        "ios16" to "iOS 16",
        "ios17" to "iOS 17",
        "ios18" to "iOS 18",
        "ios26" to "iOS 26",
        "tp" to "Loghi originali"
    )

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
                val icons = entries.sortedBy { it.first }.map { (iconId, fileName) ->
                    IconPackEntry(id = "${styleId}_$iconId", label = humanize(iconId), assetPath = "$ASSET_DIR/$fileName")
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
