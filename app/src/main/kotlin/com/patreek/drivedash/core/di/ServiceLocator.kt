package com.patreek.drivedash.core.di

import android.content.Context
import com.patreek.drivedash.core.prefs.BuiltInTileIconPreferenceRepository
import com.patreek.drivedash.core.prefs.CarPlayIconSizePreferenceRepository
import com.patreek.drivedash.core.prefs.DashFieldBindingRepository
import com.patreek.drivedash.core.prefs.DashLogoPreferenceRepository
import com.patreek.drivedash.core.prefs.HudDialPreferenceRepository
import com.patreek.drivedash.core.prefs.HomePreferenceRepository
import com.patreek.drivedash.core.prefs.IconThemePreferenceRepository
import com.patreek.drivedash.core.prefs.ObdModePreferenceRepository
import com.patreek.drivedash.core.prefs.OrientationPreferenceRepository
import com.patreek.drivedash.core.prefs.ThemePreferenceRepository
import com.patreek.drivedash.core.prefs.WallpaperPreferenceRepository
import com.patreek.drivedash.home.carplay.data.GridConfigRepository
import com.patreek.drivedash.home.carplay.data.IconBitmapCache
import com.patreek.drivedash.home.carplay.drawer.InstalledAppsRepository
import com.patreek.drivedash.obd.bluetooth.ElmBluetoothManager
import com.patreek.drivedash.obd.gear.GearEstimator
import com.patreek.drivedash.obd.gear.SharedPrefsGearCalibrationStore
import com.patreek.drivedash.obd.pid.PidRegistry
import com.patreek.drivedash.obd.polling.ObdPollingManager

/**
 * DI manuale: niente Dagger/Hilt (overhead di init/reflection non giustificato su hardware
 * Android Go). Ogni dipendenza è un singleton lazy: viene costruita solo al primo accesso,
 * mai eagerly in Application.onCreate.
 */
object ServiceLocator {

    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    val homePreferenceRepository: HomePreferenceRepository by lazy {
        HomePreferenceRepository(appContext)
    }

    val themePreferenceRepository: ThemePreferenceRepository by lazy {
        ThemePreferenceRepository(appContext)
    }

    val wallpaperPreferenceRepository: WallpaperPreferenceRepository by lazy {
        WallpaperPreferenceRepository(appContext)
    }

    val orientationPreferenceRepository: OrientationPreferenceRepository by lazy {
        OrientationPreferenceRepository(appContext)
    }

    val carPlayIconSizePreferenceRepository: CarPlayIconSizePreferenceRepository by lazy {
        CarPlayIconSizePreferenceRepository(appContext)
    }

    val obdModePreferenceRepository: ObdModePreferenceRepository by lazy {
        ObdModePreferenceRepository(appContext)
    }

    val dashLogoPreferenceRepository: DashLogoPreferenceRepository by lazy {
        DashLogoPreferenceRepository(appContext)
    }

    val dashFieldBindingRepository: DashFieldBindingRepository by lazy {
        DashFieldBindingRepository(appContext)
    }

    val hudDialPreferenceRepository: HudDialPreferenceRepository by lazy {
        HudDialPreferenceRepository(appContext)
    }

    val gridConfigRepository: GridConfigRepository by lazy {
        GridConfigRepository(appContext)
    }

    val iconBitmapCache: IconBitmapCache by lazy {
        IconBitmapCache(appContext)
    }

    val builtInTileIconPreferenceRepository: BuiltInTileIconPreferenceRepository by lazy {
        BuiltInTileIconPreferenceRepository(appContext)
    }

    val iconThemePreferenceRepository: IconThemePreferenceRepository by lazy {
        IconThemePreferenceRepository(appContext)
    }

    val installedAppsRepository: InstalledAppsRepository by lazy {
        InstalledAppsRepository(appContext)
    }

    val pidRegistry: PidRegistry by lazy {
        PidRegistry(appContext)
    }

    val elmBluetoothManager: ElmBluetoothManager by lazy {
        ElmBluetoothManager(appContext)
    }

    val obdPollingManager: ObdPollingManager by lazy {
        ObdPollingManager(
            elmBluetoothManager,
            pidRegistry,
            GearEstimator(store = SharedPrefsGearCalibrationStore(appContext)),
        )
    }
}
