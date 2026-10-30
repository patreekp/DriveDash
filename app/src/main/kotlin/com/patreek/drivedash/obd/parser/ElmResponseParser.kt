package com.patreek.drivedash.obd.parser

data class ParsedObdResponse(val mode: String, val pidHex: String, val dataBytes: List<Int>)

/**
 * Pulisce e valida una risposta raw ELM327 (es. "41 0C 1A F8") rispetto al PID atteso.
 * Niente dipendenze esterne: solo manipolazione di stringhe/hex.
 */
object ElmResponseParser {

    fun parse(raw: String, expectedMode: String, expectedPidHex: String): ParsedObdResponse? {
        val tokens = raw
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it != ">" }

        if (tokens.size < 2) return null

        val expectedModeEcho = (0x40 + expectedMode.toInt(16)).toString(16).uppercase().padStart(2, '0')
        val modeIndex = tokens.indexOf(expectedModeEcho)
        if (modeIndex < 0 || modeIndex + 1 >= tokens.size) return null
        if (!tokens[modeIndex + 1].equals(expectedPidHex, ignoreCase = true)) return null

        val dataBytes = tokens.drop(modeIndex + 2)
            .mapNotNull { token -> token.toIntOrNull(16) }

        if (dataBytes.isEmpty()) return null
        return ParsedObdResponse(expectedModeEcho, expectedPidHex, dataBytes)
    }
}
