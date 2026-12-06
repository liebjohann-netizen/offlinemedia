package app.offlinemedia

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.File
import kotlin.math.ceil

data class ActiveMediaMeta(
    val filePath: String,
    val relativePath: String,
    val title: String,
    val folder: String,
    val thumbnailPath: String?,
    val isAudio: Boolean,
)

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    companion object {
        const val SLEEP_OFF = 0L
        const val SLEEP_END_OF_ITEM = -1L

        @Volatile
        var currentMeta: ActiveMediaMeta? = null

        @Volatile
        var isPlayerActivityForeground: Boolean = false

        @Volatile
        var sleepTimerEndMs: Long = SLEEP_OFF

        @Volatile
        private var sleepTimerSelectedMinutes: Int = 0

        fun setSleepTimerMinutes(minutes: Int) {
            sleepTimerSelectedMinutes = minutes
            sleepTimerEndMs = when {
                minutes == 0 -> SLEEP_OFF
                minutes < 0 -> SLEEP_END_OF_ITEM
                else -> System.currentTimeMillis() + minutes * 60_000L
            }
        }

        fun getSleepTimerSelectedMinutes(): Int {
            val end = sleepTimerEndMs
            if (end == SLEEP_OFF) return 0
            if (end > 0L && System.currentTimeMillis() >= end) {
                sleepTimerEndMs = SLEEP_OFF
                sleepTimerSelectedMinutes = 0
                return 0
            }
            return sleepTimerSelectedMinutes
        }

        fun getSleepTimerLabel(): String? {
            val end = sleepTimerEndMs
            if (end == SLEEP_OFF) return null
            if (end == SLEEP_END_OF_ITEM) return "Ende"
            val remMs = end - System.currentTimeMillis()
            if (remMs <= 0L) return null
            val mins = ceil(remMs / 60_000.0).toInt().coerceAtLeast(1)
            return "${mins}m"
        }
    }

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val handler = Handler(Looper.getMainLooper())

    private val progressTicker = object : Runnable {
        override fun run() {
            val p = player
            val meta = currentMeta
            if (p != null && meta != null && p.duration > 0L) {
                if (p.isPlaying) {
                    VideoStore.saveProgress(applicationContext, meta.relativePath, p.currentPosition, p.duration)
                }
            }
            // Check Sleep Timer even while screen is locked
            val end = sleepTimerEndMs
            if (end > 0L && System.currentTimeMillis() >= end) {
                sleepTimerEndMs = SLEEP_OFF
                sleepTimerSelectedMinutes = 0
                if (p != null && p.isPlaying) {
                    p.pause()
                }
            }
            handler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate() {
        super.onCreate()

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val exo = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        exo.playbackParameters = PlaybackParameters(VideoStore.getPlaybackSpeed(this))

        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val meta = currentMeta ?: return
                if (playbackState == Player.STATE_READY && exo.duration > 0L) {
                    VideoStore.saveDurationOnly(applicationContext, meta.relativePath, exo.duration)
                } else if (playbackState == Player.STATE_ENDED) {
                    if (sleepTimerEndMs == SLEEP_END_OF_ITEM) {
                        sleepTimerEndMs = SLEEP_OFF
                        sleepTimerSelectedMinutes = 0
                    }
                    val file = File(meta.filePath)
                    if (VideoStore.isKept(applicationContext, meta.relativePath)) {
                        // Kept videos (e.g. music/karaoke) stay in the library ready to replay
                        VideoStore.saveProgress(applicationContext, meta.relativePath, 0L, exo.duration.coerceAtLeast(0L))
                    } else {
                        VideoStore.markWatched(applicationContext, file, meta.relativePath, meta.title)
                    }
                    // Clear active meta so the bottom mini-player disappears automatically once finished
                    currentMeta = null
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val meta = currentMeta ?: return
                if (!isPlaying && exo.duration > 0L && exo.playbackState != Player.STATE_ENDED) {
                    val pos = exo.currentPosition.coerceAtLeast(0L)
                    val dur = exo.duration.coerceAtLeast(0L)
                    val threshold = VideoStore.getWatchedThresholdPercent(applicationContext)
                    val pct = (pos.toDouble() / dur.toDouble()) * 100.0
                    // When paused in background past threshold, auto-mark watched & dismiss mini-player.
                    // While PlayerActivity is in foreground, PlayerActivity shows the Netflix-style end button instead.
                    if (!isPlayerActivityForeground && dur > 10_000L && threshold < 100 && pct >= threshold && !VideoStore.isKept(applicationContext, meta.relativePath)) {
                        VideoStore.markWatched(applicationContext, File(meta.filePath), meta.relativePath, meta.title)
                        currentMeta = null
                    } else {
                        VideoStore.saveProgress(applicationContext, meta.relativePath, pos, dur)
                    }
                }
            }
        })

        val sessionActivityIntent = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionActivityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSession.Builder(this, exo)
            .setSessionActivity(pendingIntent)
            .build()

        player = exo
        handler.postDelayed(progressTicker, 2000L)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressTicker)
        val p = player
        val meta = currentMeta
        if (p != null && meta != null && p.duration > 0L) {
            VideoStore.saveProgress(applicationContext, meta.relativePath, p.currentPosition, p.duration)
        }
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        currentMeta = null
        sleepTimerEndMs = SLEEP_OFF
        super.onDestroy()
    }
}

fun buildMediaItem(meta: ActiveMediaMeta): MediaItem {
    val mdBuilder = MediaMetadata.Builder()
        .setTitle(meta.title)
        .setArtist(meta.folder)
    if (!meta.thumbnailPath.isNullOrBlank()) {
        val thumbFile = File(meta.thumbnailPath)
        if (thumbFile.exists()) {
            mdBuilder.setArtworkUri(Uri.fromFile(thumbFile))
        }
    }
    return MediaItem.Builder()
        .setMediaId(meta.relativePath)
        .setUri(Uri.fromFile(File(meta.filePath)))
        .setMediaMetadata(mdBuilder.build())
        .build()
}
