package com.patreek.drivedash.launcher

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.widget.ViewPager2
import com.patreek.drivedash.core.di.ServiceLocator
import com.patreek.drivedash.core.prefs.HomeStyle
import com.patreek.drivedash.core.theme.AutoThemeResolver
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.databinding.ActivityMainBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AUTO_THEME_RECHECK_INTERVAL_MS = 15 * 60_000L // 15 minuti

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var activeHome: HomeStyle
    private var activeResolvedNightMode: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Lettura sincrona di flag scalari, costo trascurabile: determinano quale home viene
        // istanziata in pagina 0 e lo stile mappa/colori correnti. Nessuna I/O pesante nel
        // path di cold start.
        activeHome = ServiceLocator.homePreferenceRepository.getActiveHome()
        activeResolvedNightMode = currentResolvedNightMode()

        binding.pager.offscreenPageLimit = 1
        binding.pager.adapter = MainPagerAdapter(this, activeHome)
        binding.pager.orientation = ViewPager2.ORIENTATION_HORIZONTAL

        // Solo per ThemeMode.AUTO_SUN: il tema "giusto" può cambiare col passare del tempo
        // (es. durante un viaggio lungo che attraversa il tramonto) senza che l'utente tocchi
        // nulla nelle Impostazioni — ricontrolla periodicamente mentre l'Activity è in primo
        // piano, non solo a onResume().
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(AUTO_THEME_RECHECK_INTERVAL_MS)
                    recreateIfThemeChanged()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        applyOrientationPreference() // ha effetto immediato, nessun recreate() necessario
        // MainActivity è singleTask (è l'Activity HOME, a lungo termine): se l'utente ha
        // cambiato la home attiva O il tema dalle Impostazioni, onCreate non viene rieseguito
        // al ritorno (AppCompatDelegate.setDefaultNightMode ricrea solo le Activity al momento
        // in foreground, e MainActivity non lo è mentre si è in Impostazioni). recreate() è
        // l'unico punto in cui questi flag scalari vanno ricontrollati — evento raro, mai nel
        // path di cold start.
        val currentHome = ServiceLocator.homePreferenceRepository.getActiveHome()
        if (currentHome != activeHome) {
            recreate()
            return
        }
        recreateIfThemeChanged()
    }

    private fun recreateIfThemeChanged() {
        val resolved = currentResolvedNightMode()
        if (resolved == activeResolvedNightMode) return
        // Due casi distinti da coprire entrambi:
        // 1) il flag globale è già stato aggiornato altrove (es. SettingsActivity dopo una
        //    scelta manuale) mentre questa Activity non era "tracked" (era in pausa) — serve
        //    un recreate() esplicito, setDefaultNightMode() con lo stesso valore sarebbe un no-op.
        // 2) il drift è rilevato QUI per la prima volta (es. AUTO_SUN durante un viaggio lungo,
        //    nessun altro schermo coinvolto) — va aggiornato anche il flag globale, non solo
        //    ricostruita questa Activity.
        // setDefaultNightMode è idempotente se il valore non cambia, quindi chiamarlo sempre
        // prima di recreate() è sicuro in entrambi i casi.
        AppCompatDelegate.setDefaultNightMode(resolved)
        recreate()
    }

    private fun currentResolvedNightMode(): Int =
        AutoThemeResolver.resolveNightMode(this, ServiceLocator.themePreferenceRepository.getThemeMode())
}
