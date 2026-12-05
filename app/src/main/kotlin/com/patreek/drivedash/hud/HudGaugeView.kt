package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Contagiri del 2.0 TDI: zona rossa da 4500, scala fino a 6000.
private const val RPM_MAX = 6000f
private const val RPM_REDLINE = 4500f
private const val RPM_MINOR_STEP = 500
private const val RPM_MAJOR_STEP = 1000

// Arco aperto in basso: da 135° (basso-sinistra) a 45° (basso-destra) in senso orario.
private const val ARC_START_DEG = 135f
private const val ARC_SWEEP_DEG = 270f

private const val BOOST_MAX_BAR = 2.0f
private const val BOOST_WARN_BAR = 1.5f
private const val BOOST_SEGMENTS = 14

// Frazione di distanza dal target recuperata a ogni frame (~60 fps): ago e barra arrivano
// al valore in ~0,3 s invece di saltare a ogni lettura OBD (1-2 Hz).
private const val SMOOTHING = 0.2f

/**
 * Lato destro dell'HUD: contagiri ad arco con lancetta, marcia nel mozzo, velocità digitale
 * nell'apertura in basso dell'arco, barra boost verticale a segmenti. Tutto disegnato su
 * Canvas (nessuna immagine), con "glow" simulato da tratti larghi semitrasparenti — niente
 * BlurMaskFilter, che obbligherebbe al rendering software sulla GPU Mali-450 del head unit.
 */
class HudGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var targetRpm: Float? = null
    private var targetBoost: Float? = null
    private var speedText = "--"
    private var gearText = "-"
    private var currentRpm = 0f
    private var currentBoost = 0f

    private val digits = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
    private val labels = Typeface.create("sans-serif-condensed", Typeface.BOLD)

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private val dialOval = RectF()
    private val segmentRect = RectF()
    private var cx = 0f
    private var cy = 0f
    private var radius = 0f
    private var barLeft = 0f
    private var barRight = 0f
    private var barTop = 0f
    private var barBottom = 0f

    fun setValues(speedKmh: Float?, rpm: Float?, gear: String?, boostBar: Float?) {
        speedText = speedKmh?.toInt()?.toString() ?: "--"
        gearText = gear?.takeIf { it.isNotBlank() } ?: "-"
        targetRpm = rpm
        targetBoost = boostBar
        postInvalidateOnAnimation()
    }

    fun clear() = setValues(null, null, null, null)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val barWidth = w * 0.11f
        val gaugeWidth = w - barWidth * 1.8f
        radius = min(gaugeWidth, h.toFloat()) * 0.44f
        cx = gaugeWidth / 2f
        cy = h * 0.5f
        dialOval.set(cx - radius, cy - radius, cx + radius, cy + radius)
        barRight = w.toFloat()
        barLeft = barRight - barWidth
        barTop = h * 0.2f
        barBottom = h * 0.8f
    }

    override fun onDraw(canvas: Canvas) {
        val animating = stepAnimation()
        drawDial(canvas)
        drawNeedleAndHub(canvas)
        drawSpeed(canvas)
        drawBoostBar(canvas)
        if (animating) postInvalidateOnAnimation()
    }

    /** true finché ago/barra non hanno raggiunto il valore (serve un altro frame). */
    private fun stepAnimation(): Boolean {
        val rpmTarget = targetRpm ?: 0f
        val boostTarget = (targetBoost ?: 0f).coerceIn(0f, BOOST_MAX_BAR)
        currentRpm += (rpmTarget - currentRpm) * SMOOTHING
        currentBoost += (boostTarget - currentBoost) * SMOOTHING
        val rpmDone = abs(rpmTarget - currentRpm) < 5f
        val boostDone = abs(boostTarget - currentBoost) < 0.005f
        if (rpmDone) currentRpm = rpmTarget
        if (boostDone) currentBoost = boostTarget
        return !(rpmDone && boostDone)
    }

    private fun angleFor(rpm: Float): Float =
        ARC_START_DEG + (rpm.coerceIn(0f, RPM_MAX) / RPM_MAX) * ARC_SWEEP_DEG

    private fun drawDial(canvas: Canvas) {
        val stroke = radius * 0.09f
        arcPaint.strokeWidth = stroke
        arcPaint.color = HudPalette.TRACK
        canvas.drawArc(dialOval, ARC_START_DEG, ARC_SWEEP_DEG, false, arcPaint)
        val redStart = angleFor(RPM_REDLINE)
        arcPaint.color = HudPalette.RED_ZONE_TRACK
        canvas.drawArc(dialOval, redStart, ARC_START_DEG + ARC_SWEEP_DEG - redStart, false, arcPaint)

        // Riempimento fino ai giri attuali: ciano fino alla zona rossa, rosso oltre.
        if (targetRpm != null && currentRpm > 0f) {
            val valueAngle = angleFor(currentRpm)
            val normalEnd = min(valueAngle, redStart)
            drawGlowArc(canvas, ARC_START_DEG, normalEnd - ARC_START_DEG, HudPalette.CYAN, stroke)
            if (valueAngle > redStart) {
                drawGlowArc(canvas, redStart, valueAngle - redStart, HudPalette.RED, stroke)
            }
        }

        // Tacche: lunghe ogni 1000 giri (con numero), corte ogni 500.
        val outer = radius - stroke * 0.9f
        textPaint.typeface = digits
        textPaint.textSize = radius * 0.13f
        var rpm = 0
        while (rpm <= RPM_MAX.toInt()) {
            val major = rpm % RPM_MAJOR_STEP == 0
            val rad = Math.toRadians(angleFor(rpm.toFloat()).toDouble())
            val inner = outer - radius * (if (major) 0.1f else 0.05f)
            linePaint.strokeWidth = radius * (if (major) 0.02f else 0.012f)
            linePaint.color = if (rpm >= RPM_REDLINE) HudPalette.RED else HudPalette.TEXT_DIM
            canvas.drawLine(
                cx + outer * cos(rad).toFloat(), cy + outer * sin(rad).toFloat(),
                cx + inner * cos(rad).toFloat(), cy + inner * sin(rad).toFloat(), linePaint
            )
            if (major) {
                val labelRadius = inner - radius * 0.1f
                textPaint.color = if (rpm >= RPM_REDLINE) HudPalette.RED else HudPalette.TEXT
                canvas.drawText(
                    (rpm / RPM_MAJOR_STEP).toString(),
                    cx + labelRadius * cos(rad).toFloat(),
                    cy + labelRadius * sin(rad).toFloat() + textPaint.textSize * 0.35f,
                    textPaint
                )
            }
            rpm += RPM_MINOR_STEP
        }
    }

    private fun drawGlowArc(canvas: Canvas, start: Float, sweep: Float, color: Int, stroke: Float) {
        if (sweep <= 0f) return
        arcPaint.color = color
        arcPaint.alpha = 60
        arcPaint.strokeWidth = stroke * 1.8f
        canvas.drawArc(dialOval, start, sweep, false, arcPaint)
        arcPaint.alpha = 255
        arcPaint.strokeWidth = stroke
        canvas.drawArc(dialOval, start, sweep, false, arcPaint)
    }

    private fun drawNeedleAndHub(canvas: Canvas) {
        val hubRadius = radius * 0.22f
        val rad = Math.toRadians(angleFor(currentRpm).toDouble())
        val fromR = hubRadius
        val toR = radius * 0.86f
        val x0 = cx + fromR * cos(rad).toFloat()
        val y0 = cy + fromR * sin(rad).toFloat()
        val x1 = cx + toR * cos(rad).toFloat()
        val y1 = cy + toR * sin(rad).toFloat()
        if (targetRpm != null) {
            linePaint.color = HudPalette.ORANGE
            linePaint.alpha = 70
            linePaint.strokeWidth = radius * 0.07f
            canvas.drawLine(x0, y0, x1, y1, linePaint)
            linePaint.alpha = 255
            linePaint.strokeWidth = radius * 0.028f
            canvas.drawLine(x0, y0, x1, y1, linePaint)
        }

        // Mozzo con la marcia: il dato principale, al centro dello sguardo.
        fillPaint.color = HudPalette.TRACK
        canvas.drawCircle(cx, cy, hubRadius, fillPaint)
        linePaint.color = HudPalette.CYAN
        linePaint.alpha = 255
        linePaint.strokeWidth = radius * 0.02f
        canvas.drawCircle(cx, cy, hubRadius, linePaint)
        textPaint.typeface = digits
        textPaint.color = HudPalette.TEXT
        textPaint.textSize = hubRadius * 1.25f
        canvas.drawText(gearText, cx, cy + textPaint.textSize * 0.36f, textPaint)
    }

    private fun drawSpeed(canvas: Canvas) {
        textPaint.typeface = digits
        textPaint.color = HudPalette.TEXT
        textPaint.textSize = radius * 0.4f
        canvas.drawText(speedText, cx, cy + radius * 0.72f, textPaint)
        textPaint.typeface = labels
        textPaint.color = HudPalette.CYAN
        textPaint.textSize = radius * 0.09f
        canvas.drawText("KM/H", cx, cy + radius * 0.86f, textPaint)
    }

    private fun drawBoostBar(canvas: Canvas) {
        val gap = (barBottom - barTop) * 0.012f
        val segmentHeight = ((barBottom - barTop) - gap * (BOOST_SEGMENTS - 1)) / BOOST_SEGMENTS
        val filled = if (targetBoost == null) 0f else currentBoost / BOOST_MAX_BAR * BOOST_SEGMENTS
        for (i in 0 until BOOST_SEGMENTS) {
            val bottom = barBottom - i * (segmentHeight + gap)
            segmentRect.set(barLeft, bottom - segmentHeight, barRight, bottom)
            val segmentBoost = (i + 1f) / BOOST_SEGMENTS * BOOST_MAX_BAR
            fillPaint.color = when {
                i >= filled -> HudPalette.TRACK
                segmentBoost > BOOST_WARN_BAR -> HudPalette.ORANGE
                else -> HudPalette.CYAN
            }
            canvas.drawRect(segmentRect, fillPaint)
        }

        val centerX = (barLeft + barRight) / 2f
        textPaint.typeface = labels
        textPaint.color = HudPalette.TEXT_DIM
        textPaint.textSize = (barRight - barLeft) * 0.3f
        canvas.drawText("BOOST", centerX, barTop - textPaint.textSize * 0.8f, textPaint)

        textPaint.typeface = digits
        textPaint.color = HudPalette.TEXT
        textPaint.textSize = (barRight - barLeft) * 0.42f
        val value = targetBoost?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "--"
        canvas.drawText(value, centerX, barBottom + textPaint.textSize * 1.3f, textPaint)
        textPaint.typeface = labels
        textPaint.color = HudPalette.CYAN
        textPaint.textSize = (barRight - barLeft) * 0.24f
        canvas.drawText("BAR", centerX, barBottom + (barRight - barLeft) * 0.88f, textPaint)
    }
}
