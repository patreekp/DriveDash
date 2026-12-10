package com.patreek.drivedash.obd.gear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GearEstimatorTest {

    private val ratios = GearEstimator.TT_8J_S_TRONIC_KMH_PER_KRPM

    /** Giri esatti per la marcia [gear] (1..6) alla velocità data, con un fattore (es. gomme). */
    private fun rpmFor(gear: Int, kmh: Float, factor: Float = 1f) = kmh * 1000f / (ratios[gear - 1] * factor)

    private class MemoryStore(var saved: FloatArray? = null) : GearCalibrationStore {
        override fun load() = saved
        override fun save(kmhPerKrpm: FloatArray) { saved = kmhPerKrpm.copyOf() }
    }

    @Test fun ogni_marcia_riconosciuta() {
        for (gear in 1..6) {
            val estimator = GearEstimator()
            val kmh = ratios[gear - 1] * 2.5f // 2500 giri
            assertEquals("marcia $gear", gear.toString(), estimator.update(kmh, rpmFor(gear, kmh), 0).value)
        }
    }

    @Test fun valori_reali_del_tt() {
        // Numeri assoluti, non derivati dalla tabella: con i rapporti della Golf GTI la 4ª
        // dava "-" e la 5ª "4". 4ª a 70 km/h ≈ 2620 giri, 5ª a 90 ≈ 2520, 6ª a 130 ≈ 3070.
        assertEquals("4", GearEstimator().update(70f, 2620f, 0).value)
        assertEquals("5", GearEstimator().update(90f, 2520f, 0).value)
        assertEquals("6", GearEstimator().update(130f, 3070f, 0).value)
    }

    @Test fun sport_regimi_alti_stessa_marcia() {
        // In S la stessa marcia a 5500 giri invece che 2000: il rapporto non cambia.
        val estimator = GearEstimator()
        var t = 0L
        for (rpm in listOf(2000f, 3500f, 5500f, 6200f)) {
            val kmh = ratios[2] * rpm / 1000f
            assertEquals("3", estimator.update(kmh, rpm, t).value)
            t += 300
        }
    }

    @Test fun fermo_e_folle() {
        val estimator = GearEstimator()
        assertEquals("N", estimator.update(0f, 800f, 0).value)
        assertEquals("-", estimator.update(null, 800f, 0).value)
    }

    @Test fun durante_la_cambiata_resta_la_marcia_precedente() {
        val estimator = GearEstimator()
        assertEquals("2", estimator.update(40f, rpmFor(2, 40f), 0).value)
        // Campione a metà tra 2ª e 3ª (frizioni in scambio): nessuna marcia vicina.
        val between = 40f * 1000f / kotlin.math.sqrt(ratios[1] * ratios[2])
        assertEquals("2", estimator.update(40f, between, 200).value)
        assertEquals("3", estimator.update(41f, rpmFor(3, 41f), 400).value)
    }

    @Test fun senza_riconoscimento_per_troppo_tempo_trattino() {
        val estimator = GearEstimator()
        estimator.update(40f, rpmFor(2, 40f), 0)
        val between = 40f * 1000f / kotlin.math.sqrt(ratios[1] * ratios[2])
        assertEquals("-", estimator.update(40f, between, 5000).value)
    }

    @Test fun gomme_diverse_del_4_percento_si_tarano() {
        val store = MemoryStore()
        val estimator = GearEstimator(store = store)
        var t = 0L
        repeat(400) {
            val kmh = 60f
            estimator.update(kmh, rpmFor(4, kmh, factor = 1.04f), t)
            t += 250
        }
        val learned = estimator.kmhPerKrpm[3]
        assertTrue("imparato $learned", learned > ratios[3] * 1.03f && learned < ratios[3] * 1.05f)
        estimator.flush()
        assertEquals(learned, store.saved!![3], 0.01f)
        // Una nuova istanza riparte dalla taratura salvata.
        assertEquals(learned, GearEstimator(store = store).kmhPerKrpm[3], 0.01f)
    }

    @Test fun taratura_limitata_al_10_percento() {
        val store = MemoryStore(floatArrayOf(1f, 1f, 1f, 1f, 1f, 100f))
        val loaded = GearEstimator(store = store).kmhPerKrpm
        assertEquals(ratios[0] * 0.909f, loaded[0], 0.05f)
        assertEquals(ratios[5] * 1.10f, loaded[5], 0.05f)
    }

    @Test fun senza_store_non_salva_nulla() {
        val estimator = GearEstimator()
        repeat(300) { estimator.update(60f, rpmFor(4, 60f), it * 250L) }
        estimator.flush() // senza store: non deve fare nulla né andare in errore
        assertEquals("4", estimator.current.value)
    }
}
