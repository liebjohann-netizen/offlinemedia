package de.johann.offlinetube

import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import java.io.File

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
    private var currentSpeed by mutableFloatStateOf(1.0f)
    private var isInPip by mutableStateOf(false)
    private var showSleepDialog by mutableStateOf(false)
    private var sleepLabel by mutableStateOf<String?>(PlaybackService.getSleepTimerLabel())

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                val meta = activeMeta
                if (meta != null) {
                    val delayDays = VideoStore.getDeleteDelayDays(this@PlayerActivity)
                    val msg = when (delayDays) {
                        0 -> "„${meta.title}“ geschaut & gelöscht"
                        -1 -> "„${meta.title}“ als geschaut markiert"
                        else -> "„${meta.title}“ als geschaut markiert (Löschung in $delayDays Tagen)"
                    }
                    Toast.makeText(this@PlayerActivity, msg, Toast.LENGTH_SHORT).show()
                }
                if (!isInPip) {
                    finish()
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        currentSpeed = VideoStore.getPlaybackSpeed(this)
        activeMeta = extractMetaFromIntent(intent) ?: PlaybackService.currentMeta

        if (activeMeta == null) {
            finish()
            return
        }

        setContent {
            LaunchedEffect(Unit) {
                while (true) {
                    sleepLabel = PlaybackService.getSleepTimerLabel()
                    delay(5000L)
                }
            }

            PlayerScreen(
                player = controller,
                meta = activeMeta,
                speed = currentSpeed,
                sleepLabel = sleepLabel,
                showSleepDialog = showSleepDialog,
                controlsVisible = controlsVisible && !isInPip,
                isInPip = isInPip,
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
                onMarkWatched = { markWatchedAndExit() },
                onControllerVisibilityChanged = { visible ->
                    controlsVisible = visible
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newMeta = extractMetaFromIntent(intent)
        if (newMeta != null) {
            activeMeta = newMeta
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
            val meta = activeMeta ?: PlaybackService.currentMeta
            if (meta != null) {
                activeMeta = meta
                startOrResumePlayback(mc, meta)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        // Keep playing in background when screen turns off!
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
        super.onStop()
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
            if (!mc.isPlaying && mc.playbackState != Player.STATE_ENDED) {
                mc.play()
            }
            return
        }

        PlaybackService.currentMeta?.let { prev ->
            if (mc.duration > 0L) {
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
        controller?.playbackParameters = PlaybackParameters(next)
    }

    private fun markWatchedAndExit() {
        val meta = activeMeta ?: return
        controller?.stop()
        controller?.clearMediaItems()
        PlaybackService.currentMeta = null
        val deletedImmediately = VideoStore.markWatched(this, File(meta.filePath), meta.relativePath)
        val delayDays = VideoStore.getDeleteDelayDays(this)
        val msg = when {
            deletedImmediately -> "„${meta.title}“ geschaut & gelöscht"
            delayDays < 0 -> "„${meta.title}“ als geschaut markiert"
            else -> "„${meta.title}“ als geschaut markiert (Löschung in $delayDays Tagen)"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        finish()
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
        if (mc.isPlaying && meta != null && !meta.isAudio) {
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
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerScreen(
    player: Player?,
    meta: ActiveMediaMeta?,
    speed: Float,
    sleepLabel: String?,
    showSleepDialog: Boolean,
    controlsVisible: Boolean,
    isInPip: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onCycleSpeed: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSelectSleepMinutes: (Int) -> Unit,
    onDismissSleepDialog: () -> Unit,
    onMarkWatched: () -> Unit,
    onControllerVisibilityChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (player != null) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = !isInPip
                        controllerShowTimeoutMs = 3000
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        setControllerVisibilityListener(
                            PlayerView.ControllerVisibilityListener { visibility ->
                                onControllerVisibilityChanged(visibility == View.VISIBLE)
                            }
                        )
                    }
                },
                update = { view ->
                    if (view.player !== player) {
                        view.player = player
                    }
                    view.useController = !isInPip
                }
            )
        }

        if (meta?.isAudio == true && !isInPip) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .padding(bottom = 80.dp),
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
                            .size(230.dp)
                            .clip(RoundedCornerShape(18.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(200.dp)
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
                Spacer(Modifier.height(18.dp))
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
                    .padding(horizontal = 6.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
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

                val speedLabel = if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0x66FFFFFF))
                        .clickable(onClick = onCycleSpeed)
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
                        .clickable(onClick = onOpenSleepTimer)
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

                IconButton(onClick = onMarkWatched) {
                    Icon(
                        imageVector = Icons.Default.CheckCircleOutline,
                        contentDescription = "Als geschaut markieren",
                        tint = Color(0xFF34D399)
                    )
                }
            }
        }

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
    }
}
