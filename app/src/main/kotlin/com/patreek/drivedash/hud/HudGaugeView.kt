package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Region
import android.os.Build
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

// Contagiri del 2.0 TDI: scala 0-6 (x1000), segni rossi sul bordo da 4500.
private const val RPM_MAX = 6000f
private const val RPM_REDLINE = 4500f
private const val RPM_MAJOR_STEP = 1000
private const val RPM_MINOR_STEP = 500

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
private const val BOOST_TICK_STEP = 0.5f
private const val BOOST_START_DEG = 110f
private const val BOOST_SWEEP_DEG = 185f

// Frazione di distanza dal target recuperata a ogni frame (~60 fps): lancette fluide invece
// di scatti a ogni lettura OBD (1-2 Hz).
private const val SMOOTHING = 0.2f

private val DIAL_CENTER = Color.parseColor("#B4141414")
private val DIAL_EDGE = Color.parseColor("#7A2C2C2C")
private val DIAL_NUMBER_RING = Color.parseColor("#6E3C3C3C")
private val DIAL_BORDER = Color.parseColor("#8C847A")
private val HUB_ARC = Color.parseColor("#4C4C4C")
private val TICK = Color.parseColor("#F2F2F2")
private val TICK_MINOR = Color.parseColor("#9C9C9C")
private val RED_MARK = Color.parseColor("#C0303A")
private val NEEDLE = Color.parseColor("#CFCFCF")
private val NEEDLE_EDGE = Color.parseColor("#6E6E6E")
private val HUB_INNER = Color.parseColor("#4A4A4A")
private val GEAR = Color.parseColor("#F07A1E")
private val UNIT = Color.parseColor("#D8D8D8")
private val BAND_BG = Color.parseColor("#8C2E3234")
private val BAND_FILL = Color.parseColor("#4CC3E6")
private val BAND_TICK = Color.parseColor("#1A2830")
private val BAND_TAB = Color.parseColor("#4CC3E6")
private val BAND_LABEL = Color.parseColor("#123A4A")
private val TEXT_OUTLINE = Color.parseColor("#101010")

