package com.patreek.drivedash.home.androidauto.media

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import com.patreek.drivedash.R
import com.patreek.drivedash.databinding.ViewMediaControlsBinding

/**
 * Overlay controlli media sulla mappa: copertina album come sfondo, titolo/artista, barra di
 * avanzamento, play/pause circolare in evidenza + prev/next — oppure placeholder "concedi
 * accesso notifiche" se il permesso non è (ancora) concesso. Degradazione totalmente
 * graceful, mai un crash.
 */
class MediaControlsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    // Layout a root <merge>: il binding generato attacca già le view a "this" (parent),
    // nessun terzo argomento "attachToParent" da passare.
    private val binding = ViewMediaControlsBinding.inflate(LayoutInflater.from(context), this)

    var onOpenNotificationSettings: (() -> Unit)? = null

    init {
        binding.openNotificationSettings.setOnClickListener { onOpenNotificationSettings?.invoke() }
    }

    /**
     * Unico punto di ingresso per lo stato del widget: evita la race condition tra "permesso
     * mancante" e "nessuna sessione attiva" che in precedenza nascondeva sia i controlli sia
     * il placeholder, lasciando il widget completamente invisibile.
     */
    fun render(hasNotificationAccess: Boolean, controller: MediaController?) {
        if (!hasNotificationAccess) {
            binding.controlsRow.visibility = GONE
            binding.albumArt.visibility = GONE
            binding.albumArtScrim.visibility = GONE
            binding.permissionPlaceholder.visibility = VISIBLE
            return
        }
        if (controller == null) {
            // Permesso concesso ma nessuna app sta riproducendo nulla: nessun contenuto
            // significativo da mostrare, ma niente crash né placeholder fuorviante.
            binding.controlsRow.visibility = GONE
            binding.albumArt.visibility = GONE
            binding.albumArtScrim.visibility = GONE
            binding.permissionPlaceholder.visibility = GONE
            return
        }
        binding.permissionPlaceholder.visibility = GONE
        binding.controlsRow.visibility = VISIBLE

        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        binding.trackInfo.text = if (artist.isNotEmpty()) "$title — $artist" else title

        val albumArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        if (albumArt != null) {
            binding.albumArt.setImageBitmap(albumArt)
            binding.albumArt.visibility = VISIBLE
            binding.albumArtScrim.visibility = VISIBLE
        } else {
            binding.albumArt.visibility = GONE
            binding.albumArtScrim.visibility = GONE
        }

        val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val positionMs = controller.playbackState?.position ?: 0L
        binding.trackProgress.progress = if (durationMs > 0) {
            ((positionMs * 100) / durationMs).toInt().coerceIn(0, 100)
        } else 0

        val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        binding.playPause.setImageResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play)

        binding.playPause.setOnClickListener {
            if (isPlaying) controller.transportControls.pause() else controller.transportControls.play()
        }
        binding.skipNext.setOnClickListener { controller.transportControls.skipToNext() }
        binding.skipPrevious.setOnClickListener { controller.transportControls.skipToPrevious() }
    }
}
