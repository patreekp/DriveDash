package com.patreek.drivedash.home.carplay.data

import android.content.ComponentName
import android.content.Context
import com.patreek.drivedash.home.carplay.BuiltInApp
import com.patreek.drivedash.home.carplay.GridListItem
import com.patreek.drivedash.home.carplay.GridSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 4 tile integrate (Mappa/Musica/Calendario/Impostazioni) + 15 slot app: totale fisso, anche
 * dopo un riordino drag-and-drop (si sposta la posizione delle tile, non se ne aggiungono o
 * tolgono — vedi moveTile). */
const val GRID_TILE_COUNT = 19

class GridConfigRepository(context: Context) {

    private val dao = GridDatabase.getInstance(context).gridTileDao()

    /** Tutta la griglia nell'ordine corrente, tile integrate incluse — unica fonte usata per
     * renderizzare le pagine (vedi CarPlayHomeFragment). */
    fun observeGridItems(): Flow<List<GridListItem>> = dao.observeTiles().map { it.toGridItems() }

    suspend fun getGridItems(): List<GridListItem> = dao.getTiles().toGridItems()

    /** Solo gli slot app, niente tile integrate: usato dal mini-dock CarPlay, dalla sidebar
     * Android Auto e dal dialog di modifica slot, che non devono conoscere Mappa/Musica/
     * Calendario/Impostazioni. */
    fun observeSlots(): Flow<List<GridSlot>> =
        dao.observeTiles().map { entities -> entities.filter { it.kind != GRID_TILE_KIND_BUILTIN }.map { it.toGridSlot() } }

    suspend fun getSlots(): List<GridSlot> =
        dao.getTiles().filter { it.kind != GRID_TILE_KIND_BUILTIN }.map { it.toGridSlot() }

    suspend fun updateSlot(slot: GridSlot) {
        dao.upsert(
            GridTileEntity(
                position = slot.slotIndex,
                kind = if (slot.component == null) GRID_TILE_KIND_EMPTY else GRID_TILE_KIND_APP,
                builtInName = null,
                packageName = slot.component?.packageName,
                className = slot.component?.className,
                customLabel = slot.customLabel,
                customIconPath = slot.customIconPath,
                customIconPathDark = slot.customIconPathDark,
                isCustomIcon = slot.isCustomIcon
            )
        )
    }

    /** Mette una tile integrata (widget Mappa/Musica/Calendario/Impostazioni) in [position],
     * di norma una cella vuota — così un widget rimosso si può riaggiungere. */
    suspend fun placeBuiltIn(position: Int, app: BuiltInApp) {
        dao.upsert(
            GridTileEntity(
                position = position,
                kind = GRID_TILE_KIND_BUILTIN,
                builtInName = app.name,
                packageName = null,
                className = null,
                customLabel = null,
                customIconPath = null,
                customIconPathDark = null,
                isCustomIcon = false
            )
        )
    }

    /** Toglie un widget dalla griglia: la cella diventa vuota (il totale di celle resta
     * GRID_TILE_COUNT) e il widget torna disponibile in "Aggiungi widget" sulle celle vuote. */
    suspend fun removeBuiltIn(position: Int) {
        dao.upsert(
            GridTileEntity(
                position = position,
                kind = GRID_TILE_KIND_EMPTY,
                builtInName = null,
                packageName = null,
                className = null,
                customLabel = null,
                customIconPath = null,
                customIconPathDark = null,
                isCustomIcon = false
            )
        )
    }

    /** Riordino drag-and-drop: sposta la tile da [fromPosition] a [toPosition] (indici globali,
     * 0..GRID_TILE_COUNT-1) e riassegna le posizioni di tutte le altre di conseguenza (shift di
     * un passo), poi persiste l'intera sequenza in un colpo solo. Funziona allo stesso modo per
     * tile integrate e slot app: entrambe sono righe della stessa tabella. */
    suspend fun moveTile(fromPosition: Int, toPosition: Int) {
        if (fromPosition == toPosition) return
        val ordered = dao.getTiles().sortedBy { it.position }.toMutableList()
        if (fromPosition !in ordered.indices || toPosition !in ordered.indices) return
        val moved = ordered.removeAt(fromPosition)
        ordered.add(toPosition, moved)
        dao.upsertAll(ordered.mapIndexed { index, entity -> entity.copy(position = index) })
    }

    private fun List<GridTileEntity>.toGridItems(): List<GridListItem> = map { entity ->
        if (entity.kind == GRID_TILE_KIND_BUILTIN) {
            GridListItem.BuiltIn(BuiltInApp.valueOf(entity.builtInName!!), entity.position)
        } else {
            GridListItem.AppSlot(entity.toGridSlot())
        }
    }

    private fun GridTileEntity.toGridSlot(): GridSlot = GridSlot(
        slotIndex = position,
        component = packageName?.let { pkg -> className?.let { cls -> ComponentName(pkg, cls) } },
        customLabel = customLabel,
        customIconPath = customIconPath,
        customIconPathDark = customIconPathDark,
        isCustomIcon = isCustomIcon
    )
}
