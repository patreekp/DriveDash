package com.patreek.drivedash.obd.polling

import android.os.SystemClock
import com.patreek.drivedash.obd.bluetooth.ElmBluetoothManager
import com.patreek.drivedash.obd.gear.GearEstimator
import com.patreek.drivedash.obd.mock.MockObdDataGenerator
import com.patreek.drivedash.obd.parser.ElmResponseParser
import com.patreek.drivedash.obd.pid.PidDefinition
import com.patreek.drivedash.obd.pid.PidFormula
import com.patreek.drivedash.obd.pid.PidFormulaEvaluator
import com.patreek.drivedash.obd.pid.PidRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineExceptionHandler
import android.util.Log

private const val MOCK_TICK_INTERVAL_MS = 400L

// Breve pausa di sicurezza tra un comando ELM327 e il successivo (gli adattatori economici
// hanno bisogno di un minimo intervallo per non sovrapporre le risposte) — non più calcolata
// da un "cycleIntervalMs" diviso per il numero di PID: quel calcolo aggiungeva un ritardo
// fisso DOPO ogni comando a prescindere da quanto fosse già durato il round-trip reale via
// Bluetooth, penalizzando due volte lo stesso ciclo.
private const val MIN_INTER_COMMAND_DELAY_MS = 20L

/**
 * Loop di polling UNICO e condiviso (non un loop per gauge/box). In modalità mock (default,
 * vedi ObdModePreferenceRepository) genera dati simulati SENZA alcuna comunicazione
 * Bluetooth/ECU reale; in modalità reale interroga i PID in round-robin sul link seriale SPP.
 * Avviato/fermato esplicitamente dal Fragment OBD in sync con la propria visibilità
 * (onStart/onStop) — mai altrove.
 *
 * In modalità reale lo snapshot viene riemesso dopo OGNI singolo PID letto, non solo al termine
 * dell'intero giro su tutti i PID: con 11 PID reali interrogati in sequenza via Bluetooth, un
 * emit unico a fine giro significava che l'intera dashboard si aggiornava "a scatti" ogni
 * ~1-2s (quanto impiegava l'intero giro), invece che campo per campo man mano che arrivano i
 * dati — percepito come lag eccessivo su hardware reale.
 */
class ObdPollingManager(
    private val bluetoothManager: ElmBluetoothManager,
    private val pidRegistry: PidRegistry,
    private val gearEstimator: GearEstimator,
) {

    private val _snapshot = MutableSharedFlow<ObdSnapshot>(replay = 1, extraBufferCapacity = 1)
    val snapshot: SharedFlow<ObdSnapshot> = _snapshot

    private val lastValues = mutableMapOf<String, ObdValue>()
    private var pollingJob: Job? = null

    fun start(scope: CoroutineScope, useMock: Boolean) {
        if (pollingJob?.isActive == true) return
        // Un errore imprevisto nel polling ferma solo il polling, mai il processo (DriveDash è
        // il launcher: un crash fa comparire il selettore launcher di Android).
        val handler = CoroutineExceptionHandler { _, error ->
            Log.e("ObdPolling", "Polling OBD interrotto da un errore imprevisto", error)
            bluetoothManager.markError(error.message ?: "Errore di lettura OBD")
        }
        pollingJob = scope.launch(Dispatchers.Default + handler) {
            if (useMock) runMockLoop() else runRealLoop()
        }
    }

    private suspend fun CoroutineScope.runMockLoop() {
        val generator = MockObdDataGenerator()
        // Stimatore separato e senza salvataggio: i dati finti non devono toccare la taratura vera.
        val mockGearEstimator = GearEstimator()
        while (isActive) {
            val values = generator.nextSnapshot().toMutableMap()
            val speed = (values[SPEED_ID] as? ObdValue.Numeric)?.value
            val rpm = (values[RPM_ID] as? ObdValue.Numeric)?.value
            values[GEAR_ID] = mockGearEstimator.update(speed, rpm, SystemClock.elapsedRealtime())
            _snapshot.emit(values)
            delay(MOCK_TICK_INTERVAL_MS)
        }
    }

    /**
     * Giri e velocità si leggono sempre uno subito dopo l'altro, e due volte per giro: la stima
     * della marcia ha bisogno di una coppia letta nello stesso istante (in accelerazione, con i
     * PID a un secondo di distanza, il rapporto velocità/giri non corrispondeva a nessuna marcia).
     */
    private suspend fun CoroutineScope.runRealLoop() {
        val definitions = pidRegistry.getAll()
        val realPids = definitions.filter { !it.isComputed }
        val computedPids = definitions.filter { it.isComputed }
        val rpmPid = realPids.firstOrNull { it.id == RPM_ID }
        val speedPid = realPids.firstOrNull { it.id == SPEED_ID }
        val others = realPids - setOfNotNull(rpmPid, speedPid)
        val half = (others.size + 1) / 2
        val cycle = buildList {
            add(null); addAll(others.take(half))
            add(null); addAll(others.drop(half))
        }

        while (isActive) {
            for (pid in cycle) {
                if (!isActive) break
                if (pid == null) {
                    if (rpmPid == null || speedPid == null) continue
                    val rpmRead = readPid(rpmPid)
                    val speedRead = readPid(speedPid)
                    if (rpmRead && speedRead) {
                        val speed = (lastValues[SPEED_ID] as? ObdValue.Numeric)?.value
                        val rpm = (lastValues[RPM_ID] as? ObdValue.Numeric)?.value
                        lastValues[GEAR_ID] = gearEstimator.update(speed, rpm, SystemClock.elapsedRealtime())
                    }
                } else {
                    readPid(pid)
                }
                updateComputedValues(computedPids)
                _snapshot.emit(lastValues.toMap())
                delay(MIN_INTER_COMMAND_DELAY_MS)
            }
        }
    }

    /** Legge un PID e aggiorna lastValues; true se è arrivato un valore valido. */
    private suspend fun readPid(pid: PidDefinition): Boolean {
        val mode = pid.mode ?: return false
        val pidHex = pid.pidHex ?: return false
        val raw = bluetoothManager.sendCommand(pid.requestCommand ?: return false) ?: return false
        val parsed = ElmResponseParser.parse(raw, mode, pidHex) ?: return false
        val formula = pid.formula as? PidFormula.Linear ?: return false
        val value = PidFormulaEvaluator.evaluateLinear(parsed.dataBytes, formula) ?: return false
        lastValues[pid.id] = ObdValue.Numeric(value)
        return true
    }

    private fun updateComputedValues(computedPids: List<PidDefinition>) {
        for (pid in computedPids) {
            val formula = pid.formula as? PidFormula.Computed ?: continue
            // La marcia si aggiorna solo sulle coppie giri/velocità appena lette (vedi sopra).
            if (formula.computedId == GearEstimator.COMPUTED_ID) continue
            val inputs = formula.inputs.associateWith { lastValues[it] }
            lastValues[pid.id] = ComputedPidResolvers.resolve(formula.computedId, inputs)
        }
    }

    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
        gearEstimator.flush()
    }

    private companion object {
        const val RPM_ID = "engine_rpm"
        const val SPEED_ID = "vehicle_speed"
        const val GEAR_ID = "gear"
    }
}
