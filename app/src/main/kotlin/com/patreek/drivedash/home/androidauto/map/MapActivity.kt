package com.patreek.drivedash.home.androidauto.map

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.theme.AutoThemeResolver
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.databinding.ActivityMapBinding
import kotlinx.coroutines.launch
import com.mapbox.mapboxsdk.geometry.LatLng

/**
 * Mappa a schermo intero, apribile da un'icona dedicata nella home CarPlay — la STESSA mappa
 * (MapHostView/MapLibre) usata nella home Android Auto, con la stessa cache offline, invece
 * di rimandare a Google Maps o altre app esterne che non userebbero le regioni scaricate
 * dall'utente in Impostazioni.
 */
class MapActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMapBinding
    private val mapTileCacheManager by lazy { MapTileCacheManager(this) }

    private val requestLocationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results -> if (results.values.any { it }) binding.mapHost.enableMyLocation() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityMapBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.backButton.setOnClickListener { finish() }
        binding.toggleMapStyle.setOnClickListener { binding.mapHost.toggleMapStyle() }
        binding.zoomIn.setOnClickListener { binding.mapHost.zoomIn() }
        binding.zoomOut.setOnClickListener { binding.mapHost.zoomOut() }

        val mode = ServiceLocator.themePreferenceRepository.getThemeMode()
        val darkTheme = AutoThemeResolver.resolveNightMode(this, mode) == AppCompatDelegate.MODE_NIGHT_YES
        binding.mapHost.initMapAsync(mapTileCacheManager, LatLng(45.4642, 9.1900), darkTheme)

        lifecycleScope.launch {
            binding.mapHost.availability.collect { state ->
                // Vedi nota in AndroidAutoHomeFragment: va gestito anche Error, non solo
                // OfflineUnavailable, altrimenti un fallimento di caricamento dello stile
                // (rete presente ma richiesta fallita) resta un riquadro bianco silenzioso.
                when (state) {
                    is MapAvailabilityState.OfflineUnavailable -> {
                        binding.mapUnavailableLabel.text = getString(R.string.map_offline_unavailable)
                        binding.mapUnavailableLabel.visibility = android.view.View.VISIBLE
                    }
                    is MapAvailabilityState.Error -> {
                        binding.mapUnavailableLabel.text = state.reason
                        binding.mapUnavailableLabel.visibility = android.view.View.VISIBLE
                    }
                    else -> binding.mapUnavailableLabel.visibility = android.view.View.GONE
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        binding.mapHost.onResumeMap()
        if (hasLocationPermission()) {
            binding.mapHost.enableMyLocation()
        } else {
            requestLocationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    override fun onStop() {
        super.onStop()
        binding.mapHost.onPauseMap()
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.mapHost.release()
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
}
