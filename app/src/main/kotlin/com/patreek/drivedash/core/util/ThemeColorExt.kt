package com.patreek.drivedash.core.util

import android.content.Context
import android.util.TypedValue

fun Context.resolveThemeColor(attrRes: Int): Int {
    val typedValue = TypedValue()
    theme.resolveAttribute(attrRes, typedValue, true)
    return typedValue.data
}
