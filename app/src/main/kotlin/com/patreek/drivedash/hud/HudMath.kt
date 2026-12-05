package com.patreek.drivedash.hud

/** Calcoli dell'HUD senza dipendenze Android (testati in HudMathTest). */
object HudMath {

    /** Pressione atmosferica standard: usata se la centralina non espone il PID 33 o lo
     * restituisce fuori scala (alcune ECU rispondono 0 o 255). */
    const val STANDARD_BARO_KPA = 101.3f
    private const val BARO_PLAUSIBLE_MIN_KPA = 50f
    private const val BARO_PLAUSIBLE_MAX_KPA = 115f

    const val ZOOM_STOPPED = 16.5
    const val ZOOM_FAST = 14.5
    const val ZOOM_FAST_AT_KMH = 130f

    /** Boost relativo in bar: pressione collettore assoluta (PID 0B) meno quella atmosferica.
     * Negativo = depressione (normale al minimo su un motore aspirato, quasi zero su un turbo). */
    fun boostBar(intakeKpa: Float?, baroKpa: Float?): Float? {
        intakeKpa ?: return null
        val baro = baroKpa?.takeIf { it in BARO_PLAUSIBLE_MIN_KPA..BARO_PLAUSIBLE_MAX_KPA }
            ?: STANDARD_BARO_KPA
        return (intakeKpa - baro) / 100f
    }

    /** Zoom minimappa: vicino da fermi/in città, si allarga con la velocità così a velocità
     * da autostrada si vede abbastanza strada davanti. Lineare tra 0 e [ZOOM_FAST_AT_KMH]. */
    fun zoomForSpeed(speedKmh: Float): Double {
        val t = (speedKmh.coerceIn(0f, ZOOM_FAST_AT_KMH) / ZOOM_FAST_AT_KMH).toDouble()
        return ZOOM_STOPPED - t * (ZOOM_STOPPED - ZOOM_FAST)
    }
}
