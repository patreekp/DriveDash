package com.patreek.drivedash.home.carplay

import com.patreek.drivedash.R

/**
 * Elemento visualizzato in una cella della griglia home CarPlay: o una tile fissa built-in
 * (Mappa/Musica/Calendario — apre una delle nostre Activity dedicate, niente
 * ComponentName/PackageManager coinvolti, non modificabile/rimuovibile), oppure uno slot app
 * configurabile dall'utente.
 */
sealed class GridListItem {
    data class BuiltIn(val app: BuiltInApp) : GridListItem()
    data class AppSlot(val slot: GridSlot) : GridListItem()
}

enum class BuiltInApp(val labelRes: Int, val iconRes: Int) {
    MAPS(R.string.action_open_map, R.drawable.ic_maps_tile),
    MUSIC(R.string.action_open_music, R.drawable.ic_music_tile),
    CALENDAR(R.string.action_open_calendar, R.drawable.ic_calendar_tile),
    // Non più nella sidebar (vedi mockCarPlay.png, dove "Settings" è una tile della griglia
    // come le altre) — ultima tile, dopo gli slot configurati dall'utente.
    SETTINGS(R.string.settings_title, R.drawable.ic_settings_tile)
}
