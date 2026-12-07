package com.patreek.drivedash.obd.polling

/**
 * Dispatch per i PID "computed" (vedi PidFormula.Computed): ogni id è risolto da una piccola
 * funzione Kotlin dedicata, mai da un motore di espressioni generico. Aggiungere un nuovo
 * valore calcolato in futuro = aggiungere un case qui + l'entry nel JSON.
 *
 * La marcia ("gear_estimate") NON passa di qui: ha uno stato (isteresi, taratura) ed è
 * aggiornata da ObdPollingManager su ogni coppia giri/velocità, tramite GearEstimator.
 */
object ComputedPidResolvers {

    fun resolve(computedId: String, inputs: Map<String, ObdValue?>): ObdValue = when (computedId) {
        else -> ObdValue.Text("--")
    }
}
