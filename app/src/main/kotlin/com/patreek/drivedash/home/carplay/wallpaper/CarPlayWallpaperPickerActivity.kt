package com.patreek.drivedash.home.carplay.wallpaper

import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.patreek.drivedash.R
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.core.wallpaper.CarPlayWallpaperCatalog
import com.patreek.drivedash.core.wallpaper.CarPlayWallpaperVersion
import com.patreek.drivedash.databinding.ActivityCarplayWallpaperPickerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Selezione sfondo CarPlay dal catalogo integrato (assets/CarPlay, vedi CarPlayWallpaperCatalog):
 * step 1 scelta della versione iOS, step 2 griglia degli sfondi di quella versione. La variante
 * light/dark è scelta automaticamente in base al tema attivo — qui mostriamo solo l'anteprima
 * coerente col tema corrente, la risoluzione definitiva avviene a ogni bind (vedi
 * WallpaperViewExt.applyHomeWallpaper).
 */
class CarPlayWallpaperPickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCarplayWallpaperPickerBinding
    private lateinit var versionAdapter: CarPlayWallpaperVersionAdapter
    private lateinit var wallpaperAdapter: CarPlayWallpaperAdapter

    private val backToVersionStep = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = showVersionStep()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityCarplayWallpaperPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        onBackPressedDispatcher.addCallback(this, backToVersionStep)

        val isNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        versionAdapter = CarPlayWallpaperVersionAdapter(lifecycleScope, isNight) { version -> showWallpaperStep(version) }
        binding.versionList.layoutManager = GridLayoutManager(this, VERSION_SPAN_COUNT)
        binding.versionList.adapter = versionAdapter

        wallpaperAdapter = CarPlayWallpaperAdapter(lifecycleScope, isNight) { entry ->
            ServiceLocator.wallpaperPreferenceRepository.setBuiltinWallpaper(entry.id)
            setResult(Activity.RESULT_OK)
            finish()
        }
        binding.wallpaperGrid.layoutManager = GridLayoutManager(this, WALLPAPER_SPAN_COUNT)
        binding.wallpaperGrid.adapter = wallpaperAdapter

        lifecycleScope.launch {
            val versions = withContext(Dispatchers.IO) { CarPlayWallpaperCatalog.load(this@CarPlayWallpaperPickerActivity) }
            versionAdapter.submitList(versions)
        }
    }

    private fun showWallpaperStep(version: CarPlayWallpaperVersion) {
        binding.stepTitle.text = version.label
        wallpaperAdapter.submitList(version.wallpapers)
        binding.versionList.visibility = android.view.View.GONE
        binding.wallpaperGrid.visibility = android.view.View.VISIBLE
        backToVersionStep.isEnabled = true
    }

    private fun showVersionStep() {
        binding.stepTitle.text = getString(R.string.wallpaper_picker_choose_version)
        binding.wallpaperGrid.visibility = android.view.View.GONE
        binding.versionList.visibility = android.view.View.VISIBLE
        backToVersionStep.isEnabled = false
    }

    companion object {
        private const val VERSION_SPAN_COUNT = 2
        private const val WALLPAPER_SPAN_COUNT = 3
    }
}
