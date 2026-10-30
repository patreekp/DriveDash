package com.patreek.drivedash.obd.pid

/**
 * Definizione dati-driven di un PID (o di un valore calcolato), caricata da
 * assets/obd_pids.json. Aggiungere un nuovo PID significa aggiungere una entry al JSON,
 * non scrivere codice — salvo l'eventuale nuovo `type` di formula se emerge un pattern
 * non ancora coperto.
 */
data class PidDefinition(
    val id: String,
    val name: String,
    val mode: String?,
    val pidHex: String?,
    val responseByteCount: Int,
    val formula: PidFormula,
    val unit: String,
    val min: Float,
    val max: Float,
    val category: String
) {
    val isComputed: Boolean get() = formula is PidFormula.Computed

    /** Comando ELM327 da inviare per un PID reale, es. "010C" per RPM. */
    val requestCommand: String? get() = if (mode != null && pidHex != null) "$mode$pidHex" else null
}

sealed class PidFormula {
    /** value = (byte0*256^(n-1) + ... + byteN) * scale + offset */
    data class Linear(val bytes: Int, val scale: Float, val offset: Float) : PidFormula()

    /** Valore derivato da altri PID già decodificati nello stesso snapshot (es. "gear"). */
    data class Computed(val computedId: String, val inputs: List<String>) : PidFormula()
}
