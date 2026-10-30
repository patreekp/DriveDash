package com.patreek.drivedash.obd.bluetooth

import android.content.Context

/** Indirizzo MAC dell'adattatore ELM327 già pairato, scelto dall'utente in Impostazioni. */
object ObdDevicePreference {
    private const val PREFS_NAME = "launcher_prefs"
    private const val KEY_DEVICE_ADDRESS = "pref_obd_device_address"

    fun get(context: Context): String? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_DEVICE_ADDRESS, null)

    fun set(context: Context, address: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_DEVICE_ADDRESS, address).apply()
    }
}
