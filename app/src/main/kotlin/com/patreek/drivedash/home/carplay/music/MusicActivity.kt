package com.patreek.drivedash.home.carplay.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.patreek.drivedash.R
import com.patreek.drivedash.core.util.applyOrientationPreference
import com.patreek.drivedash.databinding.ActivityMusicBinding
import com.patreek.drivedash.home.androidauto.media.MediaSessionWatcher
import com.patreek.drivedash.home.androidauto.media.NotificationAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Widget musica stile CarPlay "Now Playing" (vedi mockCarPlayMusic.png), apribile dalla
 * tile dedicata nella home CarPlay. Riusa la stessa infrastruttura MediaSession della home
 * Android Auto (MediaSessionWatcher) — stesso meccanismo, solo un layout diverso.
 */
class MusicActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMusicBinding
    private val mediaSessionWatcher by lazy { MediaSessionWatcher(this) }
    private var albumArtLoadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyOrientationPreference()
        binding = ActivityMusicBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.backButton.setOnClickListener { finish() }
        binding.openNotificationSettings.setOnClickListener {
            startActivity(NotificationAccess.settingsIntent())
        }

        lifecycleScope.launch {
            mediaSessionWatcher.activeController.collect { controller ->
                render(NotificationAccess.isGranted(this@MusicActivity), controller)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (NotificationAccess.isGranted(this)) {
            mediaSessionWatcher.start()
        } else {
            render(hasNotificationAccess = false, controller = null)
        }
    }

    override fun onStop() {
        super.onStop()
        mediaSessionWatcher.stop()
    }

    private fun render(hasNotificationAccess: Boolean, controller: MediaController?) {
        if (!hasNotificationAccess) {
            setVisible(permission = true, noMedia = false, content = false)
            return
        }
        if (controller == null) {
            setVisible(permission = false, noMedia = true, content = false)
            return
        }
        setVisible(permission = false, noMedia = false, content = true)

        val metadata = controller.metadata
        binding.trackTitle.text = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
        // Tre righe separate (titolo/artista/album), come nel mock — non più combinate.
        binding.trackArtist.text = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        binding.trackAlbum.text = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""

        albumArtLoadJob?.cancel()
        val albumArt = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        if (albumArt != null) {
            binding.albumArt.setImageBitmap(albumArt)
        } else {
            // Nessuna bitmap diretta nei metadata: capita spesso con audio castato via
            // Bluetooth (AVRCP), dove la sessione espone solo un URI di copertina (se
            // esposto affatto). Placeholder subito, poi sostituito se l'URI si risolve.
            binding.albumArt.setImageResource(R.drawable.ic_music_tile)
            val artUri = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_ART_URI)
                ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
            if (artUri != null) {
                albumArtLoadJob = lifecycleScope.launch {
                    val bitmap = loadBitmapFromUri(artUri)
                    if (bitmap != null) binding.albumArt.setImageBitmap(bitmap)
                }
            }
        }

        val durationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val positionMs = controller.playbackState?.position ?: 0L
        binding.trackProgress.progress = if (durationMs > 0) {
            ((positionMs * 100) / durationMs).toInt().coerceIn(0, 100)
        } else 0
        binding.elapsedTime.text = formatMillis(positionMs)
        binding.remainingTime.text = "-" + formatMillis((durationMs - positionMs).coerceAtLeast(0L))

        val isPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
        binding.playPause.setImageResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play)
        binding.playPause.setOnClickListener {
            if (isPlaying) controller.transportControls.pause() else controller.transportControls.play()
        }
        binding.skipNext.setOnClickListener { controller.transportControls.skipToNext() }
        binding.skipPrevious.setOnClickListener { controller.transportControls.skipToPrevious() }
    }

    private fun setVisible(permission: Boolean, noMedia: Boolean, content: Boolean) {
        binding.permissionPlaceholder.visibility = if (permission) android.view.View.VISIBLE else android.view.View.GONE
        binding.noMediaLabel.visibility = if (noMedia) android.view.View.VISIBLE else android.view.View.GONE
        val contentVisibility = if (content) android.view.View.VISIBLE else android.view.View.GONE
        binding.trackTextGroup.visibility = contentVisibility
        binding.controlsRow.visibility = contentVisibility
        binding.trackProgress.visibility = contentVisibility
        binding.elapsedTime.visibility = contentVisibility
        binding.remainingTime.visibility = contentVisibility
        binding.albumArt.visibility = contentVisibility
        binding.secondaryControlsRow.visibility = contentVisibility
        binding.goToQueueLabel.visibility = contentVisibility
    }

    private suspend fun loadBitmapFromUri(uriString: String): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            contentResolver.openInputStream(Uri.parse(uriString))?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    private fun formatMillis(ms: Long): String {
        val totalSeconds = ms / 1000
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return "%d:%02d".format(minutes, seconds)
    }
}
