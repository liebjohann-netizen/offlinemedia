package app.offlinemedia

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.conflate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import android.app.PictureInPictureParams
import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.LightMode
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
import androidx.compose.ui.text.font.FontFamily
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

private enum class GestureMode { NONE, HOLD_SPEED, PINCH, PAN, BRIGHTNESS, VOLUME, IGNORED }

class PlayerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "file_path"
        const val EXTRA_RELATIVE_PATH = "relative_path"
        const val EXTRA_TITLE = "title"
        const val EXTRA_FOLDER = "folder"
        const val EXTRA_THUMBNAIL_PATH = "thumbnail_path"
        const val EXTRA_IS_AUDIO = "is_audio"
        private val SPEED_OPTIONS = listOf(1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
        private val HOLD_SPEED_STEPS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    }

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller by mutableStateOf<MediaController?>(null)
    private var activeMeta by mutableStateOf<ActiveMediaMeta?>(null)

    private var controlsVisible by mutableStateOf(true)
    private var isPlaying by mutableStateOf(false)
    private var positionMs by mutableLongStateOf(0L)
    private var durationMs by mutableLongStateOf(0L)
    private var currentSpeed by mutableFloatStateOf(1.0f)
    private var tempHoldSpeed by mutableStateOf<Float?>(null)
    private var tempHoldScrubbing by mutableStateOf(false)
    private var isInPip by mutableStateOf(false)

    private var showSleepDialog by mutableStateOf(false)
    private var pausedForSettings = false
    private var showCastOverlay by mutableStateOf(false)
    private var castActive by mutableStateOf(LocalCastServer.isRunning())
    private var castUrl by mutableStateOf<String?>(LocalCastServer.getUrl())
    private var castClientLabel by mutableStateOf("")
    private var castRemotePaused by mutableStateOf(false)
    private var castLastSavedPosMs = -1L
    private var castLastReportSeq = -1
    private var castLastStateRev = -1
    private var castLastTickWallMs = 0L
    private var castSeekIgnoreUntilMs = 0L
    private var castPauseIgnoreUntilMs = 0L
    private var awaitingCastRating by mutableStateOf(false)
    private var showMarkWatchedConfirm by mutableStateOf(false)
    private var sleepLabel by mutableStateOf<String?>(PlaybackService.getSleepTimerLabel())
    private var sleepSelectedMinutes by mutableIntStateOf(PlaybackService.getSleepTimerSelectedMinutes())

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
    private var autoplayDelaySeconds by mutableIntStateOf(0)

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
            if (playing && (castActive || LocalCastServer.isRunning())) {
                // Keep local ExoPlayer strictly paused while streaming to another device
                controller?.pause()
                isPlaying = false
                return
            }
            isPlaying = playing
            if (!playing && tempHoldSpeed != null) {
                stopTempSpeed()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (castActive || LocalCastServer.isRunning()) return
            controller?.let { mc ->
                if (mc.duration > 0L) durationMs = mc.duration
                positionMs = mc.currentPosition.coerceAtLeast(0L)
            }
            if (playbackState == Player.STATE_ENDED) {
                stopTempSpeed()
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

        val intentMeta = extractMetaFromIntent(intent)
        activeMeta = intentMeta ?: CastForegroundService.currentMeta ?: PlaybackService.currentMeta
        if (activeMeta == null) {
            finish()
            return
        }
        if (LocalCastServer.isRunning()) {
            val currentCastMeta = CastForegroundService.currentMeta
            if (intentMeta != null && currentCastMeta?.relativePath != intentMeta.relativePath) {
                val savedPos = VideoStore.getPositionMs(this, intentMeta.relativePath)
                val savedDur = VideoStore.getDurationMs(this, intentMeta.relativePath)
                val resumeStartMs = if (savedPos > 0L && (savedDur <= 0L || savedPos < savedDur - 3_000L)) {
                    (savedPos - 5_000L).coerceAtLeast(0L)
                } else {
                    0L
                }
                positionMs = resumeStartMs
                durationMs = savedDur
                CastForegroundService.startOrUpdate(
                    context = this,
                    meta = intentMeta,
                    positionSec = resumeStartMs / 1000L,
                    speed = currentSpeed,
                    forceReload = true,
                )
            }
            castActive = true
            castUrl = LocalCastServer.getUrl()
            castClientLabel = LocalCastServer.getClientLabel()
            castRemotePaused = LocalCastServer.remotePaused
            activeMeta = CastForegroundService.currentMeta ?: activeMeta
            currentRating = CastForegroundService.currentRating
            awaitingCastRating = CastForegroundService.awaitingRating
            showEndscreen = CastForegroundService.ended
            suggestions = CastForegroundService.suggestions
            castLastStateRev = CastForegroundService.stateRevision.get()
        } else {
            currentRating = VideoStore.getRating(this, activeMeta!!.relativePath)
        }

        setContent {
            val scope = rememberCoroutineScope()

            // Poll playback position & sleep timer smoothly
            LaunchedEffect(controller, activeMeta, showEndscreen, castActive) {
                var sleepTick = 0
                while (true) {
                    val mc = controller
                    if (mc != null && !showEndscreen && !castActive) {
                        val pos = mc.currentPosition.coerceAtLeast(0L)
                        val dur = mc.duration.coerceAtLeast(0L)
                        positionMs = pos
                        if (dur > 0L) durationMs = dur
                        isPlaying = mc.isPlaying
                    }
                    if (sleepTick % 10 == 0) {
                        sleepLabel = PlaybackService.getSleepTimerLabel()
                        sleepSelectedMinutes = PlaybackService.getSleepTimerSelectedMinutes()
                    }
                    if (LocalCastServer.isRunning()) {
                        val wasConnected = castClientLabel.isNotBlank()
                        val newLabel = LocalCastServer.getClientLabel()
                        castActive = true
                        castUrl = LocalCastServer.getUrl()
                        castClientLabel = newLabel
                        // Auto-switch from QR setup to Remote Control Panel once a device connects
                        if (!wasConnected && newLabel.isNotBlank() && showCastOverlay) {
                            showCastOverlay = false
                        }
                        syncRemoteProgress()
                    } else if (castActive) {
                        // Cast was stopped externally (e.g. via Notification "Beenden" or idle auto-stop)
                        castActive = false
                        castUrl = null
                        castClientLabel = ""
                        castRemotePaused = false
                        awaitingCastRating = false
                        showCastOverlay = false
                    }
                    sleepTick++
                    delay(400L)
                }
            }

            // Load suggestions whenever Endscreen opens, Cast is active, or activeMeta changes
            LaunchedEffect(showEndscreen, castActive, activeMeta?.relativePath) {
                val meta = activeMeta ?: return@LaunchedEffect
                if (showEndscreen || castActive) {
                    val serviceSugg = if (castActive && CastForegroundService.currentMeta?.relativePath == meta.relativePath) {
                        CastForegroundService.suggestions
                    } else {
                        emptyList()
                    }
                    if (serviceSugg.isNotEmpty()) {
                        suggestions = serviceSugg
                    } else {
                        val loaded = withContext(Dispatchers.IO) {
                            VideoStore.getSuggestions(
                                context = this@PlayerActivity,
                                currentRelativePath = meta.relativePath,
                                currentFolder = meta.folder,
                                isAudio = meta.isAudio,
                                limit = 6,
                            )
                        }
                        suggestions = loaded
                        if (LocalCastServer.isRunning()) {
                            CastForegroundService.setSuggestions(loaded)
                        }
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
                tempHoldSpeed = tempHoldSpeed,
                tempHoldScrubbing = tempHoldScrubbing,
                sleepLabel = sleepLabel,
                sleepSelectedMinutes = sleepSelectedMinutes,
                showSleepDialog = showSleepDialog,
                showCastOverlay = showCastOverlay,
                castActive = castActive,
                castUrl = castUrl,
                castClientLabel = castClientLabel,
                castRemotePaused = castRemotePaused,
                awaitingCastRating = awaitingCastRating,
                showMarkWatchedConfirm = showMarkWatchedConfirm,
                controlsVisible = controlsVisible && !isInPip && !showEndscreen,
                isInPip = isInPip,
                showEndscreen = showEndscreen && !isInPip,
                endPromptDismissed = endPromptDismissed,
                watchedThresholdPercent = watchedThresholdPercent,
                skipBackSeconds = skipBackSeconds,
                skipForwardSeconds = skipForwardSeconds,
                holdFor2xEnabled = holdFor2xEnabled,
                autoplayDelaySeconds = autoplayDelaySeconds,
                brightnessFraction = brightnessFraction,
                volumeFraction = volumeFraction,
                currentRating = currentRating,
                suggestions = suggestions,
                onToggleControls = { controlsVisible = !controlsVisible },
                onSetControlsVisible = { controlsVisible = it },
                onTogglePlayPause = {
                    if (castActive && LocalCastServer.isRunning()) {
                        castRemotePaused = !castRemotePaused
                        castLastTickWallMs = System.currentTimeMillis()
                        castPauseIgnoreUntilMs = System.currentTimeMillis() + 2_000L
                        LocalCastServer.sendRemoteCommand("toggle")
                    } else {
                        val mc = controller ?: return@PlayerScreen
                        if (mc.isPlaying) {
                            mc.pause()
                        } else {
                            if (mc.playbackState == Player.STATE_ENDED) {
                                mc.seekTo(0L)
                            }
                            mc.play()
                        }
                    }
                },
                onSeekTo = { targetMs ->
                    val clamped = targetMs.coerceIn(0L, durationMs.coerceAtLeast(0L))
                    if (castActive && LocalCastServer.isRunning()) {
                        positionMs = clamped
                        castLastTickWallMs = System.currentTimeMillis()
                        castSeekIgnoreUntilMs = System.currentTimeMillis() + 2_200L
                        LocalCastServer.sendRemoteCommand(
                            "seek:" + String.format(java.util.Locale.US, "%.1f", clamped / 1000.0)
                        )
                    } else {
                        val mc = controller ?: return@PlayerScreen
                        mc.seekTo(clamped)
                        positionMs = clamped
                    }
                },
                onSeekRelative = { deltaMs ->
                    if (castActive && LocalCastServer.isRunning()) {
                        val target = (positionMs + deltaMs).coerceIn(
                            0L,
                            if (durationMs > 0L) durationMs else Long.MAX_VALUE,
                        )
                        positionMs = target
                        castLastTickWallMs = System.currentTimeMillis()
                        castSeekIgnoreUntilMs = System.currentTimeMillis() + 2_200L
                        LocalCastServer.sendRemoteCommand("skip:${deltaMs / 1000L}")
                    } else {
                        val mc = controller ?: return@PlayerScreen
                        val dur = mc.duration.coerceAtLeast(durationMs).coerceAtLeast(0L)
                        val target = (mc.currentPosition + deltaMs).coerceIn(0L, if (dur > 0L) dur else Long.MAX_VALUE)
                        mc.seekTo(target)
                        positionMs = target
                    }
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
                onStartTempSpeed = { startTempSpeed(it) },
                onUpdateHoldSpeed = { spd -> updateHoldSpeed(spd) },
                onCommitHoldSpeed = { spd -> commitHoldSpeed(spd) },
                onStopTempSpeed = { stopTempSpeed() },
                onBack = { finish() },
                onOpenCast = { openCastOverlay() },
                onDismissCast = {
                    showCastOverlay = false
                    hideSystemBars()
                },
                onStopCast = { stopCasting() },
                onCastCommand = { cmd -> LocalCastServer.sendRemoteCommand(cmd) },
                onOpenSystemCast = { openSystemCastSettings() },
                onEnterPip = { enterPipIfSupported() },
                onCycleSpeed = { cycleSpeed() },
                onSelectSpeed = { setSpeed(it) },
                onSelectSkip = { secs ->
                    if (secs < 0) { skipBackSeconds = -secs; VideoStore.setSkipBackSeconds(this, -secs) }
                    else { skipForwardSeconds = secs; VideoStore.setSkipForwardSeconds(this, secs) }
                },
                onOpenSleepTimer = { openPlaybackSettings() },
                onSelectSleepMinutes = { mins ->
                    PlaybackService.setSleepTimerMinutes(mins)
                    sleepLabel = PlaybackService.getSleepTimerLabel()
                    sleepSelectedMinutes = PlaybackService.getSleepTimerSelectedMinutes()
                    val toastText = when {
                        mins == 0 -> "Sleep-Timer aus"
                        mins < 0 -> "Sleep-Timer: Ende der Folge"
                        else -> "Sleep-Timer: $mins Min."
                    }
                    Toast.makeText(this, toastText, Toast.LENGTH_SHORT).show()
                },
                onDismissSleepDialog = { closePlaybackSettings() },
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
                    handleRatingSelected(rating)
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
                    awaitingCastRating = false
                    endPromptDismissed = false
                    controlsVisible = true
                    PlaybackService.currentMeta = meta
                    if (LocalCastServer.isRunning()) {
                        positionMs = 0L
                        castRemotePaused = false
                        castLastSavedPosMs = -1L
                        castSeekIgnoreUntilMs = System.currentTimeMillis() + 2_000L
                        CastForegroundService.handleReplay(this)
                    } else {
                        controller?.let { mc ->
                            mc.setMediaItem(buildMediaItem(meta), 0L)
                            mc.playbackParameters = PlaybackParameters(currentSpeed)
                            mc.prepare()
                            mc.play()
                        }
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
        stopTempSpeed()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newMeta = extractMetaFromIntent(intent)
        if (newMeta != null) {
            activeMeta = newMeta
            showSleepDialog = false
            pausedForSettings = false
            showEndscreen = false
            endPromptDismissed = false
            currentRating = VideoStore.getRating(this, newMeta.relativePath)
            if (LocalCastServer.isRunning()) {
                val savedPos = VideoStore.getPositionMs(this, newMeta.relativePath)
                val savedDur = VideoStore.getDurationMs(this, newMeta.relativePath)
                val resumeStartMs = if (savedPos > 0L && (savedDur <= 0L || savedPos < savedDur - 3_000L)) {
                    (savedPos - 5_000L).coerceAtLeast(0L)
                } else {
                    0L
                }
                positionMs = resumeStartMs
                durationMs = savedDur
                castRemotePaused = false
                castLastSavedPosMs = -1L
                castLastReportSeq = -1
                castSeekIgnoreUntilMs = System.currentTimeMillis() + 2_000L
                CastForegroundService.startOrUpdate(
                    context = this,
                    meta = newMeta,
                    positionSec = resumeStartMs / 1000L,
                    speed = currentSpeed,
                    forceReload = true,
                )
            } else {
                controller?.let { startOrResumePlayback(it, newMeta) }
            }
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
            if (LocalCastServer.isRunning()) {
                if (mc.isPlaying) mc.pause()
                isPlaying = false
            } else {
                isPlaying = mc.isPlaying
                if (mc.duration > 0L) durationMs = mc.duration
                positionMs = mc.currentPosition.coerceAtLeast(0L)
            }
            val meta = activeMeta ?: PlaybackService.currentMeta
            if (meta != null && !showEndscreen) {
                activeMeta = meta
                if (!LocalCastServer.isRunning()) {
                    startOrResumePlayback(mc, meta)
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        stopTempSpeed()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
    }

    override fun onDestroy() {
        // Keep LocalCastServer + CastForegroundService running when closing the app/activity;
        // the user explicitly stops casting via "Beenden" (UI or Notification) or idle auto-stop.
        super.onDestroy()
    }

    private fun reloadSettings() {
        currentSpeed = VideoStore.getPlaybackSpeed(this)
        skipBackSeconds = VideoStore.getSkipBackSeconds(this)
        skipForwardSeconds = VideoStore.getSkipForwardSeconds(this)
        watchedThresholdPercent = VideoStore.getWatchedThresholdPercent(this)
        confirmMarkWatched = VideoStore.isConfirmMarkWatched(this)
        holdFor2xEnabled = VideoStore.isHoldFor2xEnabled(this)
        autoplayDelaySeconds = VideoStore.getAutoplayDelaySeconds(this)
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
            if (!mc.isPlaying && !showSleepDialog && !showCastOverlay) {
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
            (savedPos - 5_000L).coerceAtLeast(0L)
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

    private fun setSpeed(value: Float) {
        currentSpeed = value
        VideoStore.setPlaybackSpeed(this, value)
        if (tempHoldSpeed == null) controller?.playbackParameters = PlaybackParameters(value)
        if (LocalCastServer.isRunning()) {
            CastForegroundService.updateSpeed(value)
        }
    }

    private fun cycleSpeed() {
        val idx = SPEED_OPTIONS.indexOfFirst { it == currentSpeed }.let { if (it < 0) 0 else it }
        val next = SPEED_OPTIONS[(idx + 1) % SPEED_OPTIONS.size]
        currentSpeed = next
        VideoStore.setPlaybackSpeed(this, next)
        if (tempHoldSpeed == null) {
            controller?.playbackParameters = PlaybackParameters(next)
        }
    }

    private fun startTempSpeed(targetSpeed: Float) {
        if (!holdFor2xEnabled || tempHoldSpeed != null) return
        val mc = controller ?: return
        if (!mc.isPlaying) return
        tempHoldSpeed = targetSpeed
        tempHoldScrubbing = false
        mc.playbackParameters = PlaybackParameters(targetSpeed)
    }

    private fun updateHoldSpeed(targetSpeed: Float) {
        tempHoldSpeed = targetSpeed
        tempHoldScrubbing = true
        controller?.playbackParameters = PlaybackParameters(targetSpeed)
    }

    private fun commitHoldSpeed(targetSpeed: Float) {
        tempHoldSpeed = null
        tempHoldScrubbing = false
        setSpeed(targetSpeed)
    }

    private fun stopTempSpeed() {
        if (tempHoldSpeed == null) return
        tempHoldSpeed = null
        tempHoldScrubbing = false
        controller?.playbackParameters = PlaybackParameters(currentSpeed)
    }

    private fun openCastOverlay() {
        val meta = activeMeta ?: return
        val file = File(meta.filePath)
        if (!file.exists()) {
            Toast.makeText(this, "Datei nicht gefunden", Toast.LENGTH_SHORT).show()
            return
        }
        stopTempSpeed()
        controller?.let { mc -> if (mc.isPlaying) mc.pause() }
        val posSec = (if (castActive) positionMs else (controller?.currentPosition ?: positionMs)).coerceAtLeast(0L) / 1000L
        val url = CastForegroundService.startOrUpdate(
            context = this,
            meta = meta,
            positionSec = posSec,
            speed = currentSpeed,
        )
        castActive = LocalCastServer.isRunning()
        castUrl = url
        castClientLabel = LocalCastServer.getClientLabel()
        castRemotePaused = LocalCastServer.remotePaused
        castLastStateRev = CastForegroundService.stateRevision.get()
        showCastOverlay = true
    }

    private fun handleRatingSelected(rating: VideoRating) {
        val meta = activeMeta ?: return
        currentRating = rating
        if (LocalCastServer.isRunning()) {
            val toastMsg = CastForegroundService.handleRate(this, rating)
            awaitingCastRating = CastForegroundService.awaitingRating
            castLastStateRev = CastForegroundService.stateRevision.get()
            if (toastMsg != null) {
                Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show()
            }
            return
        }
        val file = File(meta.filePath)
        if (awaitingCastRating) {
            awaitingCastRating = false
            LocalCastServer.setRatingState(awaiting = false, ratingWire = rating.wireValue)
            completeWatchedWithRating(meta, rating)
        } else {
            LocalCastServer.setRatingState(awaiting = false, ratingWire = rating.wireValue)
            VideoStore.setRating(
                context = this,
                file = file,
                key = meta.relativePath,
                title = meta.title,
                rating = rating,
                syncIfWatched = true,
            )
        }
    }

    private fun openEndscreenForCastFinish() {
        val meta = activeMeta ?: return
        showSleepDialog = false
        showCastOverlay = false
        pausedForSettings = false
        stopTempSpeed()
        controller?.pause()
        controller?.stop()
        controller?.clearMediaItems()
        PlaybackService.currentMeta = null
        if (currentRating != VideoRating.NONE) {
            // Already rated while watching in CastRemotePanel → mark watched / delete right away
            awaitingCastRating = false
            LocalCastServer.setRatingState(awaiting = false, ratingWire = currentRating.wireValue)
            completeWatchedWithRating(meta, currentRating)
        } else {
            // Require rating first before marking watched / deleting the file
            awaitingCastRating = true
            LocalCastServer.setRatingState(awaiting = true, ratingWire = "")
        }
        showEndscreen = true
        controlsVisible = false
    }

    private fun completeWatchedWithRating(meta: ActiveMediaMeta, rating: VideoRating) {
        val deletedImmediately = VideoStore.markWatched(
            context = this,
            file = File(meta.filePath),
            key = meta.relativePath,
            title = meta.title,
            rating = rating,
        )
        val delayHours = VideoStore.getDeleteDelayHours(this)
        val msg = when {
            deletedImmediately -> "„${meta.title}“ bewertet & gelöscht"
            delayHours < 0 -> "„${meta.title}“ bewertet & als geschaut markiert"
            else -> "„${meta.title}“ bewertet (Löschung in ${VideoStore.formatDeleteDelayPhrase(delayHours)})"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** Sync remote browser state, ratings & next-video switches from CastForegroundService. */
    private fun syncRemoteProgress() {
        val rev = CastForegroundService.stateRevision.get()
        if (rev != castLastStateRev) {
            castLastStateRev = rev
            val serviceMeta = CastForegroundService.currentMeta
            if (serviceMeta != null && serviceMeta.relativePath != activeMeta?.relativePath) {
                activeMeta = serviceMeta
                showSleepDialog = false
                showCastOverlay = false
                pausedForSettings = false
                endPromptDismissed = false
                positionMs = LocalCastServer.startPositionSec * 1000L
                durationMs = VideoStore.getDurationMs(this, serviceMeta.relativePath)
                castRemotePaused = false
                castLastSavedPosMs = -1L
                castLastReportSeq = -1
                castLastTickWallMs = System.currentTimeMillis()
                castSeekIgnoreUntilMs = System.currentTimeMillis() + 2_200L
            }
            if (CastForegroundService.suggestions.isNotEmpty()) {
                suggestions = CastForegroundService.suggestions
            }
            currentRating = CastForegroundService.currentRating
            awaitingCastRating = CastForegroundService.awaitingRating
            val shouldShowEnd = CastForegroundService.ended
            if (shouldShowEnd && !showEndscreen) {
                showSleepDialog = false
                showCastOverlay = false
                pausedForSettings = false
                stopTempSpeed()
                controller?.pause()
                controller?.stop()
                controller?.clearMediaItems()
                showEndscreen = true
                controlsVisible = false
            } else if (!shouldShowEnd && showEndscreen) {
                showEndscreen = false
                controlsVisible = true
            }
        }

        val meta = activeMeta ?: return
        if (showEndscreen) return
        if (LocalCastServer.remoteEnded) {
            CastForegroundService.handleFinish(this, forceImmediateWatched = false)
            return
        }
        val now = System.currentTimeMillis()
        val reportSeq = LocalCastServer.getRemoteReportSeq()
        val pos = LocalCastServer.remotePosMs
        val dur = LocalCastServer.remoteDurMs
        if (dur > 0L) durationMs = dur

        if (reportSeq != castLastReportSeq && pos >= 0L) {
            castLastReportSeq = reportSeq
            castLastTickWallMs = now
            if (now >= castPauseIgnoreUntilMs) {
                castRemotePaused = LocalCastServer.remotePaused
            }
            if (now >= castSeekIgnoreUntilMs) {
                // Only adjust position on first sync, when paused, or when drift exceeds 2.5s
                if (castLastSavedPosMs < 0L || castRemotePaused || kotlin.math.abs(positionMs - pos) > 2_500L) {
                    positionMs = pos
                }
            }
            if (castLastSavedPosMs < 0L || kotlin.math.abs(castLastSavedPosMs - pos) >= 5_000L) {
                castLastSavedPosMs = pos
                VideoStore.saveProgress(this, meta.relativePath, pos, dur.takeIf { it > 0L } ?: durationMs)
            }
        } else if (!castRemotePaused && castClientLabel.isNotBlank() && pos >= 0L && now >= castSeekIgnoreUntilMs) {
            // Smooth local interpolation between the lightweight 1.5s browser polls
            if (castLastTickWallMs > 0L) {
                val delta = ((now - castLastTickWallMs).coerceIn(0L, 1_500L) * currentSpeed).toLong()
                val maxDur = durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
                positionMs = (positionMs + delta).coerceAtMost(maxDur)
            }
            castLastTickWallMs = now
        } else {
            castLastTickWallMs = now
        }
    }

    private fun stopCasting() {
        val resumePos = LocalCastServer.remotePosMs.takeIf { it >= 0L } ?: positionMs
        CastForegroundService.stop(this)
        castActive = false
        castUrl = null
        castClientLabel = ""
        castRemotePaused = false
        awaitingCastRating = false
        castLastSavedPosMs = -1L
        castLastReportSeq = -1
        castLastStateRev = -1
        castLastTickWallMs = 0L
        showCastOverlay = false
        // Hand playback state back to local ExoPlayer (paused at current spot) so phone is ready if needed
        val meta = activeMeta
        val mc = controller
        if (!showEndscreen && meta != null && mc != null && File(meta.filePath).exists()) {
            PlaybackService.currentMeta = meta
            val alreadyLoaded = mc.mediaItemCount > 0 && mc.playbackState != Player.STATE_IDLE &&
                mc.currentMediaItem?.mediaMetadata?.title?.toString() == meta.title
            if (alreadyLoaded) {
                mc.seekTo(resumePos.coerceAtLeast(0L))
            } else {
                mc.setMediaItem(buildMediaItem(meta), resumePos.coerceAtLeast(0L))
                mc.playbackParameters = PlaybackParameters(currentSpeed)
                mc.prepare()
            }
            mc.pause()
            positionMs = resumePos.coerceAtLeast(0L)
        }
        hideSystemBars()
    }

    private fun openSystemCastSettings() {
        try {
            startActivity(Intent(Settings.ACTION_CAST_SETTINGS))
        } catch (_: Exception) {
            Toast.makeText(this, "Kein Drahtlos-Display-Menü auf diesem Gerät gefunden", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openPlaybackSettings() {
        stopTempSpeed()
        val mc = controller
        if (mc != null && mc.isPlaying) {
            pausedForSettings = true
            mc.pause()
        } else {
            pausedForSettings = false
        }
        sleepLabel = PlaybackService.getSleepTimerLabel()
        sleepSelectedMinutes = PlaybackService.getSleepTimerSelectedMinutes()
        showSleepDialog = true
    }

    private fun closePlaybackSettings() {
        showSleepDialog = false
        if (pausedForSettings) {
            pausedForSettings = false
            controller?.let { mc ->
                if (mc.playbackState != Player.STATE_ENDED && !showEndscreen) {
                    mc.play()
                }
            }
        }
        hideSystemBars()
    }

    private fun markWatchedAndShowEndscreen() {
        val meta = activeMeta ?: return
        showSleepDialog = false
        showCastOverlay = false
        pausedForSettings = false
        stopTempSpeed()
        if (LocalCastServer.isRunning()) {
            if (!LocalCastServer.remoteEnded) {
                LocalCastServer.sendRemoteCommand("pause")
                castRemotePaused = true
            }
            controller?.pause()
            controller?.stop()
            controller?.clearMediaItems()
            val toastMsg = CastForegroundService.handleFinish(this, forceImmediateWatched = true)
            currentRating = CastForegroundService.currentRating
            awaitingCastRating = CastForegroundService.awaitingRating
            castLastStateRev = CastForegroundService.stateRevision.get()
            if (toastMsg != null) {
                Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show()
            }
            showEndscreen = true
            controlsVisible = false
            return
        }
        controller?.pause()
        controller?.stop()
        controller?.clearMediaItems()
        PlaybackService.currentMeta = null
        val effectiveRating = if (currentRating != VideoRating.NONE) currentRating else VideoRating.NEUTRAL
        currentRating = effectiveRating
        awaitingCastRating = false
        completeWatchedWithRating(meta, effectiveRating)
        showEndscreen = true
        controlsVisible = false
    }

    private fun playSuggestedItem(nextItem: VideoItem) {
        if (LocalCastServer.isRunning()) {
            val nextMeta = CastForegroundService.switchToItem(this, nextItem) ?: return
            activeMeta = nextMeta
            showEndscreen = false
            showCastOverlay = false
            endPromptDismissed = false
            controlsVisible = true
            awaitingCastRating = false
            currentRating = CastForegroundService.currentRating
            suggestions = CastForegroundService.suggestions
            positionMs = LocalCastServer.startPositionSec * 1000L
            durationMs = nextItem.durationMs.takeIf { it > 0L } ?: VideoStore.getDurationMs(this, nextMeta.relativePath)
            castRemotePaused = false
            castLastSavedPosMs = -1L
            castLastReportSeq = -1
            castLastTickWallMs = System.currentTimeMillis()
            castSeekIgnoreUntilMs = System.currentTimeMillis() + 2_200L
            castLastStateRev = CastForegroundService.stateRevision.get()
            return
        }

        // Only mark previous video watched/deleted if it wasn't awaiting an unsubmitted Cast rating
        if (!awaitingCastRating) {
            activeMeta?.let { prev ->
                val prevFile = File(prev.filePath)
                val effectiveRating = if (currentRating != VideoRating.NONE) currentRating else VideoRating.NEUTRAL
                if (!VideoStore.isWatched(this, prev.relativePath) && prevFile.exists()) {
                    VideoStore.markWatched(this, prevFile, prev.relativePath, prev.title, effectiveRating)
                } else {
                    VideoStore.setRating(this, prevFile, prev.relativePath, prev.title, effectiveRating, syncIfWatched = true)
                }
            }
        }
        awaitingCastRating = false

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
        showCastOverlay = false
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
        if (isInPictureInPictureMode) {
            showSleepDialog = false
            showCastOverlay = false
            pausedForSettings = false
        } else {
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
    tempHoldSpeed: Float?,
    tempHoldScrubbing: Boolean,
    sleepLabel: String?,
    sleepSelectedMinutes: Int,
    showSleepDialog: Boolean,
    showCastOverlay: Boolean,
    castActive: Boolean,
    castUrl: String?,
    castClientLabel: String,
    castRemotePaused: Boolean,
    awaitingCastRating: Boolean,
    showMarkWatchedConfirm: Boolean,
    controlsVisible: Boolean,
    isInPip: Boolean,
    showEndscreen: Boolean,
    endPromptDismissed: Boolean,
    watchedThresholdPercent: Int,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    holdFor2xEnabled: Boolean,
    autoplayDelaySeconds: Int,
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
    onStartTempSpeed: (Float) -> Unit,
    onUpdateHoldSpeed: (Float) -> Unit,
    onCommitHoldSpeed: (Float) -> Unit,
    onStopTempSpeed: () -> Unit,
    onBack: () -> Unit,
    onOpenCast: () -> Unit,
    onDismissCast: () -> Unit,
    onStopCast: () -> Unit,
    onCastCommand: (String) -> Unit,
    onOpenSystemCast: () -> Unit,
    onEnterPip: () -> Unit,
    onCycleSpeed: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectSkip: (Int) -> Unit,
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

    // Auto-hide controls after 3.5s while playing (stay visible when paused, scrubbing, or in settings/cast)
    LaunchedEffect(controlsVisible, isPlaying, isScrubbing, interactionNonce, showEndscreen, showSleepDialog, showCastOverlay) {
        if (controlsVisible && isPlaying && !isScrubbing && !showEndscreen && !showSleepDialog && !showCastOverlay) {
            delay(3500L)
            onSetControlsVisible(false)
        }
    }

    BackHandler(enabled = showSleepDialog || showCastOverlay) {
        if (showCastOverlay) onDismissCast() else onDismissSleepDialog()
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
            "${seekAccumulatedSec}s"
        } else {
            "+${seekAccumulatedSec}s"
        }
        seekFeedbackNonce++
    }

    val progressPct = if (durationMs > 0L) (positionMs.toDouble() / durationMs.toDouble()) * 100.0 else 0.0
    val showNetflixEndButton = !isInPip &&
        !showEndscreen &&
        !castActive &&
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
        // Detached while Wi-Fi casting so the phone acts as a pure remote control without decoding frames.
        if (player != null && !castActive) {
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
        if (meta?.isAudio == true && !isInPip && !showEndscreen && !castActive) {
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
                            .clip(RoundedCornerShape(16.dp))
                            .background(MinimalColors.SurfaceElevated)
                            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Headphones,
                            contentDescription = null,
                            tint = MinimalColors.TextSecondary,
                            modifier = Modifier.size(64.dp)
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
                            // Ignore drags starting near system gesture edges (status bar / notifications /
                            // Control Center pull-down at top, home/recents swipe-up at bottom, back at sides)
                            // so pulling down to check the time never changes brightness or volume.
                            val topEdgePx = maxOf(56.dp.toPx(), height * 0.12f)
                            val bottomEdgePx = maxOf(48.dp.toPx(), height * 0.10f)
                            val sideEdgePx = 28.dp.toPx()
                            val startedInVerticalEdge = downPos.y < topEdgePx || downPos.y > height - bottomEdgePx
                            val startedInSystemEdge = startedInVerticalEdge ||
                                downPos.x < sideEdgePx || downPos.x > width - sideEdgePx

                            var mode = GestureMode.NONE
                            var startedTempSpeed = false
                            var holdSwipedToSave = false
                            val holdSteps = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                            var holdAnchorX = downPos.x
                            var latestFingerX = downPos.x
                            var holdBaseIdx = if (isRightHalf) holdSteps.lastIndex else 0
                            var holdCurrentIdx = holdBaseIdx
                            var holdJob: Job? = null

                            if (!startedInSystemEdge && latestHold2x && latestIsPlaying && latestZoom <= 1.05f) {
                                val initialIdx = if (isRightHalf) holdSteps.lastIndex else 0
                                holdJob = scope.launch {
                                    delay(300L)
                                    if (mode == GestureMode.NONE) {
                                        mode = GestureMode.HOLD_SPEED
                                        startedTempSpeed = true
                                        holdAnchorX = latestFingerX
                                        holdBaseIdx = initialIdx
                                        holdCurrentIdx = initialIdx
                                        onStartTempSpeed(holdSteps[initialIdx])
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
                                        if (startedTempSpeed) {
                                            startedTempSpeed = false
                                            holdSwipedToSave = false
                                            onStopTempSpeed()
                                        }
                                        mode = GestureMode.PINCH
                                        val zoomFactor = event.calculateZoom()
                                        val panDelta = event.calculatePan()
                                        val newScale = (latestZoom * zoomFactor).coerceIn(1.0f, 10.0f)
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
                                    latestFingerX = change.position.x

                                    if (mode == GestureMode.HOLD_SPEED) {
                                        val dxHold = change.position.x - holdAnchorX
                                        val deadzonePx = (width * 0.09f).coerceIn(84f, 130f)
                                        val stepPx = (width * 0.075f).coerceIn(56f, 96f)
                                        if (!holdSwipedToSave) {
                                            if (abs(dxHold) >= deadzonePx) {
                                                val dir = if (dxHold > 0f) 1 else -1
                                                val nextIdx = (holdBaseIdx + dir).coerceIn(0, holdSteps.lastIndex)
                                                holdSwipedToSave = true
                                                holdAnchorX = change.position.x
                                                holdBaseIdx = nextIdx
                                                holdCurrentIdx = nextIdx
                                                onUpdateHoldSpeed(holdSteps[nextIdx])
                                            }
                                        } else {
                                            val shift = (dxHold / stepPx).toInt()
                                            val newIdx = (holdBaseIdx + shift).coerceIn(0, holdSteps.lastIndex)
                                            if (newIdx != holdCurrentIdx) {
                                                holdCurrentIdx = newIdx
                                                onUpdateHoldSpeed(holdSteps[newIdx])
                                            }
                                        }
                                        change.consume()
                                        continue
                                    }

                                    val dx = change.position.x - downPos.x
                                    val dy = change.position.y - downPos.y
                                    val dist = hypot(dx, dy)

                                    if (mode == GestureMode.NONE && dist > touchSlop) {
                                        holdJob?.cancel()
                                        mode = when {
                                            latestZoom > 1.05f && !latestIsAudio -> GestureMode.PAN
                                            !startedInSystemEdge && abs(dy) > abs(dx) * 1.1f -> {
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
                                if (startedTempSpeed) {
                                    if (holdSwipedToSave) {
                                        onCommitHoldSpeed(holdSteps[holdCurrentIdx])
                                    } else {
                                        onStopTempSpeed()
                                    }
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

                            if (mode != GestureMode.NONE || startedTempSpeed) {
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

        // 4. Temporary hold / scrub speed pill (hold right = 2x, hold left = 0.5x, slide left/right to scrub & save)
        val activeTempSpeed = tempHoldSpeed
        AnimatedVisibility(
            visible = activeTempSpeed != null && !isInPip && !showEndscreen,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                // only the top part of the cutout: a side notch in landscape would push the pill off-centre
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                .padding(top = 18.dp, start = 12.dp, end = 12.dp)
        ) {
            val spd = activeTempSpeed ?: 1.0f
            if (tempHoldScrubbing) {
                val steps = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xD60A0A0C))
                        .border(0.75.dp, Color(0x38FFFFFF), RoundedCornerShape(18.dp))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    steps.forEach { s ->
                        val active = abs(s - spd) < 0.01f
                        val lbl = if (s % 1f == 0f) "${s.toInt()}x" else "${s}x"
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) MinimalColors.PillActiveBg else Color.Transparent)
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = lbl,
                                color = if (active) MinimalColors.PillActiveFg else Color(0x99FFFFFF),
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            } else {
                val isFast = spd > 1.0f
                val lbl = if (spd % 1f == 0f) "${spd.toInt()}x" else "${spd}x"
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xC4000000))
                        .border(0.75.dp, Color(0x2EFFFFFF), RoundedCornerShape(18.dp))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = lbl,
                        color = MinimalColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Icon(
                        imageVector = if (isFast) Icons.Default.FastForward else Icons.Default.SlowMotionVideo,
                        contentDescription = null,
                        tint = MinimalColors.TextPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "wischen",
                        color = Color(0x99FFFFFF),
                        fontSize = 11.sp,
                    )
                }
            }
        }

        // 5. Double-Tap Seek Feedback Pill (Left or Right, pure vector icon)
        AnimatedVisibility(
            visible = seekFeedbackText != null && !isInPip && !showEndscreen,
            enter = fadeIn() + scaleIn(initialScale = 0.9f),
            exit = fadeOut() + scaleOut(targetScale = 0.9f),
            modifier = Modifier
                .align(if (seekFeedbackSide < 0) Alignment.CenterStart else Alignment.CenterEnd)
                .padding(horizontal = 54.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xAA000000))
                    .border(0.75.dp, Color(0x26FFFFFF), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Replay,
                    contentDescription = null,
                    tint = MinimalColors.TextPrimary,
                    modifier = Modifier
                        .size(17.dp)
                        .graphicsLayer { scaleX = if (seekFeedbackSide > 0) -1f else 1f }
                )
                Text(
                    text = seekFeedbackText ?: "",
                    color = MinimalColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 6. Minimalist Vertical Brightness Rail (Left) — respects camera cutout
        val showBrightnessBar = !isInPip && !showEndscreen && (controlsVisible || activeSwipeHud == "brightness")
        AnimatedVisibility(
            visible = showBrightnessBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .displayCutoutPadding()
                .padding(start = 10.dp)
        ) {
            VerticalMinimalRail(
                fraction = brightnessFraction,
                icon = Icons.Outlined.LightMode,
                isActivelyDragging = activeSwipeHud == "brightness",
                onValueChange = {
                    interactionNonce++
                    onSetBrightness(it)
                }
            )
        }

        // 7. Minimalist Vertical Volume Rail (Right) — respects camera cutout
        val showVolumeBar = !isInPip && !showEndscreen && (controlsVisible || activeSwipeHud == "volume")
        AnimatedVisibility(
            visible = showVolumeBar,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .displayCutoutPadding()
                .padding(end = 10.dp)
        ) {
            VerticalMinimalRail(
                fraction = volumeFraction,
                icon = if (volumeFraction <= 0.01f) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                isActivelyDragging = activeSwipeHud == "volume",
                onValueChange = {
                    interactionNonce++
                    onSetVolume(it)
                }
            )
        }

        // 8. Top Control Bar (calm monochrome)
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
                            colors = listOf(Color(0xCC000000), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Zurück",
                        tint = MinimalColors.TextPrimary
                    )
                }

                Text(
                    text = meta?.title ?: "",
                    color = MinimalColors.TextPrimary,
                    fontSize = 14.sp,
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
                            .background(Color(0x28FFFFFF))
                            .border(0.75.dp, Color(0x38FFFFFF), RoundedCornerShape(8.dp))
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
                            tint = MinimalColors.TextPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "${String.format("%.1f", zoomScale)}x",
                            color = MinimalColors.TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Status chips (only when something deviates from default)
                val speedLabel = if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
                if (speed != 1f || sleepLabel != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x24FFFFFF))
                            .clickable {
                                interactionNonce++
                                onOpenSleepTimer()
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (speed != 1f) Text(speedLabel, color = MinimalColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        if (sleepLabel != null) {
                            Icon(Icons.Default.Bedtime, contentDescription = "Sleep-Timer", tint = MinimalColors.TextPrimary, modifier = Modifier.size(14.dp))
                            Text(sleepLabel, color = MinimalColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                IconButton(onClick = {
                    interactionNonce++
                    onOpenCast()
                }) {
                    Icon(
                        imageVector = if (castActive) Icons.Default.CastConnected else Icons.Default.Cast,
                        contentDescription = "Auf anderes Gerät streamen",
                        tint = if (castActive) Color(0xFF4ADE80) else Color(0xCCFFFFFF),
                        modifier = Modifier.size(20.dp)
                    )
                }

                if (meta?.isAudio != true && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    IconButton(onClick = onEnterPip) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = "Pop-up-Fenster",
                            tint = Color(0xCCFFFFFF),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(onClick = {
                    interactionNonce++
                    onOpenSleepTimer()
                }) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Wiedergabe-Einstellungen",
                        tint = MinimalColors.TextPrimary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }

        // 9. Clean Center Playback Controls (compact Skip Back, Play/Pause, Skip Forward)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(26.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Compact Skip-Back Button
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x52000000))
                        .border(0.75.dp, Color(0x22FFFFFF), CircleShape)
                        .clickable {
                            interactionNonce++
                            onSeekRelative(-skipBackSeconds * 1000L)
                            triggerSeekFeedback(-1, -skipBackSeconds)
                        }
                        .padding(horizontal = 13.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = "${skipBackSeconds}s zurück",
                        tint = MinimalColors.TextPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "${skipBackSeconds}s",
                        color = Color(0xCCFFFFFF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                // Play / Pause Button
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Color(0x6B000000))
                        .border(0.75.dp, Color(0x30FFFFFF), CircleShape)
                        .clickable {
                            interactionNonce++
                            onTogglePlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Abspielen",
                        tint = MinimalColors.TextPrimary,
                        modifier = Modifier.size(34.dp)
                    )
                }

                // Compact Skip-Forward Button
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x52000000))
                        .border(0.75.dp, Color(0x22FFFFFF), CircleShape)
                        .clickable {
                            interactionNonce++
                            onSeekRelative(skipForwardSeconds * 1000L)
                            triggerSeekFeedback(1, skipForwardSeconds)
                        }
                        .padding(horizontal = 13.dp, vertical = 9.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = "${skipForwardSeconds}s vor",
                        tint = MinimalColors.TextPrimary,
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer { scaleX = -1f }
                    )
                    Text(
                        text = "${skipForwardSeconds}s",
                        color = Color(0xCCFFFFFF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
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
                    .background(Color(0xAA000000))
                    .border(0.75.dp, Color(0x30FFFFFF), RoundedCornerShape(16.dp))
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
                    tint = MinimalColors.TextPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${String.format("%.1f", zoomScale)}x · Reset",
                    color = MinimalColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 11. Minimalist End-Button near the end (e.g. >= 90% / 95%)
        AnimatedVisibility(
            visible = showNetflixEndButton,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(
                    end = 18.dp,
                    bottom = if (controlsVisible) 102.dp else 24.dp
                )
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MinimalColors.PillActiveBg)
                    .padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clickable(onClick = onEndButtonMarkWatched)
                        .padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MinimalColors.PillActiveFg,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Als geschaut markieren",
                        color = MinimalColors.PillActiveFg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                IconButton(
                    onClick = onDismissEndPrompt,
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Ausblenden",
                        tint = Color(0xFF52525B),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // 12. Bottom Control Bar (Time + Clean Seekbar; rating lives cleanly in Feed & Endscreen)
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
                            colors = listOf(Color.Transparent, Color(0xD6000000))
                        )
                    )
                    .navigationBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                val displayPos = if (isScrubbing) scrubPositionMs else positionMs
                if (!isScrubbing) Text(
                    text = "${VideoStore.formatDuration(displayPos).ifEmpty { "0:00" }} / ${VideoStore.formatDuration(durationMs).ifEmpty { "0:00" }}",
                    color = Color(0xDDFFFFFF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal
                )

                val safeDuration = durationMs.coerceAtLeast(1L)
                val sliderVal = (if (isScrubbing) scrubPositionMs else positionMs)
                    .coerceIn(0L, safeDuration)
                    .toFloat() / safeDuration.toFloat()

                if (isScrubbing) {
                    ScrubPreview(filePath = meta?.filePath, positionMs = scrubPositionMs, fraction = sliderVal)
                }

                ThinSeekBar(
                    fraction = sliderVal,
                    scrubbing = isScrubbing,
                    onScrub = { fraction ->
                        isScrubbing = true
                        scrubPositionMs = (fraction * safeDuration).toLong()
                        interactionNonce++
                    },
                    onScrubEnd = {
                        onSeekTo(scrubPositionMs)
                        isScrubbing = false
                        interactionNonce++
                    },
                )
            }
        }

        // 12b. Cast Remote Control Panel (phone acts as remote controller while streaming)
        if (castActive && !isInPip && !showEndscreen && meta != null) {
            CastRemotePanel(
                meta = meta,
                clientLabel = castClientLabel,
                remotePaused = castRemotePaused,
                positionMs = positionMs,
                durationMs = durationMs,
                speed = speed,
                currentRating = currentRating,
                skipBackSeconds = skipBackSeconds,
                skipForwardSeconds = skipForwardSeconds,
                onBack = onBack,
                onOpenQr = onOpenCast,
                onOpenSettings = onOpenSleepTimer,
                onStopCast = onStopCast,
                onTogglePlayPause = onTogglePlayPause,
                onSeekTo = onSeekTo,
                onSeekRelative = onSeekRelative,
                onSelectSpeed = onSelectSpeed,
                onSelectRating = onSelectRating,
                onRequestMarkWatched = onRequestMarkWatched,
            )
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
                    awaitingRating = awaitingCastRating,
                    isCastMode = castActive,
                    autoplayDelaySeconds = autoplayDelaySeconds,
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

        // 14. Playback settings overlay (spacious 2-column in landscape, stacked card in portrait)
        AnimatedVisibility(
            visible = showSleepDialog && !isInPip && !showEndscreen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            PlaybackSettingsOverlay(
                speed = speed,
                sleepLabel = sleepLabel,
                sleepSelectedMinutes = sleepSelectedMinutes,
                skipBackSeconds = skipBackSeconds,
                skipForwardSeconds = skipForwardSeconds,
                onSelectSpeed = onSelectSpeed,
                onSelectSleepMinutes = onSelectSleepMinutes,
                onSelectSkip = onSelectSkip,
                onDismiss = onDismissSleepDialog,
            )
        }

        // 14b. Wi-Fi Cast / Stream overlay
        AnimatedVisibility(
            visible = showCastOverlay && !isInPip && !showEndscreen,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            CastOverlay(
                title = meta?.title ?: "",
                castUrl = castUrl,
                clientLabel = castClientLabel,
                onCopyUrl = { url ->
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("OfflineMedia Stream", url))
                    Toast.makeText(context, "Link kopiert", Toast.LENGTH_SHORT).show()
                },
                onShareUrl = { url ->
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, meta?.title ?: "OfflineMedia Stream")
                        putExtra(Intent.EXTRA_TEXT, url)
                    }
                    context.startActivity(Intent.createChooser(share, "Stream-Link teilen"))
                },
                onCastCommand = onCastCommand,
                onOpenSystemCast = onOpenSystemCast,
                onStop = onStopCast,
                onDismiss = onDismissCast,
            )
        }

        // 15. Mark-Watched Safety Confirmation Dialog (if enabled in settings)
        if (showMarkWatchedConfirm && meta != null) {
            val delayHours = VideoStore.getDeleteDelayHours(context)
            val detail = when (delayHours) {
                0 -> "Die Datei wird sofort vom Gerät gelöscht."
                -1 -> "Das Video wird in „Geschaut“ verschoben und bleibt gespeichert."
                else -> "Das Video wandert in „Geschaut“ und wird nach ${VideoStore.formatDeleteDelayPhrase(delayHours)} automatisch gelöscht."
            }
            AlertDialog(
                onDismissRequest = onDismissMarkWatchedConfirm,
                containerColor = MinimalColors.SurfaceElevated,
                titleContentColor = MinimalColors.TextPrimary,
                textContentColor = MinimalColors.TextSecondary,
                title = { Text("Als geschaut markieren?", fontWeight = FontWeight.SemiBold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(meta.title, color = MinimalColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(detail, color = MinimalColors.TextSecondary, fontSize = 13.sp)
                    }
                },
                dismissButton = {
                    TextButton(onClick = onDismissMarkWatchedConfirm) {
                        Text("Abbrechen", color = MinimalColors.TextSecondary)
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onConfirmMarkWatched,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MinimalColors.PillActiveBg,
                            contentColor = MinimalColors.PillActiveFg
                        )
                    ) {
                        Text("Als geschaut markieren", fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    }
}

/**
 * Calm, spacious playback settings overlay.
 * Uses a wide 2-column card in landscape and a clean single-column card in portrait
 * so every option fits clearly without clipping.
 */
@Composable
private fun PlaybackSettingsOverlay(
    speed: Float,
    sleepLabel: String?,
    sleepSelectedMinutes: Int,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    onSelectSpeed: (Float) -> Unit,
    onSelectSleepMinutes: (Int) -> Unit,
    onSelectSkip: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val speeds = remember { listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f) }
    val sleeps = remember {
        listOf(
            0 to "Aus",
            15 to "15 Min",
            30 to "30 Min",
            45 to "45 Min",
            60 to "60 Min",
            -1 to "Folgenende",
        )
    }
    val skips = remember { listOf(5, 10, 15, 30) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        val isLandscape = maxWidth > maxHeight

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = if (isLandscape) 640.dp else 420.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MinimalColors.SurfaceElevated)
                .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(18.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Wiedergabe",
                    color = MinimalColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MinimalColors.Surface)
                        .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "Pausiert",
                        color = MinimalColors.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MinimalColors.PillActiveBg)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Fertig",
                        color = MinimalColors.PillActiveFg,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(MinimalColors.Hairline)
            )

            @Composable
            fun SpeedSection() {
                SettingsSectionBlock(
                    title = "Geschwindigkeit",
                    badge = if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x",
                ) {
                    SettingsOptionGrid(
                        options = speeds.map { v ->
                            (if (v % 1f == 0f) "${v.toInt()}x" else "${v}x") to (v == speed)
                        },
                        columns = 4,
                        onSelect = { onSelectSpeed(speeds[it]) },
                    )
                }
            }

            @Composable
            fun SleepSection() {
                val badge = when {
                    sleepLabel == null -> null
                    sleepLabel == "Ende" -> "Folgenende"
                    else -> "Noch $sleepLabel"
                }
                SettingsSectionBlock(
                    title = "Sleep-Timer",
                    badge = badge,
                ) {
                    SettingsOptionGrid(
                        options = sleeps.map { (mins, label) ->
                            val selected = when {
                                mins == 0 -> sleepLabel == null
                                mins < 0 -> sleepLabel == "Ende"
                                else -> sleepLabel != null && sleepSelectedMinutes == mins
                            }
                            label to selected
                        },
                        columns = 3,
                        onSelect = { onSelectSleepMinutes(sleeps[it].first) },
                    )
                }
            }

            @Composable
            fun SkipBackSection() {
                SettingsSectionBlock(title = "Zurückspringen") {
                    SettingsOptionGrid(
                        options = skips.map { "${it}s" to (it == skipBackSeconds) },
                        columns = 4,
                        onSelect = { onSelectSkip(-skips[it]) },
                    )
                }
            }

            @Composable
            fun SkipForwardSection() {
                SettingsSectionBlock(title = "Vorspringen") {
                    SettingsOptionGrid(
                        options = skips.map { "${it}s" to (it == skipForwardSeconds) },
                        columns = 4,
                        onSelect = { onSelectSkip(skips[it]) },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (isLandscape) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            SpeedSection()
                            SkipBackSection()
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            SleepSection()
                            SkipForwardSection()
                        }
                    }
                } else {
                    SpeedSection()
                    SleepSection()
                    SkipBackSection()
                    SkipForwardSection()
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionBlock(
    title: String,
    badge: String? = null,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                color = MinimalColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            if (badge != null) {
                Text(
                    text = badge,
                    color = MinimalColors.TextMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        content()
    }
}

@Composable
private fun SettingsOptionGrid(
    options: List<Pair<String, Boolean>>,
    columns: Int,
    onSelect: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(columns).forEachIndexed { rowIdx, rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                rowItems.forEachIndexed { colIdx, (label, selected) ->
                    val index = rowIdx * columns + colIdx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) MinimalColors.PillActiveBg else MinimalColors.Surface)
                            .border(
                                width = 0.75.dp,
                                color = if (selected) MinimalColors.PillActiveBg else MinimalColors.Hairline,
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { onSelect(index) }
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (selected) MinimalColors.PillActiveFg else MinimalColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CastRemotePanel(
    meta: ActiveMediaMeta,
    clientLabel: String,
    remotePaused: Boolean,
    positionMs: Long,
    durationMs: Long,
    speed: Float,
    currentRating: VideoRating,
    skipBackSeconds: Int,
    skipForwardSeconds: Int,
    onBack: () -> Unit,
    onOpenQr: () -> Unit,
    onOpenSettings: () -> Unit,
    onStopCast: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekRelative: (Long) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectRating: (VideoRating) -> Unit,
    onRequestMarkWatched: () -> Unit,
) {
    val context = LocalContext.current
    val connected = clientLabel.isNotBlank()
    val thumbFile = remember(meta.thumbnailPath) {
        meta.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
    }
    var isScrubbing by remember(meta.relativePath) { mutableStateOf(false) }
    var scrubPosMs by remember(meta.relativePath) { mutableLongStateOf(0L) }
    val safeDuration = durationMs.coerceAtLeast(1L)
    val shownPosMs = if (isScrubbing) scrubPosMs else positionMs.coerceIn(0L, safeDuration)
    val sliderFraction = (shownPosMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val speedChoices = remember { listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MinimalColors.Bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding(),
    ) {
        val isLandscape = maxWidth > maxHeight

        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: Back · Cast status · QR · Settings · Stop
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Zurück",
                        tint = MinimalColors.TextPrimary,
                        modifier = Modifier.size(21.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(99.dp))
                        .background(if (connected) Color(0x204ADE80) else MinimalColors.Surface)
                        .border(
                            0.75.dp,
                            if (connected) Color(0x554ADE80) else MinimalColors.Hairline,
                            RoundedCornerShape(99.dp),
                        )
                        .clickable(onClick = onOpenQr)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (connected) Icons.Default.CastConnected else Icons.Default.Cast,
                        contentDescription = null,
                        tint = if (connected) Color(0xFF4ADE80) else MinimalColors.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (connected) "Streamt auf $clientLabel" else "Warte auf Gerät …",
                        color = if (connected) Color(0xFF86EFAC) else MinimalColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(onClick = onOpenQr, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = "QR-Code & Link",
                        tint = MinimalColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Einstellungen",
                        tint = MinimalColors.TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x1AE53935))
                        .border(0.75.dp, Color(0x4DE53935), RoundedCornerShape(8.dp))
                        .clickable(onClick = onStopCast)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Beenden",
                        color = MinimalColors.ProgressRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(MinimalColors.Hairline),
            )

            @Composable
            fun MediaInfoBlock(modifier: Modifier = Modifier) {
                Column(
                    modifier = modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = if (meta.isAudio) 190.dp else 320.dp)
                            .aspectRatio(if (meta.isAudio) 1f else 16f / 9f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MinimalColors.Surface)
                            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumbFile != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(thumbFile)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = meta.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = if (meta.isAudio) Icons.Default.Headphones else Icons.Default.CastConnected,
                                contentDescription = null,
                                tint = MinimalColors.TextSecondary,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = meta.title,
                            color = MinimalColors.TextPrimary,
                            fontSize = if (isLandscape) 15.sp else 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (meta.folder.isNotBlank()) {
                            Text(
                                text = meta.folder,
                                color = MinimalColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            @Composable
            fun RemoteControlsBlock(modifier: Modifier = Modifier) {
                Column(
                    modifier = modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isLandscape) 14.dp else 18.dp),
                ) {
                    // Timeline
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ThinSeekBar(
                            fraction = sliderFraction,
                            scrubbing = isScrubbing,
                            onScrub = { frac ->
                                isScrubbing = true
                                scrubPosMs = (frac * safeDuration).toLong()
                            },
                            onScrubEnd = {
                                isScrubbing = false
                                onSeekTo(scrubPosMs)
                            },
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = VideoStore.formatDuration(shownPosMs).ifEmpty { "0:00" },
                                color = MinimalColors.TextSecondary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = VideoStore.formatDuration(durationMs).ifEmpty { "–:––" },
                                color = MinimalColors.TextSecondary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }

                    // Transport buttons: Skip Back · Play/Pause · Skip Forward
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(MinimalColors.Surface)
                                .border(0.75.dp, MinimalColors.Hairline, CircleShape)
                                .clickable { onSeekRelative(-skipBackSeconds * 1000L) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Replay,
                                    contentDescription = "$skipBackSeconds Sekunden zurück",
                                    tint = MinimalColors.TextPrimary,
                                    modifier = Modifier.size(21.dp),
                                )
                                Text(
                                    text = "-${skipBackSeconds}s",
                                    color = MinimalColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MinimalColors.PillActiveBg)
                                .clickable(onClick = onTogglePlayPause),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (remotePaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = if (remotePaused) "Abspielen" else "Pause",
                                tint = MinimalColors.PillActiveFg,
                                modifier = Modifier.size(34.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(MinimalColors.Surface)
                                .border(0.75.dp, MinimalColors.Hairline, CircleShape)
                                .clickable { onSeekRelative(skipForwardSeconds * 1000L) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.FastForward,
                                    contentDescription = "$skipForwardSeconds Sekunden vor",
                                    tint = MinimalColors.TextPrimary,
                                    modifier = Modifier.size(21.dp),
                                )
                                Text(
                                    text = "+${skipForwardSeconds}s",
                                    color = MinimalColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    // Speed selector strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        speedChoices.forEach { spd ->
                            val selected = kotlin.math.abs(speed - spd) < 0.03f
                            val label = if (spd % 1f == 0f) "${spd.toInt()}x" else "${spd}x"
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(if (selected) MinimalColors.PillActiveBg else MinimalColors.Surface)
                                    .border(
                                        0.75.dp,
                                        if (selected) MinimalColors.PillActiveBg else MinimalColors.Hairline,
                                        RoundedCornerShape(9.dp),
                                    )
                                    .clickable { onSelectSpeed(spd) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) MinimalColors.PillActiveFg else MinimalColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }

                    // Rating selector right above "Als geschaut markieren"
                    ExpandedRatingSegmentedControl(
                        selectedRating = currentRating,
                        onSelect = onSelectRating,
                        allowUnselected = true,
                    )

                    // Bottom action: Mark Watched (-> Endscreen + Next Videos) & optional QR shortcut
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!connected) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(MinimalColors.PillActiveBg)
                                    .clickable(onClick = onOpenQr),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QrCode2,
                                        contentDescription = null,
                                        tint = MinimalColors.PillActiveFg,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = "QR-Code & Link",
                                        color = MinimalColors.PillActiveFg,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MinimalColors.Surface)
                                .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(11.dp))
                                .clickable(onClick = onRequestMarkWatched),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MinimalColors.TextPrimary,
                                    modifier = Modifier.size(17.dp),
                                )
                                Text(
                                    text = if (meta.isAudio) "Als gehört markieren" else "Als geschaut markieren",
                                    color = MinimalColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                ) {
                    MediaInfoBlock(modifier = Modifier.weight(0.95f))
                    RemoteControlsBlock(modifier = Modifier.weight(1.15f))
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    MediaInfoBlock(modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(16.dp))
                    RemoteControlsBlock(modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp))
                }
            }
        }
    }
}

@Composable
private fun CastOverlay(
    title: String,
    castUrl: String?,
    clientLabel: String,
    onCopyUrl: (String) -> Unit,
    onShareUrl: (String) -> Unit,
    onCastCommand: (String) -> Unit,
    onOpenSystemCast: () -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
) {
    val qrBitmap = remember(castUrl) {
        castUrl?.let { LocalCastServer.generateQrBitmap(it, 480)?.asImageBitmap() }
    }
    val connected = clientLabel.isNotBlank()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB3000000))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .displayCutoutPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        val isLandscape = maxWidth > maxHeight

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = if (isLandscape) 640.dp else 420.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MinimalColors.SurfaceElevated)
                .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(18.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
        ) {
            // Header (single-row in landscape, 2-line title+status in portrait so actions never wrap)
            val statusText = if (connected) "Verbunden · $clientLabel" else "Im WLAN bereit"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (connected) Icons.Default.CastConnected else Icons.Default.Cast,
                    contentDescription = null,
                    tint = if (connected) Color(0xFF4ADE80) else MinimalColors.TextPrimary,
                    modifier = Modifier.size(19.dp),
                )

                if (isLandscape) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Auf Gerät streamen",
                            color = MinimalColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (connected) Color(0x264ADE80) else MinimalColors.Surface)
                                .border(0.75.dp, if (connected) Color(0x554ADE80) else MinimalColors.Hairline, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = statusText,
                                color = if (connected) Color(0xFF86EFAC) else MinimalColors.TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Auf Gerät streamen",
                            color = MinimalColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (connected) Color(0xFF4ADE80) else MinimalColors.TextSecondary)
                            )
                            Text(
                                text = statusText,
                                color = if (connected) Color(0xFF86EFAC) else MinimalColors.TextSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0x1AE53935))
                            .border(0.75.dp, Color(0x4DE53935), RoundedCornerShape(8.dp))
                            .clickable(onClick = onStop)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Beenden",
                            color = MinimalColors.ProgressRed,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Ausblenden",
                            tint = MinimalColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.75.dp)
                    .background(MinimalColors.Hairline)
            )

            @Composable
            fun QrBlock(sizeDp: androidx.compose.ui.unit.Dp) {
                Box(
                    modifier = Modifier
                        .size(sizeDp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap,
                            contentDescription = "QR-Code für Stream",
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = "Kein WLAN",
                            color = Color.Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            @Composable
            fun ControlsBlock(modifier: Modifier = Modifier) {
                Column(
                    modifier = modifier,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (title.isNotBlank()) {
                        Text(
                            text = title,
                            color = MinimalColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = if (isLandscape) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (castUrl != null) {
                        Text(
                            text = "QR-Code mit Handy/iPad scannen oder Adresse am Laptop im Browser öffnen:",
                            color = MinimalColors.TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MinimalColors.Surface)
                                .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(10.dp))
                                .clickable { onCopyUrl(castUrl) }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = castUrl,
                                color = MinimalColors.TextPrimary,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Kopieren",
                                tint = MinimalColors.TextSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(MinimalColors.Surface)
                                    .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(9.dp))
                                    .clickable { onShareUrl(castUrl) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Default.Share, null, tint = MinimalColors.TextPrimary, modifier = Modifier.size(15.dp))
                                    Text("Teilen", color = MinimalColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(MinimalColors.Surface)
                                    .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(9.dp))
                                    .clickable(onClick = onOpenSystemCast),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Default.Tv, null, tint = MinimalColors.TextPrimary, modifier = Modifier.size(15.dp))
                                    Text("TV / Display", color = MinimalColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }

                        val castCtx = LocalContext.current
                        var batteryOptIgnored by remember {
                            mutableStateOf(CastForegroundService.isIgnoringBatteryOptimizations(castCtx))
                        }
                        if (!batteryOptIgnored) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(MinimalColors.Surface)
                                    .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(9.dp))
                                    .clickable {
                                        CastForegroundService.openBatteryOptimizationSettings(castCtx)
                                        batteryOptIgnored = CastForegroundService.isIgnoringBatteryOptimizations(castCtx)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = "Tipp für Hintergrund-Stream: Akku-Beschränkung für OfflineMedia deaktivieren",
                                    color = MinimalColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Bitte verbinde das Handy mit dem WLAN, damit andere Geräte den Stream öffnen können.",
                            color = MinimalColors.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (isLandscape) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        QrBlock(sizeDp = 152.dp)
                        ControlsBlock(modifier = Modifier.weight(1f))
                    }
                } else {
                    QrBlock(sizeDp = 180.dp)
                    ControlsBlock(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/**
 * Ultra-slim, low-stimulation vertical rail for Brightness & Volume.
 * Visually just a delicate 3.5dp frosted bar + clean vector icon,
 * while offering a comfortable 40dp touch drag area.
 */
@Composable
private fun VerticalMinimalRail(
    fraction: Float,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isActivelyDragging: Boolean,
    onValueChange: (Float) -> Unit,
) {
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var draggingRail by remember { mutableStateOf(false) }
    val latestFraction by rememberUpdatedState(fraction)
    val showDetail = isActivelyDragging || draggingRail

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .width(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (showDetail) Color(0x52000000) else Color.Transparent)
            .padding(vertical = 10.dp)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { draggingRail = true },
                    onDragEnd = { draggingRail = false },
                    onDragCancel = { draggingRail = false },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        val h = trackHeightPx.coerceAtLeast(80f)
                        onValueChange((latestFraction - dragAmount / h).coerceIn(0f, 1f))
                    }
                )
            }
    ) {
        if (showDetail) {
            Text(
                text = "${(fraction * 100).roundToInt()}",
                color = Color(0xCCFFFFFF),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Box(
            modifier = Modifier
                .width(if (showDetail) 4.dp else 3.dp)
                .heightIn(min = 104.dp, max = 160.dp)
                .fillMaxHeight(0.34f)
                .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0x2EFFFFFF)),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fraction.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xE6FFFFFF))
            )
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (showDetail) MinimalColors.TextPrimary else Color(0xAAFFFFFF),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun EndscreenOverlay(
    meta: ActiveMediaMeta,
    currentRating: VideoRating,
    awaitingRating: Boolean = false,
    isCastMode: Boolean = false,
    autoplayDelaySeconds: Int = 0,
    suggestions: List<VideoItem>,
    canReplay: Boolean,
    isYouTubeVideo: Boolean,
    onSelectRating: (VideoRating) -> Unit,
    onReplay: () -> Unit,
    onPlaySuggestion: (VideoItem) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var ratingCardDismissed by remember(meta.relativePath) {
        mutableStateOf(isCastMode && !awaitingRating && currentRating != VideoRating.NONE)
    }
    var autoplayCancelled by remember(meta.relativePath) { mutableStateOf(false) }
    val autoplayTarget = suggestions.firstOrNull()
    val autoplayActive = autoplayDelaySeconds > 0 && autoplayTarget != null && !awaitingRating && !autoplayCancelled
    val totalAutoplayMs = (autoplayDelaySeconds * 1000L).coerceAtLeast(1000L)
    var remainingAutoplayMs by remember(meta.relativePath, autoplayDelaySeconds) { mutableLongStateOf(totalAutoplayMs) }

    LaunchedEffect(autoplayActive, autoplayTarget?.relativePath, autoplayDelaySeconds) {
        if (!autoplayActive || autoplayTarget == null) return@LaunchedEffect
        remainingAutoplayMs = totalAutoplayMs
        val startMs = System.currentTimeMillis()
        while (true) {
            val left = (totalAutoplayMs - (System.currentTimeMillis() - startMs)).coerceAtLeast(0L)
            remainingAutoplayMs = left
            if (left <= 0L) {
                onPlaySuggestion(autoplayTarget)
                break
            }
            delay(100L)
        }
    }

    // If rated from the streaming device (or anywhere else) while Endscreen is open, dismiss the rating card smoothly
    var wasAwaiting by remember(meta.relativePath) { mutableStateOf(awaitingRating) }
    var lastObservedRating by remember(meta.relativePath) { mutableStateOf(currentRating) }
    LaunchedEffect(awaitingRating, currentRating) {
        val ratedNow = (wasAwaiting && !awaitingRating) ||
            (currentRating != VideoRating.NONE && currentRating != lastObservedRating)
        if (ratedNow && !ratingCardDismissed) {
            delay(220L)
            ratingCardDismissed = true
        }
        wasAwaiting = awaitingRating
        lastObservedRating = currentRating
    }

    val endCtx = LocalContext.current
    var keptOnEnd by remember(meta.relativePath) { mutableStateOf(VideoStore.isKept(endCtx, meta.relativePath)) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF20A0A0C))
            .statusBarsPadding()
            .displayCutoutPadding()
            .navigationBarsPadding()
    ) {
        val isLandscape = maxWidth > maxHeight

        @Composable
        fun StatusPill() {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (awaitingRating) Color(0x26F0A020) else MinimalColors.SurfaceElevated)
                    .border(
                        0.75.dp,
                        if (awaitingRating) Color(0x66F0A020) else MinimalColors.Hairline,
                        RoundedCornerShape(7.dp),
                    )
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (!awaitingRating) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = MinimalColors.TextPrimary,
                        modifier = Modifier.size(13.dp)
                    )
                }
                val pillLabel = when {
                    awaitingRating -> "Bitte bewerten"
                    currentRating != VideoRating.NONE -> {
                        val base = if (meta.isAudio) "Gehört" else "Geschaut"
                        "$base · ${currentRating.label}"
                    }
                    meta.isAudio -> "Gehört"
                    else -> "Geschaut"
                }
                Text(
                    text = pillLabel,
                    color = if (awaitingRating) Color(0xFFF6C26B) else MinimalColors.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        @Composable
        fun KeepButton(modifier: Modifier = Modifier) {
            OutlinedButton(
                onClick = {
                    keptOnEnd = VideoStore.toggleKept(endCtx, meta.relativePath, File(meta.filePath))
                    Toast.makeText(
                        endCtx,
                        if (keptOnEnd) "Dauerhaft behalten (nie löschen)" else "Behalten aufgehoben",
                        Toast.LENGTH_SHORT,
                    ).show()
                },
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = modifier.height(38.dp),
            ) {
                Icon(
                    imageVector = if (keptOnEnd) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = "Behalten",
                    tint = MinimalColors.TextPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (keptOnEnd) "Behalten ✓" else "Behalten",
                    color = MinimalColors.TextPrimary,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        @Composable
        fun ReplayButton(modifier: Modifier = Modifier) {
            OutlinedButton(
                onClick = {
                    autoplayCancelled = true
                    onReplay()
                },
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = modifier.height(38.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Replay,
                    contentDescription = "Nochmal",
                    tint = MinimalColors.TextPrimary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Nochmal",
                    color = MinimalColors.TextPrimary,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = if (isLandscape) 16.dp else 18.dp,
                    bottom = 20.dp
                ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top bar: responsive layout (single row in landscape, clean stacked header in portrait)
            if (isLandscape) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill()
                    Text(
                        text = meta.title,
                        color = MinimalColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (canReplay) {
                        KeepButton()
                        ReplayButton()
                    }
                    IconButton(onClick = { autoplayCancelled = true; onClose() }, modifier = Modifier.size(38.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Schließen",
                            tint = MinimalColors.TextSecondary
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusPill()
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { autoplayCancelled = true; onClose() }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Schließen",
                                tint = MinimalColors.TextSecondary
                            )
                        }
                    }
                    Text(
                        text = meta.title,
                        color = MinimalColors.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        lineHeight = 20.sp,
                    )
                    if (canReplay) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            KeepButton(Modifier.weight(1f))
                            ReplayButton(Modifier.weight(1f))
                        }
                    }
                }
            }

            // Optional Autoplay countdown bar
            AnimatedVisibility(
                visible = autoplayActive && autoplayTarget != null,
                enter = fadeIn(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                if (autoplayTarget != null) {
                    val secsLeft = ((remainingAutoplayMs + 999L) / 1000L).coerceAtLeast(1L)
                    val progress = (remainingAutoplayMs.toFloat() / totalAutoplayMs.toFloat()).coerceIn(0f, 1f)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MinimalColors.SurfaceElevated)
                            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(12.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Nächstes Video in $secsLeft s",
                                    color = MinimalColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = autoplayTarget.title,
                                    color = MinimalColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = { autoplayCancelled = true },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "Abbrechen",
                                    color = MinimalColors.TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color(0x24FFFFFF))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(3.dp)
                                    .background(MinimalColors.TextPrimary)
                            )
                        }
                    }
                }
            }

            // Clean Monochrome 3-Stage Rating Card: smoothly disappears once rated so "Als Nächstes" has full focus
            AnimatedVisibility(
                visible = !ratingCardDismissed,
                enter = fadeIn(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MinimalColors.SurfaceElevated)
                        .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(12.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Bewertung",
                        color = MinimalColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )

                    ExpandedRatingSegmentedControl(
                        selectedRating = currentRating,
                        allowUnselected = awaitingRating,
                        onSelect = { chosen ->
                            onSelectRating(chosen)
                            scope.launch {
                                delay(220L)
                                ratingCardDismissed = true
                            }
                        }
                    )

                    val syncNote = if (awaitingRating) {
                        "Erst nach deiner Bewertung wird das Video als geschaut markiert & gelöscht."
                    } else if (isYouTubeVideo) {
                        when (currentRating) {
                            VideoRating.LIKE -> "YouTube-Sync: Geschaut, aus Später ansehen entfernen, Like"
                            VideoRating.DISLIKE -> "YouTube-Sync: Geschaut, aus Später ansehen entfernen, Dislike"
                            else -> "YouTube-Sync: Geschaut, aus Später ansehen entfernen"
                        }
                    } else {
                        "Gespeichert: ${currentRating.label}"
                    }
                    Text(
                        text = syncNote,
                        color = MinimalColors.TextMuted,
                        fontSize = 11.sp
                    )
                }
            }

            // "Als Nächstes" Suggestions
            if (suggestions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Als Nächstes",
                        color = MinimalColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )

                    if (isLandscape) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            suggestions.chunked(3).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowItems.forEach { item ->
                                        SuggestionTileCard(
                                            item = item,
                                            modifier = Modifier.weight(1f),
                                            onClick = { onPlaySuggestion(item) }
                                        )
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MinimalColors.PillActiveBg,
                            contentColor = MinimalColors.PillActiveFg
                        )
                    ) {
                        Text("Zurück zur Übersicht", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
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
            .background(MinimalColors.Surface)
            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MinimalColors.Bg)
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
                        tint = MinimalColors.TextSecondary,
                        modifier = Modifier.size(26.dp)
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
                        .background(Color(0xBF000000))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(dur, color = MinimalColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Column(modifier = Modifier.padding(8.dp)) {
            Text(
                text = item.title,
                color = MinimalColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = item.folder,
                color = MinimalColors.TextMuted,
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
            .background(MinimalColors.Surface)
            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(6.dp))
                .background(MinimalColors.Bg)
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
                        tint = MinimalColors.TextSecondary,
                        modifier = Modifier.size(24.dp)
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
                        .background(Color(0xBF000000))
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(dur, color = MinimalColors.TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                color = MinimalColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = item.folder,
                color = MinimalColors.TextMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


/** Slim YouTube-style seek bar: 3dp track, grows while dragging; tap or drag anywhere to scrub. */
@Composable
fun ThinSeekBar(
    fraction: Float,
    scrubbing: Boolean,
    onScrub: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    color: Color = MinimalColors.ProgressRed,
) {
    val track by animateDpAsState(if (scrubbing) 5.dp else 3.dp, label = "track")
    val thumb by animateDpAsState(if (scrubbing) 14.dp else 10.dp, label = "thumb")
    val scrub by rememberUpdatedState(onScrub)
    val end by rememberUpdatedState(onScrubEnd)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    // Don't seek on touch-down: a swipe up from the bottom edge (Android's
                    // "go home" gesture) would otherwise jump to where the finger landed.
                    // Only a horizontal drag or a short tap seeks.
                    val down = awaitFirstDown()
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (drag != null) {
                        scrub((drag.position.x / size.width).coerceIn(0f, 1f))
                        horizontalDrag(drag.id) { change ->
                            change.consume()
                            scrub((change.position.x / size.width).coerceIn(0f, 1f))
                        }
                        end()
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        val isTap = up != null && !up.isConsumed &&
                            (up.position - down.position).getDistance() < viewConfiguration.touchSlop &&
                            up.uptimeMillis - down.uptimeMillis < 400
                        if (isTap) {
                            scrub((down.position.x / size.width).coerceIn(0f, 1f))
                            end()
                        }
                    }
                }
            }
    ) {
        val cy = size.height / 2
        val h = track.toPx()
        val r = CornerRadius(h / 2)
        drawRoundRect(Color(0x38FFFFFF), Offset(0f, cy - h / 2), Size(size.width, h), r)
        drawRoundRect(color, Offset(0f, cy - h / 2), Size(size.width * fraction, h), r)
        drawCircle(color, thumb.toPx() / 2, Offset(size.width * fraction, cy))
    }
}

/** Frame preview above the seek bar while scrubbing (nearest keyframe, ~1 s steps). */
@Composable
private fun ScrubPreview(filePath: String?, positionMs: Long, fraction: Float) {
    var retriever by remember { mutableStateOf<MediaMetadataRetriever?>(null) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    val lock = remember { Mutex() }
    LaunchedEffect(filePath) {
        if (filePath == null) return@LaunchedEffect
        val r = withContext(Dispatchers.IO) {
            runCatching { MediaMetadataRetriever().apply { setDataSource(filePath) } }.getOrNull()
        } ?: return@LaunchedEffect
        retriever = r
        try {
            awaitCancellation()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { lock.withLock { r.release() } }
        }
    }
    val latestMs by rememberUpdatedState(positionMs)
    LaunchedEffect(retriever) {
        val r = retriever ?: return@LaunchedEffect
        // conflate (not collectLatest): let the running extraction finish, then jump to the newest position
        snapshotFlow { latestMs / 1000 }.conflate().collect { second ->
            val bmp = withContext(Dispatchers.IO) {
                lock.withLock {
                    runCatching {
                        r.getScaledFrameAtTime(second * 1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 180)
                    }.getOrNull()
                }
            }
            if (bmp != null) frame = bmp.asImageBitmap()
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        val w = 168.dp
        val x = (maxWidth * fraction - w / 2).coerceIn(0.dp, (maxWidth - w).coerceAtLeast(0.dp))
        Column(Modifier.offset(x = x).width(w), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(94.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black)
                    .border(1.dp, Color(0x55FFFFFF), RoundedCornerShape(6.dp))
            ) {
                frame?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            Text(
                VideoStore.formatDuration(positionMs).ifEmpty { "0:00" },
                color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
