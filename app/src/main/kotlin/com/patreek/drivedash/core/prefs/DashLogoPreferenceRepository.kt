package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.DrawableRes
import com.patreek.drivedash.R

/**
 * Logo "Powered by <marca>" in basso a sinistra sulla dash OBD. Varianti per sfondo scuro e
 * chiaro (PNG trasparenti). Per ora c'è solo Audi (predefinito); la scelta sarà esposta
 * dall'editor della dash, con le marche di [UPCOMING_BRANDS] disabilitate finché non ci sono
 * i loghi.
 */
enum class DashLogo(
    val prefValue: String,
    @DrawableRes val darkRes: Int?,
    @DrawableRes val lightRes: Int?
) {
    NONE("none", null, null),
    AUDI("audi", R.drawable.obd_logo_audi_dark, R.drawable.obd_logo_audi_light);

    companion object {
        fun fromPref(value: String?): DashLogo = values().firstOrNull { it.prefValue == value } ?: AUDI

        /** Marche previste (car modding in Italia), da mostrare disabilitate nell'editor. */
        val UPCOMING_BRANDS = listOf(
            "Volkswagen", "BMW", "Abarth", "Alfa Romeo", "Seat / Cupra", "Mercedes-AMG", "Fiat",
            "Ford", "Renault", "Honda", "Toyota", "Subaru", "Mitsubishi", "Nissan", "Mazda",
            "Lancia", "Mini", "Peugeot", "Skoda", "Opel", "Hyundai", "Porsche"
        )
    }
}

class DashLogoPreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(): DashLogo = DashLogo.fromPref(prefs.getString(KEY_DASH_LOGO, null))

    fun set(logo: DashLogo) {
        prefs.edit().putString(KEY_DASH_LOGO, logo.prefValue).apply()
    }

    private companion object {
        const val PREFS_NAME = "launcher_prefs"
        const val KEY_DASH_LOGO = "pref_obd_dash_logo"
    }
}
