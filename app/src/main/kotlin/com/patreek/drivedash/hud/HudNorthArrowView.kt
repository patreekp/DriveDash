package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Colori campionati dal riferimento (freccia direzionale 3D del gioco).
private val GLOW = Color.parseColor("#6FE6FF")
private val OUTLINE = Color.parseColor("#EAFFF0")
private val SIDE_DARK = Color.parseColor("#03243C")
private val SIDE_LIGHT = Color.parseColor("#0B3E8A")
// Bande orizzontali della faccia superiore (riflessi), dall'alto verso il basso dello schermo.
private val TOP_COLORS = intArrayOf(
    Color.parseColor("#142C8C"), Color.parseColor("#1236B0"), Color.parseColor("#2A8FD8"),
    Color.parseColor("#6BE0EA"), Color.parseColor("#2CA9D8"), Color.parseColor("#1750A7"),
    Color.parseColor("#1E5CC8"), Color.parseColor("#2A7EDC"), Color.parseColor("#1951A5")
)
private val TOP_STOPS = floatArrayOf(0f, 0.16f, 0.3f, 0.37f, 0.44f, 0.58f, 0.72f, 0.86f, 1f)

// Sagoma della freccia sul piano stradale (x a destra, z in avanti), punta verso +z.
private val SHAPE_X = floatArrayOf(0f, 0.5f, 0.5f, 0.29f, 0.29f, -0.29f, -0.29f, -0.5f, -0.5f)
private val SHAPE_Z = floatArrayOf(0.62f, 0.12f, -0.02f, -0.02f, -0.6f, -0.6f, -0.02f, -0.02f, 0.12f)
private const val THICKNESS = 0.1f
// Inclinazione della vista (gradi dall'orizzontale) e distanza della camera per la prospettiva.
private const val TILT_DEG = 44.0
private const val CAMERA_DISTANCE = 4f
private const val SMOOTHING = 0.15f

/**
 * Freccia 3D blu "appoggiata" sulla strada, come quella direzionale del gioco: qui, non avendo
 * navigazione, punta sempre il Nord. La mappa è heading-up, quindi ruota di -bearing attorno
 * all'asse verticale; proiezione prospettica fatta a mano (estrusione + facce laterali visibili).
 */
class HudNorthArrowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var targetAngle = 0f
    private var shownAngle = 0f

    private val n = SHAPE_X.size
    private val topX = FloatArray(n)
    private val topY = FloatArray(n)
    private val botX = FloatArray(n)
    private val botY = FloatArray(n)
    private val path = Path()
    private val silhouette = Path()
    private val face = Path()
    private val bounds = RectF()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = GLOW
    }
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = OUTLINE
    }

    init {
        // BlurMaskFilter non è accelerato in hardware sotto API 28 (head unit: API 27).
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    /** Bearing di marcia in gradi (0 = verso Nord): la freccia punta il Nord relativo. */
    fun setHeading(bearing: Float) {
        targetAngle = -bearing
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        var diff = (targetAngle - shownAngle) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        shownAngle += diff * SMOOTHING
        if (abs(diff) > 0.3f) postInvalidateOnAnimation() else shownAngle = targetAngle

        val scale = minOf(width * 0.84f / 1.6f, height * 0.8f / 1.15f)
        project(scale)

        // Contorno della sagoma intera (faccia superiore + fianchi visibili).
        silhouette.reset()
        polygon(silhouette, topX, topY)
        for (i in 0 until n) {
            val j = (i + 1) % n
            quad(face, i, j)
            silhouette.op(face, Path.Op.UNION)
        }

        glow.strokeWidth = scale * 0.13f
        glow.maskFilter = BlurMaskFilter(scale * 0.07f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(silhouette, glow)
        outline.strokeWidth = scale * 0.05f
        outline.maskFilter = BlurMaskFilter(scale * 0.012f, BlurMaskFilter.Blur.NORMAL)
        canvas.drawPath(silhouette, outline)

        // Fianchi visibili (normale rivolta verso la camera), dal più lontano al più vicino.
        val rad = Math.toRadians(shownAngle.toDouble())
        val ca = cos(rad).toFloat()
        val sa = sin(rad).toFloat()
        val area = signedArea()
        val visible = (0 until n).mapNotNull { i ->
            val j = (i + 1) % n
            val ex = SHAPE_X[j] - SHAPE_X[i]
            val ez = SHAPE_Z[j] - SHAPE_Z[i]
            // Normale uscente nel piano, poi ruotata come la freccia.
            var nx = if (area > 0) ez else -ez
            var nz = if (area > 0) -ex else ex
            val len = kotlin.math.sqrt(nx * nx + nz * nz)
            nx /= len; nz /= len
            val rx = nx * ca + nz * sa
            val rz = -nx * sa + nz * ca
            if (rz < 0f) Triple(i, rx, (topY[i] + topY[j]) / 2f) else null
        }.sortedBy { it.third }
        for ((i, rx, _) in visible) {
            quad(face, i, (i + 1) % n)
            fill.shader = null
            fill.color = blend(SIDE_DARK, SIDE_LIGHT, (1f - rx) / 2f)
            canvas.drawPath(face, fill)
        }

        polygon(path, topX, topY)
        path.computeBounds(bounds, true)
        fill.shader = LinearGradient(
            0f, bounds.top, 0f, bounds.bottom, TOP_COLORS, TOP_STOPS, Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, fill)
        fill.shader = null
    }

    private fun project(scale: Float) {
        val rad = Math.toRadians(shownAngle.toDouble())
        val ca = cos(rad).toFloat()
        val sa = sin(rad).toFloat()
        val t = Math.toRadians(TILT_DEG)
        val st = sin(t).toFloat()
        val ct = cos(t).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        for (i in 0 until n) {
            val x = SHAPE_X[i] * ca + SHAPE_Z[i] * sa
            val z = -SHAPE_X[i] * sa + SHAPE_Z[i] * ca
            for (top in listOf(true, false)) {
                val y = if (top) THICKNESS / 2f else -THICKNESS / 2f
                val up = y * ct + z * st
                val depth = y * st - z * ct
                val s = CAMERA_DISTANCE / (CAMERA_DISTANCE - depth) * scale
                val px = cx + x * s
                val py = cy - up * s
                if (top) { topX[i] = px; topY[i] = py } else { botX[i] = px; botY[i] = py }
            }
        }
    }

    private fun polygon(target: Path, xs: FloatArray, ys: FloatArray) {
        target.reset()
        target.moveTo(xs[0], ys[0])
        for (i in 1 until n) target.lineTo(xs[i], ys[i])
        target.close()
    }

    private fun quad(target: Path, i: Int, j: Int) {
        target.reset()
        target.moveTo(topX[i], topY[i])
        target.lineTo(topX[j], topY[j])
        target.lineTo(botX[j], botY[j])
        target.lineTo(botX[i], botY[i])
        target.close()
    }

    private fun signedArea(): Float {
        var a = 0f
        for (i in 0 until n) {
            val j = (i + 1) % n
            a += SHAPE_X[i] * SHAPE_Z[j] - SHAPE_X[j] * SHAPE_Z[i]
        }
        return a
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        val k = f.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        )
    }
}
