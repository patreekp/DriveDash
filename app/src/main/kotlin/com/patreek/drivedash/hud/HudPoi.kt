package com.patreek.drivedash.hud

import android.graphics.Color
import android.location.Location
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

/**
 * Punti di interesse della minimappa, come i pallini colorati del gioco. Dentro il cerchio li
 * disegna lo stile della mappa (layer "poi-dots" in assets/hud_minimap_style.json: colori
 * IDENTICI a [colorFor], tenerli allineati); quelli vicini ma fuori dal cerchio vengono
 * "agganciati" sull'anello nella loro direzione, calcolati qui.
 */
object HudPoi {

    /** Oltre questa distanza un punto non compare nemmeno sul bordo. */
    const val EDGE_RADIUS_M = 200f

    /** Massimo di pallini sul bordo (i più vicini): in città sarebbero troppi. */
    const val MAX_EDGE_DOTS = 3

    /** Tutti i punti tranne le fermate bus, che in città riempirebbero la mappa. */
    private val EXCLUDED = setOf("bus")
    private val FOOD = setOf("cafe", "fast_food", "restaurant", "bar", "beer", "ice_cream", "food", "bakery")
    private val EMERGENCY = setOf("police", "hospital", "fire_station", "pharmacy", "doctors", "dentist", "veterinary")

    private val FUEL_COLOR = Color.parseColor("#C9C22A")
    private val PARKING_COLOR = Color.parseColor("#3A7FD8")
    private val FOOD_COLOR = Color.parseColor("#6CCFD8")
    private val EMERGENCY_COLOR = Color.parseColor("#D8283A")
    private val OTHER_COLOR = Color.parseColor("#2DB52D")

    fun isShown(poiClass: String): Boolean = poiClass !in EXCLUDED

    fun colorFor(poiClass: String): Int = when (poiClass) {
        "fuel" -> FUEL_COLOR
        "parking" -> PARKING_COLOR
        in FOOD -> FOOD_COLOR
        in EMERGENCY -> EMERGENCY_COLOR
        else -> OTHER_COLOR
    }

    data class Poi(val latitude: Double, val longitude: Double, val color: Int)

    /** Pallino da disegnare sull'anello: angolo in gradi rispetto all'alto dello schermo. */
    data class EdgeDot(val screenAngleDeg: Float, val color: Int)

    /**
     * Metri coperti da un pixel fisico: tile MapLibre da 512 unità logiche per lato a zoom 0,
     * unità logiche = dp.
     */
    fun metersPerPixel(latitude: Double, zoom: Double, density: Float): Double =
        40_075_016.686 * cos(latitude * PI / 180.0) / (512.0 * 2.0.pow(zoom)) / density

    /**
     * Punti tra il bordo del cerchio visibile ([visibleRadiusM]) e [EDGE_RADIUS_M]; quelli
     * dentro il cerchio li mostra già la mappa. [mapBearing]: rotazione della mappa
     * heading-up (0 = Nord in alto). Solo i [MAX_EDGE_DOTS] più vicini.
     */
    fun edgeDots(
        pois: List<Poi>, latitude: Double, longitude: Double,
        mapBearing: Double, visibleRadiusM: Double
    ): List<EdgeDot> {
        val result = FloatArray(2)
        return pois.mapNotNull { poi ->
            Location.distanceBetween(latitude, longitude, poi.latitude, poi.longitude, result)
            val distance = result[0]
            if (distance <= visibleRadiusM || distance > EDGE_RADIUS_M) return@mapNotNull null
            distance to EdgeDot(((result[1] - mapBearing).toFloat() + 360f) % 360f, poi.color)
        }.sortedBy { it.first }.take(MAX_EDGE_DOTS).map { it.second }
    }
}
