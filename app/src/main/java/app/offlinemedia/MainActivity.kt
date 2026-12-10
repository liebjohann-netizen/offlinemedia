package app.offlinemedia

import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.runtime.produceState
import androidx.compose.material.icons.outlined.Delete
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.repeatOnLifecycle
import android.widget.Toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class MainTab(val label: String) {
    VIDEOS("Videos"),
    AUDIO("Audio"),
    BOOKS("Bücher"),
}

private enum class SortMode(val label: String) {
    RESUME_FIRST("Weiterschauen"),
    NEWEST("Neueste"),
    TITLE("A–Z"),
    CATEGORIES("Kategorien"),
}

private const val BOOK_RECENT_SENTINEL = "__BOOK_RECENT__"
private const val BOOK_READ_SENTINEL = "__BOOK_READ__"
private const val IN_PROGRESS_FILTER_SENTINEL = "__IN_PROGRESS__"
private const val WATCHED_FILTER_SENTINEL = "__WATCHED__"

private val BgDark = MinimalColors.Bg
private val SyncOk = Color(0xFF3ECF6E)
private val SyncWarn = Color(0xFFF0A020)

private val CardDark = MinimalColors.Surface
private val BarDark = MinimalColors.Bar
private val AccentPrimary = MinimalColors.PillActiveBg
private val AccentSubtle = MinimalColors.TextSecondary
private val TextPrimary = MinimalColors.TextPrimary
private val TextSecondary = MinimalColors.TextSecondary

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentPrimary,
                    onPrimary = MinimalColors.PillActiveFg,
                    background = BgDark,
                    surface = CardDark,
                    onBackground = TextPrimary,
                    onSurface = TextPrimary,
                )
            ) {
                OfflineMediaApp(
                    onOpenVideo = { item ->
                        val intent = Intent(this, PlayerActivity::class.java).apply {
                            putExtra(PlayerActivity.EXTRA_FILE_PATH, item.file.absolutePath)
                            putExtra(PlayerActivity.EXTRA_RELATIVE_PATH, item.relativePath)
                            putExtra(PlayerActivity.EXTRA_TITLE, item.title)
                            putExtra(PlayerActivity.EXTRA_FOLDER, item.folder)
                            putExtra(PlayerActivity.EXTRA_THUMBNAIL_PATH, item.thumbnailFile?.absolutePath)
                            putExtra(PlayerActivity.EXTRA_IS_AUDIO, item.kind == MediaKind.AUDIO)
                        }
                        startActivity(intent)
                    },
                    onReopenActivePlayer = {
                        startActivity(Intent(this, PlayerActivity::class.java))
                    },
                    onRequestStoragePermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                            startActivity(intent)
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun OfflineMediaApp(
    onOpenVideo: (VideoItem) -> Unit,
    onReopenActivePlayer: () -> Unit,
    onRequestStoragePermission: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var activeTab by remember { mutableStateOf(MainTab.VIDEOS) }
    var hasPermission by remember { mutableStateOf(checkStoragePermission()) }
    var allMedia by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var allBooks by remember { mutableStateOf<List<BookItem>>(emptyList()) }

    var selectedVideoFolder by remember { mutableStateOf<String?>(null) }
    var selectedAudioFolder by remember { mutableStateOf<String?>(null) }
    var selectedBookGenre by remember { mutableStateOf<String?>(null) }
    var selectedBookLang by remember { mutableStateOf<String?>(null) } // null = Alle, "de", "en"
    var bookTileView by remember { mutableStateOf(true) }

    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(SortMode.RESUME_FIRST) }
    var showSettings by remember { mutableStateOf(false) }
    var showQuickGuide by remember { mutableStateOf(false) }
    var deleteDelayHours by remember { mutableIntStateOf(VideoStore.getDeleteDelayHours(context)) }
    var watchedPercent by remember { mutableIntStateOf(VideoStore.getWatchedThresholdPercent(context)) }
    var skipBackSeconds by remember { mutableIntStateOf(VideoStore.getSkipBackSeconds(context)) }
    var skipForwardSeconds by remember { mutableIntStateOf(VideoStore.getSkipForwardSeconds(context)) }
    var confirmMarkWatched by remember { mutableStateOf(VideoStore.isConfirmMarkWatched(context)) }
    var holdFor2xEnabled by remember { mutableStateOf(VideoStore.isHoldFor2xEnabled(context)) }
    var autoplayDelaySeconds by remember { mutableIntStateOf(VideoStore.getAutoplayDelaySeconds(context)) }
    var lowVideoHours by remember { mutableIntStateOf(VideoStore.getLowVideoHoursThreshold(context)) }
    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            scope.launch(Dispatchers.IO) { VideoStore.checkAndNotifyLowVideoSupply(context, allMedia) }
        }
    }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    // null = Laptop nicht erreichbar (aus, oder Handy nicht im Tailscale-Netz)
    var sync by remember { mutableStateOf<SyncInfo?>(null) }

    // Background playback & Cast state for Mini Now-Playing bar
    var mediaController by remember { mutableStateOf<MediaController?>(null) }
    var nowPlayingMeta by remember {
        mutableStateOf<ActiveMediaMeta?>(
            if (LocalCastServer.isRunning()) CastForegroundService.currentMeta ?: PlaybackService.currentMeta
            else PlaybackService.currentMeta
        )
    }
    var isBgPlaying by remember { mutableStateOf(false) }
    var isCastingBg by remember { mutableStateOf(LocalCastServer.isRunning()) }
    var castBgLabel by remember { mutableStateOf(LocalCastServer.getClientLabel()) }
    var miniProgressFraction by remember { mutableFloatStateOf(0f) }

    fun dismissMiniPlayerIfWatched(targetRelativePath: String? = null) {
        if (LocalCastServer.isRunning()) return
        val active = PlaybackService.currentMeta ?: nowPlayingMeta
        if (active == null) {
            nowPlayingMeta = null
            isBgPlaying = false
            miniProgressFraction = 0f
            return
        }
        val matchesTarget = targetRelativePath != null && active.relativePath == targetRelativePath
        val alreadyFinished = VideoStore.isWatched(context, active.relativePath) || !File(active.filePath).exists()
        if (matchesTarget || alreadyFinished) {
            mediaController?.stop()
            mediaController?.clearMediaItems()
            PlaybackService.currentMeta = null
            nowPlayingMeta = null
            isBgPlaying = false
            miniProgressFraction = 0f
        }
    }

    fun reload() {
        hasPermission = checkStoragePermission()
        if (LocalCastServer.isRunning()) {
            isCastingBg = true
            castBgLabel = LocalCastServer.getClientLabel()
            nowPlayingMeta = CastForegroundService.currentMeta ?: PlaybackService.currentMeta
            isBgPlaying = !LocalCastServer.remotePaused && !CastForegroundService.ended
            val dur = LocalCastServer.remoteDurMs
            val pos = LocalCastServer.remotePosMs
            if (dur > 0L && pos >= 0L) {
                miniProgressFraction = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            }
            refreshTrigger++
            return
        }
        isCastingBg = false
        castBgLabel = ""
        val mc = mediaController
        val active = PlaybackService.currentMeta
        if (active == null ||
            VideoStore.isWatched(context, active.relativePath) ||
            !File(active.filePath).exists() ||
            (mc != null && (mc.mediaItemCount == 0 || mc.playbackState == Player.STATE_IDLE || mc.playbackState == Player.STATE_ENDED))
        ) {
            if (active != null && (VideoStore.isWatched(context, active.relativePath) || !File(active.filePath).exists())) {
                PlaybackService.currentMeta = null
            }
            nowPlayingMeta = null
            isBgPlaying = false
            miniProgressFraction = 0f
        } else {
            nowPlayingMeta = active
            if (mc != null) {
                isBgPlaying = mc.isPlaying
                if (mc.duration > 0L) {
                    miniProgressFraction = (mc.currentPosition.toFloat() / mc.duration.toFloat()).coerceIn(0f, 1f)
                }
            }
        }
        refreshTrigger++
    }

    // Keep Mini-Player live progress & Cast state in sync
    LaunchedEffect(nowPlayingMeta, isCastingBg, mediaController) {
        while (nowPlayingMeta != null || isCastingBg) {
            if (LocalCastServer.isRunning()) {
                isCastingBg = true
                castBgLabel = LocalCastServer.getClientLabel()
                nowPlayingMeta = CastForegroundService.currentMeta ?: nowPlayingMeta
                isBgPlaying = !LocalCastServer.remotePaused && !CastForegroundService.ended
                val dur = LocalCastServer.remoteDurMs
                val pos = LocalCastServer.remotePosMs
                if (dur > 0L && pos >= 0L) {
                    miniProgressFraction = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                }
                delay(1000L)
                continue
            } else if (isCastingBg) {
                isCastingBg = false
                castBgLabel = ""
                reload()
                break
            }
            val mc = mediaController
            val active = PlaybackService.currentMeta
            if (active == null || VideoStore.isWatched(context, active.relativePath)) {
                nowPlayingMeta = null
                isBgPlaying = false
                miniProgressFraction = 0f
                break
            }
            if (mc != null) {
                if (mc.playbackState == Player.STATE_ENDED || mc.playbackState == Player.STATE_IDLE || mc.mediaItemCount == 0) {
                    nowPlayingMeta = null
                    isBgPlaying = false
                    miniProgressFraction = 0f
                    break
                }
                isBgPlaying = mc.isPlaying
                if (mc.duration > 0L) {
                    miniProgressFraction = (mc.currentPosition.toFloat() / mc.duration.toFloat()).coerceIn(0f, 1f)
                }
            }
            delay(1000L)
        }
    }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (LocalCastServer.isRunning()) return
                isBgPlaying = isPlaying
                nowPlayingMeta = PlaybackService.currentMeta
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (LocalCastServer.isRunning()) return
                nowPlayingMeta = if (playbackState == Player.STATE_IDLE || playbackState == Player.STATE_ENDED) {
                    if (playbackState == Player.STATE_ENDED) reload()
                    null
                } else {
                    PlaybackService.currentMeta
                }
            }
        }
        future.addListener({
            val mc = try {
                future.get()
            } catch (_: Exception) {
                null
            } ?: return@addListener
            mediaController = mc
            mc.addListener(listener)
            if (!LocalCastServer.isRunning()) {
                isBgPlaying = mc.isPlaying
                nowPlayingMeta = if (mc.mediaItemCount > 0 && mc.playbackState != Player.STATE_IDLE) {
                    PlaybackService.currentMeta
                } else {
                    null
                }
            }
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            mediaController?.removeListener(listener)
            MediaController.releaseFuture(future)
            mediaController = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reload()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lifecycleOwner) {
        if (BuildConfig.SYNC_URL.isBlank()) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val before = sync
                sync = withContext(Dispatchers.IO) { fetchSyncInfo() }
                // Sync gerade fertig geworden → neue Dateien sofort in der Liste zeigen
                if (before != null && before.needItems > 0 && sync?.needItems == 0) reload()
                if (sync?.downloading == true && before?.downloading != true) SyncNotifyService.start(context)
                delay(if (sync?.connected == true && sync!!.needItems > 0) 3000L else 10000L)
            }
        }
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission && !VideoStore.hasSeenQuickGuide(context)) {
            showQuickGuide = true
        }
    }

    LaunchedEffect(refreshTrigger, hasPermission) {
        if (!hasPermission) {
            allMedia = emptyList()
            allBooks = emptyList()
            return@LaunchedEffect
        }
        val (deletedExpired, scannedMedia, scannedBooks) = withContext(Dispatchers.IO) {
            val cleaned = VideoStore.cleanupExpiredWatched(context)
            val mediaList = VideoStore.scanVideos(context)
            val bookList = BookStore.scanBooks(context)
            if (mediaList.none { it.kind == MediaKind.VIDEO && !it.isWatched && it.durationMs <= 0L }) {
                VideoStore.checkAndNotifyLowVideoSupply(context, mediaList)
            }
            Triple(cleaned, mediaList, bookList)
        }
        allMedia = scannedMedia
        allBooks = scannedBooks

        if (deletedExpired > 0) {
            scope.launch {
                snackbarHostState.showSnackbar("$deletedExpired abgelaufene Dateien automatisch gelöscht")
            }
        }

        val missingDur = scannedMedia.filter { it.durationMs <= 0L }
        if (missingDur.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                var updatedAny = false
                for (item in missingDur) {
                    val dur = VideoStore.extractDurationMs(item.file)
                    if (dur > 0L) {
                        VideoStore.saveDurationOnly(context, item.relativePath, dur)
                        updatedAny = true
                    }
                }
                if (updatedAny) {
                    val refreshed = VideoStore.scanVideos(context)
                    withContext(Dispatchers.Main) {
                        allMedia = refreshed
                    }
                }
            }
        }
    }

    val videoCount = remember(allMedia) { allMedia.count { it.kind == MediaKind.VIDEO && !it.isWatched } }
    val audioCount = remember(allMedia) { allMedia.count { it.kind == MediaKind.AUDIO && !it.isWatched } }

    Scaffold(
        containerColor = BgDark,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Column {
                val active = nowPlayingMeta
                if (active != null) {
                    val castSubtitle = if (isCastingBg) {
                        when {
                            CastForegroundService.ended -> "Stream fertig · Nächstes Video wählen"
                            castBgLabel.isNotBlank() -> if (isBgPlaying) "Streamt auf $castBgLabel" else "Pausiert auf $castBgLabel"
                            else -> "WLAN-Stream bereit"
                        }
                    } else null
                    MiniNowPlayingBar(
                        meta = active,
                        isPlaying = isBgPlaying,
                        progressFraction = miniProgressFraction,
                        castStatusLabel = castSubtitle,
                        onOpen = onReopenActivePlayer,
                        onTogglePlay = {
                            if (LocalCastServer.isRunning()) {
                                isBgPlaying = !isBgPlaying
                                LocalCastServer.sendRemoteCommand("toggle")
                            } else {
                                val mc = mediaController ?: return@MiniNowPlayingBar
                                if (mc.isPlaying) mc.pause() else mc.play()
                            }
                        },
                        onClose = {
                            if (LocalCastServer.isRunning()) {
                                CastForegroundService.stop(context)
                                isCastingBg = false
                                castBgLabel = ""
                            }
                            mediaController?.stop()
                            mediaController?.clearMediaItems()
                            PlaybackService.currentMeta = null
                            nowPlayingMeta = null
                            isBgPlaying = false
                            miniProgressFraction = 0f
                        }
                    )
                }

                NavigationBar(
                    containerColor = BarDark,
                    contentColor = TextPrimary
                ) {
                    NavigationBarItem(
                        selected = activeTab == MainTab.VIDEOS,
                        onClick = { activeTab = MainTab.VIDEOS },
                        icon = { Icon(Icons.Default.VideoLibrary, contentDescription = "Videos") },
                        label = { Text("Videos ($videoCount)", fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TextPrimary,
                            selectedTextColor = TextPrimary,
                            indicatorColor = MinimalColors.SubtleHighlight,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                    NavigationBarItem(
                        selected = activeTab == MainTab.AUDIO,
                        onClick = { activeTab = MainTab.AUDIO },
                        icon = { Icon(Icons.Default.Headphones, contentDescription = "Audio") },
                        label = {
                            Text(
                                if (audioCount > 0) "Audio ($audioCount)" else "Audio",
                                fontSize = 11.sp
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TextPrimary,
                            selectedTextColor = TextPrimary,
                            indicatorColor = MinimalColors.SubtleHighlight,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                    NavigationBarItem(
                        selected = activeTab == MainTab.BOOKS,
                        onClick = { activeTab = MainTab.BOOKS },
                        icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Bücher") },
                        label = {
                            Text(
                                if (allBooks.isNotEmpty()) "Bücher (${allBooks.size})" else "Bücher",
                                fontSize = 11.sp
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = TextPrimary,
                            selectedTextColor = TextPrimary,
                            indicatorColor = MinimalColors.SubtleHighlight,
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                }
            }
        },
        topBar = {
          Column {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = BgDark,
                    titleContentColor = TextPrimary
                ),
                title = {
                    if (searchOpen) {
                        val hint = when (activeTab) {
                            MainTab.VIDEOS -> "Videos suchen…"
                            MainTab.AUDIO -> "Podcasts & Hörspiele suchen…"
                            MainTab.BOOKS -> "Titel oder Autor suchen…"
                        }
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp),
                            cursorBrush = SolidColor(TextPrimary),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            modifier = Modifier.fillMaxWidth().height(40.dp).focusRequester(focus),
                            decorationBox = { inner ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .background(MinimalColors.SurfaceElevated, RoundedCornerShape(20.dp))
                                        .padding(horizontal = 12.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(Modifier.weight(1f)) {
                                        if (searchQuery.isEmpty()) {
                                            Text(hint, color = TextSecondary, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        inner()
                                    }
                                }
                            }
                        )
                    } else {
                        Text(
                            text = "OfflineMedia",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 19.sp,
                            letterSpacing = (-0.2).sp,
                            color = TextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        if (searchOpen) {
                            searchQuery = ""
                            searchOpen = false
                        } else {
                            searchOpen = true
                        }
                    }) {
                        Icon(
                            imageVector = if (searchOpen) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = "Suchen",
                            tint = TextPrimary
                        )
                    }
                    if (searchOpen) {
                        // Suchfeld bekommt die Breite, Ordnen-Buttons kommen beim Schließen zurück
                    } else if (activeTab == MainTab.BOOKS) {
                        val tilesActive = bookTileView && selectedBookGenre == null
                        IconButton(onClick = {
                            if (tilesActive) {
                                bookTileView = false
                            } else {
                                selectedBookGenre = null
                                bookTileView = true
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Default.GridView,
                                contentDescription = if (tilesActive) "Listenansicht" else "Kategorien-Übersicht",
                                tint = if (tilesActive) TextPrimary else TextSecondary
                            )
                        }
                    } else {
                        IconButton(onClick = {
                            if (sortMode == SortMode.CATEGORIES) {
                                sortMode = SortMode.RESUME_FIRST
                            } else {
                                if (activeTab == MainTab.VIDEOS) selectedVideoFolder = null
                                if (activeTab == MainTab.AUDIO) selectedAudioFolder = null
                                sortMode = SortMode.CATEGORIES
                            }
                        }) {
                            Icon(
                                imageVector = Icons.Default.GridView,
                                contentDescription = "Kategorien-Übersicht",
                                tint = if (sortMode == SortMode.CATEGORIES) TextPrimary else TextSecondary
                            )
                        }
                        IconButton(onClick = {
                            val modes = SortMode.entries
                            val nextMode = modes[(modes.indexOf(sortMode) + 1) % modes.size]
                            if (nextMode == SortMode.CATEGORIES) {
                                if (activeTab == MainTab.VIDEOS) selectedVideoFolder = null
                                if (activeTab == MainTab.AUDIO) selectedAudioFolder = null
                            }
                            sortMode = nextMode
                        }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sortieren",
                                tint = TextPrimary
                            )
                        }
                    }
                    if (BuildConfig.SYNC_URL.isNotBlank()) {
                        val s = sync
                        IconButton(onClick = {
                            Toast.makeText(context, s.describe(), Toast.LENGTH_LONG).show()
                        }) {
                            Icon(
                                imageVector = when {
                                    s == null -> Icons.Default.CloudOff
                                    !s.connected -> Icons.Default.SyncProblem
                                    s.needItems > 0 -> Icons.Default.CloudSync
                                    else -> Icons.Default.CloudDone
                                },
                                contentDescription = "Sync-Status",
                                tint = when {
                                    s == null -> MinimalColors.TextMuted
                                    !s.connected -> SyncWarn
                                    s.needItems > 0 -> TextPrimary
                                    else -> SyncOk
                                }
                            )
                        }
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Einstellungen",
                            tint = TextPrimary
                        )
                    }
                }
            )
            sync?.takeIf { it.downloading }?.let {
                LinearProgressIndicator(
                    progress = { (it.completion / 100f).toFloat() },
                    color = SyncOk,
                    trackColor = MinimalColors.Hairline,
                    drawStopIndicator = {},
                    gapSize = 0.dp,
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                )
                // Aktuelles Video: kleiner Balken darunter, damit man Bewegung sieht
                it.files.firstOrNull()?.let { f ->
                    LinearProgressIndicator(
                        progress = { f.frac.toFloat() },
                        color = MinimalColors.TextSecondary,
                        trackColor = Color.Transparent,
                        drawStopIndicator = {},
                        gapSize = 0.dp,
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp).height(2.dp)
                    )
                }
            }
          }
        }
    ) { padding ->
        if (!hasPermission) {
            PermissionPrompt(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                onGrant = onRequestStoragePermission
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                when (activeTab) {
                    MainTab.VIDEOS -> MediaListPane(
                        items = allMedia.filter { it.kind == MediaKind.VIDEO },
                        selectedFolder = selectedVideoFolder,
                        onSelectFolder = { selectedVideoFolder = it },
                        searchQuery = searchQuery,
                        sortMode = sortMode,
                        deleteDelayHours = deleteDelayHours,
                        confirmMarkWatched = confirmMarkWatched,
                        watchedLabel = "Geschaut",
                        emptyMessage = "Noch keine Videos in Movies/YouTube",
                        onOpenItem = onOpenVideo,
                        onItemMarkedWatched = { relPath -> dismissMiniPlayerIfWatched(relPath) },
                        onReload = { reload() },
                        snackbarHostState = snackbarHostState
                    )

                    MainTab.AUDIO -> MediaListPane(
                        items = allMedia.filter { it.kind == MediaKind.AUDIO },
                        selectedFolder = selectedAudioFolder,
                        onSelectFolder = { selectedAudioFolder = it },
                        searchQuery = searchQuery,
                        sortMode = sortMode,
                        deleteDelayHours = deleteDelayHours,
                        confirmMarkWatched = confirmMarkWatched,
                        watchedLabel = "Gehört",
                        emptyMessage = "Noch keine Podcasts oder Hörspiele geladen.\n\nLege am Laptop einfach Audio-Dateien in ~/Medien/Podcasts oder ~/Medien/Hoerbuecher — sie landen über Syncthing automatisch hier!",
                        onOpenItem = onOpenVideo,
                        onItemMarkedWatched = { relPath -> dismissMiniPlayerIfWatched(relPath) },
                        onReload = { reload() },
                        snackbarHostState = snackbarHostState
                    )

                    MainTab.BOOKS -> BooksPane(
                        books = allBooks,
                        selectedGenre = selectedBookGenre,
                        onSelectGenre = { selectedBookGenre = it },
                        selectedLang = selectedBookLang,
                        onSelectLang = { selectedBookLang = it },
                        tileView = bookTileView,
                        searchQuery = searchQuery,
                        onOpenBook = { book ->
                            BookStore.openBookInReader(context, book)
                            reload()
                        },
                        onKeepBook = { book ->
                            BookStore.keepBook(context, book.relativePath)
                            reload()
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar("„${book.title}“ behalten")
                            }
                        },
                        onDeleteBook = { book ->
                            BookStore.deleteBook(context, book)
                            reload()
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar("„${book.title}“ gelöscht")
                            }
                        },
                        onToggleRead = { book ->
                            val nowRead = BookStore.toggleRead(context, book.relativePath)
                            reload()
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(
                                    if (nowRead) "„${book.title}“ als gelesen markiert"
                                    else "„${book.title}“ wieder ungelesen"
                                )
                            }
                        }
                    )
                }
            }
        }
    }

    if (showSettings) {
        val mediaBytes = remember(allMedia) { allMedia.sumOf { it.sizeBytes } }
        val bookBytes = remember(allBooks) { allBooks.sumOf { it.sizeBytes } }
        val watchedVideoCount = remember(allMedia) { allMedia.count { it.kind == MediaKind.VIDEO && it.isWatched } }
        val watchedAudioCount = remember(allMedia) { allMedia.count { it.kind == MediaKind.AUDIO && it.isWatched } }
        val watchedTotal = watchedVideoCount + watchedAudioCount
        val appVersion = remember {
            runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.8"
        }

        // Das Dialog-Fenster sitzt unter der Statusleiste, ist aber so hoch wie der Bildschirm und
        // sieht keine Insets → Höhe selbst begrenzen, sonst rutscht „Fertig“ unter die Navigationsleiste.
        val density = LocalDensity.current
        val bars = WindowInsets.systemBars.asPaddingValues()
        val maxDialogHeight = with(density) { LocalView.current.rootView.height.toDp() } -
            (bars.calculateTopPadding() + bars.calculateBottomPadding()) * 2 - 16.dp
        Dialog(
            onDismissRequest = { showSettings = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = maxDialogHeight)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
                    .widthIn(max = 440.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MinimalColors.SurfaceElevated)
                    .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(18.dp))
            ) {
                Text(
                    text = "Einstellungen",
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp)
                )
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(MinimalColors.Hairline))
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Direct link to Geschaut folder
                    OutlinedButton(
                        onClick = {
                            if (watchedVideoCount > 0 || watchedAudioCount == 0) {
                                activeTab = MainTab.VIDEOS
                                selectedVideoFolder = WATCHED_FILTER_SENTINEL
                            } else {
                                activeTab = MainTab.AUDIO
                                selectedAudioFolder = WATCHED_FILTER_SENTINEL
                            }
                            showSettings = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = TextPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (watchedTotal > 0) "Geschaut-Ordner öffnen ($watchedTotal)" else "Geschaut-Ordner (leer)",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            showSettings = false
                            showQuickGuide = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "Kurzanleitung & Tipps",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    // 2. Delete delay after watched
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Lösch-Frist nach Geschaut",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SegmentRow {
                            VideoStore.DELETE_DELAY_OPTIONS.forEach { (hours, label) ->
                                Segment(
                                    label = label,
                                    selected = deleteDelayHours == hours,
                                    onClick = {
                                        deleteDelayHours = hours
                                        VideoStore.setDeleteDelayHours(context, hours)
                                    }
                                )
                            }
                        }
                        Text(
                            text = "Geschaute Videos bleiben so lange in „Geschaut“ abspielbar & wiederherstellbar. Bücher werden nie automatisch gelöscht.",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }

                    // 3. Threshold for watched & end button
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Schwelle für „Geschaut“ & End-Button",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SegmentRow {
                            listOf(90 to "90%", 95 to "95%", 100 to "Ende").forEach { (pct, label) ->
                                Segment(
                                    label = label,
                                    selected = watchedPercent == pct,
                                    onClick = {
                                        watchedPercent = pct
                                        VideoStore.setWatchedThresholdPercent(context, pct)
                                    }
                                )
                            }
                        }
                    }

                    // 3b. Optional Autoplay after video ends
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Autoplay (Nächstes Video)",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SegmentRow {
                            VideoStore.AUTOPLAY_DELAY_OPTIONS.forEach { (sec, label) ->
                                Segment(
                                    label = label,
                                    selected = autoplayDelaySeconds == sec,
                                    onClick = {
                                        autoplayDelaySeconds = sec
                                        VideoStore.setAutoplayDelaySeconds(context, sec)
                                    }
                                )
                            }
                        }
                        Text(
                            text = "Startet am Video-Ende nach dem Countdown automatisch das nächste Video aus „Als Nächstes“ (abbrechbar).",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }

                    // 4. Individual Skip Times (Back & Forward)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Zurück-Skip (Button & Doppel-Tipp links)",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SegmentRow {
                            VideoStore.SKIP_OPTIONS.forEach { sec ->
                                Segment(
                                    label = "${sec}s",
                                    selected = skipBackSeconds == sec,
                                    onClick = {
                                        skipBackSeconds = sec
                                        VideoStore.setSkipBackSeconds(context, sec)
                                    }
                                )
                            }
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Vor-Skip (Button & Doppel-Tipp rechts)",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SegmentRow {
                            VideoStore.SKIP_OPTIONS.forEach { sec ->
                                Segment(
                                    label = "${sec}s",
                                    selected = skipForwardSeconds == sec,
                                    onClick = {
                                        skipForwardSeconds = sec
                                        VideoStore.setSkipForwardSeconds(context, sec)
                                    }
                                )
                            }
                        }
                    }

                    // 4b. Low Video Supply Notification
                    val remainingVideoMs = remember(allMedia) { VideoStore.remainingUnwatchedVideoMs(allMedia) }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Benachrichtigung bei wenig Videomaterial",
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        SegmentRow {
                            VideoStore.LOW_VIDEO_HOURS_OPTIONS.forEach { (hours, label) ->
                                Segment(
                                    label = label,
                                    selected = lowVideoHours == hours,
                                    onClick = {
                                        lowVideoHours = hours
                                        VideoStore.setLowVideoHoursThreshold(context, hours)
                                        if (hours > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                        ) {
                                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        } else if (hours > 0) {
                                            scope.launch(Dispatchers.IO) {
                                                VideoStore.checkAndNotifyLowVideoSupply(context, allMedia)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                        Text(
                            text = "Aktueller Vorrat: ${VideoStore.formatHoursMinutes(remainingVideoMs)} ungeschaut. Meldet sich einmalig, sobald er unter die Schwelle fällt.",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }

                    // 5. Behavior Switches
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Bestätigung beim Abhaken",
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Kurze Sicherheitsabfrage vor dem Abhaken",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = confirmMarkWatched,
                            onCheckedChange = {
                                confirmMarkWatched = it
                                VideoStore.setConfirmMarkWatched(context, it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MinimalColors.PillActiveFg,
                                checkedTrackColor = MinimalColors.PillActiveBg,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = MinimalColors.Surface
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Tempo bei Gedrückthalten",
                                color = TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "Rechts = 2x, links = 0.5x, seitlich wischen zum Speichern",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Switch(
                            checked = holdFor2xEnabled,
                            onCheckedChange = {
                                holdFor2xEnabled = it
                                VideoStore.setHoldFor2xEnabled(context, it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MinimalColors.PillActiveFg,
                                checkedTrackColor = MinimalColors.PillActiveBg,
                                uncheckedThumbColor = TextSecondary,
                                uncheckedTrackColor = MinimalColors.Surface
                            )
                        )
                    }

                    // 6. Storage Stats
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MinimalColors.Surface)
                            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(8.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Offline: ${allMedia.size} Videos/Audio (${VideoStore.formatSize(mediaBytes)}) · $watchedTotal geschaut",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Bücher: ${allBooks.size} (${VideoStore.formatSize(bookBytes)})",
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Videos: Movies/YouTube\nAudio: Music/Podcasts & Music/Hoerbuecher\nBücher: Documents/Buecher",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }

                    Text(
                        text = "OfflineMedia v$appVersion",
                        color = MinimalColors.TextMuted,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                    )
                }
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(MinimalColors.Hairline))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = {
                        showSettings = false
                        reload()
                    }) {
                        Text("Fertig", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showQuickGuide) {
        QuickGuideDialog(
            onDismiss = {
                VideoStore.markQuickGuideSeen(context)
                showQuickGuide = false
            }
        )
    }
}

@Composable
private fun QuickGuideDialog(onDismiss: () -> Unit) {
    val tips = remember {
        listOf(
            "Tempo beim Halten" to "Rechts gedrückt halten = 2x, links = 0.5x. Beim Halten seitlich wischen, um das Tempo (0.5x – 2x) dauerhaft zu speichern.",
            "Zoom bis 10x" to "Mit zwei Fingern im Video-Player und PDF-Viewer stufenlos hineinzoomen und verschieben.",
            "WLAN-Streamen (Cast)" to "Cast-Symbol oben rechts im Player antippen → QR-Code scannen oder Link im Browser auf Laptop, iPad, Handy oder TV im selben WLAN öffnen.",
            "PDF-Textmodus" to "Oben im PDF-Viewer auf „Text“ tippen, um PDFs wie ein E-Book fließend zu lesen.",
            "E-Book-Reader" to "Mitte tippen für „Aa“ (4 Schriften, Kursiv-Schalter, Themen). Lautstärketasten blättern mit.",
            "Zufall & Vorrats-Alarm" to "Ganz oben „Zufälliges Video abspielen“. In den Einstellungen lässt sich eine Warnung aktivieren, wenn dein Videovorrat knapp wird.",
            "Behalten (Nie löschen)" to "Tippe bei Musik, Karaoke oder Favoriten auf das Lesezeichen-Symbol – dann bleibt das Video dauerhaft im Ordner und wird nie automatisch gelöscht.",
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MinimalColors.SurfaceElevated,
        titleContentColor = TextPrimary,
        textContentColor = TextSecondary,
        title = { Text("Kurzanleitung & Tipps", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                tips.forEach { (heading, body) ->
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = heading,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = body,
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MinimalColors.PillActiveBg,
                    contentColor = MinimalColors.PillActiveFg,
                )
            ) {
                Text("Verstanden", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun MediaListPane(
    items: List<VideoItem>,
    selectedFolder: String?,
    onSelectFolder: (String?) -> Unit,
    searchQuery: String,
    sortMode: SortMode,
    deleteDelayHours: Int,
    confirmMarkWatched: Boolean,
    watchedLabel: String,
    emptyMessage: String,
    onOpenItem: (VideoItem) -> Unit,
    onItemMarkedWatched: (String) -> Unit,
    onReload: () -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingMarkItem by remember { mutableStateOf<VideoItem?>(null) }
    var pendingMarkRating by remember { mutableStateOf(VideoRating.NEUTRAL) }
    var showDeleteAllWatchedConfirm by remember { mutableStateOf(false) }

    val unwatched = remember(items) { items.filter { !it.isWatched } }
    val inProgress = remember(unwatched) {
        unwatched.filter { it.isInProgress }.sortedByDescending { it.lastWatchedAt }
    }
    val watched = remember(items) { items.filter { it.isWatched }.sortedByDescending { it.watchedAt } }
    val folderCounts = remember(unwatched) {
        unwatched.groupingBy { it.folder }.eachCount().entries.sortedWith(
            compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.key }
        )
    }

    LaunchedEffect(folderCounts, inProgress.size, watched.size) {
        val validFolders = folderCounts.map { it.key }.toSet()
        if (selectedFolder == IN_PROGRESS_FILTER_SENTINEL && inProgress.isEmpty()) {
            onSelectFolder(null)
        } else if (selectedFolder != null &&
            selectedFolder != WATCHED_FILTER_SENTINEL &&
            selectedFolder != IN_PROGRESS_FILTER_SENTINEL &&
            selectedFolder !in validFolders
        ) {
            onSelectFolder(null)
        }
    }

    fun performMarkWatched(item: VideoItem, rating: VideoRating) {
        val deletedNow = VideoStore.markWatched(
            context = context,
            file = item.file,
            key = item.relativePath,
            title = item.title,
            rating = rating,
        )
        onItemMarkedWatched(item.relativePath)
        onReload()
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            if (deletedNow) {
                snackbarHostState.showSnackbar("„${item.title}“ gelöscht")
            } else {
                val suffix = if (deleteDelayHours > 0) " (Löschung in ${VideoStore.formatDeleteDelayPhrase(deleteDelayHours)})" else ""
                val res = snackbarHostState.showSnackbar(
                    message = "Als ${watchedLabel.lowercase()} markiert$suffix",
                    actionLabel = "Rückgängig",
                    duration = SnackbarDuration.Short
                )
                if (res == SnackbarResult.ActionPerformed) {
                    VideoStore.unmarkWatched(context, item.relativePath, item.file)
                    onReload()
                }
            }
        }
    }

    val viewingWatched = selectedFolder == WATCHED_FILTER_SENTINEL
    val viewingInProgress = selectedFolder == IN_PROGRESS_FILTER_SENTINEL

    val displayed = remember(unwatched, inProgress, watched, selectedFolder, searchQuery, sortMode) {
        val pool = when (selectedFolder) {
            WATCHED_FILTER_SENTINEL -> watched
            IN_PROGRESS_FILTER_SENTINEL -> inProgress
            null -> unwatched
            else -> unwatched.filter { it.folder == selectedFolder }
        }
        val searched = pool.filter { item ->
            searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.folder.contains(searchQuery, ignoreCase = true)
        }
        if (selectedFolder == WATCHED_FILTER_SENTINEL || selectedFolder == IN_PROGRESS_FILTER_SENTINEL) {
            searched
        } else if (selectedFolder != null && searched.isNotEmpty() && searched.all { it.isSeries }) {
            // Series: grouped by show, episode order (S01E01, S01E02 …), whatever the sort mode
            searched.sortedWith(
                compareBy<VideoItem, String>(String.CASE_INSENSITIVE_ORDER) { it.show }
                    .thenBy(NaturalOrder) { it.file.nameWithoutExtension }
            )
        } else {
            when (sortMode) {
                SortMode.RESUME_FIRST, SortMode.CATEGORIES -> searched.sortedWith(
                    compareByDescending<VideoItem> { it.isInProgress }
                        .thenByDescending { if (it.isInProgress) it.lastWatchedAt else 0L }
                        .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
                )
                SortMode.NEWEST -> searched.sortedByDescending { it.lastModified }
                SortMode.TITLE -> searched.sortedBy { it.title.lowercase() }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (items.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    CategoryChip(
                        label = "Alle (${unwatched.size})",
                        selected = selectedFolder == null,
                        onClick = { onSelectFolder(null) }
                    )
                }
                if (inProgress.isNotEmpty()) {
                    item {
                        CategoryChip(
                            label = "Zuletzt (${inProgress.size})",
                            selected = viewingInProgress,
                            onClick = {
                                onSelectFolder(if (viewingInProgress) null else IN_PROGRESS_FILTER_SENTINEL)
                            }
                        )
                    }
                }
                items(folderCounts, key = { it.key }) { (folder, count) ->
                    CategoryChip(
                        label = "$folder ($count)",
                        selected = selectedFolder == folder,
                        onClick = { onSelectFolder(if (selectedFolder == folder) null else folder) }
                    )
                }
                if (watched.isNotEmpty() || viewingWatched) {
                    item {
                        FilterChip(
                            selected = viewingWatched,
                            onClick = {
                                onSelectFolder(if (viewingWatched) null else WATCHED_FILTER_SENTINEL)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = "$watchedLabel (${watched.size})",
                                    fontSize = 13.sp,
                                    fontWeight = if (viewingWatched) FontWeight.SemiBold else FontWeight.Normal
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MinimalColors.SurfaceElevated,
                                labelColor = TextPrimary,
                                iconColor = TextSecondary,
                                selectedContainerColor = MinimalColors.PillActiveBg,
                                selectedLabelColor = MinimalColors.PillActiveFg,
                                selectedLeadingIconColor = MinimalColors.PillActiveFg
                            ),
                            border = null,
                            shape = RoundedCornerShape(8.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (viewingWatched) "Tippe Haken zum Wiederherstellen" else "Sortierung: ${sortMode.label}",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                val cleanupLabel = when (deleteDelayHours) {
                    0 -> "Auto-Löschen: Sofort"
                    -1 -> "Auto-Löschen: Aus"
                    else -> "Auto-Löschen: nach ${VideoStore.formatDeleteDelayPhrase(deleteDelayHours)}"
                }
                Text(
                    text = cleanupLabel,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal
                )
            }

            if (viewingWatched && watched.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = { showDeleteAllWatchedConfirm = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Alle jetzt löschen", color = TextPrimary, fontSize = 12.sp)
                    }
                }
            }
        }

        val showCategoryCubes = sortMode == SortMode.CATEGORIES &&
            selectedFolder == null &&
            searchQuery.isBlank() &&
            items.isNotEmpty()

        if (showCategoryCubes) {
            val cubes = remember(unwatched, inProgress, watched, folderCounts) {
                buildList {
                    // 1. Always first: Recently watched / in progress
                    if (inProgress.isNotEmpty()) {
                        add(
                            CategoryCubeData(
                                id = IN_PROGRESS_FILTER_SENTINEL,
                                title = "Zuletzt geschaut",
                                count = inProgress.size,
                                subtitle = "${inProgress.size} angefangen",
                                coverThumb = inProgress.firstOrNull { it.thumbnailFile != null }?.thumbnailFile,
                                isWatchedBucket = false,
                            )
                        )
                    }
                    // 2. Categories ordered by highest video count descending (shows get their own section)
                    for ((folder, count) in folderCounts) {
                        val folderItems = unwatched.filter { it.folder == folder }
                        val coverItem = folderItems.firstOrNull { it.thumbnailFile != null } ?: folderItems.firstOrNull()
                        val inProgressCount = folderItems.count { it.isInProgress }
                        add(
                            CategoryCubeData(
                                id = folder,
                                title = folder,
                                count = count,
                                subtitle = if (inProgressCount > 0) "$count · $inProgressCount angefangen" else "$count",
                                coverThumb = coverItem?.thumbnailFile,
                                isWatchedBucket = false,
                            )
                        )
                    }
                    // 3. Always last at the very bottom: finished / watched videos
                    if (watched.isNotEmpty()) {
                        add(
                            CategoryCubeData(
                                id = WATCHED_FILTER_SENTINEL,
                                title = watchedLabel,
                                count = watched.size,
                                subtitle = "${watched.size} fertig",
                                coverThumb = watched.firstOrNull { it.thumbnailFile != null }?.thumbnailFile,
                                isWatchedBucket = true,
                            )
                        )
                    }
                }
            }

            val isAudioPane = watchedLabel == "Gehört"
            val randomLabel = if (isAudioPane) "Zufällige Folge abspielen" else "Zufälliges Video abspielen"
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (unwatched.isNotEmpty()) {
                    item(span = { GridItemSpan(2) }, key = "__random_cube_btn__") {
                        RandomMediaButton(
                            label = randomLabel,
                            count = unwatched.size,
                            onClick = {
                                val films = unwatched.filter { !it.isSeries }.ifEmpty { unwatched }
                                val pool = films.filter { !it.isInProgress }.ifEmpty { films }
                                onOpenItem(pool.random())
                            }
                        )
                    }
                }
                gridItems(cubes.filter { !it.isWatchedBucket }, key = { it.id }) { cube ->
                    CategoryCubeCard(
                        cube = cube,
                        onClick = { onSelectFolder(cube.id) }
                    )
                }
                gridItems(cubes.filter { it.isWatchedBucket }, key = { it.id }) { cube ->
                    CategoryCubeCard(
                        cube = cube,
                        onClick = { onSelectFolder(cube.id) }
                    )
                }
            }
        } else if (displayed.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = when {
                            items.isEmpty() -> emptyMessage
                            viewingWatched -> "Noch keine Einträge in „$watchedLabel“"
                            else -> "Keine Treffer"
                        },
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }
            }
        } else {
            val isAudioPane = watchedLabel == "Gehört"
            val showRandomInList = !viewingWatched && displayed.count { !it.isSeries } > 1 && selectedFolder != IN_PROGRESS_FILTER_SENTINEL
            val randomLabel = when {
                selectedFolder != null -> "Zufällig aus $selectedFolder"
                isAudioPane -> "Zufällige Folge abspielen"
                else -> "Zufälliges Video abspielen"
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (showRandomInList) {
                    item(key = "__random_list_btn_top__") {
                        RandomMediaButton(
                            label = randomLabel,
                            count = displayed.size,
                            onClick = {
                                val films = displayed.filter { !it.isSeries }
                                val pool = films.filter { !it.isInProgress }.ifEmpty { films }
                                onOpenItem(pool.random())
                            }
                        )
                    }
                }
                displayed.forEachIndexed { index, item ->
                if (item.isSeries && item.show != displayed.getOrNull(index - 1)?.show) {
                    item(key = "show:" + item.show) {
                        Text(
                            text = item.show,
                            color = MinimalColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 4.dp, top = if (index == 0) 0.dp else 10.dp)
                        )
                    }
                }
                item(key = item.relativePath) {
                    MediaCard(
                        item = item,
                        watchedNote = if (item.isWatched) {
                            VideoStore.remainingDeleteText(context, item.watchedAt, item.isKept)
                        } else {
                            null
                        },
                        onClick = { onOpenItem(item) },
                        onSelectRating = { rating ->
                            VideoStore.setRating(
                                context = context,
                                file = item.file,
                                key = item.relativePath,
                                title = item.title,
                                rating = rating,
                                syncIfWatched = true,
                            )
                            onReload()
                        },
                        onToggleKept = {
                            val nowKept = VideoStore.toggleKept(context, item.relativePath, item.file)
                            onReload()
                            scope.launch {
                                snackbarHostState.currentSnackbarData?.dismiss()
                                snackbarHostState.showSnackbar(
                                    if (nowKept) "„${item.title}“ wird dauerhaft behalten (nie löschen)"
                                    else "„${item.title}“: Behalten aufgehoben"
                                )
                            }
                        },
                        onToggleWatched = {
                            if (item.isWatched) {
                                VideoStore.unmarkWatched(context, item.relativePath, item.file)
                                onReload()
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar("„${item.title}“ wiederhergestellt")
                                }
                            } else if (confirmMarkWatched) {
                                pendingMarkRating = item.rating.takeIf { it != VideoRating.NONE } ?: VideoRating.NEUTRAL
                                pendingMarkItem = item
                            } else {
                                performMarkWatched(
                                    item = item,
                                    rating = item.rating.takeIf { it != VideoRating.NONE } ?: VideoRating.NEUTRAL
                                )
                            }
                        }
                    )
                }
                }
            }
        }
    }

    val confirmTarget = pendingMarkItem
    if (confirmTarget != null) {
        val delayNote = when (deleteDelayHours) {
            0 -> "Die Datei wird sofort gelöscht."
            -1 -> "Bleibt in „$watchedLabel“ gespeichert."
            else -> "Bleibt noch ${VideoStore.formatDeleteDelayPhrase(deleteDelayHours)} in „$watchedLabel“ abspielbar & wiederherstellbar."
        }
        AlertDialog(
            onDismissRequest = { pendingMarkItem = null },
            containerColor = MinimalColors.SurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Als ${watchedLabel.lowercase()} markieren?", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = confirmTarget.title,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = delayNote,
                        color = TextSecondary,
                        fontSize = 12.sp
                    )
                    if (confirmTarget.youtubeId != null) {
                        Text(
                            text = "Bewertung",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        ExpandedRatingSegmentedControl(
                            selectedRating = pendingMarkRating,
                            onSelect = { pendingMarkRating = it }
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMarkItem = null }) {
                    Text("Abbrechen", color = TextSecondary)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = confirmTarget
                        val chosenRating = pendingMarkRating
                        pendingMarkItem = null
                        performMarkWatched(target, chosenRating)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MinimalColors.PillActiveBg,
                        contentColor = MinimalColors.PillActiveFg
                    )
                ) {
                    Text("Bestätigen", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }

    if (showDeleteAllWatchedConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteAllWatchedConfirm = false },
            containerColor = MinimalColors.SurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Alle geschauten löschen?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "Alle ${watched.size} Einträge in „$watchedLabel“ werden dauerhaft vom Gerät (und über Syncthing) gelöscht.",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllWatchedConfirm = false }) {
                    Text("Abbrechen", color = TextSecondary)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllWatchedConfirm = false
                        scope.launch(Dispatchers.IO) {
                            val count = VideoStore.deleteAllWatchedNow(context)
                            withContext(Dispatchers.Main) {
                                onReload()
                                snackbarHostState.showSnackbar("$count Dateien gelöscht")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MinimalColors.PillActiveBg,
                        contentColor = MinimalColors.PillActiveFg
                    )
                ) {
                    Text("Jetzt löschen", fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun BooksPane(
    books: List<BookItem>,
    selectedGenre: String?,
    onSelectGenre: (String?) -> Unit,
    selectedLang: String?,
    onSelectLang: (String?) -> Unit,
    tileView: Boolean,
    searchQuery: String,
    onOpenBook: (BookItem) -> Unit,
    onToggleRead: (BookItem) -> Unit,
    onDeleteBook: (BookItem) -> Unit,
    onKeepBook: (BookItem) -> Unit,
) {
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<BookItem?>(null) }
    var pendingFinish by remember { mutableStateOf<BookItem?>(null) }
    var selectedBookPath by remember { mutableStateOf<String?>(null) }
    val selectedBook = remember(books, selectedBookPath) {
        selectedBookPath?.let { path -> books.firstOrNull { it.relativePath == path } }
    }
    BackHandler(enabled = selectedBook != null || selectedGenre != null) {
        if (selectedBook != null) selectedBookPath = null else onSelectGenre(null)
    }
    val langFiltered = remember(books, selectedLang) {
        if (selectedLang == null) books else books.filter { it.language == selectedLang }
    }
    val unreadBooks = remember(langFiltered) { langFiltered.filter { !it.isRead } }
    val recentCount = remember(langFiltered) { langFiltered.count { it.lastOpenedAt > 0L } }
    val readCount = remember(langFiltered) { langFiltered.count { it.isRead } }
    val deCount = remember(books) { books.count { it.language == "de" } }
    val enCount = remember(books) { books.count { it.language == "en" } }

    val genreCounts = remember(unreadBooks) {
        unreadBooks.groupingBy { it.genre }.eachCount()
            .entries
            .sortedByDescending { it.value }
    }

    LaunchedEffect(genreCounts, recentCount, readCount) {
        val validGenres = genreCounts.map { it.key }.toSet()
        if (selectedGenre == BOOK_RECENT_SENTINEL && recentCount == 0) {
            onSelectGenre(null)
        } else if (selectedGenre == BOOK_READ_SENTINEL && readCount == 0) {
            onSelectGenre(null)
        } else if (selectedGenre != null && selectedGenre != BOOK_RECENT_SENTINEL && selectedGenre != BOOK_READ_SENTINEL && selectedGenre !in validGenres) {
            onSelectGenre(null)
        }
    }

    val displayed = remember(langFiltered, unreadBooks, selectedGenre, searchQuery) {
        val pool = when (selectedGenre) {
            null -> unreadBooks
            BOOK_RECENT_SENTINEL -> langFiltered.filter { it.lastOpenedAt > 0L }.sortedByDescending { it.lastOpenedAt }
            BOOK_READ_SENTINEL -> langFiltered.filter { it.isRead }
            else -> unreadBooks.filter { it.genre == selectedGenre }
        }
        val searched = pool.filter { b ->
            searchQuery.isBlank() ||
                b.title.contains(searchQuery, ignoreCase = true) ||
                b.author.contains(searchQuery, ignoreCase = true) ||
                b.genre.contains(searchQuery, ignoreCase = true)
        }
        if (selectedGenre == BOOK_RECENT_SENTINEL) {
            searched
        } else {
            searched.sortedWith(compareBy(NaturalOrder) { it.title })
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Genre chips row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                CategoryChip(
                    label = "Alle (${unreadBooks.size})",
                    selected = selectedGenre == null,
                    onClick = { onSelectGenre(null) }
                )
            }
            if (recentCount > 0) {
                item {
                    CategoryChip(
                        label = "Zuletzt ($recentCount)",
                        selected = selectedGenre == BOOK_RECENT_SENTINEL,
                        onClick = { onSelectGenre(if (selectedGenre == BOOK_RECENT_SENTINEL) null else BOOK_RECENT_SENTINEL) }
                    )
                }
            }
            item {
                CategoryChip(
                    label = "Manga-Radar",
                    selected = false,
                    onClick = { context.startActivity(android.content.Intent(context, MangaRadarActivity::class.java)) }
                )
            }
            items(genreCounts, key = { it.key }) { (genre, count) ->
                CategoryChip(
                    label = "$genre ($count)",
                    selected = selectedGenre == genre,
                    onClick = { onSelectGenre(if (selectedGenre == genre) null else genre) }
                )
            }
            if (readCount > 0) {
                item {
                    FilterChip(
                        selected = selectedGenre == BOOK_READ_SENTINEL,
                        onClick = { onSelectGenre(if (selectedGenre == BOOK_READ_SENTINEL) null else BOOK_READ_SENTINEL) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = { Text("Gelesen ($readCount)", fontSize = 13.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MinimalColors.SurfaceElevated,
                            labelColor = TextPrimary,
                            iconColor = TextSecondary,
                            selectedContainerColor = MinimalColors.PillActiveBg,
                            selectedLabelColor = MinimalColors.PillActiveFg,
                            selectedLeadingIconColor = MinimalColors.PillActiveFg
                        ),
                        border = null,
                        shape = RoundedCornerShape(8.dp)
                    )
                }
            }
        }

        // Language filter & count bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${displayed.size} Bücher",
                color = TextSecondary,
                fontSize = 11.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    null to "Alle",
                    "de" to "DE ($deCount)",
                    "en" to "EN ($enCount)"
                ).forEach { (code, label) ->
                    val active = selectedLang == code
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) MinimalColors.PillActiveBg else MinimalColors.SurfaceElevated)
                            .clickable { onSelectLang(code) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) MinimalColors.PillActiveFg else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        val showTiles = tileView && selectedGenre == null && searchQuery.isBlank() && books.isNotEmpty()
        if (showTiles) {
            val readBooks = remember(langFiltered) { langFiltered.filter { it.isRead } }
            val recentBooks = remember(langFiltered) { langFiltered.filter { it.lastOpenedAt > 0L }.sortedByDescending { it.lastOpenedAt } }
            val extracted by produceState(emptyMap<String, File>(), genreCounts) {
                value = withContext(Dispatchers.IO) {
                    genreCounts.mapNotNull { (g, _) ->
                        unreadBooks.asSequence().filter { it.genre == g }.take(5)
                            .firstNotNullOfOrNull { BookStore.getOrExtractEpubCover(context, it.file) }?.let { g to it }
                    }.toMap()
                }
            }
            fun cover(list: List<BookItem>) = list.asSequence().take(40).firstNotNullOfOrNull { BookStore.cachedCover(context, it.file) }
            val cubes = remember(unreadBooks, readBooks, recentBooks, genreCounts, extracted) {
                buildList {
                    if (recentBooks.isNotEmpty()) add(
                        CategoryCubeData(BOOK_RECENT_SENTINEL, "Zuletzt gelesen", recentBooks.size, "${recentBooks.size} angefangen", cover(recentBooks), false)
                    )
                    for ((genre, count) in genreCounts) {
                        add(CategoryCubeData(genre, genre, count, "$count", extracted[genre] ?: cover(unreadBooks.filter { it.genre == genre }), false))
                    }
                    if (readBooks.isNotEmpty()) add(
                        CategoryCubeData(BOOK_READ_SENTINEL, "Gelesen", readBooks.size, "${readBooks.count { it.isKept }} behalten", cover(readBooks), true)
                    )
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItems(cubes, key = { it.id }) { cube ->
                    CategoryCubeCard(cube = cube, onClick = { onSelectGenre(cube.id) })
                }
            }
        } else if (displayed.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = if (books.isEmpty()) "Noch keine Bücher in Documents/Buecher" else "Keine Treffer",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(displayed, key = { it.relativePath }) { book ->
                    BookCard(
                        book = book,
                        onClick = { selectedBookPath = book.relativePath },
                        onToggleRead = { if (book.isRead) onToggleRead(book) else pendingFinish = book },
                        onLongClick = { pendingDelete = book },
                        showDelete = selectedGenre == BOOK_READ_SENTINEL,
                    )
                }
            }
        }
    }

    if (selectedBook != null) {
        BookDetailView(
            book = selectedBook,
            onBack = { selectedBookPath = null },
            onRead = { onOpenBook(selectedBook) },
            onToggleRead = {
                if (selectedBook.isRead) onToggleRead(selectedBook) else pendingFinish = selectedBook
            },
            onDelete = { pendingDelete = selectedBook },
        )
    }
    }

    pendingFinish?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingFinish = null },
            containerColor = MinimalColors.SurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Fertig gelesen", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "„${book.title}“ behalten oder löschen?\n\nBehalten: bleibt im Regal „Gelesen“ auf Handy und Laptop.",
                    fontSize = 14.sp
                )
            },
            dismissButton = {
                TextButton(onClick = {
                    if (selectedBookPath == book.relativePath) selectedBookPath = null
                    onDeleteBook(book)
                    pendingFinish = null
                }) {
                    Text("Löschen", color = MinimalColors.ProgressRed)
                }
            },
            confirmButton = {
                Button(
                    onClick = { onKeepBook(book); pendingFinish = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MinimalColors.PillActiveBg, contentColor = MinimalColors.PillActiveFg)
                ) { Text("Behalten", fontWeight = FontWeight.SemiBold) }
            }
        )
    }

    pendingDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = MinimalColors.SurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Buch löschen?", fontWeight = FontWeight.SemiBold) },
            text = { Text("„${book.title}“ wird vom Handy und vom Laptop gelöscht.", fontSize = 14.sp) },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Abbrechen", color = TextSecondary) }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (selectedBookPath == book.relativePath) selectedBookPath = null
                    onDeleteBook(book)
                    pendingDelete = null
                }) {
                    Text("Löschen", color = MinimalColors.ProgressRed, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailView(
    book: BookItem,
    onBack: () -> Unit,
    onRead: () -> Unit,
    onToggleRead: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var coverFile by remember(book.file.absolutePath) { mutableStateOf<File?>(BookStore.cachedCover(context, book.file)) }
    var description by remember(book.relativePath) { mutableStateOf(book.description) }
    var subjects by remember(book.relativePath) { mutableStateOf(book.subjects) }
    var expanded by remember(book.relativePath) { mutableStateOf(false) }
    var hasOverflow by remember(book.relativePath) { mutableStateOf(false) }

    LaunchedEffect(book.file.absolutePath) {
        withContext(Dispatchers.IO) {
            val c = BookStore.getOrExtractEpubCover(context, book.file)
            val (d, s) = BookStore.readEpubDetails(book)
            withContext(Dispatchers.Main) {
                coverFile = c
                if (description.isBlank() && d.isNotBlank()) description = d
                if (subjects.isEmpty() && s.isNotEmpty()) subjects = s
            }
        }
    }

    val categories = remember(book.genre, subjects) {
        buildList {
            if (book.genre.isNotBlank()) add(book.genre)
            subjects.forEach { s ->
                if (none { it.equals(s, ignoreCase = true) }) add(s)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MinimalColors.Bg)
            .clickable(enabled = true, onClick = {}) // prevent click-through
    ) {
        // Top action bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Zurück",
                    tint = TextPrimary,
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onToggleRead) {
                Icon(
                    imageVector = if (book.isKept) Icons.Default.Bookmark else Icons.Default.Check,
                    contentDescription = if (book.isRead) "Als ungelesen markieren" else "Als gelesen markieren",
                    tint = if (book.isRead) TextPrimary else TextSecondary,
                    modifier = Modifier.size(if (book.isKept) 22.dp else 25.dp),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Löschen",
                    tint = TextSecondary,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(top = 4.dp, bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Centered Cover
            Box(
                modifier = Modifier
                    .size(width = 164.dp, height = 242.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MinimalColors.SurfaceElevated)
                    .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val cover = coverFile
                if (cover != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(cover)
                            .crossfade(true)
                            .build(),
                        contentDescription = book.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // Book Title
            Text(
                text = book.title,
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                lineHeight = 26.sp,
                modifier = Modifier.widthIn(max = 420.dp),
            )

            // Author
            if (book.author.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = book.author,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
            }

            // Categories
            if (categories.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    modifier = Modifier.widthIn(max = 460.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    categories.forEachIndexed { idx, cat ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (idx == 0) MinimalColors.SurfaceElevated else MinimalColors.Surface)
                                .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(50))
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = cat,
                                color = if (idx == 0) TextPrimary else TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Format / Language / Size subtle line
            Spacer(Modifier.height(8.dp))
            val metaBits = buildList {
                if (book.language.isNotBlank()) add(book.language.uppercase())
                add(book.extension)
                if (book.sizeBytes > 0L) add(VideoStore.formatSize(book.sizeBytes))
                if (book.isKept) add("Behalten") else if (book.isRead) add("Gelesen")
            }
            Text(
                text = metaBits.joinToString(" · "),
                color = MinimalColors.TextMuted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )

            // Primary Read CTA + Reading Progress bar
            Spacer(Modifier.height(18.dp))
            val detailPct = (book.progressFraction * 100f).toInt().coerceIn(0, 100)
            val showDetailProgress = book.progressFraction > 0.005f && !book.isRead
            Button(
                onClick = onRead,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MinimalColors.PillActiveBg,
                    contentColor = MinimalColors.PillActiveFg,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 320.dp)
                    .height(46.dp),
            ) {
                Text(
                    text = when {
                        showDetailProgress -> "Weiterlesen · $detailPct %"
                        book.lastOpenedAt > 0L && !book.isRead -> "Weiterlesen"
                        else -> "Lesen"
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (showDetailProgress) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 320.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x2EFFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(book.progressFraction.coerceIn(0f, 1f))
                                .height(3.5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MinimalColors.TextPrimary)
                        )
                    }
                    Text(
                        text = "$detailPct %",
                        color = MinimalColors.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Expandable Klappentext / Description
            Spacer(Modifier.height(18.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MinimalColors.SurfaceElevated)
                    .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(14.dp))
                    .animateContentSize()
                    .clickable(enabled = description.isNotBlank() && (hasOverflow || expanded)) {
                        expanded = !expanded
                    }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Klappentext",
                        color = MinimalColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    if (description.isNotBlank() && (hasOverflow || expanded)) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (expanded) "Einklappen" else "Ausklappen",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (description.isNotBlank()) {
                    Text(
                        text = description,
                        color = TextPrimary,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        maxLines = if (expanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!expanded) hasOverflow = result.hasVisualOverflow
                        },
                    )
                    if (hasOverflow || expanded) {
                        Text(
                            text = if (expanded) "Weniger anzeigen" else "Mehr anzeigen",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                } else {
                    Text(
                        text = "Für dieses Buch ist kein Klappentext hinterlegt.",
                        color = MinimalColors.TextMuted,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

/** "Band 2" < "Band 10": compares digit runs numerically, everything else case-insensitively. */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BookCard(
    book: BookItem,
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
    onLongClick: () -> Unit,
    showDelete: Boolean,
) {
    val context = LocalContext.current
    var coverFile by remember(book.file.absolutePath) { mutableStateOf<File?>(null) }

    LaunchedEffect(book.file.absolutePath) {
        coverFile = withContext(Dispatchers.IO) {
            BookStore.getOrExtractEpubCover(context, book.file)
        }
    }

    val progressPct = kotlin.math.round(book.progressFraction * 100f).toInt().coerceIn(0, 100)
    val showProgress = book.progressFraction > 0.005f && !book.isRead

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 50.dp, height = 72.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(0xFF262630)),
                contentAlignment = Alignment.Center
            ) {
                val cover = coverFile
                if (cover != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(cover)
                            .crossfade(true)
                            .build(),
                        contentDescription = book.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 19.sp
                )
                if (book.author.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = book.author,
                        color = TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(3.dp))
                val langTag = if (book.language.isNotBlank()) " · ${book.language.uppercase()}" else ""
                val recentTag = if (book.lastOpenedAt > 0L && !book.isRead) " · Zuletzt gelesen" else ""
                Text(
                    text = "${book.genre}$langTag · ${book.extension}$recentTag",
                    color = if (book.lastOpenedAt > 0L && !book.isRead) TextPrimary else MinimalColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (showProgress) {
                Text(
                    text = "${progressPct.coerceAtLeast(1)} %",
                    color = MinimalColors.TextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            if (showDelete) {
                IconButton(onClick = onLongClick, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "Löschen",
                        tint = MinimalColors.TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            IconButton(onClick = onToggleRead, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = if (book.isKept) Icons.Default.Bookmark else Icons.Default.Check,
                    contentDescription = "Als gelesen markieren",
                    tint = if (book.isRead) TextPrimary else MinimalColors.TextMuted,
                    modifier = Modifier.size(if (book.isKept) 21.dp else 25.dp)
                )
            }
        }

        if (showProgress) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(0x28FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(book.progressFraction.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(MinimalColors.TextPrimary)
                )
            }
        }
    }
}

@Composable
private fun MiniNowPlayingBar(
    meta: ActiveMediaMeta,
    isPlaying: Boolean,
    progressFraction: Float,
    castStatusLabel: String? = null,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MinimalColors.SurfaceElevated)
    ) {
        // Crisp red playback progress hairline along top edge of mini-player
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.5.dp)
                .background(MinimalColors.Hairline)
        ) {
            if (progressFraction > 0.001f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .height(2.5.dp)
                        .background(MinimalColors.ProgressRed)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val thumb = meta.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
            if (thumb != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(thumb).build(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 52.dp, height = 32.dp)
                        .clip(RoundedCornerShape(5.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(width = 52.dp, height = 32.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(MinimalColors.Surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (meta.isAudio) Icons.Default.Headphones else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = meta.title,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = castStatusLabel ?: if (isPlaying) "Läuft · ${meta.folder}" else "Pausiert · ${meta.folder}",
                    color = if (castStatusLabel != null) Color(0xFF86EFAC) else TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(onClick = onTogglePlay, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Abspielen",
                    tint = TextPrimary
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Schließen",
                    tint = TextSecondary
                )
            }
        }
    }
}

private data class CategoryCubeData(
    val id: String,
    val title: String,
    val count: Int,
    val subtitle: String,
    val coverThumb: File?,
    val isWatchedBucket: Boolean,
)

@Composable
private fun RandomMediaButton(
    label: String,
    count: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MinimalColors.SurfaceElevated)
            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Shuffle,
            contentDescription = null,
            tint = TextPrimary,
            modifier = Modifier.size(19.dp),
        )
        Text(
            text = label,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count",
            color = MinimalColors.TextMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun CategoryCubeCard(
    cube: CategoryCubeData,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.12f)
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        if (cube.coverThumb != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(cube.coverThumb)
                    .crossfade(true)
                    .build(),
                contentDescription = cube.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (cube.isWatchedBucket) 0.25f else 0.42f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0x330A0A0C), Color(0xE60A0A0C))
                    )
                )
        )

        if (cube.isWatchedBucket) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .size(18.dp)
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = cube.title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 19.sp
            )
            Text(
                text = cube.subtitle,
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// Einstellungen: eine Zeile, gleich breite Felder, ausgewähltes hell hinterlegt
@Composable
private fun SegmentRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MinimalColors.Surface)
            .padding(3.dp),
        content = content
    )
}

@Composable
private fun RowScope.Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) MinimalColors.PillActiveBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Text(
            label,
            color = if (selected) MinimalColors.PillActiveFg else TextSecondary,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun CategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MinimalColors.SurfaceElevated,
            labelColor = TextSecondary,
            selectedContainerColor = MinimalColors.PillActiveBg,
            selectedLabelColor = MinimalColors.PillActiveFg
        ),
        border = null,
        shape = RoundedCornerShape(8.dp)
    )
}

@Composable
private fun MediaCard(
    item: VideoItem,
    watchedNote: String?,
    onClick: () -> Unit,
    onSelectRating: (VideoRating) -> Unit,
    onToggleKept: () -> Unit,
    onToggleWatched: () -> Unit,
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark)
            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(MinimalColors.Bg)
                .alpha(if (item.isWatched) 0.6f else 1f)
        ) {
            if (item.thumbnailFile != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(item.thumbnailFile)
                        .crossfade(true)
                        .build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (item.kind == MediaKind.VIDEO) {
                FallbackVideoThumbnail(
                    file = item.file,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize().background(MinimalColors.SurfaceElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            if (item.kind == MediaKind.AUDIO) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xBF000000))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(12.dp)
                    )
                    Text("Audio", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            val durText = VideoStore.formatDuration(item.durationMs)
            if (durText.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xBF000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = durText,
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (item.progressFraction > 0.005f && !item.isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .background(Color(0x40FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction)
                            .height(3.5.dp)
                            .background(MinimalColors.ProgressRed)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = item.title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 20.sp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val detail = when {
                    watchedNote != null -> watchedNote
                    item.isKept && item.isInProgress -> "Behalten · Weiter bei ${VideoStore.formatDuration(item.positionMs)}"
                    item.isKept -> "Behalten · ${VideoStore.formatSize(item.sizeBytes)}"
                    item.isInProgress -> "Weiter bei ${VideoStore.formatDuration(item.positionMs)}"
                    else -> VideoStore.formatSize(item.sizeBytes)
                }
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = item.folder,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = detail,
                        color = if (item.isInProgress) TextPrimary.copy(alpha = 0.78f) else MinimalColors.TextMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactRatingSegmentedControl(
                        selectedRating = item.rating,
                        onSelect = onSelectRating
                    )

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (item.isKept) MinimalColors.PillActiveBg else MinimalColors.SurfaceElevated)
                            .border(
                                width = 0.75.dp,
                                color = if (item.isKept) MinimalColors.PillActiveBg else MinimalColors.Hairline,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable(onClick = onToggleKept),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (item.isKept) Icons.Default.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (item.isKept) "Behalten aufheben" else "Dauerhaft behalten (nie löschen)",
                            tint = if (item.isKept) MinimalColors.PillActiveFg else MinimalColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (item.isWatched) MinimalColors.PillActiveBg else MinimalColors.SurfaceElevated)
                            .border(
                                width = 0.75.dp,
                                color = if (item.isWatched) MinimalColors.PillActiveBg else MinimalColors.Hairline,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable(onClick = onToggleWatched),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = if (item.isWatched) "Wiederherstellen" else "Als geschaut markieren",
                            tint = if (item.isWatched) MinimalColors.PillActiveFg else MinimalColors.TextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FallbackVideoThumbnail(
    file: File,
    modifier: Modifier = Modifier,
) {
    var bitmap by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(file.absolutePath) {
        bitmap = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.getFrameAtTime(5_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFF18181D)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0x33FFFFFF)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

@Composable
private fun PermissionPrompt(
    modifier: Modifier = Modifier,
    onGrant: () -> Unit,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Speicherzugriff benötigt",
                color = TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "OfflineMedia braucht Zugriff auf alle Dateien, um Videos, Podcasts, Hörspiele & Bücher offline anzuzeigen.",
                color = TextSecondary,
                fontSize = 14.sp
            )
            Button(
                onClick = onGrant,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MinimalColors.PillActiveBg,
                    contentColor = MinimalColors.PillActiveFg
                )
            ) {
                Text("Zugriff erlauben", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun checkStoragePermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}
