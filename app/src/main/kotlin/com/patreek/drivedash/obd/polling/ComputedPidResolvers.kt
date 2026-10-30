package com.patreek.drivedash.obd.polling

import com.patreek.drivedash.obd.gear.GearEstimator

/**
 * Dispatch per i PID "computed" (vedi PidFormula.Computed): ogni id è risolto da una piccola
 * funzione Kotlin dedicata, mai da un motore di espressioni generico. Aggiungere un nuovo
 * valore calcolato in futuro = aggiungere un case qui + l'entry nel JSON.
 */
object ComputedPidResolvers {

    fun resolve(computedId: String, inputs: Map<String, ObdValue?>): ObdValue = when (computedId) {
        GearEstimator.COMPUTED_ID -> {
            val speed = (inputs["vehicle_speed"] as? ObdValue.Numeric)?.value
            val rpm = (inputs["engine_rpm"] as? ObdValue.Numeric)?.value
            GearEstimator.estimate(speed, rpm)
        }
        else -> ObdValue.Text("--")
    }
}
