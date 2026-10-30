package com.patreek.drivedash.home.androidauto.map

import android.content.Context
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.MapLibre
import org.maplibre.android.WellKnownTileServer
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionStatus
import kotlin.coroutines.resume

private const val MAX_AMBIENT_CACHE_BYTES = 400L * 1024 * 1024 // tetto conservativo per storage limitato

/**
 * Inizializza MapLibre in modo LAZY (mai in Application.onCreate). "Cache" qui indica le
 * regioni offline esplicitamente scaricate dall'utente (OfflineManager) — la dimensione
 * dell'ambient cache (tile viste navigando) non è leggibile dall'SDK, solo impostabile come
 * tetto massimo, quindi la UI di gestione spazio mostra/gestisce i pacchetti offline.
 */
class MapTileCacheManager(private val context: Context) {

    private var initialized = false

    fun ensureConfigured() {
        if (initialized) return
        // Richiesto esplicitamente dall'SDK prima di QUALSIASI uso (MapView, OfflineManager,
        // FileSource...), non solo prima di creare una mappa: nessuna API key, tile server
        // "MapLibre" generico perché usiamo URL di stile completi (OpenFreeMap), non URI
        // mapbox://.
        MapLibre.getInstance(context, null, WellKnownTileServer.MapLibre)
        OfflineManager.getInstance(context).setMaximumAmbientCacheSize(MAX_AMBIENT_CACHE_BYTES, null)
        initialized = true
    }

    suspend fun cacheSizeBytes(): Long = suspendCancellableCoroutine { continuation ->
        OfflineManager.getInstance(context).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                val regions = offlineRegions.orEmpty()
                if (regions.isEmpty()) {
                    if (continuation.isActive) continuation.resume(0L)
                    return
                }
                var total = 0L
                var remaining = regions.size
                regions.forEach { region ->
                    region.getStatus(object : OfflineRegion.OfflineRegionStatusCallback {
                        override fun onStatus(status: OfflineRegionStatus?) {
                            total += status?.completedResourceSize ?: 0L
                            remaining--
                            if (remaining <= 0 && continuation.isActive) continuation.resume(total)
                        }

                        override fun onError(error: String?) {
                            remaining--
                            if (remaining <= 0 && continuation.isActive) continuation.resume(total)
                        }
                    })
                }
            }

            override fun onError(error: String) {
                if (continuation.isActive) continuation.resume(0L)
            }
        })
    }

    fun clearCache() {
        OfflineManager.getInstance(context).listOfflineRegions(object : OfflineManager.ListOfflineRegionsCallback {
            override fun onList(offlineRegions: Array<OfflineRegion>?) {
                offlineRegions?.forEach { region ->
                    region.delete(object : OfflineRegion.OfflineRegionDeleteCallback {
                        override fun onDelete() {}
                        override fun onError(error: String) {}
                    })
                }
            }

            override fun onError(error: String) {}
        })
    }
}
