package app.offlinemedia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Keeps Wi-Fi casting alive even when OfflineMedia is closed or the phone screen is locked
 * (including aggressive OEM battery managers like Xiaomi HyperOS):
 * - Runs as a mediaPlayback Foreground Service with a persistent notification + Stop action
 * - Holds a PARTIAL_WAKE_LOCK and low-latency WifiLock while streaming
 * - Handles remote progress saving, /finish, /rate, and /next autonomously in the background
 * - Auto-stops cleanly after 20 minutes without any client activity so it never drains battery forever
 */
class CastForegroundService : Service() {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var monitorJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var lastNotifSummary: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        acquireLocks()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSessionInternal(applicationContext)
            stopSelf()
            return START_NOT_STICKY
        }

        if (!LocalCastServer.isRunning()) {
            stopSelf()
            return START_NOT_STICKY
        }

        ServiceCompat.startForeground(
            this,
            NOTIF_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
        startMonitorLoop()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Deliberately keep streaming alive when the user swipes OfflineMedia out of Recents!
        if (!LocalCastServer.isRunning()) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        monitorJob = null
        scope.cancel()
        releaseLocks()
        super.onDestroy()
    }

    private fun acquireLocks() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OfflineMedia:CastStream").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }
        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(mode, "OfflineMedia:CastWifi").apply {
                setReferenceCounted(false)
                acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseLocks() {
        try {
            wakeLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wakeLock = null
        try {
            wifiLock?.let { if (it.isHeld) it.release() }
        } catch (_: Exception) {
        }
        wifiLock = null
    }

    private fun startMonitorLoop() {
        if (monitorJob?.isActive == true) {
            updateNotificationIfNeeded(force = true)
            return
        }
        monitorJob = scope.launch {
            var lastSavedRelPath = ""
            var lastSavedPosMs = -1L

            while (LocalCastServer.isRunning()) {
                val meta = currentMeta
                val pos = LocalCastServer.remotePosMs
                val dur = LocalCastServer.remoteDurMs

                // Periodically persist playback progress even when PlayerActivity is closed
                if (meta != null && !ended && pos >= 0L) {
                    val pathChanged = meta.relativePath != lastSavedRelPath
                    val movedEnough = lastSavedPosMs < 0L || kotlin.math.abs(lastSavedPosMs - pos) >= 5_000L
                    if (pathChanged || movedEnough) {
                        val effectiveDur = dur.takeIf { it > 0L } ?: VideoStore.getDurationMs(applicationContext, meta.relativePath)
                        VideoStore.saveProgress(applicationContext, meta.relativePath, pos, effectiveDur)
                        lastSavedRelPath = meta.relativePath
                        lastSavedPosMs = pos
                    }
                }

                // Refresh notification text when device/title/state changes
                updateNotificationIfNeeded(force = false)

                // Smart idle auto-stop: if no browser has polled or streamed for 20 minutes, stop cleanly
                val now = System.currentTimeMillis()
                val lastActivity = maxOf(LocalCastServer.getLastClientSeenMs(), sessionStartedMs)
                if (now - lastActivity >= IDLE_TIMEOUT_MS) {
                    stopSessionInternal(applicationContext)
                    stopSelf()
                    return@launch
                }

                delay(1_500L)
            }
            stopSelf()
        }
    }

    private fun updateNotificationIfNeeded(force: Boolean) {
        val meta = currentMeta
        val title = meta?.title ?: LocalCastServer.currentTitle.ifBlank { "WLAN-Stream aktiv" }
        val client = LocalCastServer.getClientLabel()
        val url = LocalCastServer.getUrl().orEmpty()
        val summary = "$title|$client|$url|${LocalCastServer.remotePaused}|$ended|$awaitingRating"
        if (!force && summary == lastNotifSummary) return
        lastNotifSummary = summary
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
        } catch (_: Exception) {
        }
    }

    private fun buildNotification(): Notification {
        val meta = currentMeta
        val title = meta?.title ?: LocalCastServer.currentTitle.ifBlank { "WLAN-Stream aktiv" }
        val client = LocalCastServer.getClientLabel()
        val url = LocalCastServer.getUrl().orEmpty()
        val statusText = when {
            awaitingRating && client.isNotBlank() -> "Bewertung offen · $client"
            ended && client.isNotBlank() -> "Fertig auf $client · Nächstes Video wählen"
            client.isNotBlank() && LocalCastServer.remotePaused -> "Pausiert auf $client"
            client.isNotBlank() -> "Streamt auf $client"
            url.isNotBlank() -> "Bereit · $url"
            else -> "WLAN-Stream läuft im Hintergrund"
        }

        val openIntent = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            if (meta != null) {
                putExtra(PlayerActivity.EXTRA_FILE_PATH, meta.filePath)
                putExtra(PlayerActivity.EXTRA_RELATIVE_PATH, meta.relativePath)
                putExtra(PlayerActivity.EXTRA_TITLE, meta.title)
                putExtra(PlayerActivity.EXTRA_FOLDER, meta.folder)
                putExtra(PlayerActivity.EXTRA_THUMBNAIL_PATH, meta.thumbnailPath)
                putExtra(PlayerActivity.EXTRA_IS_AUDIO, meta.isAudio)
            }
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, CastForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            11,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Beenden", stopPending)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "cast_stream"
        private const val NOTIF_ID = 4712
        private const val ACTION_START = "app.offlinemedia.CAST_START"
        private const val ACTION_STOP = "app.offlinemedia.CAST_STOP"
        private const val IDLE_TIMEOUT_MS = 20L * 60L * 1000L

        private val sessionLock = Any()

        @Volatile var currentMeta: ActiveMediaMeta? = null
            private set
        @Volatile var currentRating: VideoRating = VideoRating.NONE
            private set
        @Volatile var awaitingRating: Boolean = false
            private set
        @Volatile var ended: Boolean = false
            private set
        @Volatile var currentSpeed: Float = 1.0f
            private set
        @Volatile var suggestions: List<VideoItem> = emptyList()
            private set
        @Volatile var sessionStartedMs: Long = 0L
            private set
        @Volatile var lastStatusMessage: String = ""
            private set

        val stateRevision = AtomicInteger(0)

        private fun bumpRevision() {
            stateRevision.incrementAndGet()
        }

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "WLAN-Stream", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Hält den lokalen WLAN-Stream aktiv, auch wenn die App geschlossen wird."
                    setShowBadge(false)
                }
            )
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            return try {
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                pm.isIgnoringBatteryOptimizations(context.packageName)
            } catch (_: Exception) {
                true
            }
        }

        fun openBatteryOptimizationSettings(context: Context) {
            val direct = Intent(
                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(direct)
            } catch (_: Exception) {
                try {
                    val fallback = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    ).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(fallback)
                } catch (_: Exception) {
                }
            }
        }

        fun startOrUpdate(
            context: Context,
            meta: ActiveMediaMeta,
            positionSec: Long,
            speed: Float,
            forceReload: Boolean = false,
        ): String? {
            val appCtx = context.applicationContext
            val file = File(meta.filePath)
            if (!file.exists()) return null

            val url: String?
            synchronized(sessionLock) {
                val mediaChanged = currentMeta?.relativePath != meta.relativePath
                currentMeta = meta
                currentSpeed = speed.coerceIn(0.25f, 3.0f)
                if (mediaChanged || forceReload || !LocalCastServer.isRunning()) {
                    ended = false
                    awaitingRating = false
                    currentRating = VideoStore.getRating(appCtx, meta.relativePath)
                }
                if (!LocalCastServer.isRunning()) {
                    sessionStartedMs = System.currentTimeMillis()
                }
                installListener(appCtx)
                url = if (LocalCastServer.isRunning()) {
                    LocalCastServer.updateMedia(
                        file = file,
                        title = meta.title,
                        isAudio = meta.isAudio,
                        positionSec = positionSec,
                        speed = currentSpeed,
                        forceReload = forceReload,
                    )
                    LocalCastServer.getUrl()
                } else {
                    LocalCastServer.start(
                        file = file,
                        title = meta.title,
                        isAudio = meta.isAudio,
                        positionSec = positionSec,
                        speed = currentSpeed,
                    )
                }
                LocalCastServer.setRatingState(
                    awaiting = awaitingRating,
                    ratingWire = if (currentRating != VideoRating.NONE) currentRating.wireValue else "",
                )
                PlaybackService.currentMeta = meta
                bumpRevision()
            }

            if (url != null) {
                refreshSuggestionsAsync(appCtx, meta)
                startService(appCtx)
            }
            return url
        }

        fun updateSpeed(speed: Float) {
            currentSpeed = speed.coerceIn(0.25f, 3.0f)
            if (LocalCastServer.isRunning()) {
                LocalCastServer.sendRemoteCommand(
                    "speed:" + String.format(java.util.Locale.US, "%.2f", currentSpeed)
                )
            }
        }

        fun setSuggestions(list: List<VideoItem>) {
            synchronized(sessionLock) {
                suggestions = list
                if (LocalCastServer.isRunning()) {
                    LocalCastServer.setSuggestions(
                        list.map { item ->
                            CastSuggestion(
                                relativePath = item.relativePath,
                                title = item.title,
                                folder = item.folder,
                                durationText = VideoStore.formatDuration(item.durationMs),
                                thumbnailPath = item.thumbnailFile?.absolutePath,
                            )
                        }
                    )
                }
                bumpRevision()
            }
        }

        /** Called from phone UI or remote browser when the user selects a rating. */
        fun handleRate(context: Context, rating: VideoRating): String? {
            if (rating == VideoRating.NONE) return null
            val appCtx = context.applicationContext
            var toastMsg: String? = null
            synchronized(sessionLock) {
                val meta = currentMeta ?: return null
                currentRating = rating
                val file = File(meta.filePath)
                if (awaitingRating || (ended && !VideoStore.isWatched(appCtx, meta.relativePath))) {
                    awaitingRating = false
                    LocalCastServer.setRatingState(awaiting = false, ratingWire = rating.wireValue)
                    toastMsg = markWatchedWithRating(appCtx, meta, rating)
                } else {
                    LocalCastServer.setRatingState(awaiting = false, ratingWire = rating.wireValue)
                    VideoStore.setRating(
                        context = appCtx,
                        file = file,
                        key = meta.relativePath,
                        title = meta.title,
                        rating = rating,
                        syncIfWatched = true,
                    )
                }
                if (toastMsg != null) lastStatusMessage = toastMsg!!
                bumpRevision()
            }
            refreshNotification(appCtx)
            return toastMsg
        }

        /** Called when video ends on the remote device or user taps "Fertig & Bewerten" on iPad. */
        fun handleFinish(context: Context, forceImmediateWatched: Boolean = false): String? {
            val appCtx = context.applicationContext
            var toastMsg: String? = null
            synchronized(sessionLock) {
                val meta = currentMeta ?: return null
                ended = true
                if (forceImmediateWatched) {
                    val effective = if (currentRating != VideoRating.NONE) currentRating else VideoRating.NEUTRAL
                    currentRating = effective
                    awaitingRating = false
                    LocalCastServer.setRatingState(awaiting = false, ratingWire = effective.wireValue)
                    toastMsg = markWatchedWithRating(appCtx, meta, effective)
                } else if (currentRating != VideoRating.NONE) {
                    awaitingRating = false
                    LocalCastServer.setRatingState(awaiting = false, ratingWire = currentRating.wireValue)
                    if (!VideoStore.isWatched(appCtx, meta.relativePath)) {
                        toastMsg = markWatchedWithRating(appCtx, meta, currentRating)
                    }
                } else {
                    awaitingRating = true
                    LocalCastServer.setRatingState(awaiting = true, ratingWire = "")
                }
                if (toastMsg != null) lastStatusMessage = toastMsg!!
                bumpRevision()
            }
            refreshNotification(appCtx)
            return toastMsg
        }

        /** Called when user taps Replay on phone or browser. */
        fun handleReplay(context: Context): Boolean {
            val appCtx = context.applicationContext
            synchronized(sessionLock) {
                val meta = currentMeta ?: return false
                val file = File(meta.filePath)
                if (!file.exists()) return false
                VideoStore.unmarkWatched(appCtx, meta.relativePath, file)
                ended = false
                awaitingRating = false
                PlaybackService.currentMeta = meta
                LocalCastServer.updateMedia(
                    file = file,
                    title = meta.title,
                    isAudio = meta.isAudio,
                    positionSec = 0L,
                    speed = currentSpeed,
                    forceReload = true,
                )
                LocalCastServer.setRatingState(
                    awaiting = false,
                    ratingWire = if (currentRating != VideoRating.NONE) currentRating.wireValue else "",
                )
                bumpRevision()
            }
            refreshNotification(appCtx)
            return true
        }

        /** Called synchronously from /next (iPad click) OR from phone Endscreen. */
        fun handleNextByRelativePath(context: Context, relativePath: String): ActiveMediaMeta? {
            val appCtx = context.applicationContext
            val item = synchronized(sessionLock) {
                suggestions.firstOrNull { it.relativePath == relativePath }
            } ?: VideoStore.scanVideos(appCtx).firstOrNull { it.relativePath == relativePath }
                ?: return null
            return switchToItem(appCtx, item)
        }

        fun switchToItem(context: Context, nextItem: VideoItem): ActiveMediaMeta? {
            val appCtx = context.applicationContext
            if (!nextItem.file.exists()) return null

            val nextMeta: ActiveMediaMeta
            synchronized(sessionLock) {
                // Only mark previous watched if it wasn't awaiting an explicit rating
                if (!awaitingRating) {
                    currentMeta?.let { prev ->
                        val prevFile = File(prev.filePath)
                        val effective = if (currentRating != VideoRating.NONE) currentRating else VideoRating.NEUTRAL
                        if (!VideoStore.isWatched(appCtx, prev.relativePath) && prevFile.exists()) {
                            VideoStore.markWatched(appCtx, prevFile, prev.relativePath, prev.title, effective)
                        } else {
                            VideoStore.setRating(appCtx, prevFile, prev.relativePath, prev.title, effective, syncIfWatched = true)
                        }
                    }
                }

                nextMeta = ActiveMediaMeta(
                    filePath = nextItem.file.absolutePath,
                    relativePath = nextItem.relativePath,
                    title = nextItem.title,
                    folder = nextItem.folder,
                    thumbnailPath = nextItem.thumbnailFile?.absolutePath,
                    isAudio = nextItem.kind == MediaKind.AUDIO,
                )
                val savedPos = VideoStore.getPositionMs(appCtx, nextMeta.relativePath)
                val savedDur = nextItem.durationMs.takeIf { it > 0L }
                    ?: VideoStore.getDurationMs(appCtx, nextMeta.relativePath)
                val resumeStartMs = if (savedPos > 0L && (savedDur <= 0L || savedPos < savedDur - 3_000L)) {
                    (savedPos - 5_000L).coerceAtLeast(0L)
                } else {
                    0L
                }

                currentMeta = nextMeta
                ended = false
                awaitingRating = false
                currentRating = VideoStore.getRating(appCtx, nextMeta.relativePath)
                PlaybackService.currentMeta = nextMeta

                // Pre-load next suggestions synchronously so the immediate /next response already carries them
                val nextSuggestions = VideoStore.getSuggestions(
                    context = appCtx,
                    currentRelativePath = nextMeta.relativePath,
                    currentFolder = nextMeta.folder,
                    isAudio = nextMeta.isAudio,
                    limit = 6,
                )
                suggestions = nextSuggestions

                LocalCastServer.setSuggestions(
                    nextSuggestions.map { s ->
                        CastSuggestion(
                            relativePath = s.relativePath,
                            title = s.title,
                            folder = s.folder,
                            durationText = VideoStore.formatDuration(s.durationMs),
                            thumbnailPath = s.thumbnailFile?.absolutePath,
                        )
                    }
                )
                LocalCastServer.updateMedia(
                    file = nextItem.file,
                    title = nextMeta.title,
                    isAudio = nextMeta.isAudio,
                    positionSec = resumeStartMs / 1000L,
                    speed = currentSpeed,
                    forceReload = true,
                )
                LocalCastServer.setRatingState(
                    awaiting = false,
                    ratingWire = if (currentRating != VideoRating.NONE) currentRating.wireValue else "",
                )
                bumpRevision()
            }

            refreshNotification(appCtx)
            return nextMeta
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            stopSessionInternal(appCtx)
            try {
                appCtx.stopService(Intent(appCtx, CastForegroundService::class.java))
            } catch (_: Exception) {
            }
        }

        private fun stopSessionInternal(appCtx: Context) {
            synchronized(sessionLock) {
                val meta = currentMeta
                val pos = LocalCastServer.remotePosMs
                val dur = LocalCastServer.remoteDurMs
                if (meta != null && !ended && pos >= 0L) {
                    val effectiveDur = dur.takeIf { it > 0L } ?: VideoStore.getDurationMs(appCtx, meta.relativePath)
                    VideoStore.saveProgress(appCtx, meta.relativePath, pos, effectiveDur)
                }
                LocalCastServer.listener = null
                LocalCastServer.stop()
                currentMeta = null
                currentRating = VideoRating.NONE
                awaitingRating = false
                ended = false
                suggestions = emptyList()
                sessionStartedMs = 0L
                bumpRevision()
            }
        }

        private fun markWatchedWithRating(
            appCtx: Context,
            meta: ActiveMediaMeta,
            rating: VideoRating,
        ): String {
            val deletedImmediately = VideoStore.markWatched(
                context = appCtx,
                file = File(meta.filePath),
                key = meta.relativePath,
                title = meta.title,
                rating = rating,
            )
            val delayHours = VideoStore.getDeleteDelayHours(appCtx)
            return when {
                deletedImmediately -> "„${meta.title}“ bewertet & gelöscht"
                delayHours < 0 -> "„${meta.title}“ bewertet & als geschaut markiert"
                else -> "„${meta.title}“ bewertet (Löschung in ${VideoStore.formatDeleteDelayPhrase(delayHours)})"
            }
        }

        private fun installListener(appCtx: Context) {
            LocalCastServer.listener = object : LocalCastServer.Listener {
                override fun onRemoteFinish() {
                    handleFinish(appCtx, forceImmediateWatched = false)
                }

                override fun onRemoteEnded() {
                    if (!ended) {
                        handleFinish(appCtx, forceImmediateWatched = false)
                    }
                }

                override fun onRemoteRate(ratingWire: String) {
                    val chosen = VideoRating.fromWire(ratingWire)
                    if (chosen != VideoRating.NONE) {
                        handleRate(appCtx, chosen)
                    }
                }

                override fun onRemoteNext(relativePath: String) {
                    handleNextByRelativePath(appCtx, relativePath)
                }

                override fun onRemoteReplay() {
                    handleReplay(appCtx)
                }
            }
        }

        private fun refreshSuggestionsAsync(appCtx: Context, meta: ActiveMediaMeta) {
            Thread {
                runCatching {
                    val loaded = VideoStore.getSuggestions(
                        context = appCtx,
                        currentRelativePath = meta.relativePath,
                        currentFolder = meta.folder,
                        isAudio = meta.isAudio,
                        limit = 6,
                    )
                    if (currentMeta?.relativePath == meta.relativePath) {
                        setSuggestions(loaded)
                    }
                }
            }.start()
        }

        private fun startService(appCtx: Context) {
            ensureChannel(appCtx)
            val intent = Intent(appCtx, CastForegroundService::class.java).apply {
                action = ACTION_START
            }
            try {
                appCtx.startForegroundService(intent)
            } catch (_: Exception) {
            }
        }

        private fun refreshNotification(appCtx: Context) {
            if (!LocalCastServer.isRunning()) return
            startService(appCtx)
        }
    }
}
