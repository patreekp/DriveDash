package com.patreek.drivedash.hud

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View

// Verde-limone campionato dal riferimento ("Beacon Hill West").
private val STREET_FILL = Color.parseColor("#CCF289")
// Quanto resta a schermo il nome prima di sparire, e durata delle dissolvenze.
private const val SHOW_MS = 4000L
private const val FADE_MS = 350L

/**
 * Nome della via come nel gioco: verde-limone chiaro, grassetto condensato corsivo, maiuscole e
 * minuscole come da mappa, nessun contorno. Appare quando il GPS rileva un cambio di strada,
 * resta [SHOW_MS] e poi svanisce.
 */
class HudStreetNameView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var street = ""
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD_ITALIC)
        isFakeBoldText = true // il riferimento è un "black" condensato, più pieno del bold
        textAlign = Paint.Align.CENTER
    }
    private val hideRunnable = Runnable {
        animate().alpha(0f).setDuration(FADE_MS).withEndAction { visibility = INVISIBLE }.start()
    }

    fun showStreet(name: String) {
        street = name
        removeCallbacks(hideRunnable)
        animate().cancel()
        if (visibility != VISIBLE) {
            alpha = 0f
            visibility = VISIBLE
        }
        animate().alpha(1f).setDuration(FADE_MS).start()
        postDelayed(hideRunnable, SHOW_MS)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hideRunnable)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (street.isEmpty()) return
        val h = height.toFloat()
        text.textSize = h * 0.8f
        val fitted = TextUtils.ellipsize(street, text, width * 0.96f, TextUtils.TruncateAt.END).toString()
        val x = width / 2f
        val baseline = h * 0.8f
        text.color = STREET_FILL
        canvas.drawText(fitted, x, baseline, text)
    }
}
