package com.patreek.drivedash.home.androidauto.map

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.patreek.drivedash.databinding.FragmentOfflineRegionDownloadBinding
import com.mapbox.mapboxsdk.camera.CameraPosition
import com.mapbox.mapboxsdk.geometry.LatLng
import com.mapbox.mapboxsdk.maps.MapboxMap
import com.mapbox.mapboxsdk.maps.Style
import com.mapbox.mapboxsdk.offline.OfflineManager
import com.mapbox.mapboxsdk.offline.OfflineRegion
import com.mapbox.mapboxsdk.offline.OfflineRegionError
import com.mapbox.mapboxsdk.offline.OfflineRegionStatus
import com.mapbox.mapboxsdk.offline.OfflineTilePyramidRegionDefinition
import java.nio.charset.Charset

private const val ZOOM_MIN = 10.0
private const val ZOOM_MAX = 16.0 // range limitato per contenere la dimensione della cache offline

/**
 * Permette di scegliere un'area (panoramica/zoom sulla mappa visibile) e pre-scaricare le
 * tile vettoriali + sprite/glyph dello stile per uso offline, tramite OfflineManager di
 * MapLibre. Zoom range limitato (10-16). Download gestito internamente dall'SDK su thread
 * dedicato, mai sul main thread; va lanciato su richiesta esplicita dell'utente, idealmente
 * in WiFi.
 */
class OfflineRegionDownloadFragment : DialogFragment() {

    private var _binding: FragmentOfflineRegionDownloadBinding? = null
    private val binding get() = _binding!!
    private var map: MapboxMap? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentOfflineRegionDownloadBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        MapTileCacheManager(requireContext()).ensureConfigured()

        binding.mapPreview.onCreate(savedInstanceState)
        binding.mapPreview.getMapAsync { loadedMap ->
            map = loadedMap
            loadedMap.setStyle(Style.Builder().fromUri("https://tiles.openfreemap.org/styles/liberty"))
            loadedMap.cameraPosition = CameraPosition.Builder()
                .target(LatLng(45.4642, 9.1900))
                .zoom(13.0)
                .build()
        }

        binding.startDownload.setOnClickListener { startDownload() }
    }

    // MapView richiede l'intero ciclo di vita inoltrato, non solo onCreate/onDestroy — senza
    // onStart()/onResume() il thread di rendering GL non parte mai e la mappa resta vuota e
    // non interattiva (stesso pattern già corretto in MapHostView.onResumeMap/onPauseMap).
    override fun onStart() {
        super.onStart()
        _binding?.mapPreview?.onStart()
    }

    override fun onResume() {
        super.onResume()
        _binding?.mapPreview?.onResume()
    }

    override fun onPause() {
        _binding?.mapPreview?.onPause()
        super.onPause()
    }

    override fun onStop() {
        _binding?.mapPreview?.onStop()
        super.onStop()
    }

    private fun startDownload() {
        val currentMap = map ?: return
        val bounds = currentMap.projection.visibleRegion.latLngBounds
        val styleUrl = "https://tiles.openfreemap.org/styles/liberty"
        val definition = OfflineTilePyramidRegionDefinition(
            styleUrl, bounds, ZOOM_MIN, ZOOM_MAX, resources.displayMetrics.density
        )
        val metadata = "car_launcher_region".toByteArray(Charset.defaultCharset())

        binding.downloadProgress.progress = 0
        binding.downloadStatus.text = ""
        // Ogni tap crea una nuova regione nel DB offline: senza questo, toccare di nuovo
        // perché "sembra fermo" avvia N download paralleli che si contendono la stessa banda.
        binding.startDownload.isEnabled = false

        // Gli observer sopravvivono alla chiusura del dialog (il download continua finché il
        // processo è vivo): qui si usa sempre _binding?., mai binding, per non crashare.
        OfflineManager.getInstance(requireContext()).createOfflineRegion(
            definition, metadata,
            object : OfflineManager.CreateOfflineRegionCallback {
                override fun onCreate(offlineRegion: OfflineRegion) {
                    offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                        override fun onStatusChanged(status: OfflineRegionStatus) {
                            val b = _binding ?: return
                            val progress = if (status.requiredResourceCount > 0) {
                                (100.0 * status.completedResourceCount / status.requiredResourceCount).toInt()
                            } else 0
                            b.downloadProgress.progress = progress
                            val mb = status.completedResourceSize / (1024.0 * 1024.0)
                            b.downloadStatus.text = if (status.isComplete) {
                                "Completato: %d risorse, %.1f MB".format(status.completedResourceCount, mb)
                            } else {
                                "%d%% — %d / %d risorse, %.1f MB".format(
                                    progress, status.completedResourceCount, status.requiredResourceCount, mb
                                )
                            }
                            if (status.isComplete) {
                                offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                b.startDownload.isEnabled = true
                            }
                        }

                        override fun onError(error: OfflineRegionError) {
                            val b = _binding ?: return
                            // REASON_CONNECTION (timeout, rete giù) è transitorio: MapLibre
                            // riprova da solo la stessa risorsa. Mostrarlo come errore secco
                            // faceva sembrare il download fallito mentre stava proseguendo.
                            if (error.reason == OfflineRegionError.REASON_CONNECTION) {
                                b.downloadStatus.text = "Connessione lenta, nuovo tentativo in corso…"
                            } else {
                                b.downloadStatus.text = "Errore: ${error.message}"
                            }
                        }

                        override fun mapboxTileCountLimitExceeded(limit: Long) {
                            val b = _binding ?: return
                            offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                            b.downloadStatus.text = "Area troppo grande (limite $limit tile): ingrandisci la mappa e riprova"
                            b.startDownload.isEnabled = true
                        }
                    })
                    offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                }

                override fun onError(error: String) {
                    val b = _binding ?: return
                    b.downloadStatus.text = "Errore: $error"
                    b.startDownload.isEnabled = true
                }
            }
        )
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.mapPreview.onDestroy()
        map = null
        _binding = null
    }
}
