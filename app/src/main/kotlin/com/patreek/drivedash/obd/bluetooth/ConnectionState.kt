package com.patreek.drivedash.obd.bluetooth

sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data object Connecting : ConnectionState()
    data object Initializing : ConnectionState()
    data object Connected : ConnectionState()
    data class Error(val reason: String) : ConnectionState()
}
