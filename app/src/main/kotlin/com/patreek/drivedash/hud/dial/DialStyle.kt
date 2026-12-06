package com.patreek.drivedash.hud.dial

import android.graphics.Color

/** Temi del quadrante (disegni vettoriali originali, vedi [DialPainter]). */
enum class DialTheme(val prefValue: String, val label: String) {
    DEFAULT("default", "DEFAULT"),
    FIRE("fire", "FIRE"),
    PCB("pcb", "PCB"),
    KITTY("kitty", "KITTY"),
    DRAGON("dragon", "DRAGON"),
    TARGET("target", "TARGET"),
    OLDIE("oldie", "OLDIE"),
    SPORT("sport", "SPORT"),
    GHOST("ghost", "GHOST"),
    ATTACKER("attacker", "ATTACKER"),
    PRICY("pricy", "PRICY");

    companion object {
        fun fromPref(value: String?): DialTheme = values().firstOrNull { it.prefValue == value } ?: DEFAULT
    }
}

/** Tavolozza unica, uguale per sfondo, quadrante (tacche e numeri) e lancetta. */
enum class DialColor(val prefValue: String, val label: String, val argb: Int) {
    WHITE("white", "WHITE", Color.parseColor("#F2F2EE")),
    BLUE("blue", "BLUE", Color.parseColor("#1E78D2")),
    TEAL("teal", "TEAL", Color.parseColor("#11938C")),
    GREEN("green", "GREEN", Color.parseColor("#22B83A")),
    LIME("lime", "LIME", Color.parseColor("#9BD82E")),
    YELLOW("yellow", "YELLOW", Color.parseColor("#E3CF2A")),
    ORANGE("orange", "ORANGE", Color.parseColor("#F08A1C")),
    RED("red", "RED", Color.parseColor("#D8283A")),
    PURPLE("purple", "PURPLE", Color.parseColor("#8A3CC8")),
    LILAC("lilac", "LILAC", Color.parseColor("#8C82F0")),
    SILVER("silver", "SILVER", Color.parseColor("#9A9CA0")),
    GOLD("gold", "GOLD", Color.parseColor("#D9B45A"));

    companion object {
        fun fromPref(value: String?, fallback: DialColor): DialColor =
            values().firstOrNull { it.prefValue == value } ?: fallback
    }
}

/** Combinazione scelta nell'editor: tema + i tre colori, ognuno libero tra i 12. */
data class DialStyle(
    val theme: DialTheme = DialTheme.DEFAULT,
    val background: DialColor = DialColor.SILVER,
    val dial: DialColor = DialColor.WHITE,
    val needle: DialColor = DialColor.WHITE
)
