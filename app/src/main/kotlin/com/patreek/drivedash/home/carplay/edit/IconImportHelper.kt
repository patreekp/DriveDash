package com.patreek.drivedash.home.carplay.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TARGET_SIZE_PX = 144

/**
 * Import di un'icona custom — dal dispositivo (galleria) o dal pacchetto icone integrato
 * (assets/launcher_icons, vedi IconPackPickerActivity) — per uno slot della griglia o per una
 * delle tile built-in (Mappa/Musica/Calendario): decodifica con downsampling, ritaglio quadrato
 * centrato, resize alla dimensione target, scrittura compressa su storage interno.
 * targetFileName identifica univocamente il file risultante (es. "slot_3.webp" o
 * "builtin_maps.webp") — ATTENZIONE: dopo un import su un nome già usato in precedenza, il
 * chiamante deve invalidare la entry corrispondente in IconBitmapCache (stesso path, bitmap
 * vecchia altrimenti ancora servita dalla cache).
 */
class IconImportHelper(private val context: Context) {

    suspend fun importIconFromUri(sourceUri: Uri, targetFileName: String): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, boundsOptions) }
        val sampleSize = calculateInSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, TARGET_SIZE_PX)

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOptions)
        } ?: return@withContext null

        saveProcessed(decoded, targetFileName)
    }

    suspend fun importIconFromAsset(assetPath: String, targetFileName: String): String? = withContext(Dispatchers.IO) {
        val decoded = runCatching {
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return@withContext null

        saveProcessed(decoded, targetFileName)
    }

    private fun saveProcessed(decoded: Bitmap, targetFileName: String): String {
        val cropped = cropToSquare(decoded)
        val resized = Bitmap.createScaledBitmap(cropped, TARGET_SIZE_PX, TARGET_SIZE_PX, true)

        val iconsDir = File(context.filesDir, "icons").apply { mkdirs() }
        val outFile = File(iconsDir, targetFileName)
        FileOutputStream(outFile).use { out ->
            // WEBP_LOSSY esiste solo da API 30 in su — referenziarlo su un device più vecchio
            // (minSdk qui è 21) causa un crash immediato alla prima chiamata. WEBP "semplice"
            // (deprecato ma disponibile da API 1) con quality<100 produce la stessa
            // compressione lossy, compatibile con qualunque versione supportata.
            @Suppress("DEPRECATION")
            resized.compress(Bitmap.CompressFormat.WEBP, 90, out)
        }
        return outFile.absolutePath
    }

    private fun cropToSquare(bitmap: Bitmap): Bitmap {
        val size = minOf(bitmap.width, bitmap.height)
        val x = (bitmap.width - size) / 2
        val y = (bitmap.height - size) / 2
        return Bitmap.createBitmap(bitmap, x, y, size, size)
    }

    private fun calculateInSampleSize(width: Int, height: Int, targetSizePx: Int): Int {
        var sampleSize = 1
        var halfW = width / 2
        var halfH = height / 2
        while (halfW / sampleSize >= targetSizePx && halfH / sampleSize >= targetSizePx) {
            sampleSize *= 2
        }
        return sampleSize
    }
}
