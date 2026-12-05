package com.patreek.drivedash.obd.bluetooth

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.lang.reflect.InvocationTargetException
import java.util.UUID
import java.util.concurrent.Executors

private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

/**
 * Connessione Bluetooth classico (SPP) verso un adattatore ELM327 già pairato. Gira
 * interamente su un dispatcher IO dedicato a thread singolo (la comunicazione seriale è
 * intrinsecamente sequenziale request/response). Istanziata lazy via ServiceLocator, MAI
 * toccata finché l'utente non apre la pagina OBD.
 */
class ElmBluetoothManager(private val context: Context) {

    private val serialDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state

    @Volatile private var socket: BluetoothSocket? = null
    @Volatile private var input: InputStream? = null
    @Volatile private var output: OutputStream? = null

    suspend fun connect(deviceAddress: String) = withContext(serialDispatcher) {
        if (!hasBluetoothConnectPermission()) {
            _state.value = ConnectionState.Error("Permesso Bluetooth non concesso")
            return@withContext
        }
        _state.value = ConnectionState.Connecting
        try {
            val adapter = bluetoothAdapter() ?: run {
                _state.value = ConnectionState.Error("Bluetooth non disponibile")
                return@withContext
            }
            // All'accensione dell'auto il head unit avvia DriveDash (launcher) prima che il
            // Bluetooth sia acceso: inutile tentare, ogni socket fallirebbe.
            if (!adapter.isEnabled) {
                _state.value = ConnectionState.Error("Bluetooth spento")
                return@withContext
            }
            val device: BluetoothDevice = adapter.getRemoteDevice(deviceAddress)
            val openedSocket = openSocketWithFallback(device)
            socket = openedSocket
            input = openedSocket.inputStream
            output = openedSocket.outputStream
            _state.value = ConnectionState.Initializing
        } catch (e: IOException) {
            _state.value = ConnectionState.Error(e.message ?: "Errore di connessione Bluetooth")
        } catch (e: SecurityException) {
            _state.value = ConnectionState.Error("Permesso Bluetooth negato")
        } catch (e: Exception) {
            // DriveDash è il launcher: un errore OBD non deve MAI far crashare il processo.
            // Crash reale al boot (dic 2026): eccezione non prevista qui -> app chiusa ->
            // Android mostrava il selettore "scegli launcher" a ogni accensione.
            _state.value = ConnectionState.Error(e.message ?: "Errore di connessione Bluetooth")
        }
    }

    fun markConnected() {
        _state.value = ConnectionState.Connected
    }

    fun markError(reason: String) {
        _state.value = ConnectionState.Error(reason)
    }

    /**
     * Apre il socket SPP standard; se l'SDP record non è esposto correttamente (comune sui
     * cloni ELM327 economici), fallback al canale RFCOMM fisso via reflection.
     */
    private fun openSocketWithFallback(device: BluetoothDevice): BluetoothSocket {
        var standard: BluetoothSocket? = null
        return try {
            standard = device.createRfcommSocketToServiceRecord(SPP_UUID)
            standard.connect()
            standard
        } catch (e: IOException) {
            runCatching { standard?.close() }
            // La reflection incapsula l'IOException di createRfcommSocket (es. Bluetooth non
            // pronto) in InvocationTargetException: va riportata a IOException, altrimenti
            // sfugge al catch del chiamante.
            val fallback = try {
                device.javaClass
                    .getMethod("createRfcommSocket", Int::class.javaPrimitiveType)
                    .invoke(device, 1) as BluetoothSocket
            } catch (ite: InvocationTargetException) {
                throw (ite.targetException as? IOException) ?: IOException(ite.targetException)
            }
            try {
                fallback.connect()
            } catch (connectError: IOException) {
                runCatching { fallback.close() }
                throw connectError
            }
            fallback
        }
    }

    /** Invia un comando AT/PID e legge la risposta fino al prompt '>'. */
    suspend fun sendCommand(command: String, timeoutMs: Long = 2000L): String? =
        withContext(serialDispatcher) {
            val out = output ?: return@withContext null
            val inp = input ?: return@withContext null
            withTimeoutOrNull(timeoutMs) {
                try {
                    out.write("$command\r".toByteArray())
                    out.flush()
                    readUntilPrompt(inp)
                } catch (e: IOException) {
                    _state.value = ConnectionState.Error(e.message ?: "Errore di comunicazione")
                    null
                }
            }
        }

    private fun readUntilPrompt(inputStream: InputStream): String {
        val buffer = StringBuilder()
        var b = inputStream.read()
        while (b >= 0 && b.toChar() != '>') {
            buffer.append(b.toChar())
            b = inputStream.read()
        }
        return buffer.toString()
    }

    suspend fun disconnect() = withContext(serialDispatcher) {
        releaseSocket()
        _state.value = ConnectionState.Disconnected
    }

    /** Chiude il socket SENZA toccare lo stato: tra un tentativo di riconnessione e l'altro
     * l'utente continua a vedere il motivo dell'ultimo errore, non un generico "Non connesso".
     * Volutamente NON sul serialDispatcher: se una read è bloccata su un adattatore muto,
     * occupa quel thread per sempre — chiudere il socket da un altro thread è proprio ciò
     * che la sblocca (IOException). */
    fun closeSocket() = releaseSocket()

    private fun releaseSocket() {
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
    }

    private fun bluetoothAdapter(): BluetoothAdapter? =
        context.getSystemService(BluetoothManager::class.java)?.adapter

    private fun hasBluetoothConnectPermission(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(
            context, Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }
}
