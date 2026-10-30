package com.patreek.drivedash.core.theme

import java.util.Calendar
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Calcolo locale di alba/tramonto — algoritmo standard "Sunrise equation" (Almanac for
 * Computers, 1990), pura matematica: nessuna rete, nessuna API esterna, nessuna dipendenza da
 * internet. Validato numericamente contro dati pubblici noti (equatore all'equinozio ≈
 * 06:00/18:00, New York al solstizio d'inverno ≈ 07:16/16:32 EST) prima dell'integrazione.
 */
object SunriseSunsetCalculator {

    private const val ZENITH_OFFICIAL = 90.833 // alba/tramonto "ufficiali" (include rifrazione atmosferica)

    /** True se, nell'istante [calendar] (ora/fuso del device), il sole è sotto l'orizzonte
     * nella posizione [latitude]/[longitude]. */
    fun isNight(latitude: Double, longitude: Double, calendar: Calendar = Calendar.getInstance()): Boolean {
        val sunriseMinutes = sunEventMinutes(latitude, longitude, calendar, isSunrise = true)
        val sunsetMinutes = sunEventMinutes(latitude, longitude, calendar, isSunrise = false)
        if (sunriseMinutes == null || sunsetMinutes == null) {
            // Sole che non sorge/non tramonta quel giorno (giorno/notte polare) — non
            // applicabile alle latitudini europee, gestito solo per non crashare altrove.
            return sunriseMinutes == null
        }
        val nowMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        return nowMinutes < sunriseMinutes || nowMinutes > sunsetMinutes
    }

    /** Minuti dalla mezzanotte locale (0-1439) dell'evento richiesto, null se il sole non
     * sorge/tramonta quel giorno a quella latitudine. */
    private fun sunEventMinutes(latitude: Double, longitude: Double, calendar: Calendar, isSunrise: Boolean): Int? {
        val dayOfYear = calendar.get(Calendar.DAY_OF_YEAR)
        val lngHour = longitude / 15.0

        val t = if (isSunrise) dayOfYear + ((6 - lngHour) / 24.0) else dayOfYear + ((18 - lngHour) / 24.0)

        val meanAnomaly = (0.9856 * t) - 3.289

        var trueLongitude = meanAnomaly +
            (1.916 * sinDeg(meanAnomaly)) +
            (0.020 * sinDeg(2 * meanAnomaly)) +
            282.634
        trueLongitude = normalize360(trueLongitude)

        var rightAscension = atanDeg(0.91764 * tanDeg(trueLongitude))
        rightAscension = normalize360(rightAscension)
        val lQuadrant = floor(trueLongitude / 90.0) * 90.0
        val raQuadrant = floor(rightAscension / 90.0) * 90.0
        rightAscension = (rightAscension + (lQuadrant - raQuadrant)) / 15.0

        val sinDec = 0.39782 * sinDeg(trueLongitude)
        val cosDec = cos(asin(sinDec))

        val cosH = (cosDeg(ZENITH_OFFICIAL) - (sinDec * sinDeg(latitude))) / (cosDec * cosDeg(latitude))
        if (cosH > 1.0 || cosH < -1.0) return null

        var hourAngle = if (isSunrise) 360.0 - acosDeg(cosH) else acosDeg(cosH)
        hourAngle /= 15.0

        val localMeanTime = hourAngle + rightAscension - (0.06571 * t) - 6.622

        val utcHours = normalizeHours(localMeanTime - lngHour)
        val timezoneOffsetHours = calendar.timeZone.getOffset(calendar.timeInMillis) / 3_600_000.0
        val localHours = normalizeHours(utcHours + timezoneOffsetHours)

        return (localHours * 60).roundToInt()
    }

    private fun normalize360(value: Double): Double {
        var v = value
        while (v < 0) v += 360.0
        while (v >= 360.0) v -= 360.0
        return v
    }

    private fun normalizeHours(value: Double): Double {
        var v = value
        while (v < 0) v += 24.0
        while (v >= 24.0) v -= 24.0
        return v
    }

    private fun sinDeg(deg: Double) = sin(Math.toRadians(deg))
    private fun cosDeg(deg: Double) = cos(Math.toRadians(deg))
    private fun tanDeg(deg: Double) = tan(Math.toRadians(deg))
    private fun atanDeg(value: Double) = Math.toDegrees(atan(value))
    private fun acosDeg(value: Double) = Math.toDegrees(acos(value))
}
