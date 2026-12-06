package de.johann.offlinetube

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class GestureMode { NONE, PINCH, PAN, BRIGHTNESS, VOLUME, IGNORED }

class PlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "file_path"
        const val EXTRA_RELATIVE_PATH = "relative_path"
        const val EXTRA_TITLE = "title"
        const val EXTRA_FOLDER = "folder"
        const val EXTRA_THUMBNAIL_PATH = "thumbnail_path"
        const val EXTRA_IS_AUDIO = "is_audio"
        private val SPEED_OPTIONS = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    }

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var activeMeta by mutableStateOf<ActiveMediaMeta?>(null)

    private var controlsVisible by mutableStateOf(true)
    private var isPlaying by mutableStateOf(false)
    private var positionMs by mutableLongStateOf(0L)
    private var durationMs by mutableLongStateOf(0L)
    private var currentSpeed by mutableFloatStateOf(1.0f)
    private var isTemp2x by mutableStateOf(false)
    private var isInPip by mutableStateOf(false)

    private var showSleepDialog by mutableStateOf(false)
    private var showMarkWatchedConfirm by mutableStateOf(false)
    private var sleepLabel by mutableStateOf<String?>(PlaybackService.getSleepTimerLabel())

    // Endscreen, Rating & Suggestions
    private var showEndscreen by mutableStateOf(false)
    private var endPromptDismissed by mutableStateOf(false)
    private var currentRating by mutableStateOf(VideoRating.NONE)
    private var suggestions by mutableStateOf<List<VideoItem>>(emptyList())

    // Brightness & Volume (0f..1f)
    private lateinit var audioManager: AudioManager
    private var brightnessFraction by mutableFloatStateOf(0.5f)
    private var volumeFraction by mutableFloatStateOf(0.5f)

    // Settings cached on resume
    private var skipBackSeconds by mutableIntStateOf(5)
    private var skipForwardSeconds by mutableIntStateOf(15)
    private var watchedThresholdPercent by mutableIntStateOf(95)
    private var confirmMarkWatched by mutableStateOf(true)
    private var holdFor2xEnabled by mutableStateOf(true)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            if (!playing && isTemp2x) {
                stopTemp2x()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            controller?.let { mc ->
                if (mc.duration > 0L) durationMs = mc.duration
                positionMs = mc.currentPosition.coerceAtLeast(0L)
            }
            if (playbackState == Player.STATE_ENDED) {
                stopTemp2x()
                val meta = activeMeta
                if (meta != null) {
                    val savedRating = VideoStore.getRating(this@PlayerActivity, meta.relativePath)
                    currentRating = if (savedRating != VideoRating.NONE) savedRating else VideoRating.NEUTRAL
                    if (!isInPip) {
                        showEndscreen = true
                        controlsVisible = false
                    }
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        brightnessFraction = readInitialBrightness()
        volumeFraction = readSystemVolume()
        reloadSettings()

        activeMeta = extractMetaFromIntent(intent) ?: PlaybackService.currentMeta
        if (activeMeta == null) {
            finish()
            return
        }
        currentRating = VideoStore.getRating(this, activeMeta!!.relativePath)

        setContent {
            val scope = rememberCoroutineScope()

            // Poll playback position & sleep timer smoothly
            LaunchedEffect(controller, activeMeta, showEndscreen) {
                var sleepTick = 0
                while (true) {
                    val mc = controller
                    if (mc != null && !showEndscreen) {
                        val pos = mc.currentPosition.coerceAtLeast(0L)
                        val dur = mc.duration.coerceAtLeast(0L)
                        positionMs = pos
                        if (dur > 0L) durationMs = dur
                        isPlaying = mc.isPlaying
                    }
                    if (sleepTick % 10 == 0) {
                        sleepLabel = PlaybackService.getSleepTimerLabel()
                    }
                    sleepTick++
                    delay(400L)
                }
            }

            // Load suggestions whenever Endscreen opens or activeMeta changes
            LaunchedEffect(showEndscreen, activeMeta?.relativePath) {
                val meta = activeMeta ?: return@LaunchedEffect
                if (showEndscreen) {
                    suggestions = withContext(Dispatchers.IO) {
                        VideoStore.getSuggestions(
                            context = this@PlayerActivity,
                            currentRelativePath = meta.relativePath,
                            currentFolder = meta.folder,
                            isAudio = meta.isAudio,
                            limit = 4,
                        )
                    }
                }
            }

            PlayerScreen(
                player = controller,
                meta = activeMeta,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                speed = currentSpeed,
                isTemp2x = isTemp2x,
                sleepLabel = sleepLabel,
                showSleepDialog = showSleepDialog,
                showMarkWatchedConfirm = showMarkWatchedConfirm,
                controlsVisible = controlsVisible && !isInPip && !showEndscreen,
                isInPip = isInPip,
                showEndscreen = showEndscreen && !isInPip,
                endPromptDismissed = endPromptDismissed,
                watchedThresholdPercent = watchedThresholdPercent,
                skipBackSeconds = skipBackSeconds,
                skipForwardSeconds = skipForwardSeconds,
                holdFor2xEnabled = holdFor2xEnabled,
                brightnessFraction = brightnessFraction,
                volumeFraction = volumeFraction,
                currentRating = currentRating,
                suggestions = suggestions,
                onToggleControls = { controlsVisible = !controlsVisible },
                onSetControlsVisible = { controlsVisible = it },
                onTogglePlayPause = {
                    val mc = controller ?: return@PlayerScreen
                    if (mc.isPlaying) {
                        mc.pause()
                    } else {
                        if (mc.playbackState == Player.STATE_ENDED) {
                            mc.seekTo(0L)
                        }
                        mc.play()
                    }
                },
                onSeekTo = { targetMs ->
                    val mc = controller ?: return@PlayerScreen
                    val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
                    mc.seekTo(clamped)
                    positionMs = clamped
                },
                onSeekRelative = { deltaMs ->
                    val mc = controller ?: return@PlayerScreen
                    val dur = mc.duration.coerceAtLeast(durationMs).coerceAtLeast(0L)
                    val target = (mc.currentPosition + deltaMs).coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
                    mc.seekTo(target)
                    positionMs = target
                },
                onSetBrightness = { frac ->
                    val clamped = frac.coerceIn(0.02f, 1.0f)
                    brightnessFraction = clamped
                    val lp = window.attributes
                    lp.screenBrightness = clamped
                    window.attributes = lp
                },
                onSetVolume = { frac ->
                    val clamped = frac.coerceIn(0.0f, 1.0f)
                    volumeFraction = clamped
                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                    val targetVol = (clamped * maxVol).roundToInt().coerceIn(0, maxVol)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                },
                onStartTemp2x = { startTemp2x() },
                onStopTemp2x = { stopTemp2x() },
                onBack = { finish() },
                onEnterPip = { enterPipIfSupported() },
                onCycleSpeed = { cycleSpeed() },
                onOpenSleepTimer = { showSleepDialog = true },
                onSelectSleepMinutes = { mins ->
                    PlaybackService.setSleepTimerMinutes(mins)
                    sleepLabel = PlaybackService.getSleepTimerLabel()
                    showSleepDialog = false
                    hideSystemBars()
                    val toastText = when {
                        mins == 0 -> "Sleep-Timer aus"
                        mins < 0 -> "Sleep-Timer: Ende der Folge"
                        else -> "Sleep-Timer: $mins Min."
                    }
                    Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
                },
                onDismissSleepDialog = {
                    showSleepDialog = false
                    hideSystemBars()
                },
                onRequestMarkWatched = {
                    if (confirmMarkWatched) {
                        showMarkWatchedConfirm = true
                    } else {
                        markWatchedAndShowEndscreen()
                    }
                },
                onConfirmMarkWatched = {
                    showMarkWatchedConfirm = false
                    hideSystemBars()
                    markWatchedAndShowEndscreen()
                },
                onDismissMarkWatchedConfirm = {
                    showMarkWatchedConfirm = false
                    hideSystemBars()
                },
                onEndButtonMarkWatched = {
                    markWatchedAndShowEndscreen()
                },
                onDismissEndPrompt = {
                    endPromptDismissed = true
                },
                onSelectRating = { rating ->
                    val meta = activeMeta ?: return@PlayerScreen
                    currentRating = rating
                    scope.launch(Dispatchers.IO) {
                        VideoStore.setRating(
                            context = this@PlayerActivity,
                            file = File(meta.filePath),
                            key = meta.relativePath,
                            title = meta.title,
                            rating = rating,
                            syncIfWatched = true,
                        )
                    }
                },
                onReplay = {
                    val meta = activeMeta ?: return@PlayerScreen
                    val file = File(meta.filePath)
                    if (!file.exists()) {
                        Toast.makeText(this, "Datei wurde bereits gelöscht", Toast.LENGTH_SHORT).show()
                        finish()
                        return@PlayerScreen
                    }
                    VideoStore.unmarkWatched(this, meta.relativePath, file)
                    showEndscreen = false
                    endPromptDismissed = false
                    controlsVisible = true
                    PlaybackService.currentMeta = meta
                    controller?.let { mc ->
                        mc.setMediaItem(buildMediaItem(meta), 0L)
                        mc.playbackParameters = PlaybackParameters(currentSpeed)
                        mc.prepare()
                        mc.play()
                    }
                },
                onPlaySuggestion = { nextItem ->
                    playSuggestedItem(nextItem)
                },
                onCloseEndscreen = {
                    finish()
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        PlaybackService.isPlayerActivityForeground = true
        reloadSettings()
        volumeFraction = readSystemVolume()
        hideSystemBars()
    }

    override fun onPause() {
        PlaybackService.isPlayerActivityForeground = false
        stopTemp2x()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newMeta = extractMetaFromIntent(intent)
        if (newMeta != null) {
            activeMeta = newMeta
            showEndscreen = false
            endPromptDismissed = false
            currentRating = VideoStore.getRating(this, newMeta.relativePath)
            controller?.let { startOrResumePlayback(it, newMeta) }
        }
    }

    override fun onStart() {
        super.onStart()
        val sessionToken = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val future = MediaController.Builder(this, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener({
            val mc = try {
                future.get()
            } catch (_: Exception) {
                null
            } ?: return@addListener
            controller = mc
            mc.addListener(playerListener)
            isPlaying = mc.isPlaying
            if (mc.duration > 0L) durationMs = mc.duration
            positionMs = mc.currentPosition.coerceAtLeast(0L)
            val meta = activeMeta ?: PlaybackService.currentMeta
            if (meta != null && !showEndscreen) {
                activeMeta = meta
                startOrResumePlayback(mc, meta)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        stopTemp2x()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    private fun reloadSettings() {
        currentSpeed = VideoStore.getPlaybackSpeed(this)
        skipBackSeconds = VideoStore.getSkipBackSeconds(this)
        skipForwardSeconds = VideoStore.getSkipForwardSeconds(this)
        watchedThresholdPercent = VideoStore.getWatchedThresholdPercent(this)
        confirmMarkWatched = VideoStore.isConfirmMarkWatched(this)
        holdFor2xEnabled = VideoStore.isHoldFor2xEnabled(this)
    }

    private fun readInitialBrightness(): Float {
        val current = window.attributes.screenBrightness
        if (current in 0f..1f) return current.coerceAtLeast(0.05f)
        return try {
            val sys = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            (sys / 255f).coerceIn(0.05f, 1.0f)
        } catch (_: Exception) {
            0.5f
        }
    }

    private fun readSystemVolume(): Float {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return (curVol.toFloat() / maxVol.toFloat()).coerceIn(0f, 1f)
    }

    private fun extractMetaFromIntent(intent: Intent?): ActiveMediaMeta? {
        val filePath = intent?.getStringExtra(EXTRA_FILE_PATH) ?: return null
        val file = File(filePath)
        if (!file.exists()) return null
        return ActiveMediaMeta(
            filePath = filePath,
            relativePath = intent.getStringExtra(EXTRA_RELATIVE_PATH) ?: "",
            title = intent.getStringExtra(EXTRA_TITLE) ?: file.nameWithoutExtension,
            folder = intent.getStringExtra(EXTRA_FOLDER) ?: "",
            thumbnailPath = intent.getStringExtra(EXTRA_THUMBNAIL_PATH),
            isAudio = intent.getBooleanExtra(EXTRA_IS_AUDIO, false),
        )
    }

    private fun startOrResumePlayback(mc: MediaController, meta: ActiveMediaMeta) {
        val alreadyLoaded = PlaybackService.currentMeta?.relativePath == meta.relativePath &&
            mc.mediaItemCount > 0 &&
            mc.playbackState != Player.STATE_IDLE

        if (alreadyLoaded) {
            currentSpeed = mc.playbackParameters.speed
            if (mc.duration > 0L) durationMs = mc.duration
            positionMs = mc.currentPosition.coerceAtLeast(0L)
            if (mc.playbackState == Player.STATE_ENDED) {
                showEndscreen = true
                controlsVisible = false
                return
            }
            if (!mc.isPlaying) {
                mc.play()
            }
            return
        }

        PlaybackService.currentMeta?.let { prev ->
            if (mc.duration > 0L && prev.relativePath != meta.relativePath) {
                VideoStore.saveProgress(this, prev.relativePath, mc.currentPosition, mc.duration)
            }
        }

        PlaybackService.currentMeta = meta
        val savedPos = VideoStore.getPositionMs(this, meta.relativePath)
        val savedDur = VideoStore.getDurationMs(this, meta.relativePath)
        val startPos = if (savedPos > 0L && (savedDur <= 0L || savedPos < savedDur - 3_000L)) {
            savedPos
        } else {
            0L
        }

        positionMs = startPos
        durationMs = savedDur
        mc.setMediaItem(buildMediaItem(meta), startPos)
        mc.playbackParameters = PlaybackParameters(currentSpeed)
        mc.prepare()
        mc.play()
    }

    private fun cycleSpeed() {
        val idx = SPEED_OPTIONS.indexOfFirst { it == currentSpeed }.let { if (it < 0) 0 else it }
        val next = SPEED_OPTIONS[(idx + 1) % SPEED_OPTIONS.size]
        currentSpeed = next
        VideoStore.setPlaybackSpeed(this, next)
        if (!isTemp2x) {
            controller?.playbackParameters = PlaybackParameters(next)
        }
    }

    private fun startTemp2x() {
        if (!holdFor2xEnabled || isTemp2x) return
        val mc = controller ?: return
        if (!mc.isPlaying) return
        isTemp2x = true
        mc.playbackParameters = PlaybackParameters(2.0f)
    }

    private fun stopTemp2x() {
        if (!isTemp2x) return
        isTemp2x = false
        controller?.playbackParameters = PlaybackParameters(currentSpeed)
    }

    private fun markWatchedAndShowEndscreen() {
        val meta = activeMeta ?: return
        stopTemp2x()
        controller?.pause()
        controller?.stop()
        controller?.clearMediaItems()
        PlaybackService.currentMeta = null
        val effectiveRating = if (currentRating != VideoRating.NONE) currentRating else VideoRating.NEUTRAL
        currentRating = effectiveRating
        val deletedImmediately = VideoStore.markWatched(
            context = this,
            file = File(meta.filePath),
            key = meta.relativePath,
            title = meta.title,
            rating = effectiveRating,
        )
        val delayDays = VideoStore.getDeleteDelayDays(this)
        val msg = when {
            deletedImmediately -> "„${meta.title}“ geschaut & gelöscht"
            delayDays < 0 -> "„${meta.title}“ als geschaut markiert"
            else -> "„${meta.title}“ als geschaut markiert (Löschung in $delayDays Tagen)"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        showEndscreen = true
        controlsVisible = false
    }

    private fun playSuggestedItem(nextItem: VideoItem) {
        // Ensure previous video is marked as watched with its rating before switching
        activeMeta?.let { prev ->
            val prevFile = File(prev.filePath)
            val effectiveRating = if (currentRating != VideoRating.NONE) currentRating else VideoRating.NEUTRAL
            if (!VideoStore.isWatched(this, prev.relativePath) && prevFile.exists()) {
                VideoStore.markWatched(this, prevFile, prev.relativePath, prev.title, effectiveRating)
            } else {
                VideoStore.setRating(this, prevFile, prev.relativePath, prev.title, effectiveRating, syncIfWatched = true)
            }
        }

        val nextMeta = ActiveMediaMeta(
            filePath = nextItem.file.absolutePath,
            relativePath = nextItem.relativePath,
            title = nextItem.title,
            folder = nextItem.folder,
            thumbnailPath = nextItem.thumbnailFile?.absolutePath,
            isAudio = nextItem.kind == MediaKind.AUDIO,
        )
        activeMeta = nextMeta
        showEndscreen = false
        endPromptDismissed = false
        controlsVisible = true
        currentRating = VideoStore.getRating(this, nextMeta.relativePath)
        controller?.let { startOrResumePlayback(it, nextMeta) }
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            try {
                enterPictureInPictureMode(params)
            } catch (_: Exception) {
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val mc = controller ?: return
        val meta = activeMeta
        if (mc.isPlaying && meta != null && !meta.isAudio && !showEndscreen) {
            enterPipIfSupported()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPip = isInPictureInPictureMode
        if (!isInPictureInPictureMode) {
            hideSystemBars()
            if (controller?.playbackState == Player.STATE_ENDED && activeMeta != null) {
                showEndscreen = true
                controlsVisible = false
            }
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val insetsController = WindowInsetsControllerCompat(window, window.decorView)
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerScreen(
    player: Player?,
    meta: ActiveMediaMeta?,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    isTemp2x: Boolean,
    sleepLabel: String?,
    showSleepDialog: Boolean,
    showMarkWatchedConfirm: Boolean,
    controlsVisible: Boolean,
    isInPip: Boolean,
    showEndscreen: Boolean,
    endPromptDismissed: Boolean,
    watchedThresholdPercent: Int,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    holdFor2xEnabled: Boolean,
    brightnessFraction: Float,
    volumeFraction: Float,
    currentRating: VideoRating,
    suggestions: List<VideoItem>,
    onToggleControls: () -> Unit,
    onSetControlsVisible: (Boolean) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSetBrightness: (Float) -> Unit,
    onSetVolume: (Float) -> Unit,
    onStartTemp2x: () -> Unit,
    onStopTemp2x: () -> Unit,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSelectSleepMinutes: (Int) -> Unit,
    onDismissSleepDialog: () -> Unit,
    onRequestMarkWatched: () -> Unit,
    onConfirmMarkWatched: () -> Unit,
    onDismissMarkWatchedConfirm: () -> Unit,
    onEndButtonMarkWatched: () -> Unit,
    onDismissEndPrompt: () -> Unit,
    onSelectRating: (VideoRating) -> Unit,
    onReplay: () -> Unit,
    onPlaySuggestion: (VideoItem) -> Unit,
    onCloseEndscreen: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Pinch-to-Zoom & Pan state (reset whenever video changes or entering PiP)
    var zoomScale by remember(meta?.relativePath) { mutableFloatStateOf(1f) }
    var panOffset by remember(meta?.relativePath) { mutableStateOf(Offset.Zero) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    // Scrubbing state for seekbar
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPositionMs by remember { mutableLongStateOf(0L) }

    // Gesture feedback HUDs
    var activeSwipeHud by remember { mutableStateOf<String?>(null) } // "brightness" | "volume" | null
    var seekFeedbackText by remember { mutableStateOf<String?>(null) }
    var seekFeedbackSide by remember { mutableIntStateOf(0) } // -1 = left, 1 = right
    var seekAccumulatedSec by remember { mutableIntStateOf(0) }
    var seekFeedbackNonce by remember { mutableIntStateOf(0) }
    var interactionNonce by remember { mutableIntStateOf(0) }

    // Reset zoom on PiP
    LaunchedEffect(isInPip) {
        if (isInPip) {
            zoomScale = 1f
            panOffset = Offset.Zero
        }
    }

    // Auto-hide controls after 3.5s while playing (stay visible when paused or scrubbing)
    LaunchedEffect(controlsVisible, isPlaying, isScrubbing, interactionNonce, showEndscreen) {
        if (controlsVisible && isPlaying && !isScrubbing && !showEndscreen) {
            delay(3500L)
            onSetControlsVisible(false)
        }
    }

    // Auto-clear double-tap seek indicator
    LaunchedEffect(seekFeedbackNonce) {
        if (seekFeedbackNonce > 0) {
            delay(750L)
            seekFeedbackText = null
            seekAccumulatedSec = 0
        }
    }

    // Keep latest state accessible inside long-lived pointerInput without resetting ongoing gestures
    val latestZoom by rememberUpdatedState(zoomScale)
    val latestPan by rememberUpdatedState(panOffset)
    val latestSize by rememberUpdatedState(viewportSize)
    val latestBrightness by rememberUpdatedState(brightnessFraction)
    val latestVolume by rememberUpdatedState(volumeFraction)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestHold2x by rememberUpdatedState(holdFor2xEnabled)
    val latestSkipBack by rememberUpdatedState(skipBackSeconds)
    val latestSkipFwd by rememberUpdatedState(skipForwardSeconds)
    val latestIsAudio by rememberUpdatedState(meta?.isAudio == true)

    fun clampPan(offset: Offset, scale: Float, size: IntSize): Offset {
        if (scale <= 1.01f || size.width == 0 || size.height == 0) return Offset.Zero
        val maxX = (size.width * (scale - 1f)) / 2f
        val maxY = (size.height * (scale - 1f)) / 2f
        return Offset(
            x = offset.x.coerceIn(-maxX, maxX),
            y = offset.y.coerceIn(-maxY, maxY),
        )
    }

    fun triggerSeekFeedback(side: Int, deltaSec: Int) {
        if (seekFeedbackSide != side) {
            seekAccumulatedSec = 0
        }
        seekFeedbackSide = side
        seekAccumulatedSec += deltaSec
        seekFeedbackText = if (seekAccumulatedSec < 0) {
            "↺ ${seekAccumulatedSec}s"
        } else {
            "+${seekAccumulatedSec}s ↻"
        }
        seekFeedbackNonce++
    }

    val progressPct = if (durationMs > 0L) (positionMs.toDouble() / durationMs.toDouble()) * 100.0 else 0.0
    val showNetflixEndButton = !isInPip &&
        !showEndscreen &&
        !endPromptDismissed &&
        durationMs > 10_000L &&
        watchedThresholdPercent < 100 &&
        progressPct >= watchedThresholdPercent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { viewportSize = it }
    ) {
        // 1. Video surface (TextureView so pinch-to-zoom & pan work smoothly everywhere)
        if (player != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                    }
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        (LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null) as PlayerView).apply {
                            this.player = player
                            useController = false
                        }
                    },
                    update = { view ->
                        if (view.player !== player) {
                            view.player = player
                        }
                    }
                )
            }
        }

        // 2. Audio cover art display
        if (meta?.isAudio == true && !isInPip && !showEndscreen) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 36.dp)
                    .padding(bottom = 70.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val thumbFile = meta.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                if (thumbFile != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(thumbFile)
                            .crossfade(true)
                            .build(),
                        contentDescription = meta.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(18.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(190.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF1E1E24)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = null,
                            tint = Color(0xFFFF3B3B),
                            modifier = Modifier.size(72.dp)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = meta.title,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (meta.folder.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = meta.folder,
                        color = Color(0xFFA1A1AA),
                        fontSize = 14.sp
                    )
                }
            }
        }

        // 3. Fullscreen unified gesture layer (disabled in PiP & Endscreen)
        if (!isInPip && !showEndscreen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        var lastTapTime = 0L
                        var lastTapZone = 0 // -1 left, 0 center, 1 right
                        var singleTapJob: Job? = null
                        var swipeClearJob: Job? = null

                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            val downPos = firstDown.position
                            val downTime = System.currentTimeMillis()
                            val width = size.width.coerceAtLeast(1)
                            val height = size.height.coerceAtLeast(1)
                            val isRightHalf = downPos.x >= width * 0.5f
                            val tapZone = when {
                                downPos.x < width * 0.36f -> -1
                                downPos.x > width * 0.64f -> 1
                                else -> 0
                            }
                            val touchSlop = viewConfiguration.touchSlop

                            var mode = GestureMode.NONE
                            var started2x = false
                            var holdJob: Job? = null

                            if (latestHold2x && isRightHalf && latestIsPlaying && latestZoom <= 1.05f) {
                                holdJob = scope.launch {
                                    delay(300L)
                                    if (mode == GestureMode.NONE) {
                                        started2x = true
                                        onStartTemp2x()
                                    }
                                }
                            }

                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break

                                    if (pressed.size >= 2 && !latestIsAudio) {
                                        holdJob?.cancel()
                                        if (started2x) {
                                            started2x = false
                                            onStopTemp2x()
                                        }
                                        mode = GestureMode.PINCH
                                        val zoomFactor = event.calculateZoom()
                                        val panDelta = event.calculatePan()
                                        val newScale = (latestZoom * zoomFactor).coerceIn(1.0f, 4.0f)
                                        zoomScale = if (newScale < 1.03f) 1.0f else newScale
                                        panOffset = clampPan(latestPan + panDelta, zoomScale, latestSize)
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }

                                    if (mode == GestureMode.PINCH) {
                                        event.changes.forEach { it.consume() }
                                        continue
                                    }

                                    val change = pressed.first()
                                    val dx = change.position.x - downPos.x
                                    val dy = change.position.y - downPos.y
                                    val dist = hypot(dx, dy)

                                    if (mode == GestureMode.NONE && dist > touchSlop) {
                                        holdJob?.cancel()
                                        if (started2x) {
                                            started2x = false
                                            onStopTemp2x()
                                        }
                                        mode = when {
                                            latestZoom > 1.05f && !latestIsAudio -> GestureMode.PAN
                                            abs(dy) > abs(dx) * 1.1f -> {
                                                swipeClearJob?.cancel()
                                                if (isRightHalf) {
                                                    activeSwipeHud = "volume"
                                                    GestureMode.VOLUME
                                                } else {
                                                    activeSwipeHud = "brightness"
                                                    GestureMode.BRIGHTNESS
                                                }
                                            }
                                            else -> GestureMode.IGNORED
                                        }
                                    }

                                    when (mode) {
                                        GestureMode.PAN -> {
                                            val delta = change.positionChange()
                                            panOffset = clampPan(latestPan + delta, latestZoom, latestSize)
                                            change.consume()
                                        }
                                        GestureMode.BRIGHTNESS -> {
                                            val deltaY = change.positionChange().y
                                            val step = -deltaY / (height * 0.65f)
                                            onSetBrightness(latestBrightness + step)
                                            change.consume()
                                        }
                                        GestureMode.VOLUME -> {
                                            val deltaY = change.positionChange().y
                                            val step = -deltaY / (height * 0.65f)
                                            onSetVolume(latestVolume + step)
                                            change.consume()
                                        }
                                        else -> Unit
                                    }
                                }
                            } finally {
                                holdJob?.cancel()
                                if (started2x) {
                                    onStopTemp2x()
                                }
                            }

                            if (mode == GestureMode.BRIGHTNESS || mode == GestureMode.VOLUME) {
                                swipeClearJob?.cancel()
                                swipeClearJob = scope.launch {
                                    delay(1100L)
                                    activeSwipeHud = null
                                }
                                return@awaitEachGesture
                            }

                            if (mode != GestureMode.NONE || started2x) {
                                return@awaitEachGesture
                            }

                            // Clean tap detected -> distinguish double tap vs single tap
                            val now = System.currentTimeMillis()
                            val isDoubleTap = (now - lastTapTime) <= 270L && tapZone == lastTapZone
                            if (isDoubleTap) {
                                singleTapJob?.cancel()
                                lastTapTime = now
                                when (tapZone) {
                                    -1 -> {
                                        onSeekRelative(-latestSkipBack * 1000L)
                                        triggerSeekFeedback(-1, -latestSkipBack)
                                    }
                                    1 -> {
                                        onSeekRelative(latestSkipFwd * 1000L)
                                        triggerSeekFeedback(1, latestSkipFwd)
                                    }
                                    0 -> {
                                        if (latestZoom > 1.05f) {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            onTogglePlayPause()
                                        }
                                    }
                                }
                            } else {
                                lastTapTime = downTime
                                lastTapZone = tapZone
                                singleTapJob?.cancel()
                                singleTapJob = scope.launch {
                                    delay(250L)
                                    onToggleControls()
                                }
                            }
                        }
                    }
            )
        }

        // 4. Temporary 2x hold pill (YouTube-style)
        AnimatedVisibility(
            visible = isTemp2x && !isInPip && !showEndscreen,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 18.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC000000))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "2x Tempo",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    imageVector = Icons.Default.FastForward,
                    contentDescription = null,
                    tint = Color(0xFFFF3B3B),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // 5. Double-Tap Seek Feedback Pill (Left or Right)
        AnimatedVisibility(
            visible = seekFeedbackText != null && !isInPip && !showEndscreen,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
            modifier = Modifier
                .align(if (seekFeedbackSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 52.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xB8000000))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = seekFeedbackText ?: "",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 6. Netflix-Style Vertical Brightness Slider (Left) — visible on swipe OR when controls visible
        val showBrightnessBar = !isInPip && !showEndscreen && (controlsVisible || activeSwipeHud == "brightness")
        AnimatedVisibility(
            visible = showBrightnessBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp)
        ) {
            VerticalNetflixSlider(
                fraction = brightnessFraction,
                accentColor = Color(0xFFFBBF24),
                icon = Icons.Default.BrightnessHigh,
                label = "${(brightnessFraction * 100).roundToInt()}%",
                onValueChange = {
                    interactionNonce++
                    onSetBrightness(it)
                }
            )
        }

        // 7. Netflix-Style Vertical Volume Slider (Right) — visible on swipe OR when controls visible
        val showVolumeBar = !isInPip && !showEndscreen && (controlsVisible || activeSwipeHud == "volume")
        AnimatedVisibility(
            visible = showVolumeBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
        ) {
            VerticalNetflixSlider(
                fraction = volumeFraction,
                accentColor = Color(0xFFFF3B3B),
                icon = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                label = "${(volumeFraction * 100).roundToInt()}%",
                onValueChange = {
                    interactionNonce++
                    onSetVolume(it)
                }
            )
        }

        // 8. Top Control Bar (when controls visible)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xD9000000), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Zurück",
                        tint = Color.White
                    )
                }

                Text(
                    text = meta?.title ?: "",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // Zoom reset pill when zoomed in
                if (zoomScale > 1.03f) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF34D399).copy(alpha = 0.25f))
                            .clickable {
                                zoomScale = 1f
                                panOffset = Offset.Zero
                                interactionNonce++
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ZoomOutMap,
                            contentDescription = "Zoom zurücksetzen",
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${String.format("%.1f", zoomScale)}x",
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Speed cycle badge
                val speedLabel = if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x44FFFFFF))
                        .clickable {
                            interactionNonce++
                            onCycleSpeed()
                        }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = speedLabel,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Sleep Timer button
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (sleepLabel != null) Color(0xFF34D399).copy(alpha = 0.25f) else Color.Transparent)
                        .clickable {
                            interactionNonce++
                            onOpenSleepTimer()
                        }
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Bedtime,
                        contentDescription = "Sleep-Timer",
                        tint = if (sleepLabel != null) Color(0xFF34D399) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                    if (sleepLabel != null) {
                        Text(
                            text = sleepLabel,
                            color = Color(0xFF34D399),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (meta?.isAudio != true && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    IconButton(onClick = onEnterPip) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Pop-up-Fenster",
                            tint = Color.White
                        )
                    }
                }

                IconButton(onClick = {
                    interactionNonce++
                    onRequestMarkWatched()
                }) {
                    Icon(
                        imageVector = Icons.Default.CheckCircleOutline,
                        contentDescription = "Als geschaut markieren",
                        tint = Color(0xFF34D399)
                    )
                }
            }
        }

        // 9. Clean Center Playback Controls (NO big Prev/Next — only compact Skip Back, Play/Pause, Skip Forward)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Compact Skip-Back Button (e.g. -5s)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x77000000))
                        .clickable {
                            interactionNonce++
                            onSeekRelative(-skipBackSeconds * 1000L)
                            triggerSeekFeedback(-1, -skipBackSeconds)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = "${skipBackSeconds}s zurück",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "${skipBackSeconds}s",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // Play / Pause Button
                Box(
                    modifier = Modifier
                        .size(66.dp)
                        .clip(CircleShape)
                        .background(Color(0xAA000000))
                        .border(1.5.dp, Color(0x44FFFFFF), CircleShape)
                        .clickable {
                            interactionNonce++
                            onTogglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Abspielen",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }

                // Compact Skip-Forward Button (e.g. +15s)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x77000000))
                        .clickable {
                            interactionNonce++
                            onSeekRelative(skipForwardSeconds * 1000L)
                            triggerSeekFeedback(1, skipForwardSeconds)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = "${skipForwardSeconds}s vor",
                        tint = Color.White,
                        modifier = Modifier
                            .size(26.dp)
                            .graphicsLayer { scaleX = -1f }
                    )
                    Text(
                        text = "${skipForwardSeconds}s",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 10. Floating Zoom Reset chip when zoomed in & controls are hidden
        AnimatedVisibility(
            visible = zoomScale > 1.03f && !controlsVisible && !isInPip && !showEndscreen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 14.dp, end = 14.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xBB000000))
                    .border(1.dp, Color(0x5534D399), RoundedCornerShape(16.dp))
                    .clickable {
                        zoomScale = 1f
                        panOffset = Offset.Zero
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ZoomOutMap,
                    contentDescription = "Zoom zurücksetzen",
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "${String.format("%.1f", zoomScale)}x · Reset",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // 11. Netflix-Style "Als geschaut markieren" Button near the end (e.g. >= 90% / 95%)
        AnimatedVisibility(
            visible = showNetflixEndButton,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(
                    end = 18.dp,
                    bottom = if (controlsVisible) 98.dp else 24.dp
                )
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xF0FFFFFF))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clickable(onClick = onEndButtonMarkWatched)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color.Black,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Als geschaut markieren",
                        color = Color.Black,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(
                    onClick = onDismissEndPrompt,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Ausblenden",
                        tint = Color(0xFF52525B),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // 12. Bottom Control Bar (Time, Compact Rating Strip, Smooth Seekbar)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xE0000000))
                        )
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val displayPos = if (isScrubbing) scrubPositionMs else positionMs
                    Text(
                        text = "${VideoStore.formatDuration(displayPos).ifEmpty { "0:00" }} / ${VideoStore.formatDuration(durationMs).ifEmpty { "0:00" }}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )

                    // Compact 3-stage rating pills directly accessible in player controls
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactRatingChip(
                            emoji = "👎",
                            selected = currentRating == VideoRating.DISLIKE,
                            activeColor = Color(0xFFEF4444),
                            onClick = {
                                interactionNonce++
                                onSelectRating(VideoRating.DISLIKE)
                            }
                        )
                        CompactRatingChip(
                            emoji = "😐",
                            selected = currentRating == VideoRating.NEUTRAL,
                            activeColor = Color(0xFF71717A),
                            onClick = {
                                interactionNonce++
                                onSelectRating(VideoRating.NEUTRAL)
                            }
                        )
                        CompactRatingChip(
                            emoji = "👍",
                            selected = currentRating == VideoRating.LIKE,
                            activeColor = Color(0xFF34D399),
                            onClick = {
                                interactionNonce++
                                onSelectRating(VideoRating.LIKE)
                            }
                        )
                    }
                }

                val safeDuration = durationMs.coerceAtLeast(1L)
                val sliderVal = (if (isScrubbing) scrubPositionMs else positionMs)
                    .coerceIn(0L, safeDuration)
                    .toFloat() / safeDuration.toFloat()

                Slider(
                    value = sliderVal,
                    onValueChange = { fraction ->
                        isScrubbing = true
                        scrubPositionMs = (fraction * safeDuration).toLong()
                        interactionNonce++
                    },
                    onValueChangeFinished = {
                        onSeekTo(scrubPositionMs)
                        isScrubbing = false
                        interactionNonce++
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color(0xFFFF3B3B),
                        activeTrackColor = Color(0xFFFF3B3B),
                        inactiveTrackColor = Color(0x55FFFFFF)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 13. YouTube-Style Endscreen with 3-Level Rating & 3-4 Suggestions
        AnimatedVisibility(
            visible = showEndscreen && meta != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            if (meta != null) {
                EndscreenOverlay(
                    meta = meta,
                    currentRating = currentRating,
                    suggestions = suggestions,
                    canReplay = File(meta.filePath).exists(),
                    isYouTubeVideo = VideoStore.extractYoutubeId(File(meta.filePath)) != null,
                    onSelectRating = onSelectRating,
                    onReplay = onReplay,
                    onPlaySuggestion = onPlaySuggestion,
                    onClose = onCloseEndscreen,
                )
            }
        }

        // 14. Sleep Timer Dialog
        if (showSleepDialog) {
            AlertDialog(
                onDismissRequest = onDismissSleepDialog,
                containerColor = Color(0xFF1F1F23),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFCCCCCC),
                title = { Text("Sleep-Timer", fontWeight = FontWeight.Bold) },
                text = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            0 to "Aus",
                            15 to "15 Min",
                            30 to "30 Min",
                            45 to "45 Min",
                            60 to "60 Min",
                            -1 to "Ende der Folge"
                        ).forEach { (mins, label) ->
                            val isSelected = when {
                                mins == 0 -> sleepLabel == null
                                mins < 0 -> sleepLabel == "Ende"
                                else -> false
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectSleepMinutes(mins) },
                                label = { Text(label, fontSize = 13.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = Color(0xFF2B2B33),
                                    labelColor = Color.White,
                                    selectedContainerColor = Color(0xFF34D399),
                                    selectedLabelColor = Color.Black
                                ),
                                border = null
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = onDismissSleepDialog) {
                        Text("Schließen", color = Color.White)
                    }
                }
            )
        }

        // 15. Mark-Watched Safety Confirmation Dialog (if enabled in settings)
        if (showMarkWatchedConfirm && meta != null) {
            val delayDays = VideoStore.getDeleteDelayDays(context)
            val detail = when (delayDays) {
                0 -> "Die Datei wird sofort vom Gerät gelöscht."
                -1 -> "Das Video wird in „✓ Geschaut“ verschoben und bleibt gespeichert."
                else -> "Das Video wandert in „✓ Geschaut“ und wird nach $delayDays Tagen automatisch gelöscht."
            }
            AlertDialog(
                onDismissRequest = onDismissMarkWatchedConfirm,
                containerColor = Color(0xFF1F1F23),
                titleContentColor = Color.White,
                textContentColor = Color(0xFFCCCCCC),
                title = { Text("Als geschaut markieren?", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(meta.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(detail, color = Color(0xFFA1A1AA), fontSize = 13.sp)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissMarkWatchedConfirm) {
                        Text("Abbrechen", color = Color(0xFFA1A1AA))
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onConfirmMarkWatched,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34D399))
                    ) {
                        Text("Ja, geschaut", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
    }
}

@Composable
private fun VerticalNetflixSlider(
    fraction: Float,
    accentColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onValueChange: (Float) -> Unit,
) {
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    val latestFraction by rememberUpdatedState(fraction)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x99000000))
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dragAmount ->
                    change.consume()
                    val h = trackHeightPx.coerceAtLeast(80f)
                    onValueChange((latestFraction - dragAmount / h).coerceIn(0f, 1f))
                }
            }
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
        Box(
            modifier = Modifier
                .width(8.dp)
                .heightIn(min = 100.dp, max = 165.dp)
                .fillMaxHeight(0.38f)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0x44FFFFFF)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fraction.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(4.dp))
                    .background(accentColor)
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun CompactRatingChip(
    emoji: String,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) activeColor.copy(alpha = 0.35f) else Color(0x33FFFFFF))
            .border(
                width = 1.dp,
                color = if (selected) activeColor else Color.Transparent,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = emoji, fontSize = 13.sp)
    }
}

