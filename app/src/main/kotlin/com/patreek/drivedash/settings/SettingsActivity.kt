package com.patreek.drivedash.settings

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.prefs.CarPlayIconSizePreferenceRepository
import com.patreek.drivedash.core.prefs.HomeStyle
import com.patreek.drivedash.core.prefs.StartPage
import com.patreek.drivedash.core.theme.AutoThemeResolver
import com.patreek.drivedash.core.theme.ThemeMode
import com.patreek.drivedash.core.update.AppUpdater
import com.patreek.drivedash.core.update.DownloadProgress
import com.patreek.drivedash.core.update.ReleaseInfo
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.core.wallpaper.WallpaperImportHelper
import com.patreek.drivedash.core.wallpaper.applyHomeWallpaper
import com.patreek.drivedash.databinding.ActivitySettingsBinding
import com.patreek.drivedash.home.androidauto.map.MapTileCacheManager
import com.patreek.drivedash.home.androidauto.map.OfflineRegionDownloadFragment
import com.patreek.drivedash.home.androidauto.wallpaper.AndroidAutoWallpaperPickerActivity
import com.patreek.drivedash.home.carplay.wallpaper.CarPlayWallpaperPickerActivity
import com.patreek.drivedash.obd.bluetooth.ObdDevicePreference
import kotlinx.coroutines.launch

/**
 * Scelta home attiva, tema, gestione cache mappa offline, selezione adattatore OBD già
 * pairato. Il cambio home/tema richiede recreate() di MainActivity: evento raro, non nel
 * path di cold start, nessun hot-swap complesso dei Fragment necessario.
 */
