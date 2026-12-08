package com.patreek.drivedash.obd.layout

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.core.content.res.ResourcesCompat
import com.patreek.drivedash.R

/**
 * Disegna le cornici dei campi della dash OBD con le etichette incastrate nel lato superiore,
 * a partire da [DashboardLayout] (stesso stile, al pixel, dei vecchi sfondi PNG che le avevano
 * "stampate" sopra). Va messa a tutta dimensione sul canvas, sotto i testi dei valori.
 */
class DashFramesView(context: Context, private val layout: DashboardLayout) : View(context) {

    var color: Int = 0
        set(value) {
            field = value
            stroke.color = value
            text.color = value
            invalidate()
        }

    /** Etichette che sostituiscono quelle del JSON (boxId -> testo), es. dopo un cambio di
     * valore nell'editor. "" = cornice chiusa, senza etichetta. */
    var labelOverrides: Map<String, String> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    private val stroke = Paint().apply { style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = ResourcesCompat.getFont(context, R.font.montserrat_medium)
    }
    private val bounds = Rect()

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val s = layout.frameStroke / 100f * h

        layout.frames.forEach { (id, frame) ->
            val label = labelOverrides[id] ?: frame.label
            val left = frame.rect.x / 100f * w
            val top = frame.rect.y / 100f * h
            val right = left + frame.rect.w / 100f * w
            val bottom = top + frame.rect.h / 100f * h

            // Etichetta: larghezza reale del testo (inchiostro) + margine proporzionale al font.
            val size = frame.labelSize / 100f * h
            text.textSize = size
            text.getTextBounds(label, 0, label.length, bounds)
            val center = left + (right - left) * frame.labelAnchor
            val half = bounds.width() / 2f
            val pad = size * LABEL_PAD_RATIO
            val gapLeft = if (label.isEmpty()) right else center - half - pad
            val gapRight = if (label.isEmpty()) right else center + half + pad

            // Lati come rettangoli pieni (stessa resa a scatti di pixel dei PNG originali).
            canvas.drawRect(left, top, left + s, bottom, stroke)
            canvas.drawRect(right - s, top, right, bottom, stroke)
            canvas.drawRect(left, bottom - s, right, bottom, stroke)
            canvas.drawRect(left, top, gapLeft, top + s, stroke)
            canvas.drawRect(gapRight, top, right, top + s, stroke)

            if (label.isNotEmpty()) {
                val baseline = top + s / 2f + frame.labelBaseline * size
                canvas.drawText(label, center - half - bounds.left, baseline, text)
            }
        }
    }

    private companion object {
        const val LABEL_PAD_RATIO = 0.27f
    }
}
