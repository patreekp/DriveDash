package com.patreek.drivedash.home.carplay.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface GridTileDao {

    @Query("SELECT * FROM grid_tiles ORDER BY position ASC")
    fun observeTiles(): Flow<List<GridTileEntity>>

    @Query("SELECT * FROM grid_tiles ORDER BY position ASC")
    suspend fun getTiles(): List<GridTileEntity>

    @Upsert
    suspend fun upsert(tile: GridTileEntity)

    /** Riscrive in blocco tutte le posizioni dopo un drag-and-drop (vedi
     * GridConfigRepository.moveTile) — Room esegue gli upsert multipli in una singola
     * transazione, niente stato intermedio inconsistente se l'app viene interrotta a metà. */
    @Upsert
    suspend fun upsertAll(tiles: List<GridTileEntity>)
}
