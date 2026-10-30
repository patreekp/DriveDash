package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences

/** Landscape "normale" vs invertito (utile per head unit montate/cablate al contrario). */
class OrientationPreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isReversed(): Boolean = prefs.getBoolean(KEY_REVERSED, false)

    fun setReversed(reversed: Boolean) {
        prefs.edit().putBoolean(KEY_REVERSED, reversed).apply()
    }

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_REVERSED = "pref_orientation_reversed"
    }
}
