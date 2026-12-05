package com.patreek.drivedash.obd.polling

import com.patreek.drivedash.obd.bluetooth.ElmBluetoothManager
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
    private val pidRegistry: PidRegistry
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
        while (isActive) {
            _snapshot.emit(generator.nextSnapshot())
            delay(MOCK_TICK_INTERVAL_MS)
        }
    }

    private suspend fun CoroutineScope.runRealLoop() {
        val definitions = pidRegistry.getAll()
        val realPids = definitions.filter { !it.isComputed }
        val computedPids = definitions.filter { it.isComputed }

        while (isActive) {
            for (pid in realPids) {
                if (!isActive) break
                val mode = pid.mode ?: continue
                val pidHex = pid.pidHex ?: continue
                val raw = bluetoothManager.sendCommand(pid.requestCommand ?: continue)
                if (raw != null) {
                    val parsed = ElmResponseParser.parse(raw, mode, pidHex)
                    val formula = pid.formula as? PidFormula.Linear
                    if (parsed != null && formula != null) {
                        PidFormulaEvaluator.evaluateLinear(parsed.dataBytes, formula)?.let { value ->
                            lastValues[pid.id] = ObdValue.Numeric(value)
                        }
                    }
                }
                updateComputedValues(computedPids)
                _snapshot.emit(lastValues.toMap())
                delay(MIN_INTER_COMMAND_DELAY_MS)
            }
        }
    }

    private fun updateComputedValues(computedPids: List<PidDefinition>) {
        for (pid in computedPids) {
            val formula = pid.formula as? PidFormula.Computed ?: continue
            val inputs = formula.inputs.associateWith { lastValues[it] }
            lastValues[pid.id] = ComputedPidResolvers.resolve(formula.computedId, inputs)
        }
    }

    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
    }
}
