package com.patreek.drivedash.home.carplay.data

import androidx.room.Entity
import androidx.room.PrimaryKey

const val GRID_TILE_KIND_BUILTIN = "BUILTIN"
const val GRID_TILE_KIND_APP = "APP"
const val GRID_TILE_KIND_EMPTY = "EMPTY"

/**
 * Una cella della griglia CarPlay: [position] è la posizione GLOBALE (0-based, attraverso
 * tutte le pagine) — unica fonte di ordinamento, sia per le tile integrate (Mappa/Musica/
 * Calendario/Impostazioni) sia per gli slot app. Prima le tile integrate erano inserite a
 * posizione fissa in codice (vedi vecchio CarPlayHomeFragment.gridItems()): persistendo anche
 * la loro posizione, il riordino drag-and-drop (GridConfigRepository.moveTile) funziona in
 * modo uniforme per qualunque tipo di tile.
 */
@Entity(tableName = "grid_tiles")
data class GridTileEntity(
    @PrimaryKey val position: Int,
    val kind: String,
    val builtInName: String?,
    val packageName: String?,
    val className: String?,
    val customLabel: String?,
    val customIconPath: String?,
    val customIconPathDark: String?,
    val isCustomIcon: Boolean
)
