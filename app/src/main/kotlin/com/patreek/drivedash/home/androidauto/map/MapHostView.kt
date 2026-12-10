package com.patreek.drivedash.home.androidauto.map

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.widget.FrameLayout
import androidx.core.content.getSystemService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import com.mapbox.mapboxsdk.camera.CameraPosition
import com.mapbox.mapboxsdk.geometry.LatLng
import com.mapbox.mapboxsdk.location.LocationComponentActivationOptions
import com.mapbox.mapboxsdk.location.modes.CameraMode
import com.mapbox.mapboxsdk.location.modes.RenderMode
import com.mapbox.mapboxsdk.maps.MapboxMap
import com.mapbox.mapboxsdk.maps.MapView
import com.mapbox.mapboxsdk.maps.Style
import com.mapbox.mapboxsdk.style.expressions.Expression
import com.mapbox.mapboxsdk.style.layers.FillExtrusionLayer
import com.mapbox.mapboxsdk.style.layers.PropertyFactory
import com.patreek.drivedash.core.location.RoadSnapper

private const val TAG = "MapHostView"
private const val DEFAULT_ZOOM = 16.0
private const val DEFAULT_TILT = 55.0 // vista inclinata/isometrica, stile Android Auto
private const val LIGHT_STREET_STYLE_URL = "https://tiles.openfreemap.org/styles/liberty" // ha già edifici 3D
private const val DARK_STREET_STYLE_URL = "https://tiles.openfreemap.org/styles/dark" // edifici 3D aggiunti via codice
private const val GPS_MIN_INTERVAL_MS = 500L
private const val SATELLITE_STYLE_ASSET = "asset://satellite_style.json"

private const val BUILDINGS_LAYER_ID = "car-launcher-buildings-3d"
private const val BUILDINGS_SOURCE = "openmaptiles"
private const val BUILDINGS_SOURCE_LAYER = "building"

/**
 * Wrapper che ospita la MapView MapLibre (mappa vettoriale 3D, stile OpenFreeMap — nessuna
 * API key). NON crea la mappa nel costruttore/inflate: il layout XML inflata subito un
 * placeholder a tinta unita, `initMapAsync()` viene chiamato esplicitamente dal Fragment dopo
 * il primo frame e solo quando la pagina Android Auto è realmente visibile — mai bloccando il
 * cold start.
 */
