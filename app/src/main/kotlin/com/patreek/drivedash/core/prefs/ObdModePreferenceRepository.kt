package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences

/**
 * Dashboard OBD in modalità simulata (mock) vs connessione Bluetooth reale al veicolo.
 * Default = mock: nessuna comunicazione con l'ECU finché l'utente non lo attiva esplicitamente
 * dalle Impostazioni, su sua richiesta esplicita per prudenza verso l'auto.
 */
class ObdModePreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isMockEnabled(): Boolean = prefs.getBoolean(KEY_MOCK_ENABLED, true)

    fun setMockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_MOCK_ENABLED, enabled).apply()
    }

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_MOCK_ENABLED = "pref_obd_mock_enabled"
    }
}
