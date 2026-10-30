package com.patreek.drivedash.home.androidauto.wallpaper

import android.app.Activity
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.core.wallpaper.AndroidAutoWallpaperCatalog
import com.patreek.drivedash.databinding.ActivityAndroidAutoWallpaperPickerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Selezione sfondo Android Auto dal catalogo integrato (assets/AndroidAuto, vedi
 * AndroidAutoWallpaperCatalog) — singolo step, a differenza del catalogo CarPlay non ci sono
 * "versioni"/varianti light-dark da scegliere prima. */
class AndroidAutoWallpaperPickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAndroidAutoWallpaperPickerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityAndroidAutoWallpaperPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.backButton.setOnClickListener { finish() }

        val adapter = AndroidAutoWallpaperAdapter(lifecycleScope) { entry ->
            ServiceLocator.wallpaperPreferenceRepository.setBuiltinWallpaper(entry.id)
            setResult(Activity.RESULT_OK)
            finish()
        }
        binding.wallpaperGrid.layoutManager = GridLayoutManager(this, SPAN_COUNT)
        binding.wallpaperGrid.adapter = adapter

        lifecycleScope.launch {
            val entries = withContext(Dispatchers.IO) { AndroidAutoWallpaperCatalog.load(this@AndroidAutoWallpaperPickerActivity) }
            adapter.submitList(entries)
        }
    }

    companion object {
        private const val SPAN_COUNT = 3
    }
}
