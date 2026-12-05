package com.patreek.drivedash.obd.alert

/**
 * Avviso "acqua fredda, ciclo di riscaldamento attivo": a motore freddo la centralina tiene il
 * minimo alto (sopra ~900 giri) per scaldarlo — l'avviso invita ad aspettare a veicolo fermo.
 * Logica pura (nessuna dipendenza Android), testata in PreheatAlertMonitorTest.
 *
 * Isteresi sui giri: attivazione sopra [RPM_ON], chiusura solo sotto [RPM_OFF] — evita che il
 * banner lampeggi mentre il minimo cala oscillando attorno alla soglia.
 *
 * Tap = presa visione: il banner resta nascosto fino alla fine di QUESTO ciclo; se la
 * condizione si ripresenta dopo essere terminata (es. motore riacceso a freddo) riappare.
 */
class PreheatAlertMonitor {

    private var conditionActive = false
    private var acknowledged = false

    val isVisible: Boolean get() = conditionActive && !acknowledged

    /** Ritorna [isVisible] dopo l'aggiornamento. Un valore null (dato non disponibile) rende
     * la condizione non soddisfatta: mai un avviso basato su dati mancanti. */
    fun update(coolantTempC: Float?, rpm: Float?, speedKmh: Float?): Boolean {
        val coldAndStationary = coolantTempC != null && speedKmh != null &&
            coolantTempC < COOLANT_COLD_BELOW_C && speedKmh < STATIONARY_BELOW_KMH
        conditionActive = when {
            rpm == null || !coldAndStationary -> false
            conditionActive -> rpm >= RPM_OFF
            else -> rpm > RPM_ON
        }
        if (!conditionActive) acknowledged = false
        return isVisible
    }

    fun acknowledge() {
        if (conditionActive) acknowledged = true
    }

    /** Connessione persa: nessun dato affidabile, il banner va chiuso. */
    fun reset() {
        conditionActive = false
        acknowledged = false
    }

    companion object {
        const val COOLANT_COLD_BELOW_C = 60f
        const val STATIONARY_BELOW_KMH = 1f
        const val RPM_ON = 900f
        const val RPM_OFF = 870f
    }
}