/**
 * Strumentazione dell'HUD in stile "corse notturne anni 2000": grande contagiri scuro con
 * numeri corsivi che partono dal basso, lancetta argento, marcia arancio e velocità digitale
 * a destra nel quadrante, fascia esterna superiore (carico motore) e manometro boost piccolo
 * sovrapposto in basso a sinistra. Tutto disegnato su Canvas, nessuna immagine — e niente
 * BlurMaskFilter, che forzerebbe il rendering software sulla GPU Mali-450 del head unit.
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
    private val needlePath = Path()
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
    private var mainDialShader: Shader? = null
    private var boostDialShader: Shader? = null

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
        // Larghezza totale ≈ 1.7R (manometro a sinistra, spostato fuori dal disco così il "2" resta visibile) + 1.15R (fascia a destra);
        // altezza ≈ 1.15R sopra + 1.0R sotto il centro.
        radius = min(w / 2.95f, h / 2.3f)
        cx = w - radius * 1.2f
        cy = h * 0.53f
        boostRadius = radius * 0.46f
        bx = cx - radius * 1.2f
        by = cy + radius * 0.55f
        mainDialShader = RadialGradient(cx, cy, radius, DIAL_CENTER, DIAL_EDGE, Shader.TileMode.CLAMP)
        boostDialShader = RadialGradient(bx, by, boostRadius, DIAL_CENTER, DIAL_EDGE, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val animating = stepAnimation()
        // Il manometro boost sta "sotto" il contagiri: col quadrante ora traslucido si vedrebbe
        // in trasparenza, quindi si ritaglia via la parte coperta dal disco principale.
        canvas.save()
        tachClip.reset()
        tachClip.addCircle(cx, cy, radius * 1.01f, Path.Direction.CW)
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
        drawDialFace(canvas, cx, cy, radius, mainDialShader)

        // Anello più chiaro su cui stanno numeri e tacche (tra 0.6R e il bordo).
        stroke.color = DIAL_NUMBER_RING
        stroke.strokeWidth = radius * 0.38f
        stroke.strokeCap = Paint.Cap.BUTT
        canvas.drawCircle(cx, cy, radius * 0.8f, stroke)

        // Arco scuro a "C" attorno al mozzo, aperto verso destra (dove stanno marcia e velocità).
        stroke.color = HUB_ARC
        stroke.strokeWidth = radius * 0.07f
        oval.set(cx - radius * 0.36f, cy - radius * 0.36f, cx + radius * 0.36f, cy + radius * 0.36f)
        canvas.drawArc(oval, 60f, 250f, false, stroke)

        // Arco rosso pieno sul bordo nella zona alta dei giri (le tacche bianche ci passano sopra).
        stroke.color = RED_MARK
        stroke.strokeWidth = radius * 0.1f
        oval.set(cx - radius * 0.9f, cy - radius * 0.9f, cx + radius * 0.9f, cy + radius * 0.9f)
        canvas.drawArc(oval, rpmAngle(RPM_REDLINE), rpmAngle(RPM_MAX) - rpmAngle(RPM_REDLINE) + 4f, false, stroke)

        // Tacche e numeri.
        var rpm = 0
        while (rpm <= RPM_MAX.toInt()) {
            val major = rpm % RPM_MAJOR_STEP == 0
            val angle = rpmAngle(rpm.toFloat())
            drawTick(
                canvas, cx, cy, angle,
                inner = radius * (if (major) 0.82f else 0.88f), outer = radius * 0.93f,
                width = radius * (if (major) 0.03f else 0.016f),
                color = if (major) TICK else TICK_MINOR
            )
            if (major) {
                drawOutlinedText(
                    canvas, (rpm / RPM_MAJOR_STEP).toString(), polarX(cx, angle, radius * 0.66f),
                    polarY(cy, angle, radius * 0.66f), radius * 0.19f, Paint.Align.CENTER, TICK
                )
            }
            rpm += RPM_MINOR_STEP
        }

        // Marcia (arancio) e velocità (bianca) a destra nel quadrante, come nel riferimento.
        drawOutlinedText(canvas, gearText, cx + radius * 0.8f, cy - radius * 0.14f, radius * 0.24f, Paint.Align.RIGHT, GEAR)
        drawOutlinedText(canvas, speedText, cx + radius * 0.8f, cy + radius * 0.19f, radius * 0.34f, Paint.Align.RIGHT, TICK)
        text.typeface = plain
        text.textAlign = Paint.Align.RIGHT
        text.textSize = radius * 0.12f
        text.color = UNIT
        text.style = Paint.Style.FILL
        canvas.drawText("KM/H", cx + radius * 0.8f, cy + radius * 0.52f, text)

        val needleAngle = if (targetRpm == null) TACH_START_DEG else rpmAngle(currentRpm)
        drawNeedle(canvas, cx, cy, needleAngle, length = radius * 0.9f, base = radius * 0.05f, hub = radius * 0.075f)
    }

    // ---------------------------------------------------------------- fascia carico

    private fun drawLoadBand(canvas: Canvas) {
        val inner = radius * 1.0f
        val outer = radius * 1.15f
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
        val tabOuter = outer + radius * 0.06f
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
        drawDialFace(canvas, bx, by, boostRadius, boostDialShader)

        stroke.color = RED_MARK
        stroke.strokeWidth = boostRadius * 0.16f
        stroke.strokeCap = Paint.Cap.BUTT
        oval.set(bx - boostRadius * 0.8f, by - boostRadius * 0.8f, bx + boostRadius * 0.8f, by + boostRadius * 0.8f)
        canvas.drawArc(oval, boostAngle(BOOST_RED_FROM_BAR), boostAngle(BOOST_MAX_BAR) - boostAngle(BOOST_RED_FROM_BAR), false, stroke)
        canvas.drawArc(oval, boostAngle(BOOST_MIN_BAR), boostAngle(-BOOST_RED_FROM_BAR) - boostAngle(BOOST_MIN_BAR), false, stroke)
        var bar = BOOST_MIN_BAR
        while (bar <= BOOST_MAX_BAR + 0.001f) {
            drawTick(canvas, bx, by, boostAngle(bar), boostRadius * 0.7f, boostRadius * 0.9f, boostRadius * 0.05f, TICK)
            bar += BOOST_TICK_STEP
        }
        drawOutlinedText(canvas, "2", bx + boostRadius * 0.42f, by - boostRadius * 0.3f, boostRadius * 0.3f, Paint.Align.CENTER, TICK)
        drawOutlinedText(canvas, "-2", bx + boostRadius * 0.3f, by + boostRadius * 0.62f, boostRadius * 0.3f, Paint.Align.CENTER, TICK)

        val angle = if (targetBoost == null) boostAngle(0f) else boostAngle(currentBoost)
        drawNeedle(canvas, bx, by, angle, length = boostRadius * 0.82f, base = boostRadius * 0.09f, hub = boostRadius * 0.15f)
    }

    // ---------------------------------------------------------------- primitive

    private fun drawDialFace(canvas: Canvas, x: Float, y: Float, r: Float, shader: Shader?) {
        fill.shader = shader
        canvas.drawCircle(x, y, r, fill)
        fill.shader = null
        stroke.color = DIAL_BORDER
        stroke.strokeWidth = r * 0.02f
        canvas.drawCircle(x, y, r, stroke)
    }

    private fun drawTick(
        canvas: Canvas, x: Float, y: Float, angle: Float,
        inner: Float, outer: Float, width: Float, color: Int
    ) {
        stroke.color = color
        stroke.strokeWidth = width
        stroke.strokeCap = Paint.Cap.BUTT
        canvas.drawLine(polarX(x, angle, inner), polarY(y, angle, inner), polarX(x, angle, outer), polarY(y, angle, outer), stroke)
    }

    /** Lancetta argento affusolata con breve coda, mozzo argento con centro scuro. */
    private fun drawNeedle(canvas: Canvas, x: Float, y: Float, angle: Float, length: Float, base: Float, hub: Float) {
        val rad = Math.toRadians(angle.toDouble())
        val dx = cos(rad).toFloat()
        val dy = sin(rad).toFloat()
        val tail = length * 0.12f
        needlePath.reset()
        needlePath.moveTo(x + dx * length, y + dy * length)
        needlePath.lineTo(x - dy * base - dx * tail, y + dx * base - dy * tail)
        needlePath.lineTo(x + dy * base - dx * tail, y - dx * base - dy * tail)
        needlePath.close()
        fill.shader = null
        fill.color = NEEDLE
        canvas.drawPath(needlePath, fill)
        stroke.color = NEEDLE_EDGE
        stroke.strokeWidth = base * 0.25f
        canvas.drawPath(needlePath, stroke)

        fill.color = NEEDLE
        canvas.drawCircle(x, y, hub, fill)
        stroke.strokeWidth = hub * 0.2f
        canvas.drawCircle(x, y, hub, stroke)
        fill.color = HUB_INNER
        canvas.drawCircle(x, y, hub * 0.45f, fill)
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
