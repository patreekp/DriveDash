package com.patreek.drivedash.core.location

import android.graphics.RectF
import android.location.Location
import android.os.SystemClock
import com.mapbox.geojson.Feature
import com.mapbox.geojson.LineString
import com.mapbox.geojson.MultiLineString
import com.mapbox.geojson.Point
import com.mapbox.mapboxsdk.geometry.LatLng
import com.mapbox.mapboxsdk.maps.MapboxMap
import com.mapbox.mapboxsdk.style.expressions.Expression

/**
 * Aggancia i fix GPS alle strade disegnate sulla mappa ([RoadMatcher]). Le strade si leggono
 * dalle tile già renderizzate attorno all'auto (funziona offline e con qualunque stile basato
 * su OpenMapTiles: minimappa HUD, liberty, dark); con lo stile satellite non ci sono strade
 * vettoriali e il fix passa invariato.
 */
class RoadSnapper {

    private val matcher = RoadMatcher()

    class Result(val location: Location, val street: String?, val snapped: Boolean)

    /** Ultima direzione di marcia nota (anche da fermi). */
    val heading: Float? get() = matcher.currentHeading

    fun snap(map: MapboxMap, location: Location): Result {
        val (roads, named) = runCatching { queryRoads(map, location) }.getOrDefault(EMPTY)
        val fix = RoadFix(
            lat = location.latitude,
            lon = location.longitude,
            speedKmh = if (location.hasSpeed()) location.speed * 3.6f else 0f,
            bearing = if (location.hasBearing()) location.bearing else null,
            accuracyM = if (location.hasAccuracy()) location.accuracy else null,
            timeMs = SystemClock.elapsedRealtime(),
        )
        val match = matcher.match(fix, roads, named)
        val out = Location(location).apply {
            latitude = match.lat
            longitude = match.lon
            match.bearing?.let { bearing = it }
        }
        return Result(out, match.street, match.snapped)
    }

    private fun queryRoads(map: MapboxMap, location: Location): Pair<List<RoadLine>, List<RoadLine>> {
        val center = map.projection.toScreenLocation(LatLng(location.latitude, location.longitude))
        val metersPerPixel = map.projection.getMetersPerPixelAtLatitude(location.latitude)
        if (metersPerPixel <= 0.0) return EMPTY
        val half = (QUERY_RADIUS_M / metersPerPixel).toFloat().coerceIn(MIN_HALF_PX, MAX_HALF_PX)
        val rect = RectF(center.x - half, center.y - half, center.x + half, center.y + half)
        val features = map.queryRenderedFeatures(rect, LINES_WITH_CLASS)

        val roads = ArrayList<RoadLine>()
        val named = ArrayList<RoadLine>()
        for (feature in features) {
            val roadClass = feature.stringProperty("class") ?: continue
            if (roadClass !in ROAD_CLASSES) continue // fiumi, ferrovie, sentieri, confini...
            val name = feature.stringProperty("name")?.takeIf { it.isNotBlank() }
            val oneway = feature.numberProperty("oneway")
            for (points in feature.lines()) {
                val line = RoadLine(points, name, oneway)
                // transportation (senza nome, con senso unico) per agganciare la posizione,
                // transportation_name (con nome) per il nome della via.
                if (name == null) roads.add(line) else named.add(line)
            }
        }
        // Stili senza layer "transportation" disegnati come linee: si aggancia ai tratti con nome.
        return Pair(roads.ifEmpty { named }, named)
    }

    private fun Feature.stringProperty(key: String): String? =
        runCatching { if (hasNonNullValueForProperty(key)) getStringProperty(key) else null }.getOrNull()

    private fun Feature.numberProperty(key: String): Int =
        runCatching { if (hasNonNullValueForProperty(key)) getNumberProperty(key).toInt() else 0 }.getOrDefault(0)

    private fun Feature.lines(): List<List<GeoPoint>> = when (val g = geometry()) {
        is LineString -> listOf(g.coordinates().toGeo())
        is MultiLineString -> g.coordinates().map { it.toGeo() }
        else -> emptyList()
    }

    private fun List<Point>.toGeo() = map { GeoPoint(it.latitude(), it.longitude()) }

    private companion object {
        val EMPTY = Pair(emptyList<RoadLine>(), emptyList<RoadLine>())
        const val QUERY_RADIUS_M = 55.0
        const val MIN_HALF_PX = 20f
        const val MAX_HALF_PX = 400f
        // Classi OpenMapTiles percorribili in auto.
        val ROAD_CLASSES = setOf(
            "motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service",
            "motorway_link", "trunk_link", "primary_link", "secondary_link", "tertiary_link",
            "residential", "unclassified", "living_street",
        )
        val LINES_WITH_CLASS: Expression = Expression.all(
            Expression.has("class"),
            Expression.any(
                Expression.eq(Expression.geometryType(), Expression.literal("LineString")),
                Expression.eq(Expression.geometryType(), Expression.literal("MultiLineString")),
            ),
        )
    }
}
