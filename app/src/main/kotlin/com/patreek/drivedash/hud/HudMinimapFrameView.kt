package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Cornice disegnata SOPRA la MapView: maschera circolare (riempie col colore di fondo tutto
 * ciò che sta fuori dal cerchio — la MapView è una SurfaceView, non ritagliabile con un clip,
 * ma le View disegnate sopra la coprono normalmente), anello luminoso, tacche bussola che
 * ruotano con la direzione di marcia, indicatore N e freccia auto fissa al centro (mappa
 * "heading-up": è la mappa a ruotare, l'auto punta sempre in alto).
 */
internal class HudMinimapFrameView(context: Context) : View(context) {

    var bearing: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var hasFix: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val maskPath = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val arrowPath = Path()
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = HudPalette.BACKGROUND
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }

    private var center = 0f
    private var mapRadius = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val size = minOf(w, h).toFloat()
        center = size / 2f
        mapRadius = size / 2f - size * 0.045f
        maskPath.reset()
        maskPath.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        maskPath.addCircle(center, center, mapRadius, Path.Direction.CW)

        val a = size * 0.055f
        arrowPath.reset()
        arrowPath.moveTo(center, center - a)
        arrowPath.lineTo(center + a * 0.75f, center + a * 0.8f)
        arrowPath.lineTo(center, center + a * 0.35f)
        arrowPath.lineTo(center - a * 0.75f, center + a * 0.8f)
        arrowPath.close()
    }

    override fun onDraw(canvas: Canvas) {
        val size = width.toFloat()
        canvas.drawPath(maskPath, maskPaint)

        // Anello con glow simulato (tratto largo trasparente + tratto pieno).
        strokePaint.color = HudPalette.CYAN
        strokePaint.alpha = 50
        strokePaint.strokeWidth = size * 0.03f
        canvas.drawCircle(center, center, mapRadius, strokePaint)
        strokePaint.alpha = 255
        strokePaint.strokeWidth = size * 0.009f
        canvas.drawCircle(center, center, mapRadius, strokePaint)

        drawCompass(canvas, size)

        // Freccia auto: arancio con bordo bianco, sempre al centro e rivolta in alto.
        fillPaint.color = HudPalette.ORANGE
        canvas.drawPath(arrowPath, fillPaint)
        strokePaint.color = HudPalette.TEXT
        strokePaint.strokeWidth = size * 0.006f
        canvas.drawPath(arrowPath, strokePaint)

        if (!hasFix) {
            textPaint.color = HudPalette.CYAN
            textPaint.textSize = size * 0.05f
            canvas.drawText("NO GPS SIGNAL", center, center + size * 0.14f, textPaint)
        }
    }

    private fun drawCompass(canvas: Canvas, size: Float) {
        // Tacche ogni 10°, più lunghe sui punti cardinali; ruotano di -bearing come la mappa.
        val outer = mapRadius
        for (i in 0 until 36) {
            val cardinal = i % 9 == 0
            val angle = Math.toRadians((i * 10f - bearing).toDouble())
            val length = size * (if (cardinal) 0.04f else 0.018f)
            strokePaint.color = if (cardinal) HudPalette.TEXT else HudPalette.TEXT_DIM
            strokePaint.strokeWidth = size * (if (cardinal) 0.007f else 0.004f)
            val sinA = sin(angle).toFloat()
            val cosA = cos(angle).toFloat()
            canvas.drawLine(
                center + outer * sinA, center - outer * cosA,
                center + (outer - length) * sinA, center - (outer - length) * cosA,
                strokePaint
            )
        }

        // Indicatore Nord sull'anello.
        val north = Math.toRadians((-bearing).toDouble())
        val nx = center + mapRadius * sin(north).toFloat()
        val ny = center - mapRadius * cos(north).toFloat()
        val badge = size * 0.04f
        fillPaint.color = HudPalette.ORANGE
        canvas.drawCircle(nx, ny, badge, fillPaint)
        textPaint.color = HudPalette.BACKGROUND
        textPaint.textSize = badge * 1.3f
        canvas.drawText("N", nx, ny + textPaint.textSize * 0.36f, textPaint)
    }
}
