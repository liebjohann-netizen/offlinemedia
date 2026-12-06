package de.johann.offlinetube

import android.content.Context
import android.media.MediaMetadataRetriever
import java.io.File
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class MediaKind { VIDEO, AUDIO }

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
) {
    val isWatched: Boolean get() = watchedAt > 0L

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
    private const val KEY_DELETE_DELAY_DAYS = "delete_delay_days" // -1 = never, 0 = immediately, 2 = 2 days (default)
    private const val KEY_WATCHED_PERCENT = "auto_delete_percent" // 90, 95, 100
    private const val KEY_PLAYBACK_SPEED = "playback_speed"

    val SCAN_ROOTS = listOf(
        "/storage/emulated/0/Movies/YouTube" to "Videos",
        "/storage/emulated/0/Music/Podcasts" to "Podcasts",
        "/storage/emulated/0/Music/Hoerbuecher" to "Hörspiele",
    )

    private val VIDEO_EXTENSIONS = setOf("webm", "mp4", "mkv", "m4v", "mov")
    private val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "m4b", "opus", "ogg", "flac", "wav", "aac")
    private val THUMB_EXTENSIONS = listOf("jpg", "jpeg", "webp", "png")
    private val FOLDER_COVER_NAMES = listOf("cover", "folder", "poster", "front")
    private val TRAILING_ID_REGEX = Regex("""\s*\[[A-Za-z0-9_-]{8,40}]\s*$""")

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** -1 = Nie, 0 = Sofort, 2 = Nach 2 Tagen (Standard) */
    fun getDeleteDelayDays(context: Context): Int =
        prefs(context).getInt(KEY_DELETE_DELAY_DAYS, 2)

    fun setDeleteDelayDays(context: Context, days: Int) {
        prefs(context).edit().putInt(KEY_DELETE_DELAY_DAYS, days).apply()
    }

    fun getWatchedThresholdPercent(context: Context): Int =
        prefs(context).getInt(KEY_WATCHED_PERCENT, 95)

    fun setWatchedThresholdPercent(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_WATCHED_PERCENT, percent).apply()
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

    /** Marks media as watched. If delay == 0 ("Sofort"), deletes immediately and returns true. */
    fun markWatched(context: Context, file: File, key: String): Boolean {
        val delayDays = getDeleteDelayDays(context)
        if (delayDays == 0) {
            deleteVideoAndSidecars(context, file, key)
            return true
        }
        prefs(context).edit()
            .putLong("watched_$key", System.currentTimeMillis())
            .remove("pos_$key")
            .apply()
        return false
    }

    fun unmarkWatched(context: Context, key: String) {
        prefs(context).edit()
            .remove("watched_$key")
            .apply()
    }

    fun clearAllPrefsFor(context: Context, key: String) {
        prefs(context).edit()
            .remove("pos_$key")
            .remove("dur_$key")
            .remove("ts_$key")
            .remove("watched_$key")
            .apply()
    }

    /** Deletes watched items whose watchedAt timestamp is older than deleteDelayDays. Returns count deleted. */
    fun cleanupExpiredWatched(context: Context): Int {
        val delayDays = getDeleteDelayDays(context)
        if (delayDays < 0) return 0 // Nie löschen
        val cutoffMs = System.currentTimeMillis() - (delayDays * 24L * 60L * 60L * 1000L)
        val all = scanVideos(context)
        var deletedCount = 0
        for (item in all) {
            if (item.isWatched && item.watchedAt <= cutoffMs) {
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
            if (item.isWatched) {
                if (deleteVideoAndSidecars(context, item.file, item.relativePath)) {
                    deletedCount++
                }
            }
        }
        return deletedCount
    }

    fun remainingDeleteText(context: Context, watchedAt: Long): String {
        val delayDays = getDeleteDelayDays(context)
        if (delayDays < 0) return "Geschaut (bleibt gespeichert)"
        if (delayDays == 0) return "Wird sofort gelöscht"
        val deleteAt = watchedAt + delayDays * 24L * 60L * 60L * 1000L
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
                        val folder = if (f.parentFile == root) fallbackFolder else f.parentFile?.name ?: fallbackFolder

                        result.add(
                            VideoItem(
                                file = f,
                                relativePath = rel,
                                folder = folder,
                                title = cleanTitle(f.nameWithoutExtension),
                                thumbnailFile = findThumbnailFor(f),
                                kind = kind,
                                sizeBytes = f.length(),
                                lastModified = f.lastModified(),
                                positionMs = p.getLong("pos_$rel", 0L),
                                durationMs = p.getLong("dur_$rel", 0L),
                                lastWatchedAt = p.getLong("ts_$rel", 0L),
                                watchedAt = p.getLong("watched_$rel", 0L),
                            )
                        )
                    }
                }
            }
            walk(root)
        }
        return result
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