@Composable
private fun EndscreenOverlay(
    meta: ActiveMediaMeta,
    currentRating: VideoRating,
    suggestions: List<VideoItem>,
    canReplay: Boolean,
    isYouTubeVideo: Boolean,
    onSelectRating: (VideoRating) -> Unit,
    onReplay: () -> Unit,
    onPlaySuggestion: (VideoItem) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEA0B0B0E))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val isLandscape = maxWidth > maxHeight

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar: Status + Replay + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF34D399).copy(alpha = 0.2f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = Color(0xFF34D399),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (meta.isAudio) "Gehört" else "Geschaut",
                        color = Color(0xFF34D399),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = meta.title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (canReplay) {
                    OutlinedButton(
                        onClick = onReplay,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = "Nochmal",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Nochmal", color = Color.White, fontSize = 12.sp)
                    }
                }

                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Schließen",
                        tint = Color.White
                    )
                }
            }

            // 3-Stage Rating Card: Dislike | Neutral | Like
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF18181E))
                    .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Wie hat es dir gefallen?",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    EndscreenRatingButton(
                        modifier = Modifier.weight(1f),
                        emoji = "👎",
                        label = "Dislike",
                        selected = currentRating == VideoRating.DISLIKE,
                        accent = Color(0xFFEF4444),
                        onClick = { onSelectRating(VideoRating.DISLIKE) }
                    )
                    EndscreenRatingButton(
                        modifier = Modifier.weight(1f),
                        emoji = "😐",
                        label = "Neutral",
                        selected = currentRating == VideoRating.NEUTRAL || currentRating == VideoRating.NONE,
                        accent = Color(0xFFA1A1AA),
                        onClick = { onSelectRating(VideoRating.NEUTRAL) }
                    )
                    EndscreenRatingButton(
                        modifier = Modifier.weight(1f),
                        emoji = "👍",
                        label = "Like",
                        selected = currentRating == VideoRating.LIKE,
                        accent = Color(0xFF34D399),
                        onClick = { onSelectRating(VideoRating.LIKE) }
                    )
                }

                val syncNote = if (isYouTubeVideo) {
                    when (currentRating) {
                        VideoRating.LIKE -> "YouTube-Sync: Als geschaut markieren + aus „Später ansehen“ + 👍 Like"
                        VideoRating.DISLIKE -> "YouTube-Sync: Als geschaut markieren + aus „Später ansehen“ + 👎 Dislike"
                        else -> "YouTube-Sync: Als geschaut markieren + aus „Später ansehen“ entfernen"
                    }
                } else {
                    "Bewertung gespeichert (${currentRating.label})"
                }
                Text(
                    text = syncNote,
                    color = Color(0xFFA1A1AA),
                    fontSize = 11.sp
                )
            }

            // "Als Nächstes" Suggestions (3-4 videos, prioritizing same folder)
            if (suggestions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Als Nächstes",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )

                    if (isLandscape) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            suggestions.forEach { item ->
                                SuggestionTileCard(
                                    item = item,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onPlaySuggestion(item) }
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            suggestions.forEach { item ->
                                SuggestionRowCard(
                                    item = item,
                                    onClick = { onPlaySuggestion(item) }
                                )
                            }
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF3B3B))
                    ) {
                        Text("Zurück zur Übersicht", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun EndscreenRatingButton(
    modifier: Modifier = Modifier,
    emoji: String,
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent.copy(alpha = 0.24f) else Color(0xFF24242C))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else Color(0x1FFFFFFF),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = emoji, fontSize = 22.sp)
        Text(
            text = label,
            color = if (selected) Color.White else Color(0xFFA1A1AA),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun SuggestionTileCard(
    item: VideoItem,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A1A20))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color(0xFF101014))
        ) {
            if (item.thumbnailFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(item.thumbnailFile).crossfade(true).build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (item.kind == MediaKind.AUDIO) Icons.Default.Headphones else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFFFF3B3B),
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            val dur = VideoStore.formatDuration(item.durationMs)
            if (dur.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(dur, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Column(modifier = Modifier.padding(8.dp)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.folder,
                color = Color(0xFFA1A1AA),
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SuggestionRowCard(
    item: VideoItem,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1A1A20))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(124.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(0xFF101014))
        ) {
            if (item.thumbnailFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(item.thumbnailFile).crossfade(true).build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (item.kind == MediaKind.AUDIO) Icons.Default.Headphones else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color(0xFFFF3B3B),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            val dur = VideoStore.formatDuration(item.durationMs)
            if (dur.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(dur, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = item.folder,
                color = Color(0xFFA1A1AA),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
