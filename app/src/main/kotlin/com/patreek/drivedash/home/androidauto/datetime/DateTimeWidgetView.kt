package com.patreek.drivedash.home.androidauto.datetime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import com.patreek.drivedash.core.util.SystemClockFormatter

/**
 * Widget leggero data/ora sovrapposto alla mappa. Aggiornato dal Fragment (ACTION_TIME_TICK
 * o ticker a 30s — vedi AndroidAutoHomeFragment), mai con un Timer/thread proprio.
 *
 * Implementa onMeasure() esplicitamente: una View custom senza misurazione propria, usata
 * con wrap_content, altrimenti collassa a dimensione (quasi) nulla e non disegna nulla di
 * visibile — bug riscontrato sul dispositivo reale.
 */
class DateTimeWidgetView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var timeText: String = SystemClockFormatter.formatTime()
    private var dateText: String = SystemClockFormatter.formatDate()

    private val lineGap = dp(6f)

    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB3000000.toInt()
    }
    private val backgroundRect = RectF()
    private val cornerRadius = dp(16f)

    fun refresh() {
        timeText = SystemClockFormatter.formatTime()
        dateText = SystemClockFormatter.formatDate()
        invalidate()
    }

    // Card grande (1/4 larghezza x 1/3 altezza schermo, assegnata via ConstraintLayout):
    // la dimensione è imposta dal parent (matchConstraint), qui si scala solo il testo in
    // proporzione a quanto spazio è stato effettivamente dato.
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        timePaint.textSize = h * 0.22f
        datePaint.textSize = h * 0.09f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        backgroundRect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(backgroundRect, cornerRadius, cornerRadius, backgroundPaint)

        val centerX = width / 2f
        val blockHeight = timePaint.textSize + lineGap + datePaint.textSize
        val top = (height - blockHeight) / 2f
        canvas.drawText(timeText, centerX, top + timePaint.textSize, timePaint)
        canvas.drawText(dateText, centerX, top + timePaint.textSize + lineGap + datePaint.textSize, datePaint)
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
}
