package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

private val RING = Color.parseColor("#B7B4A8")
private val RING_INNER_EDGE = Color.parseColor("#4A4840")
private val RING_OUTER_EDGE = Color.parseColor("#6E6C62")
private val PLAYER = Color.parseColor("#3CD23C")
private val PLAYER_EDGE = Color.parseColor("#145214")
private val DOT_EDGE = Color.parseColor("#1A1A1A")
private val NO_FIX_TEXT = Color.parseColor("#C9CCC9")

/**
 * Cornice disegnata SOPRA la MapView: maschera circolare (riempie col colore di fondo tutto
 * ciò che sta fuori dal cerchio — la MapView è una SurfaceView, non ritagliabile con un clip,
 * ma le View disegnate sopra la coprono normalmente), anello grigio spesso, triangolo verde
 * del giocatore fisso al centro (mappa "heading-up": è la mappa a ruotare). I pallini colorati
 * dei punti di interesse dentro il cerchio sono un layer dello stile della mappa; qui si
 * disegnano solo quelli vicini ma fuori vista, agganciati sull'anello ([edgeDots]).
 *
 * In [fullScreen] (mappa a tutto schermo) niente maschera, anello né pallini sul bordo: solo
 * il triangolo del giocatore al centro.
 */
internal class HudMinimapFrameView(context: Context) : View(context) {

    var hasFix: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var edgeDots: List<HudPoi.EdgeDot> = emptyList()
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var fullScreen: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** Raggio interno dell'anello: il bordo del cerchio di mappa visibile. */
    val innerRadiusPx: Float get() = ringRadius - ringWidth / 2f

    private val maskPath = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val playerPath = Path()
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = HudPalette.BACKGROUND
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.BOLD)
        color = NO_FIX_TEXT
    }

    private var cx = 0f
    private var cy = 0f
    private var size = 0f
    private var ringRadius = 0f
    private var ringWidth = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        size = minOf(w, h).toFloat()
        cx = w / 2f
        cy = h / 2f
        ringWidth = size * 0.055f
        ringRadius = size / 2f - ringWidth / 2f - size * 0.03f
        maskPath.reset()
        maskPath.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        maskPath.addCircle(cx, cy, ringRadius, Path.Direction.CW)

        // Triangolo isoscele stretto, punta in alto (più piccolo in proporzione a schermo intero).
        val a = size * if (w > h * 1.2f) 0.035f else 0.05f
        playerPath.reset()
        playerPath.moveTo(cx, cy - a)
        playerPath.lineTo(cx + a * 0.55f, cy + a * 0.6f)
        playerPath.lineTo(cx - a * 0.55f, cy + a * 0.6f)
        playerPath.close()
    }

    override fun onDraw(canvas: Canvas) {
        if (!fullScreen) drawRing(canvas)

        fill.color = PLAYER
        canvas.drawPath(playerPath, fill)
        stroke.color = PLAYER_EDGE
        stroke.strokeWidth = size * 0.006f
        canvas.drawPath(playerPath, stroke)

        if (!hasFix) {
            text.textSize = size * 0.05f
            canvas.drawText("NO GPS SIGNAL", cx, cy + size * 0.14f, text)
        }
    }

    private fun drawRing(canvas: Canvas) {
        canvas.drawPath(maskPath, maskPaint)

        // Anello chiaro spesso, traslucido come il riferimento, con bordi più scuri.
        stroke.color = RING
        stroke.alpha = 200
        stroke.strokeWidth = ringWidth
        canvas.drawCircle(cx, cy, ringRadius, stroke)
        stroke.alpha = 255
        stroke.strokeWidth = size * 0.006f
        stroke.color = RING_INNER_EDGE
        canvas.drawCircle(cx, cy, ringRadius - ringWidth / 2f, stroke)
        stroke.color = RING_OUTER_EDGE
        canvas.drawCircle(cx, cy, ringRadius + ringWidth / 2f, stroke)

        // Pallini dei punti fuori vista, sull'anello nella loro direzione.
        val dotRadius = ringWidth * 0.62f
        stroke.color = DOT_EDGE
        for (dot in edgeDots) {
            val angle = Math.toRadians(dot.screenAngleDeg.toDouble())
            val x = cx + ringRadius * sin(angle).toFloat()
            val y = cy - ringRadius * cos(angle).toFloat()
            fill.color = dot.color
            canvas.drawCircle(x, y, dotRadius, fill)
            canvas.drawCircle(x, y, dotRadius, stroke)
        }
    }
}
