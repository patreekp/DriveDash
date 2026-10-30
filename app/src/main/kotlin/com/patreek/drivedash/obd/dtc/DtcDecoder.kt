package com.patreek.drivedash.obd.dtc

private val LETTERS = charArrayOf('P', 'C', 'B', 'U')
private const val HEX_DIGITS = "0123456789ABCDEF"

/** Decodifica le coppie di byte di una risposta mode 03 in codici DTC standard (es. "P0301"). */
object DtcDecoder {

    fun decode(dataBytes: List<Int>): List<String> {
        val codes = mutableListOf<String>()
        var i = 0
        while (i + 1 < dataBytes.size) {
            val high = dataBytes[i]
            val low = dataBytes[i + 1]
            i += 2
            if (high == 0 && low == 0) continue

            val letter = LETTERS[(high shr 6) and 0b11]
            val firstDigit = (high shr 4) and 0b11
            val secondDigit = high and 0b1111
            val thirdDigit = (low shr 4) and 0b1111
            val fourthDigit = low and 0b1111

            codes += buildString {
                append(letter)
                append(firstDigit)
                append(HEX_DIGITS[secondDigit])
                append(HEX_DIGITS[thirdDigit])
                append(HEX_DIGITS[fourthDigit])
            }
        }
        return codes
    }
}
