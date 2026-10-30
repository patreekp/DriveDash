package com.patreek.drivedash.home.androidauto.media

import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Wrapper su MediaSessionManager: seleziona un MediaController tra le sessioni attive —
 * qualunque sorgente: app locali (Spotify, YouTube Music...) o, se il firmware dell'head unit
 * la espone come sessione di sistema (comportamento standard AOSP quando il device riceve
 * audio Bluetooth con AVRCP da un telefono collegato — non specifico della nostra app), anche
 * la riproduzione "castata" via Bluetooth dal telefono. Tra più sessioni attive si preferisce
 * quella EFFETTIVAMENTE in riproduzione, non semplicemente la prima della lista.
 *
 * A differenza della versione precedente, qui ci si registra anche sul MediaController.Callback
 * della sessione selezionata: senza questo, l'unico momento in cui la UI veniva aggiornata era
 * quando la LISTA delle sessioni attive cambiava (un'app che parte/si ferma) — un cambio
 * canzone o play/pause sulla STESSA sessione non veniva mai notificato, lasciando titolo/
 * artista/pulsante play "congelati" al primo valore letto.
 */
class MediaSessionWatcher(private val context: Context) {

    // SharedFlow (non StateFlow) perché qui va riemesso anche quando il MediaController è lo
    // STESSO riferimento di prima ma il suo stato interno (metadata/playbackState) è cambiato:
    // una StateFlow scarterebbe silenziosamente l'emissione per "valore non cambiato" (stessa
    // identità dell'oggetto), una SharedFlow no.
    private val _activeController = MutableSharedFlow<MediaController?>(
        replay = 1, extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val activeController: SharedFlow<MediaController?> = _activeController

    private var manager: MediaSessionManager? = null
    private var sessionsListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var controllerCallback: MediaController.Callback? = null
    private var currentController: MediaController? = null

    fun start() {
        if (!NotificationAccess.isGranted(context)) return
        val sessionManager = context.getSystemService(MediaSessionManager::class.java) ?: return
        manager = sessionManager

        val component = NotificationAccess.componentName(context)
        val changeListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            selectController(pickBestController(controllers))
        }
        sessionsListener = changeListener

        runCatching {
            sessionManager.addOnActiveSessionsChangedListener(changeListener, component)
            selectController(pickBestController(sessionManager.getActiveSessions(component)))
        }
    }

    /** Tra più sessioni attive contemporaneamente, preferisce quella in riproduzione effettiva
     * — rilevante quando sono attive sia una sessione locale sia una sorgente Bluetooth/AVRCP,
     * altrimenti si rischia di mostrare la sessione "sbagliata" solo perché prima in lista. */
    private fun pickBestController(controllers: List<MediaController>?): MediaController? {
        val list = controllers ?: return null
        return list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull()
    }

    private fun selectController(controller: MediaController?) {
        if (controller?.sessionToken == currentController?.sessionToken) return

        currentController?.let { old -> controllerCallback?.let { runCatching { old.unregisterCallback(it) } } }
        currentController = controller

        if (controller == null) {
            controllerCallback = null
            _activeController.tryEmit(null)
            return
        }

        val callback = object : MediaController.Callback() {
            override fun onMetadataChanged(metadata: android.media.MediaMetadata?) {
                _activeController.tryEmit(controller)
            }
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                _activeController.tryEmit(controller)
            }
            override fun onSessionDestroyed() {
                if (currentController === controller) selectController(null)
            }
        }
        controllerCallback = callback
        controller.registerCallback(callback)
        _activeController.tryEmit(controller)
    }

    fun stop() {
        val sessionManager = manager ?: return
        sessionsListener?.let { runCatching { sessionManager.removeOnActiveSessionsChangedListener(it) } }
        currentController?.let { c -> controllerCallback?.let { runCatching { c.unregisterCallback(it) } } }
        sessionsListener = null
        controllerCallback = null
        currentController = null
        manager = null
        _activeController.tryEmit(null)
    }
}
