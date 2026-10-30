package com.patreek.drivedash.core.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.patreek.drivedash.core.util.loadBitmapFromAssets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object HomeWallpaperLoader {
    /** Decodifica il file sfondo custom, già downsampled da WallpaperImportHelper. */
    suspend fun load(path: String): Bitmap? = withContext(Dispatchers.IO) {
        BitmapFactory.decodeFile(path)
    }

    /** Decodifica uno sfondo del catalogo CarPlay bundle, già ridimensionato in fase di build. */
    suspend fun loadFromAssets(context: Context, assetPath: String): Bitmap? =
        loadBitmapFromAssets(context, assetPath)
}
