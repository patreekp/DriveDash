package com.patreek.drivedash.home.carplay

import android.content.ComponentName

/** Modello di dominio per uno slot della griglia: null se lo slot è vuoto/non assegnato.
 * [customIconPathDark] è valorizzato solo se l'icona scelta dal pacchetto integrato ha una
 * variante scura abbinata (vedi IconPackCatalog) — usato se "tema icone automatico" è attivo. */
data class GridSlot(
    val slotIndex: Int,
    val component: ComponentName?,
    val customLabel: String?,
    val customIconPath: String?,
    val customIconPathDark: String?,
    val isCustomIcon: Boolean
) {
    val isEmpty: Boolean get() = component == null
}
