package com.patreek.drivedash.home.androidauto.media

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat

/**
 * Non elabora le notifiche: la sua unica funzione pratica è esistere ed essere abilitata
 * dall'utente (Impostazioni di sistema), condizione richiesta da
 * MediaSessionManager.getActiveSessions() per poter leggere le sessioni media attive.
 */
class NotificationAccessListenerService : NotificationListenerService()

object NotificationAccess {

    fun isGranted(context: Context): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun componentName(context: Context): ComponentName =
        ComponentName(context, NotificationAccessListenerService::class.java)

    fun settingsIntent(): android.content.Intent =
        android.content.Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
}
