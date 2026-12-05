package com.patreek.drivedash.launcher

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.patreek.drivedash.core.prefs.HomeStyle
import com.patreek.drivedash.home.androidauto.AndroidAutoHomeFragment
import com.patreek.drivedash.home.carplay.CarPlayHomeFragment
import com.patreek.drivedash.hud.HudFragment
import com.patreek.drivedash.obd.ObdDashboardFragment

const val PAGE_HOME = 0
const val PAGE_OBD = 1
const val PAGE_HUD = 2

private const val OBD_ITEM_ID = 2000L
private const val HUD_ITEM_ID = 3000L
private const val HOME_ITEM_ID_BASE = 1000L

/**
 * Pagina 2 = HUD (minimappa + strumenti), creata lazy come la dash.
 * Pagina 0 = SOLO la home attiva (mai entrambe istanziate: per costruzione, il ramo "else"
 * di createFragment non viene mai eseguito), pagina 1 = dashboard OBD, creata lazy da
 * ViewPager2/FragmentStateAdapter solo quando selezionata.
 *
 * getItemId/containsItem sono overridati apposta: dopo un recreate() di MainActivity (es.
 * cambio home dalle Impostazioni), FragmentStateAdapter per default RIUSA il Fragment
 * salvato nello stato precedente invece di richiamare createFragment() per la stessa
 * posizione — qui l'id della posizione 0 dipende dallo stile home attivo, quindi se è
 * cambiato il vecchio Fragment risulta "non più contenuto" nel nuovo adapter e viene
 * scartato/ricreato correttamente (contratto standard di FragmentStateAdapter per contenuti
 * che cambiano identità a parità di posizione).
 */
class MainPagerAdapter(
    activity: FragmentActivity,
    private val activeHome: HomeStyle
) : FragmentStateAdapter(activity) {

    override fun getItemCount(): Int = 3

    override fun createFragment(position: Int): Fragment = when (position) {
        PAGE_HOME -> if (activeHome == HomeStyle.CARPLAY) {
            CarPlayHomeFragment()
        } else {
            AndroidAutoHomeFragment()
        }
        PAGE_OBD -> ObdDashboardFragment()
        else -> HudFragment()
    }

    override fun getItemId(position: Int): Long = when (position) {
        PAGE_HOME -> HOME_ITEM_ID_BASE + activeHome.ordinal
        PAGE_OBD -> OBD_ITEM_ID
        else -> HUD_ITEM_ID
    }

    override fun containsItem(itemId: Long): Boolean =
        itemId == OBD_ITEM_ID || itemId == HUD_ITEM_ID || itemId == HOME_ITEM_ID_BASE + activeHome.ordinal
}
