package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences
import com.patreek.drivedash.hud.dial.DialColor
import com.patreek.drivedash.hud.dial.DialStyle
import com.patreek.drivedash.hud.dial.DialTheme

/** Tema e colori del quadrante dell'HUD, scelti dall'editor. */
class HudDialPreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): DialStyle {
        val defaults = DialStyle()
        return DialStyle(
            theme = DialTheme.fromPref(prefs.getString(KEY_THEME, null)),
            background = DialColor.fromPref(prefs.getString(KEY_BACKGROUND, null), defaults.background),
            dial = DialColor.fromPref(prefs.getString(KEY_DIAL, null), defaults.dial),
            needle = DialColor.fromPref(prefs.getString(KEY_NEEDLE, null), defaults.needle)
        )
    }

    fun set(style: DialStyle) {
        prefs.edit()
            .putString(KEY_THEME, style.theme.prefValue)
            .putString(KEY_BACKGROUND, style.background.prefValue)
            .putString(KEY_DIAL, style.dial.prefValue)
            .putString(KEY_NEEDLE, style.needle.prefValue)
            .apply()
    }

    private companion object {
        const val PREFS_NAME = "launcher_prefs"
        const val KEY_THEME = "pref_hud_dial_theme"
        const val KEY_BACKGROUND = "pref_hud_dial_background"
        const val KEY_DIAL = "pref_hud_dial_color"
        const val KEY_NEEDLE = "pref_hud_dial_needle"
    }
}
