package app.offlinemedia

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class MediaKind { VIDEO, AUDIO }

enum class VideoRating(
    val wireValue: String,
    val label: String,
    val emoji: String,
) {
    NONE("", "Keine", ""),
    DISLIKE("dislike", "Dislike", "👎"),
    NEUTRAL("neutral", "Neutral", "😐"),
    LIKE("like", "Like", "👍");

    companion object {
        fun fromWire(value: String?): VideoRating =
            entries.firstOrNull { it.wireValue == value } ?: NONE
    }
}

data class VideoItem(
    val file: File,
    val relativePath: String,
    val folder: String,
    val title: String,
    val thumbnailFile: File?,
    val kind: MediaKind,
    val sizeBytes: Long,
    val lastModified: Long,
    val positionMs: Long,
    val durationMs: Long,
    val lastWatchedAt: Long,
    val watchedAt: Long, // 0L = unwatched, >0L = timestamp when marked as watched
    val rating: VideoRating = VideoRating.NONE,
    val youtubeId: String? = null,
    val isKept: Boolean = false,
) {
    val isWatched: Boolean get() = watchedAt > 0L

    /** Episodes live in Movies/YouTube/Serien/<Show>/…: played in order, never picked at random. */
    val isSeries: Boolean get() = relativePath.startsWith("${VideoStore.SERIES_DIR}/")

    /** Show name for episodes (Serien/<Show>/…), empty otherwise. All episodes share folder "Serien". */
    val show: String get() = if (isSeries) relativePath.split('/').getOrElse(1) { "" } else ""

    val progressFraction: Float
        get() = if (durationMs > 0L && positionMs > 0L) {
            (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

    val isInProgress: Boolean
        get() = !isWatched && positionMs >= 5_000L
}

object VideoStore {
    private const val PREFS_NAME = "offlinetube_prefs"
    private const val KEY_DELETE_DELAY_DAYS = "delete_delay_days" // legacy
    private const val KEY_DELETE_DELAY_HOURS = "delete_delay_hours" // -1 = never, 0 = immediately, 6/24/72/168 hours
    private const val KEY_WATCHED_PERCENT = "auto_delete_percent" // 90, 95, 100
    private const val KEY_PLAYBACK_SPEED = "playback_speed"
    private const val KEY_SKIP_BACK_SEC = "skip_back_seconds" // 5, 10, 15, 30
    private const val KEY_SKIP_FORWARD_SEC = "skip_forward_seconds" // 5, 10, 15, 30
    private const val KEY_CONFIRM_MARK_WATCHED = "confirm_mark_watched"
    private const val KEY_HOLD_FOR_2X = "hold_for_2x_enabled"
    private const val KEY_AUTOPLAY_DELAY_SEC = "autoplay_delay_seconds" // 0 = off, else seconds (3, 5, 10, 15, 30)
    private const val KEY_LOW_VIDEO_HOURS = "low_video_hours_threshold"
    private const val KEY_LOW_VIDEO_NOTIFIED = "low_video_notified"
    private const val KEY_SEEN_QUICK_GUIDE = "seen_quick_guide_v1"
    private const val CHANNEL_LOW_VIDEO = "low_video_supply"
    private const val NOTIF_ID_LOW_VIDEO = 4102

    const val YOUTUBE_ROOT_PATH = "/storage/emulated/0/Movies/YouTube"
    const val SERIES_DIR = "Serien"
    private const val EVENTS_FILE_NAME = ".offlinemedia-events.json"

    val SCAN_ROOTS = listOf(
        YOUTUBE_ROOT_PATH to "Videos",
        "/storage/emulated/0/Music/Podcasts" to "Podcasts",
        "/storage/emulated/0/Music/Hoerbuecher" to "Hörspiele",
    )

    val SKIP_OPTIONS = listOf(5, 10, 15, 30)
    val AUTOPLAY_DELAY_OPTIONS = listOf(
        0 to "Aus",
        3 to "3s",
        5 to "5s",
        10 to "10s",
        15 to "15s",
        30 to "30s",
    )
    val LOW_VIDEO_HOURS_OPTIONS = listOf(
        0 to "Aus",
        5 to "5 Std.",
        10 to "10 Std.",
        15 to "15 Std.",
        20 to "20 Std.",
    )
    val DELETE_DELAY_OPTIONS = listOf(
        0 to "Sofort",
        6 to "6 Std.",
        24 to "1 Tag",
        72 to "3 Tage",
        168 to "7 Tage",
        -1 to "Nie",
    )

    private val VIDEO_EXTENSIONS = setOf("webm", "mp4", "mkv", "m4v", "mov")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b", "opus", "ogg", "flac", "wav", "aac")
    private val THUMB_EXTENSIONS = listOf("jpg", "jpeg", "webp", "png")
    private val FOLDER_COVER_NAMES = listOf("cover", "folder", "poster", "front")
    private val TRAILING_ID_REGEX = Regex("""\s*\[[A-Za-z0-9_-]{8,40}]\s*$""")
    private val YOUTUBE_ID_REGEX = Regex("""\[([A-Za-z0-9_-]{11})]\s*$""")

    private val eventsLock = Any()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** -1 = Nie, 0 = Sofort, 6/24/72/168 = Nach X Stunden (Standard: 24 = 1 Tag) */
    fun getDeleteDelayHours(context: Context): Int {
        val p = prefs(context)
        if (p.contains(KEY_DELETE_DELAY_HOURS)) {
            return p.getInt(KEY_DELETE_DELAY_HOURS, 24)
        }
        if (p.contains(KEY_DELETE_DELAY_DAYS)) {
            return when (val oldDays = p.getInt(KEY_DELETE_DELAY_DAYS, 1)) {
                -1 -> -1
                0 -> 0
                2 -> 24
                else -> oldDays * 24
            }
        }
        return 24
    }

    fun setDeleteDelayHours(context: Context, hours: Int) {
        prefs(context).edit().putInt(KEY_DELETE_DELAY_HOURS, hours).apply()
    }

    fun formatDeleteDelayPhrase(hours: Int): String = when {
        hours <= 0 -> "Sofort"
        hours < 24 -> "$hours Std."
        hours == 24 -> "1 Tag"
        else -> "${hours / 24} Tagen"
    }

    fun getWatchedThresholdPercent(context: Context): Int =
        prefs(context).getInt(KEY_WATCHED_PERCENT, 95)

    fun setWatchedThresholdPercent(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_WATCHED_PERCENT, percent).apply()
    }

    fun getSkipBackSeconds(context: Context): Int =
        prefs(context).getInt(KEY_SKIP_BACK_SEC, 5).coerceIn(5, 60)

    fun setSkipBackSeconds(context: Context, seconds: Int) {
        prefs(context).edit().putInt(KEY_SKIP_BACK_SEC, seconds).apply()
    }

    fun getSkipForwardSeconds(context: Context): Int =
        prefs(context).getInt(KEY_SKIP_FORWARD_SEC, 15).coerceIn(5, 60)

    fun setSkipForwardSeconds(context: Context, seconds: Int) {
        prefs(context).edit().putInt(KEY_SKIP_FORWARD_SEC, seconds).apply()
    }

    fun getAutoplayDelaySeconds(context: Context): Int =
        prefs(context).getInt(KEY_AUTOPLAY_DELAY_SEC, 0).coerceIn(0, 60)

    fun setAutoplayDelaySeconds(context: Context, seconds: Int) {
        prefs(context).edit().putInt(KEY_AUTOPLAY_DELAY_SEC, seconds.coerceIn(0, 60)).apply()
    }

    fun isConfirmMarkWatched(context: Context): Boolean =
        prefs(context).getBoolean(KEY_CONFIRM_MARK_WATCHED, true)

    fun setConfirmMarkWatched(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CONFIRM_MARK_WATCHED, enabled).apply()
    }

    fun isHoldFor2xEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HOLD_FOR_2X, true)

    fun setHoldFor2xEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HOLD_FOR_2X, enabled).apply()
    }

    fun hasSeenQuickGuide(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SEEN_QUICK_GUIDE, false)

    fun markQuickGuideSeen(context: Context) {
        prefs(context).edit().putBoolean(KEY_SEEN_QUICK_GUIDE, true).apply()
    }

    /** 0 = Aus, sonst Stunden-Schwelle für Benachrichtigung bei wenig Videomaterial (Standard: 5). */
    fun getLowVideoHoursThreshold(context: Context): Int =
        prefs(context).getInt(KEY_LOW_VIDEO_HOURS, 5).coerceIn(0, 48)

    fun setLowVideoHoursThreshold(context: Context, hours: Int) {
        prefs(context).edit()
            .putInt(KEY_LOW_VIDEO_HOURS, hours.coerceIn(0, 48))
            .putBoolean(KEY_LOW_VIDEO_NOTIFIED, false)
            .apply()
    }

    fun remainingUnwatchedVideoMs(items: List<VideoItem>): Long =
        items.asSequence()
            .filter { it.kind == MediaKind.VIDEO && !it.isWatched && it.durationMs > 0L }
            .sumOf { (it.durationMs - it.positionMs).coerceAtLeast(0L) }

    fun formatHoursMinutes(ms: Long): String {
        val totalMin = (ms / 60_000L).coerceAtLeast(0L)
        val h = totalMin / 60L
        val m = totalMin % 60L
        return when {
            h > 0L && m > 0L -> "$h Std. $m Min."
            h > 0L -> "$h Std."
            else -> "$m Min."
        }
    }

    fun checkAndNotifyLowVideoSupply(context: Context, knownItems: List<VideoItem>? = null) {
        val thresholdHours = getLowVideoHoursThreshold(context)
        if (thresholdHours <= 0) return
        val items = knownItems ?: scanVideos(context)
        val remMs = remainingUnwatchedVideoMs(items)
        val thresholdMs = thresholdHours * 3_600_000L
        val p = prefs(context)
        if (remMs >= thresholdMs) {
            if (p.getBoolean(KEY_LOW_VIDEO_NOTIFIED, false)) {
                p.edit().putBoolean(KEY_LOW_VIDEO_NOTIFIED, false).apply()
            }
            return
        }
        if (p.getBoolean(KEY_LOW_VIDEO_NOTIFIED, false)) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_LOW_VIDEO,
                "Video-Vorrat",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Benachrichtigt dich, wenn nur noch wenig ungeschautes Videomaterial übrig ist."
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            NOTIF_ID_LOW_VIDEO,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = if (remMs < 60_000L) {
            "Keine ungeschauten Videos mehr auf dem Handy – Zeit für Nachschub."
        } else {
            "Nur noch ${formatHoursMinutes(remMs)} ungeschaute Videos übrig – Zeit für Nachschub."
        }
        val notif = NotificationCompat.Builder(context, CHANNEL_LOW_VIDEO)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Wenig Videomaterial übrig")
            .setContentText(body)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        runCatching {
            nm.notify(NOTIF_ID_LOW_VIDEO, notif)
            p.edit().putBoolean(KEY_LOW_VIDEO_NOTIFIED, true).apply()
        }
    }

    fun getPlaybackSpeed(context: Context): Float =
        prefs(context).getFloat(KEY_PLAYBACK_SPEED, 1.0f)

    fun setPlaybackSpeed(context: Context, speed: Float) {
        prefs(context).edit().putFloat(KEY_PLAYBACK_SPEED, speed).apply()
    }

    fun getPositionMs(context: Context, key: String): Long =
        prefs(context).getLong("pos_$key", 0L)

    fun getDurationMs(context: Context, key: String): Long =
        prefs(context).getLong("dur_$key", 0L)

    fun getWatchedAt(context: Context, key: String): Long =
        prefs(context).getLong("watched_$key", 0L)

    fun isWatched(context: Context, key: String): Boolean =
        getWatchedAt(context, key) > 0L

    fun isKept(context: Context, key: String): Boolean =
        prefs(context).getBoolean("keep_$key", false)

    fun setKept(context: Context, key: String, kept: Boolean, file: File? = null) {
        val e = prefs(context).edit().putBoolean("keep_$key", kept)
        if (kept) {
            e.remove("watched_$key")
            file?.let { extractYoutubeId(it) }?.let { removeYouTubeEvent(it) }
        }
        e.apply()
    }

    fun toggleKept(context: Context, key: String, file: File? = null): Boolean {
        val next = !isKept(context, key)
        setKept(context, key, next, file)
        return next
    }

    fun getRating(context: Context, key: String): VideoRating =
        VideoRating.fromWire(prefs(context).getString("rating_$key", ""))

    fun saveProgress(context: Context, key: String, positionMs: Long, durationMs: Long) {
        val editor = prefs(context).edit()
        editor.putLong("pos_$key", positionMs.coerceAtLeast(0L))
        if (durationMs > 0L) {
            editor.putLong("dur_$key", durationMs)
        }
        if (positionMs > 0L) {
            editor.putLong("ts_$key", System.currentTimeMillis())
        }
        editor.apply()
    }

    fun saveDurationOnly(context: Context, key: String, durationMs: Long) {
        if (durationMs > 0L) {
            prefs(context).edit().putLong("dur_$key", durationMs).apply()
        }
    }

    fun extractYoutubeId(file: File): String? {
        val match = YOUTUBE_ID_REGEX.find(file.nameWithoutExtension) ?: return null
        return match.groupValues.getOrNull(1)?.takeIf { it.length == 11 }
    }

    fun setRating(
        context: Context,
        file: File,
        key: String,
        title: String,
        rating: VideoRating,
        syncIfWatched: Boolean = true,
    ) {
        prefs(context).edit().putString("rating_$key", rating.wireValue).apply()
        if (syncIfWatched && (isWatched(context, key) || !file.exists())) {
            val ytId = extractYoutubeId(file)
            if (ytId != null) {
                writeYouTubeEvent(
                    videoId = ytId,
                    title = title,
                    watched = true,
                    rating = if (rating == VideoRating.NONE) VideoRating.NEUTRAL else rating,
                )
            }
        }
    }

    /**
     * Marks media as watched and writes a Syncthing event for YouTube videos.
     * If delay == 0 ("Sofort"), deletes immediately and returns true.
     */
    fun markWatched(
        context: Context,
        file: File,
        key: String,
        title: String = cleanTitle(file.nameWithoutExtension),
        rating: VideoRating? = null,
    ): Boolean {
        val effectiveRating = when {
            rating != null && rating != VideoRating.NONE -> rating
            else -> getRating(context, key).takeIf { it != VideoRating.NONE } ?: VideoRating.NEUTRAL
        }

        val ytId = extractYoutubeId(file)
        if (ytId != null) {
            writeYouTubeEvent(
                videoId = ytId,
                title = title,
                watched = true,
                rating = effectiveRating,
            )
        }

        val kept = isKept(context, key)
        val delayHours = getDeleteDelayHours(context)
        val deleted = if (delayHours == 0 && !kept) {
            deleteVideoAndSidecars(context, file, key)
            true
        } else {
            prefs(context).edit()
                .putLong("watched_$key", System.currentTimeMillis())
                .putString("rating_$key", effectiveRating.wireValue)
                .remove("pos_$key")
                .apply()
            false
        }
        Thread { runCatching { checkAndNotifyLowVideoSupply(context.applicationContext) } }.start()
        return deleted
    }

    fun unmarkWatched(context: Context, key: String, file: File? = null) {
        prefs(context).edit()
            .remove("watched_$key")
            .apply()
        val ytId = file?.let { extractYoutubeId(it) }
        if (ytId != null) {
            removeYouTubeEvent(ytId)
        }
    }

    fun clearAllPrefsFor(context: Context, key: String) {
        prefs(context).edit()
            .remove("pos_$key")
            .remove("dur_$key")
            .remove("ts_$key")
            .remove("watched_$key")
            .remove("rating_$key")
            .apply()
    }

    private fun eventsFile(): File? {
        val dir = File(YOUTUBE_ROOT_PATH)
        if (!dir.exists() || !dir.isDirectory) return null
        return File(dir, EVENTS_FILE_NAME)
    }

    private fun readEventsRoot(file: File): JSONObject {
        if (!file.exists() || !file.isFile) {
            return JSONObject().apply {
                put("version", 1)
                put("events", JSONObject())
            }
        }
        return try {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            if (!root.has("events") || root.optJSONObject("events") == null) {
                root.put("events", JSONObject())
            }
            root.put("version", 1)
            root
        } catch (_: Exception) {
            JSONObject().apply {
                put("version", 1)
                put("events", JSONObject())
            }
        }
    }

    private fun saveEventsRoot(file: File, root: JSONObject) {
        val events = root.optJSONObject("events")
        if (events != null) {
            val cutoff = System.currentTimeMillis() - 90L * 24L * 60L * 60L * 1000L
            val toRemove = mutableListOf<String>()
            val keys = events.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = events.optJSONObject(k)
                val ts = obj?.optLong("updatedAt", 0L) ?: 0L
                if (ts in 1L until cutoff) {
                    toRemove.add(k)
                }
            }
            for (k in toRemove) events.remove(k)
        }
        val payload = root.toString(2) + "\n"
        try {
            val tmp = File(file.parentFile, "$EVENTS_FILE_NAME.tmp")
            tmp.writeText(payload, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(payload, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
            try {
                file.writeText(payload, Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }
    }

    fun writeYouTubeEvent(
        videoId: String,
        title: String,
        watched: Boolean,
        rating: VideoRating,
    ) {
        if (videoId.length != 11) return
        val file = eventsFile() ?: return
        synchronized(eventsLock) {
            val root = readEventsRoot(file)
            val events = root.getJSONObject("events")
            val entry = JSONObject().apply {
                put("videoId", videoId)
                put("title", title)
                put("watched", watched)
                put("rating", rating.wireValue.ifEmpty { VideoRating.NEUTRAL.wireValue })
                put("updatedAt", System.currentTimeMillis())
            }
            events.put(videoId, entry)
            saveEventsRoot(file, root)
        }
    }

    fun removeYouTubeEvent(videoId: String) {
        if (videoId.length != 11) return
        val file = eventsFile() ?: return
        if (!file.exists()) return
        synchronized(eventsLock) {
            val root = readEventsRoot(file)
            val events = root.optJSONObject("events") ?: return
            if (events.has(videoId)) {
                events.remove(videoId)
                saveEventsRoot(file, root)
            }
        }
    }

    /** Deletes watched items whose watchedAt timestamp is older than deleteDelayHours. Returns count deleted. */
    fun cleanupExpiredWatched(context: Context): Int {
        val delayHours = getDeleteDelayHours(context)
        if (delayHours < 0) return 0 // Nie löschen
        val cutoffMs = System.currentTimeMillis() - (delayHours * 60L * 60L * 1000L)
        val all = scanVideos(context)
        var deletedCount = 0
        for (item in all) {
            if (item.isWatched && !item.isKept && item.watchedAt <= cutoffMs) {
                if (deleteVideoAndSidecars(context, item.file, item.relativePath)) {
                    deletedCount++
                }
            }
        }
        return deletedCount
    }

    fun deleteAllWatchedNow(context: Context): Int {
        val all = scanVideos(context)
        var deletedCount = 0
        for (item in all) {
            if (item.isWatched && !item.isKept) {
                if (deleteVideoAndSidecars(context, item.file, item.relativePath)) {
                    deletedCount++
                }
            }
        }
        return deletedCount
    }

    fun remainingDeleteText(context: Context, watchedAt: Long, isKept: Boolean = false): String {
        if (isKept) return "Behalten (nie löschen)"
        val delayHours = getDeleteDelayHours(context)
        if (delayHours < 0) return "Geschaut (bleibt gespeichert)"
        if (delayHours == 0) return "Wird sofort gelöscht"
        val deleteAt = watchedAt + delayHours * 60L * 60L * 1000L
        val remainingMs = (deleteAt - System.currentTimeMillis()).coerceAtLeast(0L)
        val hours = ceil(remainingMs / (60.0 * 60.0 * 1000.0)).toInt()
        return when {
            hours <= 1 -> "Wird bald gelöscht"
            hours < 24 -> "Löschung in ca. ${hours} Std."
            else -> {
                val days = ceil(hours / 24.0).toInt()
                if (days == 1) "Löschung morgen" else "Löschung in $days Tagen"
            }
        }
    }

    fun cleanTitle(fileNameWithoutExt: String): String {
        return fileNameWithoutExt
            .replace(TRAILING_ID_REGEX, "")
            .replace('？', '?')
            .replace('：', ':')
            .replace('｜', '|')
            .replace("  ", " ")
            .trim()
    }

    /**
     * Lightweight offline classifier used ONLY for loose videos directly in Movies/YouTube
     * (videos already inside a subfolder always keep their real folder name).
     */
    fun classifyVideoTitle(title: String): String {
        val t = " ${title.lowercase()} "
        fun hasAny(vararg words: String) = words.any { t.contains(it) }
        return when {
            hasAny("south park") -> "South Park"
            hasAny("anime", "manga", "kurzfilm", "short film", "animation", "ghibli", "naruto", "one piece") -> "Anime & Kurzfilme"
            hasAny("minecraft", "elden ring", "gaming", "speedrun", "bossfight", "gameplay", "esport", "nintendo", "playstation", "zelda", "fortnite", "valorant", "videospiel", "clash") -> "Gaming"
            hasAny("jazz", "lofi", "lo-fi", "album", "playlist", "soundtrack", "live session", "concert", "konzert", "piano", "guitar", "beats") -> "Musik"
            hasAny("dopamin", "habit", "gewohnheit", "productiv", "produktiv", "kaizen", "mindset", "disciplin", "disziplin", "focus", "fokus", "self-help", "self improvement", "procrastin", "motivation", "psycholog", "philosoph", "stoic", "stoiz") -> "Self-Help"
            hasAny("klima", "climate", "umwelt", "energiewende", "solar", "ocean", "ozean", "forest", "wald", "rewilding", "ecosystem", "ökosystem", "naturschutz", "planet wild", "ecosia", "plastic", "plastik", "co2", "asbest") -> "Umwelt"
            hasAny("gehirn", "brain", "gesundheit", "health", "medizin", "biolog", "physik", "physics", "universum", "universe", "quantum", "quanten", "evolution", "dna", "kurzgesagt", "schlaf", "sleep", "ernährung", "nutrition", "körper", "chemie", "chemical", "battery", "batterie", "wissenschaft", "science") -> "Wissenschaft"
            hasAny(" ki ", " ai ", "chatgpt", "openai", "claude", "llm", "robot", "programm", "coding", "linux", "docker", "server", "hardware", "chip", "gpu", "nvidia", "apple", "android", "software", "tech", "algorithm", "hack", "cyber", "elektronik") -> "Technik & KI"
            hasAny("wirtschaft", "finanz", "aktien", "etf", "geld", "money", "economy", "economic", "inflation", "bank", "kapital", "startup", "business", "invest") -> "Wirtschaft"
            hasAny("geschichte", "history", "krieg", "war", "politik", "politic", "empire", "reich", "mittelalter", "antike", "jahrhundert", "staat", "demokratie", "diktat", "todesstrafe", "gefängnis", "prison") -> "Geschichte & Politik"
            else -> "Dokus"
        }
    }

    fun findThumbnailFor(mediaFile: File): File? {
        val parent = mediaFile.parentFile ?: return null
        val stem = mediaFile.nameWithoutExtension
        for (ext in THUMB_EXTENSIONS) {
            val candidate = File(parent, "$stem.$ext")
            if (candidate.exists() && candidate.isFile && candidate.length() > 0L) {
                return candidate
            }
        }
        // Fallback for audiobooks/podcasts: cover.jpg / folder.jpg inside same folder
        for (base in FOLDER_COVER_NAMES) {
            for (ext in THUMB_EXTENSIONS) {
                val candidate = File(parent, "$base.$ext")
                if (candidate.exists() && candidate.isFile && candidate.length() > 0L) {
                    return candidate
                }
            }
        }
        return null
    }

    fun scanVideos(context: Context): List<VideoItem> {
        val result = mutableListOf<VideoItem>()
        val p = prefs(context)

        for ((rootPath, fallbackFolder) in SCAN_ROOTS) {
            val root = File(rootPath)
            if (!root.exists() || !root.isDirectory) continue

            fun walk(dir: File) {
                val children = dir.listFiles() ?: return
                for (f in children) {
                    if (f.name.startsWith(".")) continue
                    if (f.isDirectory) {
                        walk(f)
                    } else if (f.isFile && !f.name.contains(".syncthing.")) {
                        val ext = f.extension.lowercase()
                        val kind = when {
                            ext in VIDEO_EXTENSIONS -> MediaKind.VIDEO
                            ext in AUDIO_EXTENSIONS -> MediaKind.AUDIO
                            else -> null
                        } ?: continue

                        val rel = if (rootPath == SCAN_ROOTS.first().first) {
                            f.relativeTo(root).path
                        } else {
                            "$fallbackFolder/${f.relativeTo(root).path}"
                        }
                        val title = cleanTitle(f.nameWithoutExtension)
                        val relParts = rel.split('/')
                        val folder = if (relParts.size >= 3 && relParts[0] == SERIES_DIR) {
                            SERIES_DIR
                        } else if (f.parentFile == root) {
                            if (kind == MediaKind.VIDEO && rootPath == YOUTUBE_ROOT_PATH) {
                                classifyVideoTitle(title)
                            } else {
                                fallbackFolder
                            }
                        } else if (rootPath == YOUTUBE_ROOT_PATH) {
                            // Top-level folder: Studyflix/Genetik/x.mp4 belongs to "Studyflix", not "Genetik".
                            relParts[0]
                        } else {
                            f.parentFile?.name ?: fallbackFolder
                        }

                        result.add(
                            VideoItem(
                                file = f,
                                relativePath = rel,
                                folder = folder,
                                title = title,
                                thumbnailFile = findThumbnailFor(f),
                                kind = kind,
                                sizeBytes = f.length(),
                                lastModified = f.lastModified(),
                                positionMs = p.getLong("pos_$rel", 0L),
                                durationMs = p.getLong("dur_$rel", 0L),
                                lastWatchedAt = p.getLong("ts_$rel", 0L),
                                watchedAt = p.getLong("watched_$rel", 0L),
                                rating = VideoRating.fromWire(p.getString("rating_$rel", "")),
                                youtubeId = extractYoutubeId(f),
                                isKept = p.getBoolean("keep_$rel", false),
                            )
                        )
                    }
                }
            }
            walk(root)
        }
        return result
    }

    /** Returns up to [limit] unwatched next suggestions, prioritizing the same folder. */
    fun getSuggestions(
        context: Context,
        currentRelativePath: String,
        currentFolder: String,
        isAudio: Boolean,
        limit: Int = 4,
    ): List<VideoItem> {
        val targetKind = if (isAudio) MediaKind.AUDIO else MediaKind.VIDEO
        val candidates = scanVideos(context).filter {
            it.kind == targetKind && !it.isWatched && it.relativePath != currentRelativePath
        }
        val (sameFolder, otherFolders) = candidates.partition {
            it.folder.equals(currentFolder, ignoreCase = true)
        }
        val sortedSame = sameFolder.sortedWith(
            compareByDescending<VideoItem> { it.isInProgress }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        )
        val sortedOther = otherFolders.filter { !it.isSeries }.sortedWith(
            compareByDescending<VideoItem> { it.isInProgress }
                .thenByDescending { it.lastModified }
        )
        if (currentRelativePath.startsWith("$SERIES_DIR/")) {
            // Series: the next episode first, then the rest of the show from the start.
            val current = File(currentRelativePath).nameWithoutExtension
            val show = currentRelativePath.split('/').getOrElse(1) { "" }
            val episodes = sameFolder.filter { it.show == show }.sortedWith(compareBy(NaturalOrder) { it.file.nameWithoutExtension })
            val (after, before) = episodes.partition { NaturalOrder.compare(it.file.nameWithoutExtension, current) > 0 }
            return (after + before + sortedOther).take(limit)
        }
        return (sortedSame.filter { !it.isSeries } + sortedOther).take(limit)
    }

    fun extractDurationMs(mediaFile: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(mediaFile.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun deleteVideoAndSidecars(context: Context, mediaFile: File, relativePath: String): Boolean {
        val parent = mediaFile.parentFile
        val stem = mediaFile.nameWithoutExtension
        val deleted = if (mediaFile.exists()) mediaFile.delete() else true
        if (parent != null) {
            for (ext in THUMB_EXTENSIONS + listOf("nfo")) {
                val sidecar = File(parent, "$stem.$ext")
                if (sidecar.exists() && sidecar.isFile) {
                    sidecar.delete()
                }
            }
        }
        clearAllPrefsFor(context, relativePath)
        return deleted
    }

    fun formatDuration(ms: Long): String {
        if (ms <= 0L) return ""
        val totalSeconds = (ms / 1000L).toInt()
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%d:%02d", minutes, seconds)
        }
    }

    fun formatSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1024.0) {
            String.format("%.1f GB", mb / 1024.0)
        } else {
            "${mb.roundToInt()} MB"
        }
    }
}

/** "Folge 2" before "Folge 10": digit runs compare as numbers. */
internal object NaturalOrder : Comparator<String> {
    private val chunk = Regex("\\d+|\\D+")
    override fun compare(a: String, b: String): Int {
        val x = chunk.findAll(a.lowercase()).map { it.value }.toList()
        val y = chunk.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val p = x[i]; val q = y[i]
            val c = if (p[0].isDigit() && q[0].isDigit()) {
                val n = p.trimStart('0').length.compareTo(q.trimStart('0').length)
                if (n != 0) n else p.trimStart('0').compareTo(q.trimStart('0'))
            } else p.compareTo(q)
            if (c != 0) return c
        }
        return x.size.compareTo(y.size)
    }
}
