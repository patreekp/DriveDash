package com.patreek.drivedash.hud.dial

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Random
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Scala di un quadrante: angoli Canvas in gradi (0° = ore 3, senso orario), tacche principali
 * ogni [majorStep] con [minorsPerMajor] suddivisioni, zona rossa da [redFrom].
 */
class DialScale(
    val startDeg: Float,
    val sweepDeg: Float,
    val min: Float,
    val max: Float,
    val majorStep: Float,
    val minorsPerMajor: Int,
    val redFrom: Float,
    val labels: List<String?>
) {
    fun angle(value: Float): Float = startDeg + (value.coerceIn(min, max) - min) / (max - min) * sweepDeg
    fun angleAtFraction(f: Float): Float = startDeg + f * sweepDeg
    val endDeg: Float get() = startDeg + sweepDeg
}

/**
 * Disegna i quadranti dei temi [DialTheme] con i colori di [DialStyle]: tutto vettoriale, i
 * motivi (fiamme, circuito, gatto, drago…) sono disegni originali costruiti con tracciati.
 *
 * [drawFace] è la parte statica (cornice, fondo, tacche, numeri): va disegnata una volta in una
 * Bitmap e riusata a ogni frame. [drawNeedle] è la parte che si muove.
 * Le parti decorative possono uscire dal cerchio fino a [OVERHANG] × raggio (orecchie di KITTY).
 */
class DialPainter {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val oval = RectF()
    private val italic = Typeface.create("sans-serif", Typeface.BOLD_ITALIC)
    private val serif = Typeface.create(Typeface.SERIF, Typeface.NORMAL)

    // ------------------------------------------------------------------ parte statica

