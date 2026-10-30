package com.patreek.drivedash

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.theme.AutoThemeResolver

/**
 * Init volutamente minima: solo registrazione del ServiceLocator e applicazione del tema
 * (lettura scalare sincrona + al più una lettura di lastKnownLocation già cachata dal sistema,
 * mai una richiesta di nuovo fix GPS: costo trascurabile). Nessuna connessione Bluetooth,
 * nessuna query PackageManager, nessun caricamento di rete qui — tutto ciò è lazy e avviato
 * solo quando il relativo schermo diventa effettivamente visibile.
 */
class DriveDashApp : Application() {

    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
        val mode = ServiceLocator.themePreferenceRepository.getThemeMode()
        AppCompatDelegate.setDefaultNightMode(AutoThemeResolver.resolveNightMode(this, mode))
    }
}
