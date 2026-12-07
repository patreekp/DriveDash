package com.patreek.drivedash.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.patreek.drivedash.obd.bluetooth.ConnectionState
import com.patreek.drivedash.obd.bluetooth.ElmBluetoothManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Sonda ELM327 SOLO per la build di debug: manda comandi grezzi all'adattatore e scrive
 * le risposte in logcat (tag "ElmProbe"). Serve a scoprire se la centralina del cambio
 * (S tronic) risponde alle richieste di lettura. Ogni comando passa da [ElmProbeGuard].
 *
 * DISATTIVATA: il receiver NON è dichiarato in nessun manifest, quindi nessuno (né adb né
 * altre app) può invocarlo. Per riusarla, aggiungere temporaneamente a src/debug/AndroidManifest.xml:
 *   <receiver android:name=".debug.ElmProbeReceiver" android:exported="true"
 *       android:permission="android.permission.DUMP" />
 * (DUMP: solo shell e sistema possono mandare il broadcast) e toglierlo finite le prove.
 *
 * Usa una connessione SUA, separata da quella dell'app: la release va mandata in background
 * prima (es. aprendo le Impostazioni di Android: in onStop rilascia l'ELM), perché l'ELM
 * accetta un solo client Bluetooth.
 *
 *   adb shell am broadcast -n com.patreek.drivedash.debug/com.patreek.drivedash.debug.ElmProbeReceiver \
 *       --es mac AA:BB:CC:DD:EE:FF --es cmds "ATZ;ATE0;ATH1;ATSP6;ATSH7E1;0100"
 *   adb shell am broadcast -n ... --ez close true
 *   adb logcat -s ElmProbe
 */
class ElmProbeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        val mac = intent.getStringExtra("mac")
        val commands = intent.getStringExtra("cmds")
            ?.split(';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val close = intent.getBooleanExtra("close", false)
        val timeoutMs = intent.getIntExtra("timeout", 3000).toLong()
        val pending = goAsync()
        scope.launch {
            try {
                lock.withLock { run(appContext, mac, commands, close, timeoutMs) }
            } catch (e: Exception) {
                Log.e(TAG, "errore: ${e.message}", e)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun run(
        context: Context,
        mac: String?,
        commands: List<String>,
        close: Boolean,
        timeoutMs: Long,
    ) {
        if (close) {
            manager?.disconnect()
            manager = null
            guard = ElmProbeGuard()
            Log.i(TAG, "connessione chiusa")
            return
        }
        val elm = manager?.takeIf { it.state.value is ConnectionState.Initializing }
            ?: connect(context, mac) ?: return
        for (command in commands) {
            val refusal = guard.check(command)
            if (refusal != null) {
                Log.w(TAG, "BLOCCATO $command: $refusal")
                continue
            }
            val response = elm.sendCommand(command, timeoutMs)
            Log.i(TAG, "> $command")
            Log.i(TAG, "< " + (response?.trim()?.replace(Regex("[\r\n]+"), " | ") ?: "(timeout)"))
            if (response == null && elm.state.value is ConnectionState.Error) {
                Log.e(TAG, "connessione persa: ${elm.state.value}")
                manager = null
                return
            }
        }
        Log.i(TAG, "fine")
    }

    private suspend fun connect(context: Context, mac: String?): ElmBluetoothManager? {
        val address = mac ?: run {
            Log.e(TAG, "manca l'extra 'mac' con l'indirizzo dell'ELM")
            return null
        }
        val elm = ElmBluetoothManager(context)
        elm.connect(address)
        // connect() lascia lo stato su Initializing quando il socket è aperto.
        if (elm.state.value !is ConnectionState.Initializing) {
            Log.e(TAG, "connessione fallita: ${elm.state.value}")
            return null
        }
        Log.i(TAG, "connesso a $address")
        manager = elm
        guard = ElmProbeGuard()
        return elm
    }

    private companion object {
        const val TAG = "ElmProbe"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val lock = Mutex()
        var manager: ElmBluetoothManager? = null
        var guard = ElmProbeGuard()
    }
}
