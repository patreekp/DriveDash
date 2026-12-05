package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

private val BOX_FILL = Color.parseColor("#D9120E0E")
private val BORDER_LIGHT = Color.parseColor("#C4CB8A")
private val BORDER_DARK = Color.parseColor("#3A3D24")
private val HEADER = Color.parseColor("#9A9A9A")
private val LINE = Color.WHITE
private val SHADOW = Color.parseColor("#C0000000")
// Riquadro vuoto (nessun brano): grigio traslucido senza bordo, come nel gioco a radio spenta.
private val EMPTY_FILL = Color.parseColor("#8C5A5C58")

// Proporzioni della cornice: la parte sinistra del bordo superiore è più alta (linguetta
// dell'intestazione) e scende con una diagonale a circa un terzo della larghezza.
private const val TAB_END_FRACTION = 0.29f
private const val TAB_DIAGONAL_FRACTION = 0.03f
private const val TAB_DROP_FRACTION = 0.11f

/**
 * Riquadro "brano in riproduzione" in alto a sinistra dell'HUD: intestazione piccola grigia,
 * poi artista, "titolo" tra virgolette e album, in corsivo bianco. Cornice scura traslucida
 * con bordo verde-oliva chiaro e linguetta sul lato superiore sinistro.
 *
 * Sempre visibile: senza brano è un semplice rettangolo grigio traslucido arrotondato, senza
 * bordo né testo (come nel gioco), così le zone di tocco restano usabili per riprendere.
 *
 * Tre zone di tocco invisibili, in terzi orizzontali del riquadro: sinistra brano precedente,
 * centro play/pausa, destra brano successivo (vedi [onZoneTapped]).
 */
class HudNowPlayingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var artist = ""
    private var title = ""
    private var album = ""

    private val framePath = Path()
    private val emptyRect = android.graphics.RectF()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = BOX_FILL
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val italicBold = Typeface.create("sans-serif", Typeface.BOLD_ITALIC)
    private val italic = Typeface.create("sans-serif", Typeface.ITALIC)

    enum class Zone { PREVIOUS, PLAY_PAUSE, NEXT }

    var onZoneTapped: ((Zone) -> Unit)? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return onZoneTapped != null
            MotionEvent.ACTION_UP -> {
                val third = width / 3f
                val zone = when {
                    event.x < third -> Zone.PREVIOUS
                    event.x < third * 2f -> Zone.PLAY_PAUSE
                    else -> Zone.NEXT
                }
                performClick()
                onZoneTapped?.invoke(zone)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    fun setTrack(artist: String?, title: String?, album: String?) {
        this.artist = artist.orEmpty()
        this.title = title.orEmpty()
        this.album = album.orEmpty()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val inset = h * 0.02f
        val left = inset
        val right = w - inset
        val top = inset
        val bottom = h - inset
        val tabEnd = w * TAB_END_FRACTION
        val diagonal = w * TAB_DIAGONAL_FRACTION
        val bodyTop = top + h * TAB_DROP_FRACTION
        val corner = h * 0.04f
        framePath.reset()
        framePath.moveTo(left + corner, top)
        framePath.lineTo(tabEnd, top)
        framePath.lineTo(tabEnd + diagonal, bodyTop)
        framePath.lineTo(right - corner, bodyTop)
        framePath.quadTo(right, bodyTop, right, bodyTop + corner)
        framePath.lineTo(right, bottom - corner)
        framePath.quadTo(right, bottom, right - corner, bottom)
        framePath.lineTo(left + corner, bottom)
        framePath.quadTo(left, bottom, left, bottom - corner)
        framePath.lineTo(left, top + corner)
        framePath.quadTo(left, top, left + corner, top)
        framePath.close()
        emptyRect.set(left, top, right, bottom)
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        if (artist.isEmpty() && title.isEmpty() && album.isEmpty()) {
            fill.color = EMPTY_FILL
            canvas.drawRoundRect(emptyRect, h * 0.08f, h * 0.08f, fill)
            fill.color = BOX_FILL
            return
        }
        canvas.drawPath(framePath, fill)
        stroke.color = BORDER_DARK
        stroke.strokeWidth = h * 0.035f
        canvas.drawPath(framePath, stroke)
        stroke.color = BORDER_LIGHT
        stroke.strokeWidth = h * 0.018f
        canvas.drawPath(framePath, stroke)

        val x = width * 0.025f
        val maxWidth = width * 0.95f
        drawLine(canvas, "DRIVEDASH TRAX", x, h * 0.17f, h * 0.11f, italic, HEADER, maxWidth)
        drawLine(canvas, artist, x, h * 0.42f, h * 0.2f, italicBold, LINE, maxWidth)
        drawLine(canvas, if (title.isEmpty()) "" else "\"$title\"", x, h * 0.66f, h * 0.2f, italicBold, LINE, maxWidth)
        drawLine(canvas, album, x, h * 0.9f, h * 0.2f, italicBold, LINE, maxWidth)
    }

    private fun drawLine(
        canvas: Canvas, value: String, x: Float, baseline: Float, size: Float,
        typeface: Typeface, color: Int, maxWidth: Float
    ) {
        if (value.isEmpty()) return
        text.typeface = typeface
        text.textSize = size
        text.setShadowLayer(size * 0.08f, size * 0.04f, size * 0.04f, SHADOW)
        text.color = color
        val fitted = TextUtils.ellipsize(value, text, maxWidth, TextUtils.TruncateAt.END).toString()
        canvas.drawText(fitted, x, baseline, text)
    }
}
