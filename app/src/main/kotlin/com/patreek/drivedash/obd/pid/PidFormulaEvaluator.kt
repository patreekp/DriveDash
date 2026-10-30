package com.patreek.drivedash.obd.pid

/**
 * Valuta le formule `linear` sui byte di risposta grezzi. Niente motore di espressioni
 * generico: le formule OBD-II standard sono un insieme finito di pattern lineari
 * (scale/offset su 1 o 2 byte), parametrizzati dal JSON. I valori `computed` sono risolti
 * altrove (ObdPollingManager + i piccoli resolver dedicati come GearEstimator).
 */
object PidFormulaEvaluator {

    fun evaluateLinear(bytes: List<Int>, formula: PidFormula.Linear): Float? {
        if (bytes.size < formula.bytes) return null
        var raw = 0
        for (i in 0 until formula.bytes) {
            raw = (raw shl 8) or (bytes[i] and 0xFF)
        }
        return raw * formula.scale + formula.offset
    }
}
