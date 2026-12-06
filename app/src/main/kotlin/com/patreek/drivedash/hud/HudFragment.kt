package com.patreek.drivedash.hud

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Looper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.patreek.drivedash.BuildConfig
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.ui.renderPageDots
import com.patreek.drivedash.databinding.FragmentHudBinding
import com.patreek.drivedash.home.androidauto.media.MediaSessionWatcher
import com.patreek.drivedash.hud.editor.DialEditorActivity
import com.patreek.drivedash.launcher.PagerIndicatorState
import com.patreek.drivedash.obd.bluetooth.ConnectionState
import com.patreek.drivedash.obd.polling.ObdValue
import kotlinx.coroutines.launch

private const val GPS_MIN_INTERVAL_MS = 500L
private const val STATE_FULL_MAP = "hud_full_map"
private val SAMPLE_STREETS = listOf("Beacon Hill West", "Via Emilia Ovest", "Corso Vittorio Emanuele II")

/**
 * Pagina 2 del pager: HUD con minimappa a sinistra e strumenti a destra.
 *
 * Dati OBD: solo in LETTURA dallo snapshot condiviso di ObdPollingManager. La connessione la
 * gestisce ObdDashboardFragment, che col pager (offscreenPageLimit = 1) è sempre adiacente e
 * avviato sia quando si è sulla home sia quando si è qui — un secondo proprietario della
 * connessione Bluetooth creerebbe solo conflitti.
 *
 * Mappa e GPS solo tra onResume e onPause, cioè solo mentre questa è la pagina visibile
 * (ViewPager2 porta le pagine adiacenti al massimo a STARTED, mai a RESUMED).
 */
class HudFragment : Fragment() {

    private var _binding: FragmentHudBinding? = null
    private val binding get() = _binding!!

