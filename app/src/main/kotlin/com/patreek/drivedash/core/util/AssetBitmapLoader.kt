package com.patreek.drivedash.core.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Decodifica un'immagine bundle nell'app (wallpaper o icona del pacchetto integrato). */
suspend fun loadBitmapFromAssets(context: Context, assetPath: String): Bitmap? = withContext(Dispatchers.IO) {
    runCatching { context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) } }.getOrNull()
}