    fun drawFace(canvas: Canvas, style: DialStyle, cx: Float, cy: Float, r: Float, scale: DialScale, small: Boolean) {
        val bg = style.background.argb
        val dl = style.dial.argb
        when (style.theme) {
            DialTheme.DEFAULT -> faceDefault(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.FIRE -> faceFire(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.PCB -> facePcb(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.KITTY -> faceKitty(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.DRAGON -> faceDragon(canvas, cx, cy, r, bg, dl, scale)
            DialTheme.TARGET -> faceTarget(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.OLDIE -> faceOldie(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.SPORT -> faceSport(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.GHOST -> faceGhost(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.ATTACKER -> faceAttacker(canvas, cx, cy, r, bg, dl, scale, small)
            DialTheme.PRICY -> facePricy(canvas, cx, cy, r, bg, dl, scale)
        }
    }

    // ------------------------------------------------------------------ lancetta

    fun drawNeedle(canvas: Canvas, style: DialStyle, cx: Float, cy: Float, r: Float, angleDeg: Float) {
        val nd = style.needle.argb
        when (style.theme) {
            DialTheme.DEFAULT -> { needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.TAPER); chromeHub(canvas, cx, cy, r * 0.08f) }
            DialTheme.FIRE, DialTheme.DRAGON -> needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.WEDGE)
            DialTheme.PCB -> { needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.THIN); disc(canvas, cx, cy, r * 0.07f, GREY_10) }
            DialTheme.KITTY -> { needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.TAPER, 0.7f); disc(canvas, cx, cy, r * 0.05f, dark(nd, 0.3f)) }
            DialTheme.TARGET -> { needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.THIN); disc(canvas, cx, cy, r * 0.09f, Color.rgb(5, 5, 5)) }
            DialTheme.OLDIE -> { needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.TAPER); chromeHub(canvas, cx, cy, r * 0.16f) }
            DialTheme.SPORT -> {
                needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.TAPER)
                chromeHub(canvas, cx, cy, r * 0.1f); disc(canvas, cx, cy, r * 0.04f, GREY_10)
            }
            DialTheme.GHOST -> needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.WEDGE, 0.75f)
            DialTheme.ATTACKER -> needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.WEDGE, 0.72f)
            DialTheme.PRICY -> {
                needle(canvas, cx, cy, r, angleDeg, nd, NeedleShape.MATCH)
                val a = rad(angleDeg)
                disc(canvas, cx + r * 0.8f * cos(a), cy + r * 0.8f * sin(a), r * 0.04f, light(nd, 0.6f))
            }
        }
    }

    // ================================================================== temi

    private fun faceDefault(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        bezel(c, cx, cy, r)
        clipFace(c, cx, cy, r)
        disc(c, cx, cy, r, alpha(dark(bg, 0.82f), 0.95f))
        ring(c, cx, cy, r * 0.4f, r * 0.012f, dark(bg, 0.5f))
        disc(c, cx, cy, r * 0.32f, dark(bg, 0.72f))
        ring(c, cx, cy, r * 0.32f, r * 0.05f, dark(bg, 0.55f), 110f, 220f)
        c.restore()
        ticks(c, cx, cy, r, s, TickStyle.BAR, dl)
        numbers(c, cx, cy, r, s, dl, if (small) 0.6f else 0.69f, if (small) 0.2f else 0.15f)
    }

    private fun faceFire(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        bezel(c, cx, cy, r, dark(bg, 0.85f))
        clipFace(c, cx, cy, r)
        disc(c, cx, cy, r, dark(bg, 0.78f))
        flames(c, cx, cy, r, bg, if (small) 5L else 11L)
        c.restore()
        ring(c, cx, cy, r * 0.985f, r * 0.03f, dark(bg, 0.4f))
        ticks(c, cx, cy, r, s, TickStyle.DOT, dl, rOut = 0.82f)
    }

    private fun facePcb(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        bezel(c, cx, cy, r)
        clipFace(c, cx, cy, r)
        disc(c, cx, cy, r, dark(bg, 0.82f))
        circuit(c, cx, cy, r, dark(bg, 0.35f), if (small) 2L else 4L)
        c.restore()
        // Anello a C spesso, aperto a destra verso la lettura.
        ring(c, cx, cy, r * 0.6f, r * 0.08f, bg, 55f, 250f)
        ticks(c, cx, cy, r, s, TickStyle.FINE, dl, rOut = 0.95f)
    }

    private fun faceKitty(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        val face = mix(bg, GREY_50, 0.5f)
        // Testa girata di 3/4 verso sinistra: orecchio vicino (destra) grande, lontano scorciato.
        for (ear in EARS) {
            val r0 = rad(ear.deg)
            path.reset()
            moveP(cx, cy, r * 0.95f, r0 - 0.32f * ear.size)
            lineP(cx, cy, r * (1f + 0.32f * ear.size), r0 + ear.lean)
            lineP(cx, cy, r * 0.95f, r0 + 0.32f * ear.size)
            path.close()
            fillPath(c, GREY_12)
            val w = 0.18f * ear.size * ear.inner
            path.reset()
            moveP(cx, cy, r, r0 - w + (if (ear.deg < -90f) 0.08f else 0f))
            lineP(cx, cy, r * (1f + 0.22f * ear.size), r0 + ear.lean * 0.9f)
            lineP(cx, cy, r, r0 + 0.18f * ear.size)
            path.close()
            fillPath(c, mix(bg, Color.rgb(255, 178, 191), 0.4f))
        }
        bezel(c, cx, cy, r)
        clipFace(c, cx, cy, r)
        fill.shader = RadialGradient(cx - r * 0.35f, cy - r * 0.3f, r * 1.25f, light(face, 0.15f), dark(face, 0.4f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null
        if (small) kittyPaw(c, cx, cy, r, dark(face, 0.5f)) else kittyFace(c, cx, cy, r, face)
        c.restore()
        ring(c, cx, cy, r * 0.86f, r * 0.02f, dl, s.startDeg, s.sweepDeg)
        ticks(c, cx, cy, r, s, TickStyle.TRI, dl, rOut = 0.92f)
    }

    private fun kittyPaw(c: Canvas, cx: Float, cy: Float, r: Float, col: Int) {
        c.save()
        c.translate(cx - r * 0.08f, cy + r * 0.12f)
        c.rotate(-20f)
        c.scale(1.15f, 0.85f)
        disc(c, 0f, 0f, r * 0.26f, col)
        for ((dx, dy) in listOf(-0.36f to -0.28f, -0.13f to -0.5f, 0.13f to -0.5f, 0.35f to -0.26f)) {
            c.save(); c.translate(r * dx, r * dy); c.scale(0.85f, 1f); disc(c, 0f, 0f, r * 0.12f, col); c.restore()
        }
        c.restore()
    }

    private fun kittyFace(c: Canvas, cx: Float, cy: Float, r: Float, face: Int) {
        val col = dark(face, 0.65f)
        val mx = cx - r * 0.28f
        // Occhio lontano schiacciato, occhio vicino tondo, con riflesso.
        for ((ex, ey, sx) in listOf(Triple(mx - r * 0.26f, cy - r * 0.24f, 0.55f), Triple(mx + r * 0.2f, cy - r * 0.25f, 1f))) {
            c.save(); c.translate(ex, ey); c.scale(sx, 1f); disc(c, 0f, 0f, r * 0.1f, col); c.restore()
            disc(c, ex + r * 0.03f * sx, ey - r * 0.035f, r * 0.03f * sx, Color.WHITE)
        }
        // Muso sporgente più chiaro.
        c.save(); c.translate(mx - r * 0.02f, cy + r * 0.02f); c.rotate(-8.6f); c.scale(1f, 0.7f)
        disc(c, 0f, 0f, r * 0.2f, light(face, 0.25f)); c.restore()
        val nx = mx - r * 0.07f
        val ny = cy - r * 0.05f
        path.reset()
        path.moveTo(nx - r * 0.045f, ny); path.lineTo(nx + r * 0.05f, ny + r * 0.005f); path.lineTo(nx - r * 0.005f, ny + r * 0.05f); path.close()
        fillPath(c, mix(col, Color.rgb(217, 115, 128), 0.5f))
        stroke.color = col
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeWidth = r * 0.018f
        path.reset()
        path.moveTo(nx - r * 0.08f, ny + r * 0.1f)
        path.cubicTo(nx - r * 0.04f, ny + r * 0.15f, nx - r * 0.01f, ny + r * 0.12f, nx - r * 0.005f, ny + r * 0.06f)
        path.cubicTo(nx + r * 0.01f, ny + r * 0.13f, nx + r * 0.06f, ny + r * 0.15f, nx + r * 0.11f, ny + r * 0.1f)
        c.drawPath(path, stroke)
        // Baffi: corti sul lato lontano, lunghi e curvi su quello vicino.
        stroke.strokeWidth = r * 0.011f
        for (k in -1..1) {
            c.drawLine(nx - r * 0.12f, ny + r * 0.06f + k * r * 0.03f, nx - r * 0.3f, ny + r * 0.03f + k * r * 0.06f, stroke)
            path.reset()
            path.moveTo(nx + r * 0.13f, ny + r * 0.06f + k * r * 0.03f)
            path.cubicTo(nx + r * 0.3f, ny + r * 0.03f + k * r * 0.05f, nx + r * 0.45f, ny + r * 0.05f + k * r * 0.09f,
                nx + r * 0.55f, ny + r * 0.1f + k * r * 0.13f)
            c.drawPath(path, stroke)
        }
        stroke.strokeCap = Paint.Cap.BUTT
    }

    private fun faceDragon(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale) {
        bezel(c, cx, cy, r)
        clipFace(c, cx, cy, r)
        disc(c, cx, cy, r, dark(bg, 0.85f))
        for (k in 0 until 5) {
            ring(c, cx - r * 0.1f, cy, r * (0.15f + 0.13f * k), r * 0.06f, alpha(dark(bg, 0.62f + 0.05f * k), 0.8f))
        }
        // Testa rivolta a sinistra (specchiata), grande: la lettura ci passa sopra.
        c.save()
        c.translate(cx - r * 0.02f, cy - r * 0.08f)
        c.scale(-1f, 1f)
        dragonHead(c, r * 1.05f, mix(bg, Color.rgb(153, 153, 153), 0.25f), dark(bg, 0.85f))
        c.restore()
        c.restore()
        ring(c, cx, cy, r * 0.98f, r * 0.03f, dark(bg, 0.5f))
        ticks(c, cx, cy, r, s, TickStyle.DOT, dl, rOut = 0.85f)
    }

    private fun faceTarget(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        bezel(c, cx, cy, r)
        clipFace(c, cx, cy, r)
        disc(c, cx, cy, r, dark(bg, 0.85f))
        for (k in 6 downTo 1) disc(c, cx, cy, r * 0.09f * k, mix(dark(bg, 0.8f), light(bg, 0.5f), (6 - k) / 6f))
        c.restore()
        ticks(c, cx, cy, r, s, TickStyle.BAR, dl)
        numbers(c, cx, cy, r, s, dl, if (small) 0.6f else 0.7f, if (small) 0.2f else 0.15f)
    }

    private fun faceOldie(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        fill.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            intArrayOf(grey(0.85f), grey(0.45f), grey(0.8f), grey(0.35f)), floatArrayOf(0f, 0.4f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 1.08f, fill)
        fill.shader = null
        disc(c, cx, cy, r, grey(0.07f))
        // Arco crema largo che porta tacche e numeri, un quarto di tacca oltre gli estremi.
        val extra = s.sweepDeg / ((s.max - s.min) / s.majorStep) * 0.25f
        val start = s.startDeg - extra
        val sweep = s.sweepDeg + 2 * extra
        val cream = mix(bg, Color.rgb(237, 224, 184), 0.75f)
        ring(c, cx, cy, r * 0.74f, r * 0.44f, cream, start, sweep)
        ring(c, cx, cy, r * 0.52f, r * 0.02f, dark(cream, 0.4f), start, sweep)
        ring(c, cx, cy, r * 0.96f, r * 0.02f, dark(cream, 0.4f), start, sweep)
        val dc = mix(dl, Color.rgb(26, 20, 13), 0.8f)
        ticks(c, cx, cy, r, s, TickStyle.FINE, dc, rOut = 0.93f)
        numbers(c, cx, cy, r, s, dc, 0.7f, if (small) 0.2f else 0.15f, typeface = serif)
    }

    private fun faceSport(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        bezel(c, cx, cy, r, GREY_20)
        clipFace(c, cx, cy, r)
        val face = mix(bg, grey(0.6f), 0.65f)
        disc(c, cx, cy, r, face)
        sector(c, cx, cy, r * 0.55f, s.startDeg, s.sweepDeg, dark(face, 0.55f))
        sector(c, cx, cy, r, s.endDeg, 360f - s.sweepDeg, dark(face, 0.4f))
        c.restore()
        ring(c, cx, cy, r * 0.8f, r * 0.012f, GREY_10, s.startDeg, s.sweepDeg)
        ticks(c, cx, cy, r, s, TickStyle.BAR, dl, rOut = 0.97f)
        numbers(c, cx, cy, r, s, grey(0.08f), 0.66f, if (small) 0.2f else 0.14f)
    }

    private fun faceGhost(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        bezel(c, cx, cy, r, GREY_20)
        clipFace(c, cx, cy, r)
        val base = mix(bg, grey(0.55f), 0.6f)
        disc(c, cx, cy, r, base)
        path.reset()
        path.moveTo(cx - r, cy + r * 0.55f); path.lineTo(cx + r * 0.3f, cy - r * 0.2f)
        path.lineTo(cx + r * 0.3f, cy + r); path.lineTo(cx - r, cy + r); path.close()
        fillPath(c, light(base, 0.55f))
        path.reset()
        path.moveTo(cx + r * 0.3f, cy - r * 0.2f); path.lineTo(cx + r, cy - r * 0.6f)
        path.lineTo(cx + r, cy + r); path.lineTo(cx + r * 0.3f, cy + r); path.close()
        fillPath(c, dark(base, 0.25f))
        c.restore()
        ticks(c, cx, cy, r, s, TickStyle.BAR, dl, rOut = 0.95f)
        numbers(c, cx, cy, r, s, dl, 0.7f, if (small) 0.2f else 0.15f, outline = GREY_10,
            sizes = if (small) null else GHOST_SIZES)
    }

    private fun faceAttacker(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale, small: Boolean) {
        bezel(c, cx, cy, r, GREY_20)
        clipFace(c, cx, cy, r)
        val base = mix(bg, grey(0.5f), 0.6f)
        disc(c, cx, cy, r, dark(base, 0.15f))
        // Spicchio chiaro in basso a sinistra, delimitato da una fascia curva scura.
        path.reset()
        path.moveTo(cx - r, cy - r * 0.1f)
        path.cubicTo(cx - r * 0.3f, cy - r * 0.25f, cx + r * 0.05f, cy - r * 0.1f, cx + r * 0.1f, cy + r)
        path.lineTo(cx - r, cy + r); path.close()
        fillPath(c, light(base, 0.6f))
        stroke.color = dark(base, 0.35f); stroke.strokeWidth = r * 0.12f
        c.drawPath(path, stroke)
        path.reset()
        path.moveTo(cx + r * 0.05f, cy - r); path.lineTo(cx + r * 0.25f, cy - r * 0.45f)
        path.lineTo(cx + r, cy - r * 0.45f); path.lineTo(cx + r, cy - r); path.close()
        fillPath(c, light(base, 0.3f))
        c.restore()
        ring(c, cx, cy, r * 0.62f, r * 0.08f, alpha(dl, 0.95f), s.angleAtFraction(0.025f), s.sweepDeg * 0.66f)
        ticks(c, cx, cy, r, s, TickStyle.FINE, dl, rOut = 0.95f)
        // Solo i numeri pari, grandi e contornati.
        numbers(c, cx, cy, r, s, dl, 0.8f, if (small) 0.2f else 0.14f, outline = GREY_10, evenOnly = !small)
    }

    private fun facePricy(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, dl: Int, s: DialScale) {
        val gold = mix(bg, Color.rgb(217, 179, 89), 0.5f)
        disc(c, cx, cy, r * 1.08f, dark(gold, 0.3f))
        ring(c, cx, cy, r * 1.03f, r * 0.05f, gold)
        disc(c, cx, cy, r, grey(0.05f))
        clipFace(c, cx, cy, r)
        // Placca dorata a destra che ospita la lettura.
        path.reset()
        path.moveTo(cx - r * 0.35f, cy - r * 0.5f); path.lineTo(cx + r, cy - r * 0.5f); path.lineTo(cx + r, cy + r * 0.35f)
        path.lineTo(cx + r * 0.2f, cy + r * 0.35f)
        path.cubicTo(cx - r * 0.1f, cy + r * 0.35f, cx - r * 0.15f, cy + r * 0.2f, cx - r * 0.2f, cy + r * 0.05f)
        path.lineTo(cx - r * 0.42f, cy - r * 0.3f)
        path.cubicTo(cx - r * 0.45f, cy - r * 0.42f, cx - r * 0.42f, cy - r * 0.5f, cx - r * 0.35f, cy - r * 0.5f)
        path.close()
        fill.shader = LinearGradient(cx - r * 0.4f, cy - r * 0.5f, cx + r, cy + r * 0.35f,
            intArrayOf(light(gold, 0.2f), gold, dark(gold, 0.35f)), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, fill)
        fill.shader = null
        c.restore()
        ticks(c, cx, cy, r, s, TickStyle.SPARK, dl, rOut = 0.8f)
    }

    // ================================================================== motivi

    /** Fiamme "tribali": lingue a S che salgono dal fondo su tre strati, punta piegata di lato. */
    private fun flames(c: Canvas, cx: Float, cy: Float, r: Float, bg: Int, seed: Long) {
        val rnd = Random(seed)
        val hot = light(mix(bg, Color.rgb(255, 204, 77), 0.3f), 0.1f)
        val layers = listOf(
            FlameLayer(alpha(dark(bg, 0.45f), 0.9f), 9, 0.9f, 1.6f),
            FlameLayer(alpha(dark(bg, 0.15f), 0.9f), 8, 0.6f, 1.2f),
            FlameLayer(alpha(hot, 0.85f), 6, 0.3f, 0.7f)
        )
        for (layer in layers) {
            fill.color = layer.color
            for (k in 0 until layer.count) {
                val bx = -1.1f + (k + rnd.nextFloat()) * 2.2f / layer.count
                val h = layer.hMin + rnd.nextFloat() * (layer.hMax - layer.hMin)
                val side = if (rnd.nextFloat() > 0.35f) 1f else -1f
                val w = 0.2f + rnd.nextFloat() * 0.1f
                val p0x = bx; val p0y = 1.1f
                val p1x = bx - side * 0.25f; val p1y = 1.1f - h * 0.45f
                val p2x = bx + side * 0.35f; val p2y = 1.1f - h * 0.7f
                val p3x = bx + side * 0.18f; val p3y = 1.1f - h
                blade(cx, cy, r, p0x, p0y, p1x, p1y, p2x, p2y, p3x, p3y, w, flip = side)
                c.drawPath(path, fill)
                // Lingua secondaria che si stacca dal fianco.
                if (rnd.nextFloat() > 0.4f) {
                    val qx = bez(p0x, p1x, p2x, p3x, 0.35f)
                    val qy = bez(p0y, p1y, p2y, p3y, 0.35f)
                    blade(cx, cy, r, qx, qy, qx - side * 0.2f, qy - h * 0.15f, qx - side * 0.3f, qy - h * 0.35f,
                        qx - side * 0.15f, qy - h * 0.45f, w * 0.55f, taper0 = 0.15f, flip = -side)
                    c.drawPath(path, fill)
                }
            }
        }
    }

    /** Piste di circuito stampato con piazzole, su griglia a 45°. */
    private fun circuit(c: Canvas, cx: Float, cy: Float, r: Float, col: Int, seed: Long) {
        val rnd = Random(seed)
        val g = r * 0.09f
        stroke.strokeWidth = r * 0.014f
        stroke.strokeCap = Paint.Cap.ROUND
        stroke.strokeJoin = Paint.Join.ROUND
        stroke.color = alpha(col, 0.5f)
        repeat(30) {
            var x = cx + (rnd.nextInt(21) - 10) * g
            var y = cy + (rnd.nextInt(21) - 10) * g
            path.reset()
            path.moveTo(x, y)
            repeat(2 + rnd.nextInt(3)) {
                val d = PCB_DIRS[rnd.nextInt(PCB_DIRS.size)]
                val k = 1 + rnd.nextInt(3)
                x += d.first * g * k
                y += d.second * g * k
                path.lineTo(x, y)
            }
            c.drawPath(path, stroke)
            disc(c, x, y, r * 0.022f, alpha(col, 0.6f))
        }
        stroke.strokeCap = Paint.Cap.BUTT
        stroke.strokeJoin = Paint.Join.MITER
    }

    /** Testa di drago di profilo (rivolta a destra; specchiarla per guardare a sinistra), a lame. */
    private fun dragonHead(c: Canvas, s: Float, col: Int, cut: Int) {
        fun b(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float,
              w: Float, taper0: Float = 0f, flip: Float = 1f, color: Int = col) {
            blade(0f, 0f, s, x0, y0, x1, y1, x2, y2, x3, y3, w, taper0, flip)
            fillPath(c, color)
        }
        // Muso superiore con la punta del naso arricciata.
        b(-0.25f, -0.12f, 0.05f, -0.28f, 0.4f, -0.2f, 0.62f, -0.12f, 0.16f)
        b(0.5f, -0.12f, 0.58f, -0.18f, 0.6f, -0.26f, 0.54f, -0.3f, 0.05f, taper0 = 0.2f)
        // Mascella inferiore aperta.
        b(-0.18f, 0.06f, 0.1f, 0.06f, 0.3f, 0.12f, 0.5f, 0.06f, 0.11f, flip = -1f)
        // Corna all'indietro.
        b(0.05f, -0.18f, -0.1f, -0.45f, -0.4f, -0.55f, -0.75f, -0.42f, 0.13f)
        b(-0.02f, -0.1f, -0.25f, -0.3f, -0.5f, -0.3f, -0.72f, -0.18f, 0.1f)
        // Criniera dalla guancia.
        b(-0.1f, 0f, -0.35f, -0.05f, -0.6f, 0.05f, -0.78f, 0f, 0.11f, flip = -1f)
        b(-0.1f, 0.08f, -0.35f, 0.15f, -0.55f, 0.3f, -0.72f, 0.28f, 0.11f, flip = -1f)
        b(-0.08f, 0.14f, -0.25f, 0.35f, -0.4f, 0.5f, -0.58f, 0.55f, 0.1f, flip = -1f)
        // Barbigli e collo.
        b(0.15f, 0.13f, 0.15f, 0.3f, 0.05f, 0.42f, -0.12f, 0.48f, 0.08f)
        b(0.3f, 0.13f, 0.32f, 0.25f, 0.28f, 0.35f, 0.2f, 0.4f, 0.05f)
        b(-0.15f, 0.2f, -0.1f, 0.45f, -0.25f, 0.65f, -0.45f, 0.8f, 0.13f)
        // Occhio ritagliato, sopracciglio a lama, narice.
        b(0.02f, -0.15f, 0.1f, -0.2f, 0.18f, -0.2f, 0.26f, -0.16f, 0.035f, taper0 = 0.4f, color = cut)
        b(-0.05f, -0.24f, 0.08f, -0.32f, 0.2f, -0.3f, 0.32f, -0.24f, 0.04f, taper0 = 0.3f)
        b(0.44f, -0.18f, 0.48f, -0.2f, 0.51f, -0.19f, 0.53f, -0.16f, 0.02f, taper0 = 0.4f, color = cut)
        // Denti.
        for (x in floatArrayOf(0.18f, 0.3f, 0.42f)) {
            path.reset()
            path.moveTo((x - 0.03f) * s, -0.07f * s); path.lineTo(x * s, 0f); path.lineTo((x + 0.03f) * s, -0.08f * s)
            path.close()
            fillPath(c, col)
        }
    }

    /**
     * Lama affusolata lungo una Bézier cubica (coordinate unitarie × [s] + origine): larga [w0]
     * alla base, a punta in fondo; [taper0] > 0 affila anche l'attacco. Lascia il risultato in [path].
     */
    private fun blade(
        ox: Float, oy: Float, s: Float,
        x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float,
        w0: Float, taper0: Float = 0f, flip: Float = 1f
    ) {
        val n = BLADE_SAMPLES
        val px = FloatArray(n + 1) { bez(x0, x1, x2, x3, it / n.toFloat()) }
        val py = FloatArray(n + 1) { bez(y0, y1, y2, y3, it / n.toFloat()) }
        val lx = FloatArray(n + 1); val ly = FloatArray(n + 1)
        val rx = FloatArray(n + 1); val ry = FloatArray(n + 1)
        val kl = 0.5f + 0.5f * flip
        val kr = 0.5f - 0.5f * flip * 0.6f
        for (i in 0..n) {
            val t = i / n.toFloat()
            val a = maxOf(i - 1, 0); val b = min(i + 1, n)
            val dx = px[b] - px[a]; val dy = py[b] - py[a]
            val len = hypot(dx, dy).takeIf { it > 0f } ?: 1f
            val nx = -dy / len; val ny = dx / len
            var w = w0 * (1f - t).pow(0.9f)
            if (taper0 > 0f) w *= min(1f, t / taper0).pow(0.6f)
            lx[i] = px[i] + nx * w * kl; ly[i] = py[i] + ny * w * kl
            rx[i] = px[i] - nx * w * kr; ry[i] = py[i] - ny * w * kr
        }
        path.reset()
        path.moveTo(ox + lx[0] * s, oy + ly[0] * s)
        for (i in 1..n) path.lineTo(ox + lx[i] * s, oy + ly[i] * s)
        for (i in n downTo 0) path.lineTo(ox + rx[i] * s, oy + ry[i] * s)
        path.close()
    }

    // ================================================================== tacche, numeri, lancette

    private enum class TickStyle { BAR, DOT, TRI, SPARK, FINE }
    private enum class NeedleShape { TAPER, WEDGE, THIN, MATCH }

    private fun ticks(c: Canvas, cx: Float, cy: Float, r: Float, s: DialScale, style: TickStyle, col: Int, rOut: Float = 0.9f) {
        val majors = ((s.max - s.min) / s.majorStep).toInt()
        val n = majors * s.minorsPerMajor
        for (i in 0..n) {
            val major = i % s.minorsPerMajor == 0
            val even = i % 2 == 0
            val a = rad(s.angleAtFraction(i / n.toFloat()))
            val ca = cos(a); val sa = sin(a)
            fill.color = col
            stroke.color = col
            when (style) {
                TickStyle.BAR -> if (major || even) {
                    stroke.strokeWidth = r * if (major) 0.035f else 0.018f
                    val inner = rOut - if (major) 0.1f else 0.05f
                    c.drawLine(cx + r * rOut * ca, cy + r * rOut * sa, cx + r * inner * ca, cy + r * inner * sa, stroke)
                }
                TickStyle.FINE -> {
                    stroke.strokeWidth = r * if (major) 0.03f else 0.012f
                    val inner = rOut - if (major) 0.09f else 0.045f
                    c.drawLine(cx + r * rOut * ca, cy + r * rOut * sa, cx + r * inner * ca, cy + r * inner * sa, stroke)
                }
                TickStyle.DOT -> if (major) disc(c, cx + r * rOut * ca, cy + r * rOut * sa, r * 0.05f, col)
                TickStyle.TRI -> if (major || even) {
                    val sz = r * if (major) 0.045f else 0.025f
                    c.save()
                    c.translate(cx + r * rOut * ca, cy + r * rOut * sa)
                    c.rotate(Math.toDegrees(a.toDouble()).toFloat() + 90f)
                    path.reset()
                    path.moveTo(0f, sz); path.lineTo(-sz * 0.8f, -sz * 0.6f); path.lineTo(sz * 0.8f, -sz * 0.6f); path.close()
                    c.drawPath(path, fill)
                    c.restore()
                }
                TickStyle.SPARK -> if (major) spark(c, cx + r * rOut * ca, cy + r * rOut * sa, r * 0.07f, col)
            }
        }
        // Zona rossa: arco sul bordo esterno.
        val start = s.angle(s.redFrom)
        ring(c, cx, cy, r * (rOut - 0.035f), r * 0.07f, RED_ZONE, start, s.endDeg - start)
    }

    private fun spark(c: Canvas, x: Float, y: Float, size: Float, col: Int) {
        fill.shader = RadialGradient(x, y, size * 0.6f, alpha(light(col, 0.6f), 0.9f), alpha(col, 0f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, size * 0.6f, fill)
        fill.shader = null
        fill.color = light(col, 0.5f)
        for (k in 0 until 4) {
            c.save()
            c.translate(x, y)
            c.rotate(k * 90f + 17f)
            path.reset()
            path.moveTo(0f, -size); path.lineTo(size * 0.12f, 0f); path.lineTo(0f, size * 0.12f); path.lineTo(-size * 0.12f, 0f); path.close()
            c.drawPath(path, fill)
            c.restore()
        }
    }

    private fun numbers(
        c: Canvas, cx: Float, cy: Float, r: Float, s: DialScale, col: Int, at: Float, size: Float,
        typeface: Typeface = italic, outline: Int? = null, sizes: FloatArray? = null, evenOnly: Boolean = false
    ) {
        text.typeface = typeface
        s.labels.forEachIndexed { i, label ->
            if (label == null || (evenOnly && i % 2 == 1)) return@forEachIndexed
            val a = rad(s.angle(s.min + i * s.majorStep))
            val x = cx + r * at * cos(a)
            val y = cy + r * at * sin(a)
            text.textSize = r * size * (sizes?.getOrNull(i) ?: 1f)
            // Centrato verticalmente sul punto (altezza delle cifre ≈ 0.72 × textSize).
            val baseline = y + text.textSize * 0.36f
            if (outline != null) {
                text.style = Paint.Style.STROKE
                text.strokeWidth = text.textSize * 0.14f
                text.strokeJoin = Paint.Join.ROUND
                text.color = outline
                c.drawText(label, x, baseline, text)
            }
            text.style = Paint.Style.FILL
            text.color = col
            c.drawText(label, x, baseline, text)
        }
    }

    private fun needle(c: Canvas, cx: Float, cy: Float, r: Float, angleDeg: Float, col: Int, shape: NeedleShape, length: Float = 0.85f) {
        val l = length * r
        c.save()
        c.translate(cx, cy)
        c.rotate(angleDeg)
        when (shape) {
            NeedleShape.TAPER -> {
                path.reset()
                path.moveTo(-r * 0.05f, -r * 0.03f); path.lineTo(l, -r * 0.007f); path.lineTo(l, r * 0.007f); path.lineTo(-r * 0.05f, r * 0.03f); path.close()
                fill.shader = LinearGradient(0f, -r * 0.03f, 0f, r * 0.03f, light(col, 0.4f), dark(col, 0.3f), Shader.TileMode.CLAMP)
                c.drawPath(path, fill)
                fill.shader = null
            }
            NeedleShape.WEDGE -> {
                path.reset()
                path.moveTo(r * 0.45f, -r * 0.07f); path.lineTo(l, -r * 0.02f); path.lineTo(l, r * 0.03f); path.lineTo(r * 0.45f, r * 0.06f); path.close()
                fill.shader = LinearGradient(0f, -r * 0.07f, 0f, r * 0.07f, light(col, 0.3f), dark(col, 0.35f), Shader.TileMode.CLAMP)
                c.drawPath(path, fill)
                fill.shader = null
            }
            NeedleShape.THIN -> {
                stroke.color = col
                stroke.strokeWidth = r * 0.022f
                stroke.strokeCap = Paint.Cap.ROUND
                c.drawLine(0f, 0f, l, 0f, stroke)
                stroke.strokeCap = Paint.Cap.BUTT
            }
            NeedleShape.MATCH -> {
                stroke.color = col
                stroke.strokeWidth = r * 0.03f
                c.drawLine(0f, 0f, l * 0.95f, 0f, stroke)
            }
        }
        c.restore()
    }

    // ================================================================== primitive

    private fun bezel(c: Canvas, cx: Float, cy: Float, r: Float, col: Int = GREY_12) {
        disc(c, cx, cy, r * 1.07f, col)
        ring(c, cx, cy, r * 1.035f, r * 0.012f, light(col, 0.25f))
    }

    private fun clipFace(c: Canvas, cx: Float, cy: Float, r: Float) {
        c.save()
        path.reset()
        path.addCircle(cx, cy, r, Path.Direction.CW)
        c.clipPath(path)
    }

    private fun chromeHub(c: Canvas, cx: Float, cy: Float, r: Float, col: Int = grey(0.85f)) {
        fill.shader = RadialGradient(cx - r * 0.3f, cy - r * 0.3f, r * 1.3f, light(col, 0.7f), dark(col, 0.45f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, fill)
        fill.shader = null
    }

    private fun disc(c: Canvas, x: Float, y: Float, r: Float, col: Int) {
        fill.color = col
        c.drawCircle(x, y, r, fill)
    }

    private fun ring(c: Canvas, cx: Float, cy: Float, r: Float, w: Float, col: Int, startDeg: Float = 0f, sweepDeg: Float = 360f) {
        stroke.color = col
        stroke.strokeWidth = w
        if (abs(sweepDeg) >= 360f) {
            c.drawCircle(cx, cy, r, stroke)
        } else {
            oval.set(cx - r, cy - r, cx + r, cy + r)
            c.drawArc(oval, startDeg, sweepDeg, false, stroke)
        }
    }

    private fun sector(c: Canvas, cx: Float, cy: Float, r: Float, startDeg: Float, sweepDeg: Float, col: Int) {
        fill.color = col
        oval.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(oval, startDeg, sweepDeg, true, fill)
    }

    private fun fillPath(c: Canvas, col: Int) {
        fill.color = col
        c.drawPath(path, fill)
    }

    private fun moveP(cx: Float, cy: Float, r: Float, a: Float) = path.moveTo(cx + r * cos(a), cy + r * sin(a))
    private fun lineP(cx: Float, cy: Float, r: Float, a: Float) = path.lineTo(cx + r * cos(a), cy + r * sin(a))

    private class FlameLayer(val color: Int, val count: Int, val hMin: Float, val hMax: Float)
    private class Ear(val deg: Float, val size: Float, val lean: Float, val inner: Float)

    companion object {
        /** Quanto le decorazioni possono sporgere oltre il raggio (per dimensionare la Bitmap). */
        const val OVERHANG = 1.36f

        private const val BLADE_SAMPLES = 32
        private val RED_ZONE = Color.rgb(184, 26, 31)
        private val GREY_10 = Color.rgb(26, 26, 26)
        private val GREY_12 = Color.rgb(31, 31, 31)
        private val GREY_20 = Color.rgb(51, 51, 51)
        private val GREY_50 = Color.rgb(128, 128, 128)
        private val GHOST_SIZES = floatArrayOf(0.9f, 1.2f, 0.9f, 1.3f, 0.9f, 1.3f, 0.9f, 1.2f, 0.9f)
        private val PCB_DIRS = listOf(1 to 0, 0 to 1, 0 to -1, -1 to 0, 1 to 1, 1 to -1)
        private val EARS = listOf(Ear(-130f, 0.78f, -0.12f, 0.35f), Ear(-60f, 1f, 0.04f, 1f))

        private fun rad(deg: Float) = Math.toRadians(deg.toDouble()).toFloat()
        private fun bez(a: Float, b: Float, c: Float, d: Float, t: Float): Float {
            val u = 1 - t
            return u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * c + t * t * t * d
        }

        fun grey(v: Float): Int = (v * 255).toInt().let { Color.rgb(it, it, it) }

        fun mix(a: Int, b: Int, t: Float): Int = Color.argb(
            Color.alpha(a),
            (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
            (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
            (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
        )

        fun dark(c: Int, t: Float): Int = mix(c, Color.BLACK, t)
        fun light(c: Int, t: Float): Int = mix(c, Color.WHITE, t)
        fun alpha(c: Int, a: Float): Int = (c and 0x00FFFFFF) or ((a * 255).toInt() shl 24)
    }
}
