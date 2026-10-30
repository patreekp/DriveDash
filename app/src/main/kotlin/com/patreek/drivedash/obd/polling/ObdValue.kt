package com.patreek.drivedash.obd.polling

/** Valore decodificato di un PID: numerico (per le gauge) o testuale (es. "gear" -> "N"/"3"). */
sealed class ObdValue {
    data class Numeric(val value: Float) : ObdValue()
    data class Text(val value: String) : ObdValue()
}

typealias ObdSnapshot = Map<String, ObdValue>
