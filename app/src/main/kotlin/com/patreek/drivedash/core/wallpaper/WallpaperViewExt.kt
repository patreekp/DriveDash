package com.patreek.drivedash.core.wallpaper

import android.content.res.Configuration
import android.graphics.Bitmap
import android.widget.ImageView
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.prefs.WallpaperKind

/**
 * Applica lo sfondo della pagina home (se impostato) all'ImageView dedicata del layout, oppure
 * la nasconde per lasciar trasparire il colorSurface del tema di default. Da richiamare in
 * onStart() (non solo onViewCreated): l'utente può cambiare/rimuovere lo sfondo dalle
 * Impostazioni e tornare qui senza che il Fragment venga ricreato.
 *
 * Per gli sfondi BUILTIN del catalogo CarPlay (varianti light/dark), quella giusta viene scelta
 * in base al tema di sistema ATTUALE al momento della chiamata — coerente col resto dell'app,
 * dove un cambio tema già forza un recreate() dell'Activity (vedi MainActivity.onResume),
 * quindi questa funzione viene comunque richiamata con la configurazione aggiornata. Gli sfondi
 * BUILTIN del catalogo Android Auto non hanno varianti (immagine singola).
 *
 * Ritorna il Bitmap applicato (o null se nessuno sfondo è impostato/caricabile) — usato ad es.
 * da CarPlayHomeFragment per scegliere il colore delle etichette in base alla luminanza.
 */
suspend fun ImageView.applyHomeWallpaper(): Bitmap? {
    val repo = ServiceLocator.wallpaperPreferenceRepository
    val bitmap = when (repo.getKind()) {
        WallpaperKind.NONE -> null
        WallpaperKind.CUSTOM -> repo.getCustomPath()?.let { HomeWallpaperLoader.load(it) }
        WallpaperKind.BUILTIN -> {
            val id = repo.getBuiltinWallpaperId()
            val carPlayEntry = id?.let { CarPlayWallpaperCatalog.findEntry(context, it) }
            when {
                carPlayEntry != null -> {
                    val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                        Configuration.UI_MODE_NIGHT_YES
                    val assetPath = if (isNight) carPlayEntry.dark else carPlayEntry.light
                    HomeWallpaperLoader.loadFromAssets(context, assetPath)
                }
                id != null -> AndroidAutoWallpaperCatalog.findEntry(context, id)?.let {
                    HomeWallpaperLoader.loadFromAssets(context, it.assetPath)
                }
                else -> null
            }
        }
    }
    if (bitmap == null) setImageDrawable(null) else setImageBitmap(bitmap)
    return bitmap
}
