package com.patreek.drivedash.obd.layout

import android.content.Context
import org.json.JSONObject

data class FieldRect(val x: Float, val y: Float, val w: Float, val h: Float)

data class DashboardLayout(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val fields: Map<String, FieldRect>
)

/**
 * Carica assets/obd_dashboard_layout.json — generato dall'editor visuale (Artifact "Dash
 * Layout Editor"): posizioni percentuali dei campi sopra l'immagine di sfondo, data-driven
 * così come la tabella PID, nessuna modifica di codice necessaria quando l'utente ridisegna
 * il layout.
 */
object ObdDashboardLayoutConfig {

    fun load(context: Context): DashboardLayout {
        val json = context.assets.open("obd_dashboard_layout.json").bufferedReader().use { it.readText() }
        val root = JSONObject(json)
        val fieldsJson = root.getJSONObject("fields")
        val fields = mutableMapOf<String, FieldRect>()
        fieldsJson.keys().forEach { id ->
            val f = fieldsJson.getJSONObject(id)
            fields[id] = FieldRect(
                x = f.getDouble("x").toFloat(),
                y = f.getDouble("y").toFloat(),
                w = f.getDouble("w").toFloat(),
                h = f.getDouble("h").toFloat()
            )
        }
        return DashboardLayout(
            canvasWidth = root.getInt("canvasWidth"),
            canvasHeight = root.getInt("canvasHeight"),
            fields = fields
        )
    }
}
