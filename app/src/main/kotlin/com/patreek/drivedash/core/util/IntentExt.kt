package com.patreek.drivedash.core.util

import android.content.ComponentName
import android.content.Intent

/** Intent di lancio "canonico" per un'app (coerente con quello usato da PackageManager per i launcher). */
fun ComponentName.toLaunchIntent(): Intent =
    Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(this)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
