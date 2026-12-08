package com.patreek.drivedash.core.prefs

import android.content.Context
import android.content.SharedPreferences
import com.patreek.drivedash.obd.layout.DashValueCatalog

/**
 * Quale valore mostra ciascun riquadro della dash OBD (scelto nell'editor della dash).
 * Un riquadro mai toccato usa il valore predefinito di [DashValueCatalog.DEFAULT_BINDINGS].
 */
class DashFieldBindingRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** boxId -> pidId (oppure [DashValueCatalog.NONE]), nell'ordine dei riquadri. */
    fun getAll(): Map<String, String> = DashValueCatalog.DEFAULT_BINDINGS.mapValuesTo(linkedMapOf()) { (box, default) ->
        prefs.getString(KEY_PREFIX + box, null)?.takeIf { DashValueCatalog.find(it) != null } ?: default
    }

    fun set(boxId: String, pidId: String) {
        prefs.edit().putString(KEY_PREFIX + boxId, pidId).apply()
    }

    private companion object {
        const val PREFS_NAME = "launcher_prefs"
        const val KEY_PREFIX = "pref_obd_box_"
    }
}
