package com.patreek.drivedash.core.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

// Limite di downsampling: sufficiente per un display 10.1" (1920x1200 tipico), evita di
// tenere in RAM/salvare su disco immagini enormi scattate da fotocamera.
private const val MAX_DIMENSION_PX = 1920

/** Import dello sfondo custom scelto dall'utente per la pagina home (vedi WallpaperPreferenceRepository). */
class WallpaperImportHelper(private val context: Context) {

    suspend fun importWallpaper(sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, boundsOptions) }
        val sampleSize = calculateInSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, MAX_DIMENSION_PX)

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOptions)
        } ?: return@withContext null

        val outFile = File(context.filesDir, WALLPAPER_FILE_NAME)
        FileOutputStream(outFile).use { out ->
            // Vedi nota in IconImportHelper: WEBP_LOSSY esiste solo da API 30, crasherebbe su
            // device più vecchi. WEBP "semplice" (deprecato ma da sempre disponibile) con
            // quality<100 è la stessa compressione lossy, compatibile col minSdk 21 del progetto.
            @Suppress("DEPRECATION")
            decoded.compress(Bitmap.CompressFormat.WEBP, 90, out)
        }
        outFile.absolutePath
    }

    fun deleteWallpaper() {
        File(context.filesDir, WALLPAPER_FILE_NAME).delete()
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
        var sampleSize = 1
        var halfW = width / 2
        var halfH = height / 2
        while (halfW / sampleSize >= maxDimension && halfH / sampleSize >= maxDimension) {
            sampleSize *= 2
        }
        return sampleSize
    }

    companion object {
        private const val WALLPAPER_FILE_NAME = "home_wallpaper.webp"
    }
}
