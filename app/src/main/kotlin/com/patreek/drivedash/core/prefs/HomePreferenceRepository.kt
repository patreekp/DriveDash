package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences

/**
 * Flag scalare: quale home è attiva. Letto in modo sincrono e una sola volta in
 * MainActivity.onCreate, prima di costruire il ViewPager2 adapter — operazione su
 * SharedPreferences già "warm", costo trascurabile sul path di cold start.
 */
class HomePreferenceRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getActiveHome(): HomeStyle =
        HomeStyle.fromStorageKey(prefs.getString(KEY_ACTIVE_HOME, HomeStyle.CARPLAY.storageKey))

    fun setActiveHome(style: HomeStyle) {
        prefs.edit().putString(KEY_ACTIVE_HOME, style.storageKey).apply()
    }

    fun getStartPage(): StartPage =
        StartPage.fromStorageKey(prefs.getString(KEY_START_PAGE, StartPage.HOME.storageKey))

    fun setStartPage(page: StartPage) {
        prefs.edit().putString(KEY_START_PAGE, page.storageKey).apply()
    }

    companion object {
        private const val PREFS_NAME = "launcher_prefs"
        private const val KEY_ACTIVE_HOME = "pref_active_home"
        private const val KEY_START_PAGE = "pref_start_page"
    }
}
