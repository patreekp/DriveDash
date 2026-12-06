package com.patreek.drivedash.obd.layout

import android.content.Context
import org.json.JSONObject

/** Rettangolo in percentuale del canvas (x/w sulla larghezza, y/h sull'altezza). */
data class FieldRect(val x: Float, val y: Float, val w: Float, val h: Float)

/**
 * Cornice disegnata attorno a un campo: rettangolo bianco/nero con l'etichetta "incastrata"
 * nel lato superiore (il bordo si interrompe attorno al testo).
 *
 * @param labelSize altezza del font in % dell'altezza del canvas
 * @param labelBaseline baseline del testo sotto il centro del bordo superiore, in frazioni
 *   della dimensione del font (il testo "siede" a cavallo della linea)
 * @param labelAnchor centro orizzontale dell'etichetta in frazione della larghezza cornice
 */
data class FieldFrame(
    val rect: FieldRect,
    val label: String,
    val labelSize: Float,
    val labelBaseline: Float,
    val labelAnchor: Float
)

data class DashboardLayout(
    val canvasWidth: Int,
    val canvasHeight: Int,
    /** Area del valore di ogni campo (dove sta il testo del dato). */
    val fields: Map<String, FieldRect>,
    val frames: Map<String, FieldFrame>,
    /** Spessore delle cornici in % dell'altezza del canvas. */
    val frameStroke: Float,
    /** Area del logo "Powered by" della marca, se presente. */
    val logo: FieldRect?
)

/**
 * Carica assets/obd_dashboard_layout.json: posizioni percentuali dei campi, delle cornici con
 * le loro etichette e del logo. Tutto quello che si vede sulla dash (tranne lo sfondo a tinta
 * unita) è descritto qui e disegnato dall'app: è la base per l'editor del layout.
 */
object ObdDashboardLayoutConfig {

    fun load(context: Context): DashboardLayout {
        val json = context.assets.open("obd_dashboard_layout.json").bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        val fieldsJson = root.getJSONObject("fields")
        val fields = mutableMapOf<String, FieldRect>()
        val frames = mutableMapOf<String, FieldFrame>()
        fieldsJson.keys().forEach { id ->
            val f = fieldsJson.getJSONObject(id)
            fields[id] = f.toRect()
            val frame = f.optJSONObject("frame") ?: return@forEach
            frames[id] = FieldFrame(
                rect = frame.toRect(),
                label = f.optString("label"),
                labelSize = f.optDouble("labelSize", 3.0).toFloat(),
                labelBaseline = f.optDouble("labelBaseline", 0.3).toFloat(),
                labelAnchor = f.optDouble("labelAnchor", 0.5).toFloat()
            )
        }
        return DashboardLayout(
            canvasWidth = root.getInt("canvasWidth"),
            canvasHeight = root.getInt("canvasHeight"),
            fields = fields,
            frames = frames,
            frameStroke = root.optDouble("frameStroke", 0.67).toFloat(),
            logo = root.optJSONObject("logo")?.toRect()
        )
    }

    private fun JSONObject.toRect() = FieldRect(
        x = getDouble("x").toFloat(),
        y = getDouble("y").toFloat(),
        w = getDouble("w").toFloat(),
        h = getDouble("h").toFloat()
    )
}
