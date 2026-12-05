package com.patreek.drivedash.core.ui

import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import com.patreek.drivedash.R

/** Ricostruisce i puntini del pill indicatore pagine (stesso aspetto in home CarPlay e dash OBD). */
fun LinearLayout.renderPageDots(count: Int, selected: Int) {
    removeAllViews()
    repeat(count) {
        val dot = ImageView(context).apply {
            layoutParams = ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(4, 0, 4, 0) }
        }
        addView(dot)
    }
    selectPageDot(selected)
}

fun LinearLayout.selectPageDot(selected: Int) {
    for (i in 0 until childCount) {
        (getChildAt(i) as? ImageView)?.setImageResource(
            if (i == selected) R.drawable.dot_selected else R.drawable.dot_unselected
        )
    }
}
