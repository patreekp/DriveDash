package com.patreek.drivedash.core.location

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sqrt

data class GeoPoint(val lat: Double, val lon: Double)

/** Tratto di strada letto dalle tile. [oneway]: 1 nel verso del disegno, -1 al contrario, 0 doppio senso. */
class RoadLine(val points: List<GeoPoint>, val name: String? = null, val oneway: Int = 0)

data class RoadFix(
    val lat: Double,
    val lon: Double,
    val speedKmh: Float,
    /** Bearing GPS in gradi, null se il fix non lo ha. */
    val bearing: Float?,
    val accuracyM: Float?,
    val timeMs: Long,
)

data class RoadMatch(
    val lat: Double,
    val lon: Double,
    /** Direzione di marcia: quella della strada se agganciata, altrimenti l'ultima nota. */
    val bearing: Float?,
    val snapped: Boolean,
    /** Nome della strada percorsa, null se non riconosciuta (il chiamante tiene il precedente). */
    val street: String?,
)

/**
 * Map matching leggero per un GPS poco preciso, senza Android (testato in RoadMatcherTest).
 *
 * Ogni segmento di strada vicino riceve un costo = (distanza / σd)² + (differenza di direzione / σh)²:
 * - la direzione di marcia è tenuta in memoria (bearing GPS sopra [HEADING_MIN_KMH], altrimenti
 *   dallo spostamento; da fermi resta l'ultima), così agli incroci la via perpendicolare perde;
 * - le strade a senso unico percorse contromano sono scartate;
 * - la strada su cui eravamo un attimo fa costa meno (niente salti su una parallela vicina).
 * La posizione viene proiettata sulla strada migliore; il nome viene dalla via con nome più
 * coerente con quella posizione e direzione.
 */
class RoadMatcher {

    private var heading: Double? = null
    private var headingAnchor: GeoPoint? = null
    private var lastSnap: GeoPoint? = null
    private var lastSnapAtMs = 0L
    private var lastStreet: String? = null

    /** Ultima direzione di marcia nota, anche da fermi. */
    val currentHeading: Float? get() = heading?.toFloat()

    fun match(fix: RoadFix, roads: List<RoadLine>, namedRoads: List<RoadLine> = roads): RoadMatch {
        val raw = GeoPoint(fix.lat, fix.lon)
        updateHeading(fix, raw)

        val sigmaD = (fix.accuracyM?.toDouble() ?: DEFAULT_SIGMA_D).coerceIn(MIN_SIGMA_D, MAX_SIGMA_D)
        val maxSnap = (sigmaD * 2.5).coerceIn(MIN_SNAP_M, MAX_SNAP_M)
        val recentSnap = lastSnap?.takeIf { fix.timeMs - lastSnapAtMs <= CONTINUITY_MS }

        val best = bestSegment(raw, roads, maxSnap, sigmaD, MAX_HEADING_DIFF_SNAP, recentSnap)
        val position: GeoPoint
        val bearing: Double?
        if (best != null) {
            position = best.point
            bearing = best.direction
            lastSnap = position
            lastSnapAtMs = fix.timeMs
        } else {
            position = raw
            bearing = heading
        }

        // Il nome si cerca attorno al punto agganciato: le geometrie con nome ricalcano la strada.
        val named = bestSegment(
            position, namedRoads.filter { !it.name.isNullOrBlank() },
            if (best != null) NAME_MAX_M_SNAPPED else maxSnap, sigmaD, MAX_HEADING_DIFF_NAME, null,
            preferName = lastStreet,
        )
        val street = named?.line?.name
        if (street != null) lastStreet = street

        return RoadMatch(position.lat, position.lon, bearing?.toFloat(), best != null, street)
    }

    private fun updateHeading(fix: RoadFix, raw: GeoPoint) {
        if (fix.bearing != null && fix.speedKmh >= HEADING_MIN_KMH) {
            heading = fix.bearing.toDouble().normalized()
            headingAnchor = raw
            return
        }
        val anchor = headingAnchor
        if (anchor == null) {
            headingAnchor = raw
            return
        }
        if (fix.speedKmh >= MOVING_MIN_KMH) {
            val (x, y) = project(anchor, raw)
            if (hypot(x, y) >= HEADING_FROM_MOVE_M) {
                heading = Math.toDegrees(atan2(x, y)).normalized()
                headingAnchor = raw
            }
        }
    }

