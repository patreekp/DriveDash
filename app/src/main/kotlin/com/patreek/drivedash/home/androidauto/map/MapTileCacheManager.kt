package com.patreek.drivedash.home.androidauto.map

import android.content.Context
import kotlinx.coroutines.suspendCancellableCoroutine
import com.mapbox.mapboxsdk.Mapbox
import com.mapbox.mapboxsdk.WellKnownTileServer
import com.mapbox.mapboxsdk.module.http.HttpRequestUtil
import com.mapbox.mapboxsdk.offline.OfflineManager
import com.mapbox.mapboxsdk.offline.OfflineRegion
import com.mapbox.mapboxsdk.offline.OfflineRegionStatus
import kotlin.coroutines.resume
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val MAX_PARALLEL_REQUESTS = 4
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
        Mapbox.getInstance(context, null, WellKnownTileServer.MapLibre)
        // Il client di default di MapLibre lancia fino a ~20 richieste in parallelo con timeout
        // di 10 s: sul Wi-Fi del head unit (~35 KB/s, latenze fino a 800 ms) ognuna riceve una
        // frazione minima di banda e scadono tutte insieme ("timeout") — il download offline
        // non salvava nemmeno una tile. Poche richieste alla volta e timeout lunghi.
        HttpRequestUtil.setOkHttpClient(
            OkHttpClient.Builder()
                .dispatcher(Dispatcher().apply {
                    maxRequests = MAX_PARALLEL_REQUESTS
                    maxRequestsPerHost = MAX_PARALLEL_REQUESTS
                })
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .build()
        )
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
