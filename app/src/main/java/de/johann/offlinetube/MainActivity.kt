package de.johann.offlinetube

import android.content.ComponentName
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
}

private const val BOOK_RECENT_SENTINEL = "__BOOK_RECENT__"
private const val BOOK_READ_SENTINEL = "__BOOK_READ__"
private const val WATCHED_FILTER_SENTINEL = "__WATCHED__"

private val BgDark = Color(0xFF0F0F0F)
private val CardDark = Color(0xFF1A1A1E)
private val BarDark = Color(0xFF151519)
private val AccentRed = Color(0xFFFF3B3B)
private val AccentGreen = Color(0xFF34D399)
private val TextPrimary = Color(0xFFF4F4F5)
private val TextSecondary = Color(0xFFA1A1AA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentRed,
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

@OptIn(ExperimentalMaterial3Api::class)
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

    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(SortMode.RESUME_FIRST) }
    var showSettings by remember { mutableStateOf(false) }
    var deleteDelayDays by remember { mutableIntStateOf(VideoStore.getDeleteDelayDays(context)) }
    var watchedPercent by remember { mutableIntStateOf(VideoStore.getWatchedThresholdPercent(context)) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    // Background playback state for Mini Now-Playing bar
    var mediaController by remember { mutableStateOf<MediaController?>(null) }
    var nowPlayingMeta by remember { mutableStateOf<ActiveMediaMeta?>(PlaybackService.currentMeta) }
    var isBgPlaying by remember { mutableStateOf(false) }

    fun reload() {
        hasPermission = checkStoragePermission()
        nowPlayingMeta = PlaybackService.currentMeta
        refreshTrigger++
    }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isBgPlaying = isPlaying
                nowPlayingMeta = PlaybackService.currentMeta
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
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
            isBgPlaying = mc.isPlaying
            nowPlayingMeta = if (mc.mediaItemCount > 0 && mc.playbackState != Player.STATE_IDLE) {
                PlaybackService.currentMeta
            } else {
                null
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
                    MiniNowPlayingBar(
                        meta = active,
                        isPlaying = isBgPlaying,
                        onOpen = onReopenActivePlayer,
                        onTogglePlay = {
                            val mc = mediaController ?: return@MiniNowPlayingBar
                            if (mc.isPlaying) mc.pause() else mc.play()
                        },
                        onClose = {
                            mediaController?.stop()
                            mediaController?.clearMediaItems()
                            PlaybackService.currentMeta = null
                            nowPlayingMeta = null
                            isBgPlaying = false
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
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            indicatorColor = AccentRed.copy(alpha = 0.25f),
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
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            indicatorColor = AccentRed.copy(alpha = 0.25f),
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                    NavigationBarItem(
                        selected = activeTab == MainTab.BOOKS,
                        onClick = { activeTab = MainTab.BOOKS },
                        icon = { Icon(Icons.Default.MenuBook, contentDescription = "Bücher") },
                        label = {
                            Text(
                                if (allBooks.isNotEmpty()) "Bücher (${allBooks.size})" else "Bücher",
                                fontSize = 11.sp
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            indicatorColor = AccentRed.copy(alpha = 0.25f),
                            unselectedIconColor = TextSecondary,
                            unselectedTextColor = TextSecondary
                        )
                    )
                }
            }
        },
        topBar = {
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
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(hint, color = TextSecondary, fontSize = 14.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentRed,
                                unfocusedBorderColor = Color(0xFF333338),
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                cursorColor = AccentRed
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(AccentRed),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "OfflineMedia",
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                        }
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
                    if (activeTab != MainTab.BOOKS) {
                        IconButton(onClick = {
                            val modes = SortMode.entries
                            sortMode = modes[(modes.indexOf(sortMode) + 1) % modes.size]
                        }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sortieren",
                                tint = TextPrimary
                            )
                        }
                    }
                    IconButton(onClick = { reload() }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Aktualisieren",
                            tint = TextPrimary
                        )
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
                        deleteDelayDays = deleteDelayDays,
                        watchedLabel = "Geschaut",
                        emptyMessage = "Noch keine Videos in Movies/YouTube",
                        onOpenItem = onOpenVideo,
                        onReload = { reload() },
                        snackbarHostState = snackbarHostState
                    )

                    MainTab.AUDIO -> MediaListPane(
                        items = allMedia.filter { it.kind == MediaKind.AUDIO },
                        selectedFolder = selectedAudioFolder,
                        onSelectFolder = { selectedAudioFolder = it },
                        searchQuery = searchQuery,
                        sortMode = sortMode,
                        deleteDelayDays = deleteDelayDays,
                        watchedLabel = "Gehört",
                        emptyMessage = "Noch keine Podcasts oder Hörspiele geladen.\n\nLege am Laptop einfach Audio-Dateien in ~/Medien/Podcasts oder ~/Medien/Hoerbuecher — sie landen über Syncthing automatisch hier!",
                        onOpenItem = onOpenVideo,
                        onReload = { reload() },
                        snackbarHostState = snackbarHostState
                    )

                    MainTab.BOOKS -> BooksPane(
                        books = allBooks,
                        selectedGenre = selectedBookGenre,
                        onSelectGenre = { selectedBookGenre = it },
                        selectedLang = selectedBookLang,
                        onSelectLang = { selectedBookLang = it },
                        searchQuery = searchQuery,
                        onOpenBook = { book ->
                            BookStore.openBookInReader(context, book)
                            reload()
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
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = Color(0xFF1F1F23),
            titleContentColor = Color.White,
            textContentColor = Color(0xFFCCCCCC),
            title = { Text("Einstellungen", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Geschaute Videos & Audio löschen:",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(2 to "2 Tage", 0 to "Sofort", -1 to "Nie").forEach { (days, label) ->
                                CategoryChip(
                                    label = label,
                                    selected = deleteDelayDays == days,
                                    onClick = {
                                        deleteDelayDays = days
                                        VideoStore.setDeleteDelayDays(context, days)
                                    }
                                )
                            }
                        }
                        Text(
                            text = "Bücher werden nie automatisch gelöscht.",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Automatisch abhaken ab:",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(90 to "90%", 95 to "95%", 100 to "Ende").forEach { (pct, label) ->
                                CategoryChip(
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

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF141418))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Offline: ${allMedia.size} Videos/Audio (${VideoStore.formatSize(mediaBytes)}) • ${allBooks.size} Bücher (${VideoStore.formatSize(bookBytes)})",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "• Videos: Movies/YouTube\n• Audio: Music/Podcasts & Music/Hoerbuecher\n• Bücher: Documents/Buecher (öffnet im Reader)",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSettings = false
                    reload()
                }) {
                    Text("Fertig", color = AccentRed, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun MediaListPane(
    items: List<VideoItem>,
    selectedFolder: String?,
    onSelectFolder: (String?) -> Unit,
    searchQuery: String,
    sortMode: SortMode,
    deleteDelayDays: Int,
    watchedLabel: String,
    emptyMessage: String,
    onOpenItem: (VideoItem) -> Unit,
    onReload: () -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val unwatched = remember(items) { items.filter { !it.isWatched } }
    val watched = remember(items) { items.filter { it.isWatched }.sortedByDescending { it.watchedAt } }
    val folderCounts = remember(unwatched) {
        unwatched.groupingBy { it.folder }.eachCount().toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    LaunchedEffect(folderCounts, watched.size) {
        if (selectedFolder == WATCHED_FILTER_SENTINEL && watched.isEmpty()) {
            onSelectFolder(null)
        } else if (selectedFolder != null && selectedFolder != WATCHED_FILTER_SENTINEL && selectedFolder !in folderCounts) {
            onSelectFolder(null)
        }
    }

    val viewingWatched = selectedFolder == WATCHED_FILTER_SENTINEL

    val displayed = remember(unwatched, watched, selectedFolder, searchQuery, sortMode) {
        val pool = if (selectedFolder == WATCHED_FILTER_SENTINEL) {
            watched
        } else {
            unwatched.filter { selectedFolder == null || it.folder == selectedFolder }
        }
        val searched = pool.filter { item ->
            searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.folder.contains(searchQuery, ignoreCase = true)
        }
        if (selectedFolder == WATCHED_FILTER_SENTINEL) {
            searched
        } else {
            when (sortMode) {
                SortMode.RESUME_FIRST -> searched.sortedWith(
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
                items(folderCounts.entries.toList()) { (folder, count) ->
                    CategoryChip(
                        label = "$folder ($count)",
                        selected = selectedFolder == folder,
                        onClick = { onSelectFolder(if (selectedFolder == folder) null else folder) }
                    )
                }
                if (watched.isNotEmpty()) {
                    item {
                        FilterChip(
                            selected = viewingWatched,
                            onClick = {
                                onSelectFolder(if (viewingWatched) null else WATCHED_FILTER_SENTINEL)
                            },
                            label = {
                                Text(
                                    text = "✓ $watchedLabel (${watched.size})",
                                    fontSize = 13.sp,
                                    fontWeight = if (viewingWatched) FontWeight.SemiBold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = Color(0xFF192922),
                                labelColor = AccentGreen,
                                selectedContainerColor = AccentGreen,
                                selectedLabelColor = Color.Black
                            ),
                            border = null,
                            shape = RoundedCornerShape(10.dp)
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
                    text = if (viewingWatched) "Tippe ✓ zum Wiederherstellen" else "Sortierung: ${sortMode.label}",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                val cleanupLabel = when (deleteDelayDays) {
                    0 -> "Auto-Löschen: Sofort"
                    -1 -> "Auto-Löschen: AUS"
                    else -> "Auto-Löschen: nach $deleteDelayDays Tagen"
                }
                Text(
                    text = cleanupLabel,
                    color = if (deleteDelayDays >= 0) AccentGreen else TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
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
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                val count = VideoStore.deleteAllWatchedNow(context)
                                withContext(Dispatchers.Main) {
                                    onReload()
                                    snackbarHostState.showSnackbar("$count Dateien gelöscht")
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            tint = AccentRed,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Alle jetzt löschen", color = AccentRed, fontSize = 12.sp)
                    }
                }
            }
        }

        if (displayed.isEmpty()) {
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
                        text = if (items.isEmpty()) emptyMessage else "Keine Treffer",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(displayed, key = { it.relativePath }) { item ->
                    MediaCard(
                        item = item,
                        watchedNote = if (item.isWatched) {
                            VideoStore.remainingDeleteText(context, item.watchedAt)
                        } else {
                            null
                        },
                        onClick = { onOpenItem(item) },
                        onToggleWatched = {
                            if (item.isWatched) {
                                VideoStore.unmarkWatched(context, item.relativePath)
                                onReload()
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar("„${item.title}“ wiederhergestellt")
                                }
                            } else {
                                val deletedNow = VideoStore.markWatched(context, item.file, item.relativePath)
                                onReload()
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    if (deletedNow) {
                                        snackbarHostState.showSnackbar("„${item.title}“ gelöscht")
                                    } else {
                                        val suffix = if (deleteDelayDays > 0) " (Löschung in $deleteDelayDays Tagen)" else ""
                                        val res = snackbarHostState.showSnackbar(
                                            message = "Als ${watchedLabel.lowercase()} markiert$suffix",
                                            actionLabel = "Rückgängig",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            VideoStore.unmarkWatched(context, item.relativePath)
                                            onReload()
                                        }
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BooksPane(
    books: List<BookItem>,
    selectedGenre: String?,
    onSelectGenre: (String?) -> Unit,
    selectedLang: String?,
    onSelectLang: (String?) -> Unit,
    searchQuery: String,
    onOpenBook: (BookItem) -> Unit,
    onToggleRead: (BookItem) -> Unit,
) {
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
            searched.sortedWith(
                compareByDescending<BookItem> { it.lastOpenedAt > 0L }
                    .thenByDescending { it.lastOpenedAt }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
            )
        }
    }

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
                        label = { Text("✓ Gelesen ($readCount)", fontSize = 13.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color(0xFF192922),
                            labelColor = AccentGreen,
                            selectedContainerColor = AccentGreen,
                            selectedLabelColor = Color.Black
                        ),
                        border = null,
                        shape = RoundedCornerShape(10.dp)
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
                fontSize = 12.sp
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
                            .background(if (active) AccentRed else Color(0xFF222228))
                            .clickable { onSelectLang(code) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }

        if (displayed.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.MenuBook,
                        contentDescription = null,
                        tint = TextSecondary,
                        modifier = Modifier.size(48.dp)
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
                        onClick = { onOpenBook(book) },
                        onToggleRead = { onToggleRead(book) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BookCard(
    book: BookItem,
    onClick: () -> Unit,
    onToggleRead: () -> Unit,
) {
    val context = LocalContext.current
    var coverFile by remember(book.file.absolutePath) { mutableStateOf<File?>(null) }

    LaunchedEffect(book.file.absolutePath) {
        coverFile = withContext(Dispatchers.IO) {
            BookStore.getOrExtractEpubCover(context, book.file)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(CardDark)
            .clickable(onClick = onClick)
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
                    imageVector = Icons.Default.MenuBook,
                    contentDescription = null,
                    tint = Color(0xFF818CF8),
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = book.title,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 19.sp
            )
            if (book.author.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = book.author,
                    color = Color(0xFFD4D4D8),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.height(3.dp))
            val langTag = if (book.language.isNotBlank()) " • ${book.language.uppercase()}" else ""
            val recentTag = if (book.lastOpenedAt > 0L && !book.isRead) " • Zuletzt gelesen" else ""
            Text(
                text = "${book.genre}$langTag • ${book.extension}$recentTag",
                color = if (book.lastOpenedAt > 0L && !book.isRead) Color(0xFFFF8A8A) else TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onToggleRead, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = if (book.isRead) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                contentDescription = "Als gelesen markieren",
                tint = if (book.isRead) AccentGreen else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun MiniNowPlayingBar(
    meta: ActiveMediaMeta,
    isPlaying: Boolean,
    onOpen: () -> Unit,
    onTogglePlay: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1F1F26))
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
                    .size(width = 54.dp, height = 34.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
        } else {
            Box(
                modifier = Modifier
                    .size(width = 54.dp, height = 34.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF2C2C34)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (meta.isAudio) Icons.Default.Headphones else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = AccentRed,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = meta.title,
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (isPlaying) "Läuft im Hintergrund • ${meta.folder}" else "Pausiert • ${meta.folder}",
                color = AccentGreen,
                fontSize = 11.sp,
                maxLines = 1
            )
        }

        IconButton(onClick = onTogglePlay, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Abspielen",
                tint = Color.White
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
            containerColor = Color(0xFF222228),
            labelColor = TextPrimary,
            selectedContainerColor = Color.White,
            selectedLabelColor = Color.Black
        ),
        border = null,
        shape = RoundedCornerShape(10.dp)
    )
}

@Composable
private fun MediaCard(
    item: VideoItem,
    watchedNote: String?,
    onClick: () -> Unit,
    onToggleWatched: () -> Unit,
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(CardDark)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Color(0xFF101014))
                .alpha(if (item.isWatched) 0.65f else 1f)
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
                    modifier = Modifier.fillMaxSize().background(Color(0xFF1A1A24)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = AccentRed,
                        modifier = Modifier.size(56.dp)
                    )
                }
            }

            if (item.kind == MediaKind.AUDIO) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text("Audio", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }

            val durText = VideoStore.formatDuration(item.durationMs)
            if (durText.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = durText,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (item.progressFraction > 0.005f && !item.isWatched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color(0x66FFFFFF))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction)
                            .height(4.dp)
                            .background(AccentRed)
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 20.sp
                )
                Spacer(Modifier.height(4.dp))
                val subtitle = when {
                    watchedNote != null -> "${item.folder} • $watchedNote"
                    item.isInProgress -> "${item.folder} • ${VideoStore.formatSize(item.sizeBytes)} • Weiter bei ${VideoStore.formatDuration(item.positionMs)}"
                    else -> "${item.folder} • ${VideoStore.formatSize(item.sizeBytes)}"
                }
                Text(
                    text = subtitle,
                    color = when {
                        watchedNote != null -> AccentGreen
                        item.isInProgress -> Color(0xFFFF8A8A)
                        else -> TextSecondary
                    },
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onToggleWatched,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = if (item.isWatched) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                    contentDescription = if (item.isWatched) "Wiederherstellen" else "Als geschaut markieren",
                    tint = if (item.isWatched) AccentGreen else TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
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
                colors = ButtonDefaults.buttonColors(containerColor = AccentRed)
            ) {
                Text("Zugriff erlauben", color = Color.White)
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
