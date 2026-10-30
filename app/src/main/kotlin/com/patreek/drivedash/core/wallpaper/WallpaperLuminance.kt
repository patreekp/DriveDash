package com.patreek.drivedash.core.wallpaper

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SAMPLE_DIMENSION = 16

/**
 * Determina se uno sfondo è percepito come "scuro" campionando la luminanza media su una
 * versione ridotta dell'immagine (16x16 px) — abbastanza per scegliere un colore etichetta
 * leggibile sopra, troppo poco per pesare sulla UI anche su hardware Go-edition.
 */
object WallpaperLuminance {
    suspend fun isDark(bitmap: Bitmap?): Boolean = withContext(Dispatchers.Default) {
        if (bitmap == null) return@withContext false
        val sample = Bitmap.createScaledBitmap(bitmap, SAMPLE_DIMENSION, SAMPLE_DIMENSION, true)
        val pixels = IntArray(SAMPLE_DIMENSION * SAMPLE_DIMENSION)
        sample.getPixels(pixels, 0, SAMPLE_DIMENSION, 0, 0, SAMPLE_DIMENSION, SAMPLE_DIMENSION)
        if (sample !== bitmap) sample.recycle()

        var totalLuminance = 0.0
        for (pixel in pixels) {
            totalLuminance += 0.299 * Color.red(pixel) + 0.587 * Color.green(pixel) + 0.114 * Color.blue(pixel)
        }
        (totalLuminance / pixels.size) < 128.0
    }
}
