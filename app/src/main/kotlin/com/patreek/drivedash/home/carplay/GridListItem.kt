package com.patreek.drivedash.home.carplay

import com.patreek.drivedash.R

/**
 * Elemento visualizzato in una cella della griglia home CarPlay: o una tile fissa built-in
 * (Mappa/Musica/Calendario/Impostazioni — apre una delle nostre Activity dedicate, niente
 * ComponentName/PackageManager coinvolti, icona non riassegnabile ma spostabile nella
 * griglia), oppure uno slot app configurabile dall'utente.
 *
 * [position] è sempre la posizione GLOBALE nella griglia (0-based, attraverso tutte le
 * pagine — vedi GridConfigRepository) — per AppSlot coincide con GridSlot.slotIndex, che ora
 * rappresenta la stessa cosa (non più un indice 0..14 nel "mezzo" della griglia).
 */
sealed class GridListItem {
    data class BuiltIn(val app: BuiltInApp, val position: Int) : GridListItem()
    data class AppSlot(val slot: GridSlot) : GridListItem()
}

val GridListItem.position: Int
    get() = when (val item = this) {
        is GridListItem.BuiltIn -> item.position
        is GridListItem.AppSlot -> item.slot.slotIndex
    }

/** [defaultIconAsset]: icona di default dal pacchetto integrato "iOS 27" (assets/launcher_icons,
 * variante scura con suffisso `_dark` usata se "tema icone automatico" è attivo) — null = usa
 * il drawable [iconRes]. Un'icona scelta dall'utente ha sempre la precedenza. */
enum class BuiltInApp(val labelRes: Int, val iconRes: Int, val defaultIconAsset: String?) {
    MAPS(R.string.action_open_map, R.drawable.ic_maps_tile, "launcher_icons/ios27_maps.png"),
    MUSIC(R.string.action_open_music, R.drawable.ic_music_tile, "launcher_icons/ios27_music.png"),
    CALENDAR(R.string.action_open_calendar, R.drawable.ic_calendar_tile, "launcher_icons/ios27_calendar.png"),
    // Non più nella sidebar (vedi mockCarPlay.png, dove "Settings" è una tile della griglia
    // come le altre) — ultima tile, dopo gli slot configurati dall'utente.
    SETTINGS(R.string.settings_title, R.drawable.ic_settings_tile, "launcher_icons/ios27_settings.png");

    val defaultIconAssetDark: String? get() = defaultIconAsset?.replace(".png", "_dark.png")
}
