package com.patreek.drivedash.home.carplay.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface GridSlotDao {

    @Query("SELECT * FROM grid_slots ORDER BY slotIndex ASC")
    fun observeSlots(): Flow<List<GridSlotEntity>>

    @Query("SELECT * FROM grid_slots ORDER BY slotIndex ASC")
    suspend fun getSlots(): List<GridSlotEntity>

    @Upsert
    suspend fun upsert(slot: GridSlotEntity)
}