class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var mapTileCacheManager: MapTileCacheManager
    private lateinit var wallpaperImportHelper: WallpaperImportHelper
    private var bondedAddresses: List<String> = emptyList()

    private val requestBluetoothPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) setupObdDevicePicker() }

    private val pickWallpaperImage = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        lifecycleScope.launch {
            val path = wallpaperImportHelper.importWallpaper(uri)
            if (path != null) {
                ServiceLocator.wallpaperPreferenceRepository.setCustomWallpaper(path)
                refreshWallpaperPreview()
            }
        }
    }

    private val pickWallpaperFromCarPlayCatalog = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshWallpaperPreview() }

    private val pickWallpaperFromAndroidAutoCatalog = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { refreshWallpaperPreview() }

    // Nessuna azione nel callback: il resolver del tema automatico ricade già su una fascia
    // oraria fissa se il permesso viene negato, nessun comportamento da gestire qui.
    private val requestLocationPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        mapTileCacheManager = MapTileCacheManager(this)
        // Va chiamato prima di QUALSIASI uso dell'SDK MapLibre (anche solo OfflineManager,
        // senza creare una MapView) — vedi MapTileCacheManager.ensureConfigured(). Dimenticarlo
        // qui causava un crash se si apriva Impostazioni prima di aver mai aperto la home
        // Android Auto (MapLibre non ancora inizializzato nel processo).
        mapTileCacheManager.ensureConfigured()
        wallpaperImportHelper = WallpaperImportHelper(this)

        binding.backButton.setOnClickListener { finish() }

        setupHomeStyle()
        setupStartPage()
        setupCarPlayIconSize()
        setupAutoIconTheme()
        setupTheme()
        setupOrientation()
        setupWallpaper()
        setupMapCache()
        setupObdMode()
        setupObdDevicePicker()
        setupInfo()
    }

    private fun setupInfo() {
        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        binding.infoVersion.text = getString(R.string.settings_info_version, versionName)

        binding.infoRepoLink.setOnClickListener {
            val url = "https://github.com/patreekp/DriveDash"
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: ActivityNotFoundException) {
                // Nessun browser disponibile (improbabile ma possibile su un head unit
                // minimale): nessun crash, semplicemente non succede nulla.
            }
        }

        binding.updateButton.setOnClickListener { onUpdateButtonClick() }
    }

    private val appUpdater by lazy { AppUpdater(this) }

    // Pulsante a tre stati: controlla → (se c'è una versione nuova) scarica e installa →
    // installa (file già scaricato, es. al ritorno dalla schermata del permesso installazione).
    private var availableRelease: ReleaseInfo? = null
    private var updateBusy = false

    private fun onUpdateButtonClick() {
        if (updateBusy) return
        val release = availableRelease
        if (release == null) checkForUpdate() else downloadAndInstall(release)
    }

    private fun checkForUpdate() {
        updateBusy = true
        binding.updateButton.isEnabled = false
        showUpdateStatus(getString(R.string.update_checking))
        lifecycleScope.launch {
            val release = appUpdater.fetchLatestRelease()
            updateBusy = false
            binding.updateButton.isEnabled = true
            when {
                release == null -> showUpdateStatus(getString(R.string.update_unreachable))
                !appUpdater.isNewer(release) ->
                    showUpdateStatus(getString(R.string.update_up_to_date, appUpdater.installedVersionName()))
                else -> {
                    availableRelease = release
                    showUpdateStatus(getString(R.string.update_available, release.versionName, release.sizeBytes / MB))
                    binding.updateButton.text = if (appUpdater.alreadyDownloaded(release) != null) {
                        getString(R.string.update_install, release.versionName)
                    } else {
                        getString(R.string.update_download_install, release.versionName)
                    }
                }
            }
        }
    }

    private fun downloadAndInstall(release: ReleaseInfo) {
        appUpdater.alreadyDownloaded(release)?.let { file ->
            installUpdate(file, release)
            return
        }
        updateBusy = true
        binding.updateButton.isEnabled = false
        binding.updateProgress.progress = 0
        binding.updateProgress.visibility = View.VISIBLE
        lifecycleScope.launch {
            appUpdater.download(release) { progress ->
                when (progress) {
                    is DownloadProgress.Running -> {
                        if (progress.totalBytes > 0) {
                            binding.updateProgress.progress = (100 * progress.downloadedBytes / progress.totalBytes).toInt()
                        }
                        showUpdateStatus(getString(R.string.update_downloading, progress.downloadedBytes / MB, progress.totalBytes / MB))
                    }
                    is DownloadProgress.Done -> {
                        binding.updateProgress.visibility = View.GONE
                        binding.updateButton.text = getString(R.string.update_install, release.versionName)
                        installUpdate(progress.file, release)
                    }
                    is DownloadProgress.Failed -> {
                        binding.updateProgress.visibility = View.GONE
                        showUpdateStatus(getString(R.string.update_download_failed, progress.reason))
                    }
                }
            }
            updateBusy = false
            binding.updateButton.isEnabled = true
        }
    }

    private fun installUpdate(file: java.io.File, release: ReleaseInfo) {
        binding.updateButton.text = getString(R.string.update_install, release.versionName)
        if (!appUpdater.install(file)) showUpdateStatus(getString(R.string.update_grant_permission))
    }

    private fun showUpdateStatus(text: String) {
        binding.updateStatus.text = text
        binding.updateStatus.visibility = View.VISIBLE
    }

    private fun setupHomeStyle() {
        val current = ServiceLocator.homePreferenceRepository.getActiveHome()
        binding.homeStyleCarPlay.isChecked = current == HomeStyle.CARPLAY
        binding.homeStyleAndroidAuto.isChecked = current == HomeStyle.ANDROID_AUTO

        binding.homeStyleGroup.setOnCheckedChangeListener { _, checkedId ->
            val style = if (checkedId == binding.homeStyleCarPlay.id) HomeStyle.CARPLAY else HomeStyle.ANDROID_AUTO
            if (style != current) {
                ServiceLocator.homePreferenceRepository.setActiveHome(style)
            }
            updateWallpaperCatalogButtonVisibility()
        }
    }

    private fun setupStartPage() {
        val current = ServiceLocator.homePreferenceRepository.getStartPage()
        binding.startPageHome.isChecked = current == StartPage.HOME
        binding.startPageDash.isChecked = current == StartPage.DASH
        binding.startPageHud.isChecked = current == StartPage.HUD

        // Nessun recreate() necessario: la scelta vale dal prossimo avvio o tasto Home
        // (vedi MainActivity.onNewIntent), non sposta la pagina su cui si trova l'utente ora.
        binding.startPageGroup.setOnCheckedChangeListener { _, checkedId ->
            val page = when (checkedId) {
                binding.startPageDash.id -> StartPage.DASH
                binding.startPageHud.id -> StartPage.HUD
                else -> StartPage.HOME
            }
            ServiceLocator.homePreferenceRepository.setStartPage(page)
        }
    }

    private fun setupCarPlayIconSize() {
        val range = CarPlayIconSizePreferenceRepository.MAX_ICON_SIZE_DP -
            CarPlayIconSizePreferenceRepository.MIN_ICON_SIZE_DP
        binding.carPlayIconSizeSlider.max = range
        binding.carPlayIconSizeSlider.progress =
            ServiceLocator.carPlayIconSizePreferenceRepository.getIconSizeDp() -
                CarPlayIconSizePreferenceRepository.MIN_ICON_SIZE_DP

        binding.carPlayIconSizeSlider.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                ServiceLocator.carPlayIconSizePreferenceRepository.setIconSizeDp(
                    progress + CarPlayIconSizePreferenceRepository.MIN_ICON_SIZE_DP
                )
            }
            override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) {}
        })
    }

    private fun setupAutoIconTheme() {
        binding.autoIconThemeSwitch.isChecked = ServiceLocator.iconThemePreferenceRepository.isAutoIconThemeEnabled()
        binding.autoIconThemeSwitch.setOnCheckedChangeListener { _, isChecked ->
            ServiceLocator.iconThemePreferenceRepository.setAutoIconThemeEnabled(isChecked)
        }
    }

    private fun setupTheme() {
        val current = ServiceLocator.themePreferenceRepository.getThemeMode()
        binding.themeLight.isChecked = current == ThemeMode.LIGHT
        binding.themeDark.isChecked = current == ThemeMode.DARK
        binding.themeAuto.isChecked = current == ThemeMode.AUTO_SUN

        binding.themeGroup.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                binding.themeLight.id -> ThemeMode.LIGHT
                binding.themeDark.id -> ThemeMode.DARK
                else -> ThemeMode.AUTO_SUN
            }
            ServiceLocator.themePreferenceRepository.setThemeMode(mode)
            AppCompatDelegate.setDefaultNightMode(AutoThemeResolver.resolveNightMode(this, mode))

            if (mode == ThemeMode.AUTO_SUN && !hasLocationPermission()) {
                // Facoltativo: senza permesso il resolver ricade comunque su una fascia oraria
                // fissa, non è bloccante — ma con la posizione il calcolo è più preciso.
                requestLocationPermission.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                )
            }
        }
    }

    private fun hasLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun setupOrientation() {
        binding.invertOrientation.setOnClickListener {
            val reversed = !ServiceLocator.orientationPreferenceRepository.isReversed()
            ServiceLocator.orientationPreferenceRepository.setReversed(reversed)
            applyOrientationPreference() // effetto immediato anche su questa stessa schermata
        }
    }

    private fun setupWallpaper() {
        refreshWallpaperPreview()
        updateWallpaperCatalogButtonVisibility()
        binding.pickWallpaperCarplayCatalog.setOnClickListener {
            pickWallpaperFromCarPlayCatalog.launch(Intent(this, CarPlayWallpaperPickerActivity::class.java))
        }
        binding.pickWallpaperAndroidAutoCatalog.setOnClickListener {
            pickWallpaperFromAndroidAutoCatalog.launch(Intent(this, AndroidAutoWallpaperPickerActivity::class.java))
        }
        binding.pickWallpaper.setOnClickListener {
            pickWallpaperImage.launch(arrayOf("image/*"))
        }
        binding.removeWallpaper.setOnClickListener {
            wallpaperImportHelper.deleteWallpaper()
            ServiceLocator.wallpaperPreferenceRepository.clearWallpaper()
            refreshWallpaperPreview()
        }
    }

    /** Ogni catalogo integrato ha senso solo quando la home corrispondente è attiva. */
    private fun updateWallpaperCatalogButtonVisibility() {
        val activeHome = ServiceLocator.homePreferenceRepository.getActiveHome()
        binding.pickWallpaperCarplayCatalog.visibility =
            if (activeHome == HomeStyle.CARPLAY) View.VISIBLE else View.GONE
        binding.pickWallpaperAndroidAutoCatalog.visibility =
            if (activeHome == HomeStyle.ANDROID_AUTO) View.VISIBLE else View.GONE
    }

    private fun refreshWallpaperPreview() {
        lifecycleScope.launch { binding.wallpaperPreview.applyHomeWallpaper() }
    }

    private fun setupMapCache() {
        refreshMapCacheSize()
        binding.downloadMapRegion.setOnClickListener {
            OfflineRegionDownloadFragment().show(supportFragmentManager, "offline_region")
        }
        binding.clearMapCache.setOnClickListener {
            mapTileCacheManager.clearCache()
            refreshMapCacheSize()
        }
    }

    private fun refreshMapCacheSize() {
        lifecycleScope.launch {
            val mb = mapTileCacheManager.cacheSizeBytes() / (1024 * 1024)
            binding.mapCacheSize.text = "$mb MB"
        }
    }

    private fun setupObdMode() {
        binding.obdMockSwitch.isChecked = ServiceLocator.obdModePreferenceRepository.isMockEnabled()
        binding.obdMockSwitch.setOnCheckedChangeListener { _, isChecked ->
            ServiceLocator.obdModePreferenceRepository.setMockEnabled(isChecked)
        }
    }

    private fun setupObdDevicePicker() {
        if (!hasBluetoothConnectPermission()) {
            requestBluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            return
        }
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val bondedDevices = runCatching { adapter.bondedDevices }.getOrNull().orEmpty().toList()
        bondedAddresses = bondedDevices.map { it.address }
        val labels = bondedDevices.map { device ->
            runCatching { "${device.name} (${device.address})" }.getOrDefault(device.address)
        }
        binding.obdDeviceSpinner.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)

        val savedAddress = ObdDevicePreference.get(this)
        val savedIndex = bondedAddresses.indexOf(savedAddress)
        if (savedIndex >= 0) binding.obdDeviceSpinner.setSelection(savedIndex)

        binding.obdDeviceSpinner.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                bondedAddresses.getOrNull(position)?.let { ObdDevicePreference.set(this@SettingsActivity, it) }
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        })
    }

    private fun hasBluetoothConnectPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
    }
}

private const val MB = 1024.0 * 1024.0