class MapHostView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private var mapView: MapView? = null
    private var mapLibreMap: MapboxMap? = null
    private var satelliteMode = false
    private var locationEnabled = false
    private var pendingEnableMyLocation = false
    private var currentStreetStyleUrl = LIGHT_STREET_STYLE_URL

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // Il pallino non usa il motore di posizione di MapLibre (GPS grezzo): i fix passano da
    // RoadSnapper, che li aggancia alla strada percorsa, e arrivano con forceLocationUpdate.
    private val roadSnapper = RoadSnapper()
    private var gpsListening = false
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) = onRawLocation(location)

        // Necessari sotto API 29 (metodi astratti nelle versioni precedenti dell'interfaccia).
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    private val _availability = MutableStateFlow<MapAvailabilityState>(MapAvailabilityState.Loading)
    val availability: StateFlow<MapAvailabilityState> = _availability

    /** @param darkTheme sceglie lo stile mappa coerente col tema chiaro/scuro impostato in Impostazioni. */
    fun initMapAsync(tileCacheManager: MapTileCacheManager, center: LatLng, darkTheme: Boolean) {
        currentStreetStyleUrl = if (darkTheme) DARK_STREET_STYLE_URL else LIGHT_STREET_STYLE_URL
        if (mapView != null) return
        tileCacheManager.ensureConfigured()

        val newMapView = MapView(context)
        newMapView.onCreate(null)
        newMapView.addOnDidFailLoadingMapListener { errorMessage ->
            // errorMessage era scartato prima: sullo stato Error restava solo un testo
            // generico fisso, impossibile capire la causa reale (rete/DNS/TLS) da logcat
            // né dall'etichetta mostrata all'utente sull'head unit.
            Log.e(TAG, "Caricamento stile mappa fallito (style=$currentStreetStyleUrl, hasNetwork=${hasNetwork()}): $errorMessage")
            _availability.value = MapAvailabilityState.Error(errorMessage)
        }
        mapView = newMapView
        addView(newMapView)

        newMapView.getMapAsync { map ->
            Log.d(TAG, "MapboxMap pronta, stile iniziale=$currentStreetStyleUrl")
            mapLibreMap = map
            map.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                // Il trascinamento orizzontale sulla mappa va in conflitto con lo swipe tra
                // le pagine del ViewPager2 (entrambi intercettano lo stesso gesto): è un
                // widget di sfondo, non una mappa di navigazione interattiva completa, quindi
                // niente pan/zoom via tocco — lo zoom resta disponibile solo dai pulsanti
                // dedicati (vedi zoomIn()/zoomOut()).
                isScrollGesturesEnabled = false
                isZoomGesturesEnabled = false
                isDoubleTapGesturesEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
            }
            map.cameraPosition = CameraPosition.Builder()
                .target(center)
                .zoom(DEFAULT_ZOOM)
                .tilt(DEFAULT_TILT)
                .build()

            loadStyle(map, currentStreetStyleUrl)

            scope.launch {
                val online = hasNetwork()
                val cacheBytes = tileCacheManager.cacheSizeBytes()
                Log.i(TAG, "Disponibilità mappa: hasNetwork=$online cacheSizeBytes=$cacheBytes")
                _availability.value = if (online || cacheBytes > 0) {
                    MapAvailabilityState.Available
                } else {
                    MapAvailabilityState.OfflineUnavailable
                }
            }
        }
    }

    private fun loadStyle(map: MapboxMap, styleUrl: String) {
        map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
            Log.d(TAG, "Stile mappa caricato con successo: $styleUrl")
            // Lo stile "liberty" (chiaro) ha già un layer di edifici 3D nativo; quello "dark"
            // no, lo aggiungiamo qui via codice sullo stesso source/source-layer vettoriale
            // (entrambi gli stili OpenFreeMap condividono lo stesso source "openmaptiles").
            if (styleUrl == DARK_STREET_STYLE_URL) {
                addDarkBuildingsLayer(style)
            }
            if (locationEnabled) enableMyLocationInternal(map)
        }
    }

    private fun addDarkBuildingsLayer(style: Style) {
        if (style.getLayer(BUILDINGS_LAYER_ID) != null) return
        if (style.getSource(BUILDINGS_SOURCE) == null) return
        val buildingsLayer = FillExtrusionLayer(BUILDINGS_LAYER_ID, BUILDINGS_SOURCE).apply {
            sourceLayer = BUILDINGS_SOURCE_LAYER
            minZoom = 14f
            setProperties(
                PropertyFactory.fillExtrusionBase(Expression.get("render_min_height")),
                PropertyFactory.fillExtrusionHeight(Expression.get("render_height")),
                PropertyFactory.fillExtrusionColor(Color.parseColor("#3A3D45")),
                PropertyFactory.fillExtrusionOpacity(0.85f)
            )
        }
        style.addLayer(buildingsLayer)
    }

    @SuppressLint("MissingPermission") // chiamato dal Fragment solo dopo il permesso concesso
    fun enableMyLocation() {
        val map = mapLibreMap ?: run { pendingEnableMyLocation = true; locationEnabled = true; return }
        locationEnabled = true
        enableMyLocationInternal(map)
    }

    @SuppressLint("MissingPermission")
    private fun enableMyLocationInternal(map: MapboxMap) {
        val style = map.style ?: run { pendingEnableMyLocation = true; return }
        pendingEnableMyLocation = false
        val locationComponent = map.locationComponent
        if (!locationComponent.isLocationComponentActivated) {
            locationComponent.activateLocationComponent(
                LocationComponentActivationOptions.builder(context, style)
                    .useDefaultLocationEngine(false)
                    .build()
            )
        }
        locationComponent.isLocationComponentEnabled = true
        // Segue la posizione come in Android Auto: il pallino resta centrato mentre si guida.
        locationComponent.cameraMode = CameraMode.TRACKING
        // Freccia orientata con la direzione di marcia (agganciata alla strada), non con la
        // bussola: sul head unit il magnetometro è inaffidabile o assente.
        locationComponent.renderMode = RenderMode.GPS
        startGps()
    }

    @SuppressLint("MissingPermission") // enableMyLocation è chiamato solo con il permesso
    private fun startGps() {
        if (gpsListening) return
        val manager = context.getSystemService<LocationManager>() ?: return
        try {
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, GPS_MIN_INTERVAL_MS, 0f, locationListener, Looper.getMainLooper()
            )
            gpsListening = true
            lastKnownLocation(manager)?.let { onRawLocation(it) }
        } catch (e: SecurityException) {
            Log.w(TAG, "Permesso posizione mancante", e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Nessun provider GPS", e)
        }
    }

    private fun stopGps() {
        if (!gpsListening) return
        gpsListening = false
        context.getSystemService<LocationManager>()?.removeUpdates(locationListener)
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownLocation(manager: LocationManager): Location? =
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    private fun onRawLocation(raw: Location) {
        val map = mapLibreMap ?: return
        val component = map.locationComponent
        if (!component.isLocationComponentActivated || !component.isLocationComponentEnabled) return
        val location = if (satelliteMode || map.style == null) raw else roadSnapper.snap(map, raw).location
        component.forceLocationUpdate(location)
    }

    fun disableMyLocation() {
        pendingEnableMyLocation = false
        locationEnabled = false
        stopGps()
        mapLibreMap?.locationComponent?.takeIf { it.isLocationComponentActivated }?.isLocationComponentEnabled = false
    }

    fun toggleMapStyle() {
        val map = mapLibreMap ?: return
        satelliteMode = !satelliteMode
        loadStyle(map, if (satelliteMode) SATELLITE_STYLE_ASSET else currentStreetStyleUrl)
    }

    fun isSatelliteMode(): Boolean = satelliteMode

    fun zoomIn() {
        mapLibreMap?.let { it.animateCamera(com.mapbox.mapboxsdk.camera.CameraUpdateFactory.zoomIn()) }
    }

    fun zoomOut() {
        mapLibreMap?.let { it.animateCamera(com.mapbox.mapboxsdk.camera.CameraUpdateFactory.zoomOut()) }
    }

    fun onResumeMap() {
        mapView?.onStart()
        mapView?.onResume()
    }

    fun onPauseMap() {
        stopGps() // riparte con enableMyLocation() in onStart/onResume
        mapView?.onPause()
        mapView?.onStop()
    }

    fun release() {
        scope.cancel()
        disableMyLocation()
        mapView?.onDestroy()
        removeAllViews()
        mapView = null
        mapLibreMap = null
    }

    private fun hasNetwork(): Boolean {
        val cm = context.getSystemService<ConnectivityManager>() ?: return false
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
