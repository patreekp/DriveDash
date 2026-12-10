package com.patreek.drivedash.obd.gear

import com.patreek.drivedash.obd.polling.ObdValue
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/**
 * Stima della marcia da velocità e giri (OBD non ha un PID standard per la marcia, e né la
 * canbox né il cambio la espongono: vedi ROADMAP §4).
 *
 * In marcia, con la frizione chiusa, km/h per 1000 giri è una costante per ogni marcia:
 * basta confrontarlo con la tabella dei rapporti. Non dipende dalla modalità D/S né dal
 * regime, quindi funziona uguale in Sport. Il confronto è in scala logaritmica, perché i
 * rapporti tra marce vicine sono proporzionali, non a distanza fissa.
 *
 * - Taratura automatica: ogni campione stabile e ben riconosciuto corregge un poco il valore
 *   di quella marcia (gomme, errore del tachimetro OBD, tabella non esatta), entro ±10% dal
 *   nominale. I valori imparati si salvano in [store].
 * - Isteresi: si cambia marcia subito se il campione è molto vicino al valore atteso, altrimenti
 *   solo dopo due campioni consecutivi uguali. Durante una cambiata o con la frizione che slitta
 *   (nessuna marcia vicina) resta la marcia precedente, per al massimo [HOLD_MS].
 *
 * Va chiamato con coppie velocità/giri lette una subito dopo l'altra: se sono lontane nel tempo,
 * in accelerazione il rapporto è falsato.
 */
class GearEstimator(
    private val nominalKmhPerKrpm: FloatArray = TT_8J_S_TRONIC_KMH_PER_KRPM,
    private val store: GearCalibrationStore? = null,
) {
    private val nominalLog = DoubleArray(nominalKmhPerKrpm.size) { ln(nominalKmhPerKrpm[it].toDouble()) }
    private val learnedLog: DoubleArray = store?.load()
        ?.takeIf { it.size == nominalKmhPerKrpm.size }
        ?.let { saved -> DoubleArray(saved.size) { clampToNominal(it, ln(saved[it].toDouble())) } }
        ?: nominalLog.copyOf()

    private var shownGear: Int? = null
    private var lastMatchAtMs = 0L
    private var pendingGear: Int? = null
    private var learnedSinceSave = 0

    var current: ObdValue.Text = ObdValue.Text(DASH)
        private set

    /** Valori attuali (km/h per 1000 giri) per marcia, per debug e test. */
    val kmhPerKrpm: FloatArray get() = FloatArray(learnedLog.size) { exp(learnedLog[it]).toFloat() }

    @Synchronized
    fun update(speedKmh: Float?, rpm: Float?, nowMs: Long): ObdValue.Text {
        current = ObdValue.Text(compute(speedKmh, rpm, nowMs))
        return current
    }

    private fun compute(speedKmh: Float?, rpm: Float?, nowMs: Long): String {
        if (speedKmh == null || rpm == null) return DASH
        if (speedKmh < STANDSTILL_KMH) {
            resetTracking()
            return NEUTRAL
        }
        // Motore al minimo mentre l'auto si muove piano: frizione aperta, marcia non ricavabile.
        if (rpm < MIN_RPM) return heldOrDash(nowMs)

        val sampleLog = ln(speedKmh * 1000.0 / rpm)
        val nearest = learnedLog.indices.minBy { abs(sampleLog - learnedLog[it]) }
        val distance = abs(sampleLog - learnedLog[nearest])
        if (distance > tolerance(nearest)) {
            pendingGear = null
            return heldOrDash(nowMs)
        }

        val tight = distance < tolerance(nearest) * TIGHT_FRACTION
        val confirmed = nearest == shownGear || tight || nearest == pendingGear
        pendingGear = nearest
        if (!confirmed) return heldOrDash(nowMs)

        if (nearest == shownGear && speedKmh >= LEARN_MIN_KMH && rpm >= LEARN_MIN_RPM) {
            learn(nearest, sampleLog)
        }
        shownGear = nearest
        lastMatchAtMs = nowMs
        return (nearest + 1).toString()
    }

    private fun heldOrDash(nowMs: Long): String {
        val gear = shownGear ?: return DASH
        return if (nowMs - lastMatchAtMs <= HOLD_MS) (gear + 1).toString() else {
            shownGear = null
            DASH
        }
    }

    private fun resetTracking() {
        shownGear = null
        pendingGear = null
    }

    /** Metà distanza dalla marcia vicina più prossima, con un po' di margine. */
    private fun tolerance(gear: Int): Double {
        val below = if (gear > 0) learnedLog[gear] - learnedLog[gear - 1] else Double.MAX_VALUE
        val above = if (gear < learnedLog.lastIndex) learnedLog[gear + 1] - learnedLog[gear] else Double.MAX_VALUE
        return min(below, above) * TOLERANCE_FRACTION
    }

    private fun learn(gear: Int, sampleLog: Double) {
        learnedLog[gear] = clampToNominal(gear, learnedLog[gear] + LEARN_RATE * (sampleLog - learnedLog[gear]))
        if (++learnedSinceSave >= SAVE_EVERY_SAMPLES) flush()
    }

    private fun clampToNominal(gear: Int, value: Double): Double =
        value.coerceIn(nominalLog[gear] - MAX_DRIFT_LOG, nominalLog[gear] + MAX_DRIFT_LOG)

    /** Salva la taratura imparata (chiamato anche allo stop del polling). */
    @Synchronized
    fun flush() {
        if (learnedSinceSave == 0) return
        learnedSinceSave = 0
        store?.save(kmhPerKrpm)
    }

    companion object {
        const val COMPUTED_ID = "gear_estimate"

        /**
         * Audi TT 8J 2.0 TFSI trazione anteriore, S tronic 6 marce (DQ250 / 02E):
         * rapporti 3.462, 2.150, 1.464, 1.079, 1.094, 0.921; coppie finali 4.118 (1ª-4ª) e
         * 3.043 (5ª-6ª); circonferenza ruota ~1.98 m. km/h per 1000 giri =
         * 1000 / (rapporto × finale) × 1.98 × 0.06 (6ª a 130 km/h ≈ 3070 giri).
         * Valori di partenza: la taratura li corregge.
         * NB: i rapporti della Golf GTI (2.050, 1.300, 0.902, 0.914, 0.756) NON vanno bene per il
         * TT: con quelli la 4ª vera cadeva tra due marce ("-") e la 5ª veniva letta come 4ª.
         */
        val TT_8J_S_TRONIC_KMH_PER_KRPM = floatArrayOf(8.33f, 13.42f, 19.71f, 26.74f, 35.69f, 42.39f)

        private const val DASH = "-"
        private const val NEUTRAL = "N"
        private const val STANDSTILL_KMH = 3f
        private const val MIN_RPM = 900f
        private const val TOLERANCE_FRACTION = 0.45
        private const val TIGHT_FRACTION = 0.4
        private const val HOLD_MS = 2500L
        private const val LEARN_MIN_KMH = 15f
        private const val LEARN_MIN_RPM = 1300f
        private const val LEARN_RATE = 0.02
        private val MAX_DRIFT_LOG = ln(1.10)
        private const val SAVE_EVERY_SAMPLES = 200
    }
}
