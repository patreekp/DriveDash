package com.patreek.drivedash.home.carplay.data

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.content.getSystemService
import java.io.File

/**
 * Cache in RAM delle icone (app di sistema o custom) già decodificate, dimensionata in modo
 * conservativo rispetto alla memoria disponibile per l'app — importante su hardware Go-edition
 * con 1-2GB di RAM totali. Caricamento sempre da chiamare su coroutine IO, mai sul thread UI.
 */
class IconBitmapCache(private val context: Context) {

    private val cache: LruCache<String, Bitmap> = run {
        val memoryClassMb = context.getSystemService<ActivityManager>()?.memoryClass ?: 64
        val cacheBytes = (memoryClassMb * 1024 * 1024) / 16 // 1/16 della memoria assegnata all'app
        object : LruCache<String, Bitmap>(cacheBytes) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    /** Invalida una entry (es. dopo che un file icona è stato sovrascritto con lo stesso nome,
     * vedi IconImportHelper): senza questo, una nuova icona salvata con lo stesso path di una
     * già cachata continuerebbe a mostrare quella vecchia. */
    fun evict(key: String) {
        cache.remove(key)
    }

    /** Decodifica un'icona custom da storage interno, con downsampling per evitare OOM. */
    fun loadCustomIconFromDisk(path: String, targetSizePx: Int): Bitmap? {
        cache.get(path)?.let { return it }
        val file = File(path)
        if (!file.exists()) return null

        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOptions)
        val sampleSize = calculateInSampleSize(boundsOptions.outWidth, boundsOptions.outHeight, targetSizePx)

        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeFile(path, decodeOptions) ?: return null
        cache.put(path, bitmap)
        return bitmap
    }

    /** Icona bundle nell'app (assets), es. le icone di default "iOS 27" delle tile integrate. */
    fun loadAssetIcon(assetPath: String): Bitmap? {
        val key = "asset:$assetPath"
        cache.get(key)?.let { return it }
        val bitmap = runCatching {
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it) }
        }.getOrNull() ?: return null
        cache.put(key, bitmap)
        return bitmap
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
