package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Region
import android.os.Build
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import com.patreek.drivedash.hud.dial.DialPainter
import com.patreek.drivedash.hud.dial.DialScale
import com.patreek.drivedash.hud.dial.DialStyle
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Contagiri del 2.0 TDI: scala 0-6 (x1000), segni rossi sul bordo da 4500.
private const val RPM_MAX = 6000f
private const val RPM_REDLINE = 4500f
private const val RPM_MAJOR_STEP = 1000

// Angoli Canvas (0° = ore 3, senso orario). Contagiri: 0 in basso, poi in senso orario verso
// sinistra, in alto e a destra (come il riferimento: la scala "sale" lungo il lato sinistro).
private const val TACH_START_DEG = 90f
private const val TACH_SWEEP_DEG = 225f

// Fascia esterna (carico motore) lungo il bordo superiore del contagiri.
private const val BAND_START_DEG = 180f
private const val BAND_SWEEP_DEG = 118f
private const val BAND_TAB_SWEEP_DEG = 26f

// Manometro boost piccolo: -2 in basso, 0 a sinistra, +2 in alto (simmetrico come il riferimento).
private const val BOOST_MIN_BAR = -2f
private const val BOOST_MAX_BAR = 2f
private const val BOOST_RED_FROM_BAR = 1.5f
private const val BOOST_START_DEG = 110f
private const val BOOST_SWEEP_DEG = 185f

// Frazione di distanza dal target recuperata a ogni frame (~60 fps): lancette fluide invece
// di scatti a ogni lettura OBD (1-2 Hz).
private const val SMOOTHING = 0.2f

private val TACH_SCALE = DialScale(
    TACH_START_DEG, TACH_SWEEP_DEG, 0f, RPM_MAX, RPM_MAJOR_STEP.toFloat(), 4, RPM_REDLINE,
    (0..(RPM_MAX.toInt() / RPM_MAJOR_STEP)).map { it.toString() }
)
private val BOOST_SCALE = DialScale(
    BOOST_START_DEG, BOOST_SWEEP_DEG, BOOST_MIN_BAR, BOOST_MAX_BAR, 1f, 4, BOOST_RED_FROM_BAR,
    listOf("-2", null, "0", null, "2")
)

private val DIAL_BORDER = Color.parseColor("#8C847A")
private val TICK = Color.parseColor("#F2F2F2")
private val GEAR = Color.parseColor("#F07A1E")
private val UNIT = Color.parseColor("#D8D8D8")
private val BAND_BG = Color.parseColor("#8C2E3234")
private val BAND_FILL = Color.parseColor("#4CC3E6")
private val BAND_TICK = Color.parseColor("#1A2830")
private val BAND_TAB = Color.parseColor("#4CC3E6")
private val BAND_LABEL = Color.parseColor("#123A4A")
private val TEXT_OUTLINE = Color.parseColor("#101010")

/**
 * Strumentazione dell'HUD in stile "corse notturne anni 2000": grande contagiri con la scala
 * che sale lungo il lato sinistro, marcia arancio e velocità digitale a destra nel quadrante,
 * fascia esterna superiore (carico motore) e manometro boost piccolo in basso a sinistra.
 *
 * Il quadrante (tema + colori di [style], disegnato da [DialPainter]) è statico: si disegna una
 * volta in una Bitmap per ciascuno dei due strumenti e a ogni frame si ridisegnano solo lancette,
 * fascia e lettura. Niente BlurMaskFilter (forzerebbe il rendering software sulla Mali-450).
 */
class HudGaugeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var targetRpm: Float? = null
    private var targetBoost: Float? = null
    private var targetLoad: Float? = null
    private var speedText = "--"
    private var gearText = "-"
    private var currentRpm = 0f
    private var currentBoost = 0f
    private var currentLoad = 0f

    private val italic = Typeface.create("sans-serif", Typeface.BOLD_ITALIC)
    private val plain = Typeface.create("sans-serif", Typeface.BOLD)

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bandPath = Path()
    private val labelPath = Path()
    private val oval = RectF()

    // Geometria (ricalcolata in onSizeChanged).
    private var cx = 0f
    private var cy = 0f
    private var radius = 0f
    private var bx = 0f
    private var by = 0f
    private var boostRadius = 0f
    private val painter = DialPainter()
    private var tachFace: Bitmap? = null
    private var boostFace: Bitmap? = null

    /** Tema e colori del quadrante; cambiarlo ridisegna le Bitmap dei quadranti. */
    var style: DialStyle = DialStyle()
        set(value) {
            if (field == value) return
            field = value
            rebuildFaces()
            invalidate()
        }

    fun setValues(speedKmh: Float?, rpm: Float?, gear: String?, boostBar: Float?, loadPercent: Float?) {
        speedText = speedKmh?.toInt()?.toString() ?: "--"
        gearText = gear?.takeIf { it.isNotBlank() } ?: "-"
        targetRpm = rpm
        targetBoost = boostBar
        targetLoad = loadPercent
        postInvalidateOnAnimation()
    }

    fun clear() = setValues(null, null, null, null, null)

    private val tachClip = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Larghezza totale ≈ 1.7R (manometro a sinistra) + 1.27R (fascia a destra);
        // altezza ≈ 1.3R sopra (fascia + linguetta) + 1.08R sotto il centro (cornice).
        // Fascia e linguetta stanno fuori dalla cornice del quadrante (1.07R): in alto servono 1.3R.
        radius = min(w / 3.05f, h / 2.42f)
        cx = w - radius * 1.27f
        cy = h - radius * 1.08f
        boostRadius = radius * 0.46f
        bx = cx - radius * 1.22f
        by = cy + radius * 0.55f
        rebuildFaces()
    }

    private fun rebuildFaces() {
        tachFace?.recycle()
        boostFace?.recycle()
        tachFace = renderFace(radius, TACH_SCALE, small = false)
        boostFace = renderFace(boostRadius, BOOST_SCALE, small = true)
    }

    private fun renderFace(r: Float, scale: DialScale, small: Boolean): Bitmap? {
        if (r <= 0f) return null
        val half = (r * DialPainter.OVERHANG).toInt() + 2
        val bitmap = Bitmap.createBitmap(half * 2, half * 2, Bitmap.Config.ARGB_8888)
        painter.drawFace(Canvas(bitmap), style, half.toFloat(), half.toFloat(), r, scale, small)
        return bitmap
    }

    private fun drawFace(canvas: Canvas, bitmap: Bitmap?, x: Float, y: Float) {
        bitmap ?: return
        canvas.drawBitmap(bitmap, x - bitmap.width / 2f, y - bitmap.height / 2f, null)
    }

    override fun onDraw(canvas: Canvas) {
        val animating = stepAnimation()
        // Il manometro boost sta "sotto" il contagiri: col quadrante ora traslucido si vedrebbe
        // in trasparenza, quindi si ritaglia via la parte coperta dal disco principale.
        canvas.save()
        tachClip.reset()
        tachClip.addCircle(cx, cy, radius * 1.12f, Path.Direction.CW)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            canvas.clipOutPath(tachClip)
        } else {
            @Suppress("DEPRECATION")
            canvas.clipPath(tachClip, Region.Op.DIFFERENCE)
        }
        drawBoostGauge(canvas)
        canvas.restore()
        drawLoadBand(canvas)
        drawTachometer(canvas)
        if (animating) postInvalidateOnAnimation()
    }

    /** true finché le lancette non hanno raggiunto il valore (serve un altro frame). */
    private fun stepAnimation(): Boolean {
        val rpmTarget = targetRpm ?: 0f
        val boostTarget = (targetBoost ?: 0f).coerceIn(BOOST_MIN_BAR, BOOST_MAX_BAR)
        val loadTarget = (targetLoad ?: 0f).coerceIn(0f, 100f)
        currentRpm += (rpmTarget - currentRpm) * SMOOTHING
        currentBoost += (boostTarget - currentBoost) * SMOOTHING
        currentLoad += (loadTarget - currentLoad) * SMOOTHING
        val done = abs(rpmTarget - currentRpm) < 5f &&
            abs(boostTarget - currentBoost) < 0.005f &&
            abs(loadTarget - currentLoad) < 0.2f
        if (done) {
            currentRpm = rpmTarget
            currentBoost = boostTarget
            currentLoad = loadTarget
        }
        return !done
    }

    // ---------------------------------------------------------------- contagiri

    private fun rpmAngle(rpm: Float) = TACH_START_DEG + (rpm.coerceIn(0f, RPM_MAX) / RPM_MAX) * TACH_SWEEP_DEG

    private fun drawTachometer(canvas: Canvas) {
        drawFace(canvas, tachFace, cx, cy)

        // Marcia (arancio) e velocità (bianca) a destra nel quadrante.
        drawOutlinedText(canvas, gearText, cx + radius * 0.8f, cy - radius * 0.14f, radius * 0.24f, Paint.Align.RIGHT, GEAR)
        drawOutlinedText(canvas, speedText, cx + radius * 0.8f, cy + radius * 0.19f, radius * 0.34f, Paint.Align.RIGHT, TICK)
        text.typeface = plain
        text.textAlign = Paint.Align.RIGHT
        text.textSize = radius * 0.12f
        text.color = UNIT
        text.style = Paint.Style.FILL
        text.setShadowLayer(radius * 0.02f, 0f, 0f, TEXT_OUTLINE)
        canvas.drawText("KM/H", cx + radius * 0.8f, cy + radius * 0.52f, text)
        text.clearShadowLayer()

        val needleAngle = if (targetRpm == null) TACH_START_DEG else rpmAngle(currentRpm)
        painter.drawNeedle(canvas, style, cx, cy, radius, needleAngle)
    }

    // ---------------------------------------------------------------- fascia carico

    private fun drawLoadBand(canvas: Canvas) {
        val inner = radius * 1.09f
        val outer = radius * 1.22f
        buildAnnulus(bandPath, cx, cy, inner, outer, BAND_START_DEG, BAND_SWEEP_DEG)
        fill.shader = null
        fill.color = BAND_BG
        canvas.drawPath(bandPath, fill)

        // Barra "a serbatoio": piena a motore scarico, si svuota al crescere del carico.
        if (targetLoad != null && currentLoad < 100f) {
            val sweep = BAND_SWEEP_DEG * (100f - currentLoad) / 100f
            buildAnnulus(bandPath, cx, cy, inner * 1.02f, outer * 0.985f, BAND_START_DEG, sweep)
            fill.color = BAND_FILL
            canvas.drawPath(bandPath, fill)
        }

        // Tacchette scure lungo la fascia.
        var tickAngle = BAND_START_DEG + 8f
        while (tickAngle < BAND_START_DEG + BAND_SWEEP_DEG) {
            drawTick(canvas, cx, cy, tickAngle, inner + (outer - inner) * 0.55f, outer, radius * 0.012f, BAND_TICK)
            tickAngle += 8f
        }

        buildAnnulus(bandPath, cx, cy, inner, outer, BAND_START_DEG, BAND_SWEEP_DEG)
        stroke.color = DIAL_BORDER
        stroke.strokeWidth = radius * 0.012f
        canvas.drawPath(bandPath, stroke)

        // Linguetta ciano in fondo alla fascia, più alta della fascia, con l'etichetta scura
        // scritta lungo l'arco (dove il riferimento ha "N2O").
        val tabStart = BAND_START_DEG + BAND_SWEEP_DEG
        val tabOuter = outer + radius * 0.05f
        buildAnnulus(bandPath, cx, cy, inner, tabOuter, tabStart, BAND_TAB_SWEEP_DEG)
        fill.color = BAND_TAB
        canvas.drawPath(bandPath, fill)
        stroke.color = BAND_LABEL
        canvas.drawPath(bandPath, stroke)
        val labelRadius = (inner + tabOuter) / 2f
        labelPath.reset()
        oval.set(cx - labelRadius, cy - labelRadius, cx + labelRadius, cy + labelRadius)
        labelPath.addArc(oval, tabStart, BAND_TAB_SWEEP_DEG)
        text.typeface = italic
        text.textAlign = Paint.Align.CENTER
        text.textSize = (tabOuter - inner) * 0.62f
        text.style = Paint.Style.FILL
        text.color = BAND_LABEL
        canvas.drawTextOnPath("LOAD", labelPath, 0f, text.textSize * 0.36f, text)
    }

    // ---------------------------------------------------------------- manometro boost

    private fun boostAngle(bar: Float) =
        BOOST_START_DEG + ((bar.coerceIn(BOOST_MIN_BAR, BOOST_MAX_BAR) - BOOST_MIN_BAR) /
            (BOOST_MAX_BAR - BOOST_MIN_BAR)) * BOOST_SWEEP_DEG

    private fun drawBoostGauge(canvas: Canvas) {
        drawFace(canvas, boostFace, bx, by)
        val angle = if (targetBoost == null) boostAngle(0f) else boostAngle(currentBoost)
        painter.drawNeedle(canvas, style, bx, by, boostRadius, angle)
    }

    // ---------------------------------------------------------------- primitive

    private fun drawTick(
        canvas: Canvas, x: Float, y: Float, angle: Float,
        inner: Float, outer: Float, width: Float, color: Int
    ) {
        stroke.color = color
        stroke.strokeWidth = width
        stroke.strokeCap = Paint.Cap.BUTT
        canvas.drawLine(polarX(x, angle, inner), polarY(y, angle, inner), polarX(x, angle, outer), polarY(y, angle, outer), stroke)
    }

    /** Testo corsivo con contorno scuro (leggibile su qualunque sfondo, come nel riferimento). */
    private fun drawOutlinedText(canvas: Canvas, value: String, x: Float, baselineCenterY: Float, size: Float, align: Paint.Align, color: Int) {
        text.typeface = italic
        text.textAlign = align
        text.textSize = size
        val y = baselineCenterY + size * 0.36f
        text.style = Paint.Style.STROKE
        text.strokeWidth = size * 0.12f
        text.strokeJoin = Paint.Join.ROUND
        text.color = TEXT_OUTLINE
        canvas.drawText(value, x, y, text)
        text.style = Paint.Style.FILL
        text.color = color
        canvas.drawText(value, x, y, text)
    }

    private fun buildAnnulus(path: Path, x: Float, y: Float, inner: Float, outer: Float, start: Float, sweep: Float) {
        path.reset()
        oval.set(x - outer, y - outer, x + outer, y + outer)
        path.arcTo(oval, start, sweep, true)
        oval.set(x - inner, y - inner, x + inner, y + inner)
        path.arcTo(oval, start + sweep, -sweep, false)
        path.close()
    }

    private fun polarX(x: Float, angle: Float, r: Float) = x + r * cos(Math.toRadians(angle.toDouble())).toFloat()
    private fun polarY(y: Float, angle: Float, r: Float) = y + r * sin(Math.toRadians(angle.toDouble())).toFloat()
}
