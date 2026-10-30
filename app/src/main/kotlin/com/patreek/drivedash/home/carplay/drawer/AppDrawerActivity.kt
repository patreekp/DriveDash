package com.patreek.drivedash.home.carplay.drawer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.core.util.toLaunchIntent
import com.patreek.drivedash.databinding.ActivityAppDrawerBinding
import kotlinx.coroutines.launch

/**
 * Elenco completo delle app installate. Usata sia come semplice app drawer (click = lancia
 * l'app) sia, in "modalità selezione" (EXTRA_SELECTION_MODE=true), per scegliere l'app da
 * assegnare a uno slot della griglia — in quel caso ritorna il ComponentName al chiamante
 * invece di lanciare l'app. Caricamento della lista sempre asincrono, mai bloccante.
 */
class AppDrawerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAppDrawerBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityAppDrawerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val selectionMode = intent.getBooleanExtra(EXTRA_SELECTION_MODE, false)
        val adapter = AppDrawerAdapter { app ->
            if (selectionMode) {
                val result = Intent().putExtra(EXTRA_RESULT_COMPONENT, app.component)
                setResult(RESULT_OK, result)
                finish()
            } else {
                startActivity(app.component.toLaunchIntent())
            }
        }
        binding.appList.layoutManager = GridLayoutManager(this, SPAN_COUNT)
        binding.appList.adapter = adapter

        lifecycleScope.launch {
            val apps = ServiceLocator.installedAppsRepository.getInstalledApps()
            adapter.submitList(apps)
        }
    }

    companion object {
        private const val SPAN_COUNT = 5
        const val EXTRA_SELECTION_MODE = "selection_mode"
        const val EXTRA_RESULT_COMPONENT = "result_component"

        fun launchIntent(context: Context, selectionMode: Boolean): Intent =
            Intent(context, AppDrawerActivity::class.java)
                .putExtra(EXTRA_SELECTION_MODE, selectionMode)
    }
}

/** Helper per leggere il ComponentName scelto dal risultato dell'Activity. */
fun Intent.selectedComponent(): ComponentName? =
    getParcelableExtra(AppDrawerActivity.EXTRA_RESULT_COMPONENT)
