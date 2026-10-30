package com.patreek.drivedash.obd.gear

import com.patreek.drivedash.obd.polling.ObdValue

/**
 * Non esiste un PID OBD-II standard per la marcia innestata: questa è una STIMA euristica
 * (non il vero rapporto di trasmissione), replicata dalla formula del mockup di riferimento
 * dell'utente (con il typo "amd"->"and" corretto):
 *   rpm < 1000        -> "N"
 *   altrimenti, ratio = speed * 2000 / (rpm + 1):
 *     ratio < 15 -> 1, < 27 -> 2, < 40 -> 3, < 55 -> 4, < 70 -> 5, altrimenti 6
 */
object GearEstimator {
    const val COMPUTED_ID = "gear_estimate"

    fun estimate(speedKmh: Float?, rpm: Float?): ObdValue.Text {
        if (speedKmh == null || rpm == null) return ObdValue.Text("--")
        if (rpm < 1000f) return ObdValue.Text("N")

        val ratio = speedKmh * 2000f / (rpm + 1f)
        val gear = when {
            ratio < 15f -> "1"
            ratio < 27f -> "2"
            ratio < 40f -> "3"
            ratio < 55f -> "4"
            ratio < 70f -> "5"
            else -> "6"
        }
        return ObdValue.Text(gear)
    }
}
