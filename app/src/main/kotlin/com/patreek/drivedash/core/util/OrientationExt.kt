package com.patreek.drivedash.core.util

import android.app.Activity
import android.content.pm.ActivityInfo
import com.patreek.drivedash.core.di.ServiceLocator

/**
 * Applica la preferenza di orientamento (landscape normale o invertito) all'Activity. Va
 * richiamata in onCreate (e in onResume per le Activity a lunga vita come MainActivity, dato
 * che il cambio dalle Impostazioni va ricontrollato al ritorno) — il cambio di
 * requestedOrientation ha effetto immediato, nessun recreate() necessario.
 */
fun Activity.applyOrientationPreference() {
    requestedOrientation = if (ServiceLocator.orientationPreferenceRepository.isReversed()) {
        ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
    } else {
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }
}
