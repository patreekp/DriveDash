package com.patreek.drivedash.home.carplay.data

import android.content.ComponentName
import android.content.Context
import com.patreek.drivedash.home.carplay.GridSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val GRID_SLOT_COUNT = 15

class GridConfigRepository(context: Context) {

    private val dao = GridDatabase.getInstance(context).gridSlotDao()

    fun observeSlots(): Flow<List<GridSlot>> =
        dao.observeSlots().map { entities -> fillGaps(entities) }

    suspend fun getSlots(): List<GridSlot> = fillGaps(dao.getSlots())

    suspend fun updateSlot(slot: GridSlot) {
        dao.upsert(
            GridSlotEntity(
                slotIndex = slot.slotIndex,
                packageName = slot.component?.packageName,
                className = slot.component?.className,
                customLabel = slot.customLabel,
                customIconPath = slot.customIconPath,
                isCustomIcon = slot.isCustomIcon
            )
        )
    }

    /** Garantisce sempre GRID_SLOT_COUNT slot (vuoti se non ancora configurati). */
    private fun fillGaps(entities: List<GridSlotEntity>): List<GridSlot> {
        val byIndex = entities.associateBy { it.slotIndex }
        return (0 until GRID_SLOT_COUNT).map { index ->
            val entity = byIndex[index]
            GridSlot(
                slotIndex = index,
                component = entity?.packageName?.let { pkg ->
                    entity.className?.let { cls -> ComponentName(pkg, cls) }
                },
                customLabel = entity?.customLabel,
                customIconPath = entity?.customIconPath,
                isCustomIcon = entity?.isCustomIcon ?: false
            )
        }
    }
}
