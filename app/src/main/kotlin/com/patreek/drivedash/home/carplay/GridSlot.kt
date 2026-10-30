package com.patreek.drivedash.home.carplay

import android.content.ComponentName

/** Modello di dominio per uno slot della griglia: null se lo slot è vuoto/non assegnato. */
data class GridSlot(
    val slotIndex: Int,
    val component: ComponentName?,
    val customLabel: String?,
    val customIconPath: String?,
    val isCustomIcon: Boolean
) {
    val isEmpty: Boolean get() = component == null
}
