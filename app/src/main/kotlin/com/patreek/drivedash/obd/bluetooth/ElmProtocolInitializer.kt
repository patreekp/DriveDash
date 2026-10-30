package com.patreek.drivedash.obd.bluetooth

/**
 * Sequenza di inizializzazione ELM327 standard, eseguita una sola volta dopo l'apertura del
 * socket e prima di iniziare il polling PID.
 */
class ElmProtocolInitializer(private val bluetoothManager: ElmBluetoothManager) {

    suspend fun initialize(): Boolean {
        val commands = listOf("ATZ", "ATE0", "ATL0", "ATH0", "ATSP0")
        for (command in commands) {
            val response = bluetoothManager.sendCommand(command, timeoutMs = 3000L)
            if (response == null) {
                bluetoothManager.markError("Nessuna risposta a $command")
                return false
            }
        }
        bluetoothManager.markConnected()
        return true
    }
}
