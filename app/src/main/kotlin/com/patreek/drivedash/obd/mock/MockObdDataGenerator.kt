package com.patreek.drivedash.obd.mock

import com.patreek.drivedash.obd.gear.GearEstimator
import kotlin.math.max
import com.patreek.drivedash.obd.polling.ObdValue
import kotlin.math.min
import kotlin.random.Random

private const val BAROMETRIC_KPA = 101f

private enum class DrivingPhase { IDLE, ACCELERATING, CRUISING, DECELERATING }

/**
 * Genera valori OBD plausibili e "vivi" (non statici) SENZA alcuna comunicazione reale con il
 * veicolo — usato come sorgente dati di default per la dashboard (vedi ObdModePreferenceRepository),
 * finché l'utente non sceglie esplicitamente di collegarsi davvero via Bluetooth.
 */
class MockObdDataGenerator {

    private var phase = DrivingPhase.IDLE
    private var phaseTicksRemaining = 0

    private var speedKmh = 0f
    private var rpm = 850f
    private var engineLoad = 15f
    private var coolantTemp = 20f
    private var oilTemp = 20f
    private var ambientTemp = 18f
    private var fuelLevel = 72f

    fun nextSnapshot(): Map<String, ObdValue> {
        advanceDrivingPhase()
        updateSpeedAndRpm()
        updateTemperatures()
        updateFuel()

        // Turbodiesel: ~pressione atmosferica al minimo, fino a ~1.3 bar di boost a pieno carico
        // (assoluta ~230 kPa) — così la barra boost dell'HUD si muove anche in modalità mock.
        val intakePressure = BAROMETRIC_KPA + (engineLoad / 100f) * 130f + jitter(3f)
        val mafRate = (rpm / 60f) * (engineLoad / 100f) * 1.1f + jitter(0.5f)
        val fuelRailPressure = 15500f + jitter(400f)
        val fuelPressure = 310f + jitter(15f)

        val values = mutableMapOf<String, ObdValue>(
            "vehicle_speed" to ObdValue.Numeric(speedKmh),
            "engine_rpm" to ObdValue.Numeric(rpm),
            "engine_load" to ObdValue.Numeric(engineLoad.coerceIn(0f, 100f)),
            "intake_pressure" to ObdValue.Numeric(intakePressure.coerceIn(90f, 235f)),
            "barometric_pressure" to ObdValue.Numeric(BAROMETRIC_KPA),
            "maf_rate" to ObdValue.Numeric(mafRate.coerceIn(1f, 200f)),
            "fuel_rail_pressure" to ObdValue.Numeric(fuelRailPressure.coerceAtLeast(0f)),
            "fuel_pressure" to ObdValue.Numeric(fuelPressure.coerceAtLeast(0f)),
            "coolant_temp" to ObdValue.Numeric(coolantTemp),
            "oil_temp" to ObdValue.Numeric(oilTemp),
            "ambient_air_temp" to ObdValue.Numeric(ambientTemp),
            "fuel_level" to ObdValue.Numeric(fuelLevel.coerceIn(0f, 100f))
        )
        return values
    }

    private fun advanceDrivingPhase() {
        if (phaseTicksRemaining > 0) {
            phaseTicksRemaining--
            return
        }
        phase = when (phase) {
            DrivingPhase.IDLE -> DrivingPhase.ACCELERATING
            DrivingPhase.ACCELERATING -> DrivingPhase.CRUISING
            DrivingPhase.CRUISING -> if (Random.nextBoolean()) DrivingPhase.DECELERATING else DrivingPhase.ACCELERATING
            DrivingPhase.DECELERATING -> if (speedKmh < 5f) DrivingPhase.IDLE else DrivingPhase.ACCELERATING
        }
        phaseTicksRemaining = Random.nextInt(4, 12)
    }

    private fun updateSpeedAndRpm() {
        val targetSpeedDelta = when (phase) {
            DrivingPhase.IDLE -> -speedKmh * 0.5f
            DrivingPhase.ACCELERATING -> Random.nextFloat() * 6f + 2f
            DrivingPhase.CRUISING -> jitter(1.5f)
            DrivingPhase.DECELERATING -> -(Random.nextFloat() * 5f + 2f)
        }
        speedKmh = (speedKmh + targetSpeedDelta).coerceIn(0f, 140f)

        val targetLoad = when (phase) {
            DrivingPhase.IDLE -> 12f
            DrivingPhase.ACCELERATING -> 55f
            DrivingPhase.CRUISING -> 30f
            DrivingPhase.DECELERATING -> 10f
        }
        engineLoad += (targetLoad - engineLoad) * 0.2f + jitter(2f)

        rpm = if (speedKmh < 1f) {
            850f + jitter(30f)
        } else {
            // Giri coerenti con i rapporti veri (la marcia la stima ObdPollingManager): marcia
            // più alta che tiene il motore sopra ~1700 giri (più su se si accelera).
            val minRpm = if (phase == DrivingPhase.ACCELERATING) 2600f else 1700f
            val ratios = GearEstimator.TT_8J_S_TRONIC_KMH_PER_KRPM
            val gear = ratios.indices.lastOrNull { speedKmh * 1000f / ratios[it] >= minRpm } ?: 0
            max(900f, speedKmh * 1000f / ratios[gear]).coerceAtMost(6500f)
        }
    }

    private fun updateTemperatures() {
        coolantTemp = min(coolantTemp + 0.15f + jitter(0.3f), 92f + jitter(1f))
        oilTemp = min(oilTemp + 0.1f + jitter(0.3f), 100f + jitter(1.5f))
        ambientTemp += jitter(0.05f)
    }

    private fun updateFuel() {
        fuelLevel -= 0.01f + (engineLoad / 100f) * 0.01f
        if (fuelLevel < 15f) fuelLevel = 95f // "rifornimento" simulato, per non restare a zero
    }

    private fun jitter(amplitude: Float): Float = (Random.nextFloat() * 2f - 1f) * amplitude
}
