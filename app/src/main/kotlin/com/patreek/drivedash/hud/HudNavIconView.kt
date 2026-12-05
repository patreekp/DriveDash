package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

// Colori campionati dal riferimento.
private val DISC = Color.parseColor("#99474946")
private val ARROW = Color.parseColor("#A9ACAE")
private val ARROW_EDGE = Color.parseColor("#55303030")
private val FIGURE = Color.parseColor("#F28C24")

/**
 * Icona sotto il riquadro brano, come nel gioco: disco grigio scuro traslucido, quattro frecce
 * grigie appena fuori dal disco e al centro la figura arancione "a omino": quattro braccia
 * sottili a X che terminano in estremità tonde più grosse (a "ossicino") e la testa staccata
 * sopra l'incrocio. Forme morbide, senza contorno.
 */
class HudNavIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = ARROW_EDGE
    }
    private val arrow = Path()
    private val limb = Path()

    override fun onDraw(canvas: Canvas) {
        val size = minOf(width, height).toFloat()
        val c = size / 2f

        fill.color = DISC
        canvas.drawCircle(c, c, size * 0.33f, fill)

        // Frecce triangolari ai quattro punti cardinali, fuori dal disco.
        val tip = size * 0.49f
        val base = size * 0.39f
        val half = size * 0.075f
        edge.strokeWidth = size * 0.012f
        for (i in 0 until 4) {
            canvas.save()
            canvas.rotate(i * 90f, c, c)
            arrow.reset()
            arrow.moveTo(c, c - tip)
            arrow.lineTo(c + half, c - base)
            arrow.lineTo(c - half, c - base)
            arrow.close()
            fill.color = ARROW
            canvas.drawPath(arrow, fill)
            canvas.drawPath(arrow, edge)
            canvas.restore()
        }

        // Figura: braccia leggermente incurvate verso l'interno, più sottili a metà e allargate
        // verso le estremità, che finiscono in una "pallina".
        fill.color = FIGURE
        val reach = size * 0.2f
        val endRadius = size * 0.062f
        val neck = size * 0.026f
        val hub = size * 0.05f
        for (i in 0 until 4) {
            canvas.save()
            canvas.rotate(45f + i * 90f, c, c)
            // Braccio lungo l'asse -y (dal centro verso l'alto), poi ruotato.
            val endY = c - reach * 1.414f
            limb.reset()
            limb.moveTo(c - hub, c)
            limb.quadTo(c - neck, (c + endY) / 2f, c - endRadius * 0.8f, endY)
            limb.lineTo(c + endRadius * 0.8f, endY)
            limb.quadTo(c + neck, (c + endY) / 2f, c + hub, c)
            limb.close()
            canvas.drawPath(limb, fill)
            canvas.drawCircle(c, endY, endRadius, fill)
            canvas.restore()
        }
        canvas.drawCircle(c, c, hub, fill)
        // Testa: pallino staccato sopra l'incrocio, tra le due braccia alte.
        canvas.drawCircle(c, c - reach * 0.95f, size * 0.058f, fill)
    }
}
