package com.patreek.drivedash.home.common

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs
import kotlin.math.sign

/**
 * Wrapper per annidare un ViewPager2 orizzontale (griglia CarPlay paginata) dentro un altro
 * ViewPager2 orizzontale (Home/OBD) senza che i due gesti di swipe vadano in conflitto —
 * pattern ufficiale Google per questo scenario (ViewPager2 stesso orientamento annidati).
 * Decide, in base alla direzione/ampiezza del drag e a se il pager interno può ancora
 * scrollare in quella direzione, se il gesto va consumato dal pager interno o lasciato
 * "risalire" a quello esterno.
 */
class NestedScrollableHost @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var initialX = 0f
    private var initialY = 0f

    private val child: View?
        get() = if (childCount > 0) getChildAt(0) else null

    private val parentViewPager: ViewPager2?
        get() {
            var v: View? = parent as? View
            while (v != null && v !is ViewPager2) {
                v = v.parent as? View
            }
            return v as? ViewPager2
        }

    private fun canChildScrollHorizontally(direction: Int): Boolean =
        child?.canScrollHorizontally(direction) ?: false

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        handleInterceptTouchEvent(e)
        return super.onInterceptTouchEvent(e)
    }

    private fun handleInterceptTouchEvent(e: MotionEvent) {
        if (parentViewPager?.orientation != ViewPager2.ORIENTATION_HORIZONTAL) return

        if (e.action == MotionEvent.ACTION_DOWN) {
            initialX = e.x
            initialY = e.y
            parent.requestDisallowInterceptTouchEvent(true)
        } else if (e.action == MotionEvent.ACTION_MOVE) {
            val dx = e.x - initialX
            val dy = e.y - initialY
            val scaledDx = abs(dx) * 0.5f
            val scaledDy = abs(dy)

            if (scaledDx > touchSlop || scaledDy > touchSlop) {
                if (scaledDy > scaledDx) {
                    // Drag prevalentemente verticale: lascia decidere l'esterno (scroll verticale
                    // non previsto qui comunque, ma per sicurezza non lo tratteniamo).
                    parent.requestDisallowInterceptTouchEvent(false)
                } else {
                    val direction = -dx.sign.toInt()
                    if (canChildScrollHorizontally(direction)) {
                        // Il pager interno può ancora scorrere in questa direzione: il gesto resta suo.
                        parent.requestDisallowInterceptTouchEvent(true)
                    } else {
                        // Pager interno già al bordo: lascia che sia l'esterno a gestire lo swipe.
                        parent.requestDisallowInterceptTouchEvent(false)
                    }
                }
            }
        }
    }
}
