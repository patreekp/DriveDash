package com.patreek.drivedash.core.ui

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup

/**
 * ViewGroup che posiziona i figli con coordinate percentuali assolute (x,y,w,h in 0..100,
 * relative alle proprie dimensioni) — stesso modello matematico dell'editor web usato per
 * disegnare il layout della dashboard OBD, per corrispondenza 1:1 tra quanto configurato e
 * quanto renderizzato. Va usato dentro un contenitore già vincolato al rapporto d'aspetto
 * dell'immagine di sfondo (vedi fragment_obd_dashboard.xml), così le percentuali restano
 * coerenti qualunque sia la risoluzione reale dello schermo.
 */
class PercentPositionLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    class LayoutParams(val xPct: Float, val yPct: Float, val wPct: Float, val hPct: Float) :
        ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val lp = child.layoutParams as? LayoutParams
            val childWidthSpec: Int
            val childHeightSpec: Int
            if (lp != null) {
                childWidthSpec = MeasureSpec.makeMeasureSpec((lp.wPct / 100f * width).toInt(), MeasureSpec.EXACTLY)
                childHeightSpec = MeasureSpec.makeMeasureSpec((lp.hPct / 100f * height).toInt(), MeasureSpec.EXACTLY)
            } else {
                // Figli senza LayoutParams percentuali (es. lo sfondo): riempiono tutto.
                childWidthSpec = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
                childHeightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            }
            child.measure(childWidthSpec, childHeightSpec)
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val height = b - t
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val lp = child.layoutParams as? LayoutParams
            if (lp == null) {
                // Figli senza LayoutParams percentuali (es. lo sfondo): riempiono tutto.
                child.layout(0, 0, width, height)
                continue
            }
            val left = (lp.xPct / 100f * width).toInt()
            val top = (lp.yPct / 100f * height).toInt()
            child.layout(left, top, left + child.measuredWidth, top + child.measuredHeight)
        }
    }

    fun addPercentChild(child: View, xPct: Float, yPct: Float, wPct: Float, hPct: Float) {
        addView(child, LayoutParams(xPct, yPct, wPct, hPct))
    }
}
