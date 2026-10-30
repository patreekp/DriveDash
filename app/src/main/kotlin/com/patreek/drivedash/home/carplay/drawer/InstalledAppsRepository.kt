package com.patreek.drivedash.home.carplay.drawer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class InstalledAppInfo(
    val component: ComponentName,
    val label: String,
    val loadIcon: () -> Drawable
)

/**
 * Interroga il PackageManager per tutte le app con un launcher icon. Usata SOLO
 * dall'AppDrawerActivity e dalla selezione app per uno slot — mai durante il cold start
 * del launcher, sempre su Dispatchers.IO.
 */
class InstalledAppsRepository(private val context: Context) {

    suspend fun getInstalledApps(): List<InstalledAppInfo> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { resolveInfo ->
                val component = ComponentName(
                    resolveInfo.activityInfo.packageName,
                    resolveInfo.activityInfo.name
                )
                InstalledAppInfo(
                    component = component,
                    label = resolveInfo.loadLabel(pm).toString(),
                    loadIcon = { resolveInfo.loadIcon(pm) }
                )
            }
            .sortedBy { it.label.lowercase() }
    }
}
