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

    val CLASSES = setOf("fuel", "car", "parking", "cafe", "fast_food", "restaurant", "police")

    fun colorFor(poiClass: String): Int = when (poiClass) {
        "fuel" -> Color.parseColor("#C9C22A")
        "car" -> Color.parseColor("#2DB52D")
        "parking" -> Color.parseColor("#3A7FD8")
        "police" -> Color.parseColor("#D8283A")
        else -> Color.parseColor("#6CCFD8")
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
     * heading-up (0 = Nord in alto).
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
            EdgeDot(((result[1] - mapBearing).toFloat() + 360f) % 360f, poi.color)
        }
    }
}
