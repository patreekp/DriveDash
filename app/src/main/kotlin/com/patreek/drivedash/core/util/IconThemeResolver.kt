package com.patreek.drivedash.core.util

import android.content.Context
import android.content.res.Configuration
import com.patreek.drivedash.core.di.ServiceLocator

/** Sceglie il path icona da usare in base a "tema icone automatico" (Impostazioni) e al tema
 * chiaro/scuro risolto attuale — [darkPath] è ignorato se l'impostazione è spenta o se questa
 * icona non ha una variante scura abbinata (vedi IconPackCatalog). */
fun resolveThemedIconPath(context: Context, lightPath: String?, darkPath: String?): String? {
    if (lightPath == null) return null
    if (darkPath == null) return lightPath
    if (!ServiceLocator.iconThemePreferenceRepository.isAutoIconThemeEnabled()) return lightPath
    val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    return if (isNight) darkPath else lightPath
}
