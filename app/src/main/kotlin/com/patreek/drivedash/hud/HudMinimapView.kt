package com.patreek.drivedash.hud

import android.content.Context
import android.location.Location
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout
import com.mapbox.geojson.Point
import com.mapbox.mapboxsdk.camera.CameraPosition
import com.mapbox.mapboxsdk.camera.CameraUpdateFactory
import com.mapbox.mapboxsdk.geometry.LatLng
import com.mapbox.mapboxsdk.maps.MapView
import com.mapbox.mapboxsdk.maps.MapboxMap
import com.mapbox.mapboxsdk.maps.MapboxMapOptions
import com.mapbox.mapboxsdk.maps.Style
import com.mapbox.mapboxsdk.style.expressions.Expression
import com.mapbox.mapboxsdk.style.sources.VectorSource
import com.patreek.drivedash.core.location.RoadSnapper
import com.patreek.drivedash.home.androidauto.map.MapTileCacheManager

private const val STYLE_ASSET = "hud_minimap_style.json"
// La GPU Mali-450 del head unit regge a fatica 60 fps di mappa vettoriale: 30 bastano per
// una minimappa e lasciano margine al resto (dash, contagiri animato).
private const val MAX_FPS = 30
// Durata dell'animazione tra due fix GPS (~1 Hz): movimento continuo invece che a scatti.
private const val CAMERA_EASE_MS = 1000
// Sotto questa velocità il bearing GPS è rumore (da fermi gira a caso): si tiene l'ultimo.
private const val HEADING_MIN_SPEED_KMH = 5f
// Il nome della via arriva da RoadSnapper, che legge anche il layer quasi invisibile
// "street-name-probe" dello stile (transportation_name, con i nomi).
// Letture consecutive uguali prima di considerare la via "cambiata": evita sfarfallii agli incroci.
private const val STREET_CONFIRMATIONS = 2
// Sorgente vettoriale dello stile e intervallo di rilettura dei punti di interesse dalle tile.
private const val TILE_SOURCE = "openmaptiles"
private const val POI_REFRESH_MS = 3000L

/**
 * Minimappa circolare dell'HUD: MapLibre con stile neon dedicato (assets/hud_minimap_style.json,
 * stesse tile vettoriali OpenFreeMap della home → condivide la cache offline), heading-up,
 * zoom in funzione della velocità, cornice [HudMinimapFrameView] sopra.
 *
 * La MapView viene creata in [start] e distrutta in [stop] (chiamati da HudFragment in
 * onResume/onPause, cioè solo mentre la pagina HUD è quella visibile): sul head unit restano
 * ~30 MB di RAM libera, una seconda mappa tenuta viva in background non è sostenibile.
 */
class HudMinimapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val frame = HudMinimapFrameView(context)
    private var mapView: MapView? = null
    private var map: MapboxMap? = null
    private var styleLoaded = false
    private var lastCamera: CameraPosition? = null
    private var bearing = 0.0
    private var candidateStreet: String? = null
    private var candidateCount = 0
    private var currentStreet: String? = null
    private val roadSnapper = RoadSnapper()

    private var pois: List<HudPoi.Poi> = emptyList()
    private var poiRefreshedAt = 0L

    /** Ultima via riconosciuta sotto l'auto, null se non ancora letta. */
    val street: String? get() = currentStreet

    /** Chiamato quando la via sotto l'auto cambia (letta dalle tile già caricate, funziona offline). */
    var onStreetChanged: ((String) -> Unit)? = null

    /** Chiamato a ogni fix con il bearing di marcia usato per ruotare la mappa. */
    var onBearingChanged: ((Float) -> Unit)? = null

    init {
        setBackgroundColor(HudPalette.BACKGROUND)
        addView(frame, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /**
     * Mappa a tutto schermo: niente cerchio né anello, occupa tutto lo spazio che le dà il
     * layout (vedi HudFragment.setFullMap). Fuori da questa modalità è quadrata.
     */
    var fullScreen: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            frame.fullScreen = value
            if (value) frame.edgeDots = emptyList()
            requestLayout()
        }

    /** Quadrata (lato = il minore tra larghezza e altezza) tranne che a tutto schermo. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (fullScreen) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val size = minOf(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        val exact = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
        super.onMeasure(exact, exact)
    }

    // Nessun gesto sulla mappa: i tocchi non arrivano mai alla MapView (lo swipe orizzontale
    // tra le pagine del pager funziona anche partendo da sopra la mappa). Il tap semplice resta
    // gestito da questa view (click listener di HudFragment: passa a tutto schermo).
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    fun start() {
        if (mapView != null) return
        MapTileCacheManager(context).ensureConfigured()
        val options = MapboxMapOptions.createFromAttributes(context)
            .logoEnabled(false)
            .attributionEnabled(false)
            .compassEnabled(false)
        val view = MapView(context, options)
        addView(view, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        view.onCreate(null)
        view.onStart()
        view.onResume()
        view.setMaximumFps(MAX_FPS)
        view.getMapAsync { loadedMap ->
            if (mapView !== view) return@getMapAsync // fermata prima che fosse pronta
            map = loadedMap
            loadedMap.uiSettings.setAllGesturesEnabled(false)
            loadedMap.setStyle(Style.Builder().fromJson(readStyle())) {
                if (mapView !== view) return@setStyle
                styleLoaded = true
                lastCamera?.let { loadedMap.moveCamera(CameraUpdateFactory.newCameraPosition(it)) }
            }
        }
        mapView = view
    }

    fun stop() {
        val view = mapView ?: return
        mapView = null
        map = null
        styleLoaded = false
        view.onPause()
        view.onStop()
        view.onDestroy()
        removeView(view)
    }

    fun onLowMemory() {
        mapView?.onLowMemory()
    }

    fun showNoFix() {
        frame.hasFix = false
    }

    fun updatePosition(rawLocation: Location) {
        val speedKmh = if (rawLocation.hasSpeed()) rawLocation.speed * 3.6f else 0f
        // GPS impreciso: posizione agganciata alla strada percorsa (vedi RoadSnapper), se la
        // mappa è pronta; al primo fix, prima che lo stile sia caricato, si usa quello grezzo.
        val snap = map?.takeIf { styleLoaded }?.let { roadSnapper.snap(it, rawLocation) }
        val location = snap?.location ?: rawLocation
        val heading = if (snap != null) roadSnapper.heading else null
        if (snap?.snapped == true && location.hasBearing()) {
            bearing = location.bearing.toDouble() // direzione della strada: niente oscillazioni
        } else if (heading != null) {
            bearing = heading.toDouble()
        } else if (rawLocation.hasBearing() && speedKmh >= HEADING_MIN_SPEED_KMH) {
            bearing = rawLocation.bearing.toDouble()
        }
        val zoom = HudMath.zoomForSpeed(speedKmh)
        val camera = CameraPosition.Builder()
            .target(LatLng(location.latitude, location.longitude))
            .zoom(zoom)
            .bearing(bearing)
            .tilt(0.0)
            .build()
        val firstFix = lastCamera == null
        lastCamera = camera
        onBearingChanged?.invoke(bearing.toFloat())
        frame.hasFix = true

        val loadedMap = map ?: return
        if (!styleLoaded) return
        val update = CameraUpdateFactory.newCameraPosition(camera)
        if (firstFix) {
            loadedMap.moveCamera(update)
        } else {
            // Interpolazione lineare: a velocità costante l'auto scorre senza accelerazioni
            // fittizie a ogni fix (l'easing di default rallenta a inizio/fine di ogni tratto).
            loadedMap.easeCamera(update, CAMERA_EASE_MS, false)
        }
        snap?.street?.let { confirmStreet(it) }
        updateEdgeDots(loadedMap, location, zoom)
    }

    /**
     * Punti di interesse vicini ma fuori dal cerchio: letti dalle tile già caricate (non solo
     * dalla parte visibile: una tile z14 copre oltre un chilometro), poi agganciati all'anello.
     */
    private fun updateEdgeDots(loadedMap: MapboxMap, location: Location, zoom: Double) {
        if (fullScreen) return
        val now = SystemClock.elapsedRealtime()
        if (now - poiRefreshedAt >= POI_REFRESH_MS) {
            poiRefreshedAt = now
            pois = runCatching { readPois(loadedMap) }.getOrDefault(pois)
        }
        val visibleRadiusM = HudPoi.metersPerPixel(location.latitude, zoom, resources.displayMetrics.density) *
            frame.innerRadiusPx
        frame.edgeDots = HudPoi.edgeDots(pois, location.latitude, location.longitude, bearing, visibleRadiusM)
    }

    private fun readPois(loadedMap: MapboxMap): List<HudPoi.Poi> {
        val source = loadedMap.style?.getSourceAs<VectorSource>(TILE_SOURCE) ?: return emptyList()
        return source.querySourceFeatures(arrayOf("poi"), Expression.has("class"))
            .mapNotNull { feature ->
                val poiClass = feature.getStringProperty("class") ?: return@mapNotNull null
                if (!HudPoi.isShown(poiClass)) return@mapNotNull null
                val point = feature.geometry() as? Point ?: return@mapNotNull null
                HudPoi.Poi(point.latitude(), point.longitude(), HudPoi.colorFor(poiClass))
            }
            // Lo stesso punto può arrivare da più tile adiacenti (bordo tile).
            .distinctBy { Triple((it.latitude * 1e5).toLong(), (it.longitude * 1e5).toLong(), it.color) }
    }

    /** Nome della via scelto dal map matching (distanza + direzione di marcia + continuità). */
    private fun confirmStreet(name: String) {
        if (name == candidateStreet) candidateCount++ else {
            candidateStreet = name
            candidateCount = 1
        }
        if (candidateCount >= STREET_CONFIRMATIONS && name != currentStreet) {
            currentStreet = name
            onStreetChanged?.invoke(name)
        }
    }

    private fun readStyle(): String =
        context.assets.open(STYLE_ASSET).bufferedReader().use { it.readText() }
}
