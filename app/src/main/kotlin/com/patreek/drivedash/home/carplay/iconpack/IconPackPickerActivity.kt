package com.patreek.drivedash.home.carplay.iconpack

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.patreek.drivedash.R
import com.patreek.drivedash.core.iconpack.IconPackCatalog
import com.patreek.drivedash.core.iconpack.IconPackStyle
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.databinding.ActivityIconPackPickerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Selezione di un'icona dal pacchetto integrato (assets/launcher_icons, vedi IconPackCatalog):
 * step 1 scelta dello stile, step 2 griglia delle icone di quello stile. Ritorna il path asset
 * scelto in EXTRA_RESULT_ASSET_PATH — il chiamante decide come usarlo: per uno slot della
 * griglia (EditSlotDialogFragment) o per una delle tile built-in Mappa/Musica/Calendario
 * (CarPlayHomeFragment), in entrambi i casi copiandolo su storage interno via IconImportHelper.
 */
class IconPackPickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityIconPackPickerBinding
    private lateinit var styleAdapter: IconPackStyleAdapter
    private lateinit var iconAdapter: IconPackIconAdapter

    private val backToStyleStep = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = showStyleStep()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityIconPackPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        onBackPressedDispatcher.addCallback(this, backToStyleStep)

        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        styleAdapter = IconPackStyleAdapter { style -> showIconStep(style) }
        binding.styleList.layoutManager = LinearLayoutManager(this)
        binding.styleList.adapter = styleAdapter

        iconAdapter = IconPackIconAdapter(lifecycleScope) { entry ->
            val result = Intent()
                .putExtra(EXTRA_RESULT_ASSET_PATH, entry.assetPath)
                .putExtra(EXTRA_RESULT_ASSET_PATH_DARK, entry.darkAssetPath)
            setResult(Activity.RESULT_OK, result)
            finish()
        }
        binding.iconGrid.layoutManager = GridLayoutManager(this, ICON_SPAN_COUNT)
        binding.iconGrid.adapter = iconAdapter

        lifecycleScope.launch {
            val styles = withContext(Dispatchers.IO) { IconPackCatalog.load(this@IconPackPickerActivity) }
            styleAdapter.submitList(styles)
        }
    }

    private fun showIconStep(style: IconPackStyle) {
        binding.stepTitle.text = style.label
        iconAdapter.submitList(style.icons)
        binding.styleList.visibility = View.GONE
        binding.iconGrid.visibility = View.VISIBLE
        backToStyleStep.isEnabled = true
    }

    private fun showStyleStep() {
        binding.stepTitle.text = getString(R.string.icon_picker_choose_style)
        binding.iconGrid.visibility = View.GONE
        binding.styleList.visibility = View.VISIBLE
        backToStyleStep.isEnabled = false
    }

    companion object {
        private const val ICON_SPAN_COUNT = 5
        const val EXTRA_RESULT_ASSET_PATH = "result_asset_path"
        const val EXTRA_RESULT_ASSET_PATH_DARK = "result_asset_path_dark"

        fun selectedAssetPath(intent: Intent): String? = intent.getStringExtra(EXTRA_RESULT_ASSET_PATH)

        /** Null se l'icona scelta non ha una variante scura abbinata (vedi IconPackCatalog). */
        fun selectedAssetPathDark(intent: Intent): String? = intent.getStringExtra(EXTRA_RESULT_ASSET_PATH_DARK)
    }
}
