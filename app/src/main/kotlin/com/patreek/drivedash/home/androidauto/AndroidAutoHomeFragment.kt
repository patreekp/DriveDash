package com.patreek.drivedash.home.androidauto

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.theme.AutoThemeResolver
import com.patreek.drivedash.core.util.toLaunchIntent
import com.patreek.drivedash.core.wallpaper.applyHomeWallpaper
import com.patreek.drivedash.databinding.FragmentHomeAndroidAutoBinding
import com.patreek.drivedash.home.androidauto.map.MapAvailabilityState
import com.patreek.drivedash.home.androidauto.map.MapTileCacheManager
import com.patreek.drivedash.home.androidauto.media.MediaSessionWatcher
import com.patreek.drivedash.home.androidauto.media.NotificationAccess
import com.patreek.drivedash.home.common.SidebarShortcutAdapter
import com.patreek.drivedash.home.carplay.GridSlot
import com.patreek.drivedash.home.carplay.drawer.AppDrawerActivity
import kotlinx.coroutines.launch
import com.mapbox.mapboxsdk.geometry.LatLng

private const val SIDEBAR_SLOT_COUNT = 6

class AndroidAutoHomeFragment : Fragment() {

    private var _binding: FragmentHomeAndroidAutoBinding? = null
    private val binding get() = _binding!!

    private val mediaSessionWatcher by lazy { MediaSessionWatcher(requireContext()) }
    private val mapTileCacheManager by lazy { MapTileCacheManager(requireContext()) }

    private val timeTickReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            binding.dateTimeWidget.refresh()
        }
    }

    private val requestLocationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.any { it }) {
            binding.mapHost.enableMyLocation()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeAndroidAutoBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val sidebarAdapter = SidebarShortcutAdapter(
            packageManager = requireContext().packageManager,
            iconCache = ServiceLocator.iconBitmapCache,
            onClick = ::launchSlot
        )
        binding.sidebar.layoutManager = LinearLayoutManager(requireContext())
        binding.sidebar.adapter = sidebarAdapter

        binding.mediaControls.onOpenNotificationSettings = {
            startActivity(NotificationAccess.settingsIntent())
        }
        binding.openSettings.setOnClickListener {
            startActivity(Intent(requireContext(), com.patreek.drivedash.settings.SettingsActivity::class.java))
        }
        binding.openAppDrawer.setOnClickListener {
            startActivity(AppDrawerActivity.launchIntent(requireContext(), selectionMode = false))
        }
        binding.toggleMapStyle.setOnClickListener {
            binding.mapHost.toggleMapStyle()
        }
        binding.zoomIn.setOnClickListener { binding.mapHost.zoomIn() }
        binding.zoomOut.setOnClickListener { binding.mapHost.zoomOut() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ServiceLocator.gridConfigRepository.observeSlots().collect { slots ->
                        sidebarAdapter.submitList(slots.filter { !it.isEmpty }.take(SIDEBAR_SLOT_COUNT))
                    }
                }
                launch {
                    // Un solo punto di decisione per lo stato del widget media: il flow
                    // emette anche il valore iniziale null (nessuna sessione), quindi il
                    // permesso va ricontrollato a ogni emissione, non solo in onStart,
                    // altrimenti si rischia di nascondere sia i controlli sia il placeholder.
                    mediaSessionWatcher.activeController.collect { controller ->
                        binding.mediaControls.render(NotificationAccess.isGranted(requireContext()), controller)
                    }
                }
            }
        }

        // La MapView vera viene creata al frame successivo all'inflate, mai bloccando il
        // primo frame della home.
        binding.mapHost.post {
            if (isAdded) {
                val mode = ServiceLocator.themePreferenceRepository.getThemeMode()
                val darkTheme = AutoThemeResolver.resolveNightMode(requireContext(), mode) ==
                    androidx.appcompat.app.AppCompatDelegate.MODE_NIGHT_YES
                binding.mapHost.initMapAsync(mapTileCacheManager, LatLng(45.4642, 9.1900), darkTheme)
                viewLifecycleOwner.lifecycleScope.launch {
                    binding.mapHost.availability.collect { state ->
                        // Prima gestiva solo OfflineUnavailable: se lo stile falliva a
                        // caricarsi per un altro motivo (rete presente ma richiesta fallita,
                        // DNS, TLS...) lo stato Error veniva rilevato correttamente ma non
                        // mostrato mai — risultato un riquadro bianco silenzioso.
                        when (state) {
                            is MapAvailabilityState.OfflineUnavailable -> {
                                binding.mapUnavailableLabel.text = getString(R.string.map_offline_unavailable)
                                binding.mapUnavailableLabel.visibility = View.VISIBLE
                            }
                            is MapAvailabilityState.Error -> {
                                binding.mapUnavailableLabel.text = state.reason
                                binding.mapUnavailableLabel.visibility = View.VISIBLE
                            }
                            else -> binding.mapUnavailableLabel.visibility = View.GONE
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        binding.mapHost.onResumeMap()
        requireContext().registerReceiver(timeTickReceiver, IntentFilter(Intent.ACTION_TIME_TICK))
        binding.dateTimeWidget.refresh()
        lifecycleScope.launch { binding.wallpaper.applyHomeWallpaper() }

        if (hasLocationPermission()) {
            binding.mapHost.enableMyLocation()
        } else {
            requestLocationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }

        // mediaSessionWatcher.start() non fa nulla se il permesso manca (vedi
        // MediaSessionWatcher); lo stato visibile del widget è deciso interamente dal
        // collector di activeController in onViewCreated.
        mediaSessionWatcher.start()
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun onStop() {
        super.onStop()
        binding.mapHost.onPauseMap()
        runCatching { requireContext().unregisterReceiver(timeTickReceiver) }
        mediaSessionWatcher.stop()
    }

    private fun launchSlot(slot: GridSlot) {
        val component = slot.component ?: return
        startActivity(component.toLaunchIntent())
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding.mapHost.release()
        _binding = null
    }
}