    private class Candidate(val line: RoadLine, val point: GeoPoint, val direction: Double, val cost: Double)

    private fun bestSegment(
        origin: GeoPoint,
        lines: List<RoadLine>,
        maxDistance: Double,
        sigmaD: Double,
        maxHeadingDiff: Double,
        continuityPoint: GeoPoint?,
        preferName: String? = null,
    ): Candidate? {
        val h = heading
        var best: Candidate? = null
        for (line in lines) {
            for (i in 0 until line.points.size - 1) {
                val (ax, ay) = project(origin, line.points[i])
                val (bx, by) = project(origin, line.points[i + 1])
                val dx = bx - ax
                val dy = by - ay
                val len2 = dx * dx + dy * dy
                if (len2 < MIN_SEGMENT_M2) continue
                val t = (-(ax * dx + ay * dy) / len2).coerceIn(0.0, 1.0)
                val qx = ax + t * dx
                val qy = ay + t * dy
                val distance = hypot(qx, qy)
                if (distance > maxDistance) continue

                val forward = Math.toDegrees(atan2(dx, dy)).normalized()
                val direction: Double
                val headingDiff: Double
                if (h == null) {
                    direction = forward
                    headingDiff = 0.0
                } else {
                    val diffForward = angleDiff(h, forward)
                    val diffBackward = angleDiff(h, forward + 180)
                    when {
                        line.oneway > 0 -> { direction = forward; headingDiff = diffForward }
                        line.oneway < 0 -> { direction = (forward + 180).normalized(); headingDiff = diffBackward }
                        diffForward <= diffBackward -> { direction = forward; headingDiff = diffForward }
                        else -> { direction = (forward + 180).normalized(); headingDiff = diffBackward }
                    }
                    if (headingDiff > maxHeadingDiff) continue // perpendicolare o contromano
                }

                var cost = (distance / sigmaD).let { it * it } + (headingDiff / SIGMA_HEADING).let { it * it }
                if (continuityPoint != null) {
                    // Stessa strada di prima: il punto agganciato precedente sta sulla retta del segmento.
                    val (cx, cy) = project(origin, continuityPoint)
                    val offLine = abs((cx - ax) * dy - (cy - ay) * dx) / sqrt(len2)
                    if (offLine <= CONTINUITY_M) cost *= CONTINUITY_FACTOR
                }
                if (preferName != null && line.name == preferName) cost *= CONTINUITY_FACTOR

                if (best == null || cost < best.cost) {
                    best = Candidate(line, unproject(origin, qx, qy), direction, cost)
                }
            }
        }
        return best
    }

    private companion object {
        const val HEADING_MIN_KMH = 5f
        const val MOVING_MIN_KMH = 3f
        const val HEADING_FROM_MOVE_M = 12.0
        const val DEFAULT_SIGMA_D = 12.0
        const val MIN_SIGMA_D = 6.0
        const val MAX_SIGMA_D = 25.0
        const val MIN_SNAP_M = 20.0
        const val MAX_SNAP_M = 45.0
        const val NAME_MAX_M_SNAPPED = 12.0
        const val SIGMA_HEADING = 25.0
        const val MAX_HEADING_DIFF_SNAP = 60.0
        const val MAX_HEADING_DIFF_NAME = 45.0
        const val CONTINUITY_MS = 3000L
        const val CONTINUITY_M = 4.0
        const val CONTINUITY_FACTOR = 0.5
        const val MIN_SEGMENT_M2 = 0.25
        const val M_PER_DEG_LAT = 110_540.0
        const val M_PER_DEG_LON = 111_320.0

        fun Double.normalized(): Double = ((this % 360) + 360) % 360

        fun angleDiff(a: Double, b: Double): Double {
            val d = abs((a - b).normalized())
            return if (d > 180) 360 - d else d
        }

        /** Metri est/nord di [p] rispetto a [origin] (piano locale, ok entro qualche km). */
        fun project(origin: GeoPoint, p: GeoPoint): Pair<Double, Double> = Pair(
            (p.lon - origin.lon) * M_PER_DEG_LON * cos(Math.toRadians(origin.lat)),
            (p.lat - origin.lat) * M_PER_DEG_LAT,
        )

        fun unproject(origin: GeoPoint, x: Double, y: Double) = GeoPoint(
            origin.lat + y / M_PER_DEG_LAT,
            origin.lon + x / (M_PER_DEG_LON * cos(Math.toRadians(origin.lat))),
        )
    }
}
