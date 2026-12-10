package com.patreek.drivedash.obd.gear

import android.content.Context

/** Dove [GearEstimator] salva i km/h per 1000 giri imparati per ogni marcia. */
interface GearCalibrationStore {
    fun load(): FloatArray?
    fun save(kmhPerKrpm: FloatArray)
}

/**
 * Salvataggio in SharedPreferences, come stringa "8.33;14.07;...". Si legge anche da adb con
 * root (launcher_prefs.xml, chiave pref_gear_kmh_per_krpm_v2), utile per controllare la taratura.
 */
class SharedPrefsGearCalibrationStore(context: Context) : GearCalibrationStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).also {
        // Taratura imparata sulla vecchia tabella (rapporti Golf GTI, sbagliati): da buttare.
        if (it.contains(OLD_KEY)) it.edit().remove(OLD_KEY).apply()
    }

    override fun load(): FloatArray? = prefs.getString(KEY, null)
        ?.split(';')
        ?.mapNotNull { it.toFloatOrNull() }
        ?.takeIf { it.isNotEmpty() && it.all { v -> v > 0f } }
        ?.toFloatArray()

    override fun save(kmhPerKrpm: FloatArray) {
        prefs.edit().putString(KEY, kmhPerKrpm.joinToString(";") { "%.3f".format(java.util.Locale.US, it) }).apply()
    }

    private companion object {
        const val PREFS_NAME = "launcher_prefs"
        // Cambiare chiave quando cambia la tabella nominale, così la taratura vecchia non si porta dietro errori.
        const val KEY = "pref_gear_kmh_per_krpm_v2"
        const val OLD_KEY = "pref_gear_kmh_per_krpm"
    }
}
