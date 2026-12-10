package com.patreek.drivedash.core.location

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos

class RoadMatcherTest {

    private val lat0 = 45.0
    private val lon0 = 9.0

    /** Punto a [east] metri a est e [north] metri a nord dell'origine. */
    private fun at(east: Double, north: Double) = GeoPoint(
        lat0 + north / 110_540.0,
        lon0 + east / (111_320.0 * cos(Math.toRadians(lat0))),
    )

    private fun northOf(p: GeoPoint) = (p.lat - lat0) * 110_540.0
    private fun eastOf(p: GeoPoint) = (p.lon - lon0) * 111_320.0 * cos(Math.toRadians(lat0))

    private fun fix(east: Double, north: Double, kmh: Float, bearing: Float?, t: Long, accuracy: Float = 15f): RoadFix {
        val p = at(east, north)
        return RoadFix(p.lat, p.lon, kmh, bearing, accuracy, t)
    }

    // Incrocio: Via Est-Ovest lungo y=0, Via Nord-Sud lungo x=0.
    private val viaEstOvest = RoadLine(listOf(at(-300.0, 0.0), at(300.0, 0.0)), "Via Est-Ovest")
    private val viaNordSud = RoadLine(listOf(at(0.0, -300.0), at(0.0, 300.0)), "Via Nord-Sud")
    private val crossing = listOf(viaEstOvest, viaNordSud)

    @Test fun fuori_strada_viene_riportato_sulla_strada() {
        val m = RoadMatcher().match(fix(50.0, 15.0, 50f, 90f, 0), listOf(viaEstOvest))
        assertTrue(m.snapped)
        assertEquals(0.0, northOf(GeoPoint(m.lat, m.lon)), 0.5)
        assertEquals(50.0, eastOf(GeoPoint(m.lat, m.lon)), 0.5)
        assertEquals(90f, m.bearing!!, 0.5f)
        assertEquals("Via Est-Ovest", m.street)
    }

    @Test fun all_incrocio_vince_la_via_nella_direzione_di_marcia() {
        // Più vicini alla perpendicolare (2 m) che a quella percorsa (8 m), ma si va verso est.
        val m = RoadMatcher().match(fix(2.0, 8.0, 40f, 90f, 0), crossing)
        assertEquals("Via Est-Ovest", m.street)
        assertEquals(0.0, northOf(GeoPoint(m.lat, m.lon)), 0.5)
    }

    @Test fun da_fermi_al_semaforo_tiene_la_direzione_in_memoria() {
        val matcher = RoadMatcher()
        var t = 0L
        for (east in listOf(-60.0, -45.0, -30.0)) {
            matcher.match(fix(east, 3.0, 45f, 90f, t), crossing)
            t += 1000
        }
        // Fermi all'incrocio, senza bearing GPS e con il fix che deriva verso la perpendicolare.
        val m = matcher.match(fix(1.5, 6.0, 0f, null, t), crossing)
        assertEquals("Via Est-Ovest", m.street)
        assertEquals(90f, m.bearing!!, 0.5f)
    }

    @Test fun svolta_vera_cambia_via() {
        val matcher = RoadMatcher()
        matcher.match(fix(-20.0, 2.0, 30f, 90f, 0), crossing)
        val m = matcher.match(fix(2.0, 25.0, 30f, 5f, 1000), crossing)
        assertEquals("Via Nord-Sud", m.street)
    }

    @Test fun senso_unico_contromano_scartato() {
        // Carreggiate separate a 10 m: nord verso ovest, sud verso est (entrambe a senso unico).
        val versoOvest = RoadLine(listOf(at(300.0, 10.0), at(-300.0, 10.0)), "Viale", oneway = 1)
        val versoEst = RoadLine(listOf(at(-300.0, 0.0), at(300.0, 0.0)), "Viale", oneway = 1)
        // Il fix è più vicino alla carreggiata verso ovest, ma andiamo verso est.
        val m = RoadMatcher().match(fix(0.0, 8.0, 60f, 90f, 0), listOf(versoOvest, versoEst))
        assertEquals(0.0, northOf(GeoPoint(m.lat, m.lon)), 0.5)
    }

    @Test fun lontano_dalle_strade_resta_il_fix_grezzo() {
        val m = RoadMatcher().match(fix(50.0, 120.0, 50f, 90f, 0), listOf(viaEstOvest))
        assertFalse(m.snapped)
        assertEquals(120.0, northOf(GeoPoint(m.lat, m.lon)), 0.5)
    }

    @Test fun direzione_dallo_spostamento_se_manca_il_bearing() {
        val matcher = RoadMatcher()
        matcher.match(fix(0.0, -100.0, 20f, null, 0), crossing)
        matcher.match(fix(0.0, -80.0, 20f, null, 1000), crossing)
        assertEquals(0f, matcher.currentHeading!!, 1f)
    }
}