    private var locationManager: LocationManager? = null
    private var permissionAsked = false
    private var mediaWatcher: MediaSessionWatcher? = null
    private var sampleIndex = 0
    private var mediaController: MediaController? = null
    private var miniMapParams: ConstraintLayout.LayoutParams? = null
    private var fullMap = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            _binding?.minimap?.updatePosition(location)
        }

        // Necessari sotto API 29 (metodi astratti nelle versioni precedenti dell'interfaccia).
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {
            _binding?.minimap?.showNoFix()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it } && isResumed) startLocationUpdates()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHudBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        locationManager = requireContext().getSystemService(LocationManager::class.java)
        binding.minimap.onStreetChanged = { name -> _binding?.streetName?.showStreet(name) }
        binding.minimap.onBearingChanged = { bearing -> _binding?.northArrow?.setHeading(bearing) }
        miniMapParams = ConstraintLayout.LayoutParams(binding.minimap.layoutParams as ConstraintLayout.LayoutParams)
        binding.minimap.setOnClickListener { setFullMap(true) }
        binding.exitFullMap.setOnClickListener { setFullMap(false) }
        binding.openEditor.setOnClickListener {
            startActivity(Intent(requireContext(), DialEditorActivity::class.java))
        }
        if (savedInstanceState?.getBoolean(STATE_FULL_MAP) == true || fullMap) setFullMap(true)
        // Tap sulla freccia: rimostra il nome della via attuale. Nella build di sviluppo, se il
        // GPS non ne ha ancora riconosciuta una, mostra un nome di esempio (per provare lo stile).
        binding.northArrow.setOnClickListener {
            val name = binding.minimap.street
                ?: if (BuildConfig.DEBUG) SAMPLE_STREETS[sampleIndex++ % SAMPLE_STREETS.size] else null
            name?.let { binding.streetName.showStreet(it) }
        }
        binding.nowPlaying.onZoneTapped = { zone ->
            val controls = mediaController?.transportControls
            when (zone) {
                HudNowPlayingView.Zone.PREVIOUS ->
                    controls?.skipToPrevious() ?: sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                HudNowPlayingView.Zone.NEXT ->
                    controls?.skipToNext() ?: sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
                HudNowPlayingView.Zone.PLAY_PAUSE -> when {
                    controls == null -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    mediaController?.playbackState?.state == PlaybackState.STATE_PLAYING -> controls.pause()
                    else -> controls.play()
                }
            }
        }
        val watcher = MediaSessionWatcher(requireContext().applicationContext)
        mediaWatcher = watcher
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                watcher.start()
                try {
                    watcher.activeController.collect { renderNowPlaying(it) }
                } finally {
                    watcher.stop()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { observeSnapshot() }
                launch { observeConnectionState() }
                launch { observeHomePageCount() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Il tema può essere cambiato nell'editor: si rilegge a ogni ritorno sulla pagina.
        binding.gauge.style = ServiceLocator.hudDialPreferenceRepository.get()
        binding.minimap.start()
        startLocationUpdates()
    }

    override fun onPause() {
        super.onPause()
        locationManager?.removeUpdates(locationListener)
        binding.minimap.stop()
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        super.onLowMemory()
        _binding?.minimap?.onLowMemory()
    }

    private fun startLocationUpdates() {
        val manager = locationManager ?: return
        if (!hasLocationPermission()) {
            binding.minimap.showNoFix()
            if (!permissionAsked) {
                permissionAsked = true
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            }
            return
        }
        try {
            lastKnownLocation(manager)?.let { binding.minimap.updatePosition(it) }
                ?: binding.minimap.showNoFix()
            manager.requestLocationUpdates(
                LocationManager.GPS_PROVIDER, GPS_MIN_INTERVAL_MS, 0f, locationListener, Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            binding.minimap.showNoFix()
        } catch (e: IllegalArgumentException) {
            binding.minimap.showNoFix() // nessun provider GPS sul dispositivo
        }
    }

    @Suppress("MissingPermission") // verificato da hasLocationPermission() prima della chiamata
    private fun lastKnownLocation(manager: LocationManager): Location? =
        listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }

    private fun hasLocationPermission(): Boolean {
        val context = requireContext()
        return ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** Riquadro sempre visibile: brano in riproduzione/pausa, altrimenti vuoto (grigio). */
    private fun renderNowPlaying(controller: MediaController?) {
        mediaController = controller
        val box = _binding?.nowPlaying ?: return
        val state = controller?.playbackState?.state
        val active = state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_PAUSED ||
            state == PlaybackState.STATE_BUFFERING
        val metadata = controller?.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
        if (!active || metadata == null || title.isNullOrBlank()) {
            box.setTrack(null, null, null)
            return
        }
        box.setTrack(
            artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            title = title,
            album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM)
        )
    }

    /**
     * Modalità "mappa intera": la minimappa diventa lo sfondo dell'intera pagina (strumenti,
     * riquadro brano, freccia e nome via restano sopra) e compare il pulsante indietro in basso
     * a sinistra. Si entra toccando la minimappa.
     */
    private fun setFullMap(full: Boolean) {
        val b = _binding ?: return
        fullMap = full
        val params = if (full) {
            ConstraintLayout.LayoutParams(0, 0).apply {
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            }
        } else {
            ConstraintLayout.LayoutParams(miniMapParams ?: return)
        }
        b.minimap.layoutParams = params
        b.minimap.fullScreen = full
        b.minimap.isClickable = !full
        b.exitFullMap.visibility = if (full) View.VISIBLE else View.GONE
        b.openEditor.visibility = if (full) View.GONE else View.VISIBLE
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_FULL_MAP, fullMap)
    }

    /** Senza sessione multimediale attiva (es. app chiusa) si invia il tasto multimediale di
     * sistema: lo riceve l'ultima app che ha suonato, che così può ripartire. */
    private fun sendMediaKey(keyCode: Int) {
        val audio = requireContext().getSystemService(AudioManager::class.java) ?: return
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
    }

    private suspend fun observeSnapshot() {
        ServiceLocator.obdPollingManager.snapshot.collect { snapshot ->
            fun numeric(id: String) = (snapshot[id] as? ObdValue.Numeric)?.value
            val gear = when (val value = snapshot["gear"]) {
                is ObdValue.Text -> value.value
                is ObdValue.Numeric -> value.value.toInt().toString()
                null -> null
            }
            binding.gauge.setValues(
                speedKmh = numeric("vehicle_speed"),
                rpm = numeric("engine_rpm"),
                gear = gear,
                boostBar = HudMath.boostBar(numeric("intake_pressure"), numeric("barometric_pressure")),
                loadPercent = numeric("engine_load")
            )
        }
    }

    /** Come la dash: se non si è davvero connessi, niente ultimi valori "congelati" a schermo. */
    private suspend fun observeConnectionState() {
        if (ServiceLocator.obdModePreferenceRepository.isMockEnabled()) return
        ServiceLocator.elmBluetoothManager.state.collect { state ->
            if (state !is ConnectionState.Connected) binding.gauge.clear()
        }
    }

    private suspend fun observeHomePageCount() {
        PagerIndicatorState.homePageCount.collect { homePages ->
            binding.pageIndicator.renderPageDots(
                homePages + PagerIndicatorState.PAGES_AFTER_HOME, selected = homePages + 1
            )
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        mediaWatcher = null
        mediaController = null
        miniMapParams = null
        _binding = null
    }
}
