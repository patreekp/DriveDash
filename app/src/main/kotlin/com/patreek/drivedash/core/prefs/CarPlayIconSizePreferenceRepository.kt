package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences

/**
 * Dimensione (in dp) delle icone della griglia CarPlay. Regolabile dall'utente: la
 * risoluzione dell'head unit finale può differire da quella usata in sviluppo/test.
 */
class CarPlayIconSizePreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getIconSizeDp(): Int = prefs.getInt(KEY_ICON_SIZE_DP, DEFAULT_ICON_SIZE_DP)

    fun setIconSizeDp(sizeDp: Int) {
        prefs.edit().putInt(KEY_ICON_SIZE_DP, sizeDp.coerceIn(MIN_ICON_SIZE_DP, MAX_ICON_SIZE_DP)).apply()
    }

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_ICON_SIZE_DP = "pref_carplay_icon_size_dp"

        const val MIN_ICON_SIZE_DP = 72
        const val MAX_ICON_SIZE_DP = 168
        const val DEFAULT_ICON_SIZE_DP = 112
    }
}
