package com.patreek.drivedash.home.carplay.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Configurazione di uno slot della griglia CarPlay-style: quale app, etichetta ed eventuale
 * icona custom. Un record per slot, aggiornabile singolarmente (no riscrittura dell'intera
 * configurazione a ogni modifica, a differenza di un blob JSON in SharedPreferences).
 */
@Entity(tableName = "grid_slots")
data class GridSlotEntity(
    @PrimaryKey val slotIndex: Int,
    val packageName: String?,
    val className: String?,
    val customLabel: String?,
    val customIconPath: String?,
    val isCustomIcon: Boolean
)
