package com.patreek.drivedash.core.theme

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import java.util.Calendar

private const val FALLBACK_NIGHT_START_HOUR = 20 // usato SOLO se non c'è mai stata una posizione nota
private const val FALLBACK_NIGHT_END_HOUR = 7

/**
 * Risolve un ThemeMode nel valore AppCompatDelegate effettivo da applicare. Per AUTO_SUN usa
 * l'ultima posizione nota (nessuna richiesta di un nuovo fix, nessuna rete) + calcolo locale
 * di alba/tramonto (SunriseSunsetCalculator) — se non è mai stata ottenuta una posizione (GPS
 * mai agganciato, es. appena acceso in garage), ripiega su una fascia oraria fissa anziché
 * restare bloccato su un valore indefinito. In nessun caso viene effettuata una richiesta di
 * rete: né per la posizione (solo GPS/PASSIVE, mai NETWORK_PROVIDER) né per alba/tramonto
 * (calcolo matematico locale).
 */
object AutoThemeResolver {

    fun resolveNightMode(context: Context, mode: ThemeMode): Int = when (mode) {
        ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
        ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
        ThemeMode.AUTO_SUN -> if (isNightNow(context)) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
    }

    private fun isNightNow(context: Context): Boolean {
        val location = lastKnownLocation(context)
        return if (location != null) {
            SunriseSunsetCalculator.isNight(location.latitude, location.longitude)
        } else {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            hour >= FALLBACK_NIGHT_START_HOUR || hour < FALLBACK_NIGHT_END_HOUR
        }
    }

    /** Solo provider che non richiedono rete (GPS diretto, o PASSIVE = fix ottenuti da altri
     * componenti di sistema) — mai NETWORK_PROVIDER, che tipicamente usa connettività. */
    private fun lastKnownLocation(context: Context): Location? {
        if (!hasLocationPermission(context)) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val gps = runCatching { manager.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
        if (gps != null) return gps
        return runCatching { manager.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER) }.getOrNull()
    }

    private fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
}
