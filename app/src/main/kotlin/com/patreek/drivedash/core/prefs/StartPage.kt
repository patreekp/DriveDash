package com.patreek.drivedash.core.prefs

/** Pagina mostrata all'avvio del launcher (e alla pressione del tasto Home). */
enum class StartPage(val storageKey: String) {
    HOME("home"),
    DASH("dash"),
    HUD("hud");

    companion object {
        fun fromStorageKey(key: String?): StartPage =
            entries.firstOrNull { it.storageKey == key } ?: HOME
    }
}
