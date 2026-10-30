package com.patreek.drivedash.home.carplay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import com.patreek.drivedash.R
import com.patreek.drivedash.core.util.resolveThemeColor

/**
 * Cella della griglia CarPlay-style: icona arrotondata + etichetta sotto. Canvas custom view
 * (no libreria immagini esterna): i Paint sono creati una sola volta in init{}, mai in onDraw.
 */
class GridIconView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var icon: Bitmap? = null
    private var label: String = ""

    private val iconCornerRadiusPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 18f, resources.displayMetrics
    )
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // Valore iniziale provvisorio (segue il tema): CarPlayHomeFragment lo sovrascrive subito
        // con il colore corretto in base alla luminanza dello sfondo scelto (vedi setLabelColor).
        color = context.resolveThemeColor(R.attr.colorOnSurface)
        textAlign = Paint.Align.CENTER
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, resources.displayMetrics)
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconRect = RectF()

    fun setIcon(bitmap: Bitmap) {
        icon = bitmap
        invalidate()
    }

    /** Da chiamare quando la view viene riciclata per uno slot senza icona risolvibile. */
    fun clearIcon() {
        icon = null
        invalidate()
    }

    fun setLabel(text: String) {
        label = text
        invalidate()
    }

    /** Colore dell'etichetta, scelto da CarPlayHomeFragment in base alla luminanza dello
     * sfondo corrente (bianco su sfondi scuri, nero su sfondi chiari). */
    fun setLabelColor(color: Int) {
        if (labelPaint.color == color) return
        labelPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val iconSize = (width.coerceAtMost((height * 0.72f).toInt())).toFloat()
        val left = (width - iconSize) / 2f
        iconRect.set(left, 0f, left + iconSize, iconSize)

        icon?.let { bitmap ->
            iconPaint.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = android.graphics.Matrix()
            val scale = iconSize / bitmap.width
            matrix.setScale(scale, scale)
            matrix.postTranslate(iconRect.left, iconRect.top)
            iconPaint.shader?.setLocalMatrix(matrix)
            canvas.drawRoundRect(iconRect, iconCornerRadiusPx, iconCornerRadiusPx, iconPaint)
        }

        if (label.isNotEmpty()) {
            val textY = iconRect.bottom + labelPaint.textSize + 8f
            canvas.drawText(label, width / 2f, textY, labelPaint)
        }
    }
}
