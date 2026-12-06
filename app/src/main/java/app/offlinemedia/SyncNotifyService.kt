package app.offlinemedia

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Syncthing-Stand Laptop → Handy, geliefert von scripts/umwandlung-live.py (optional über local.properties: sync.url=...).
private val SYNC_URL = BuildConfig.SYNC_URL

data class SyncFile(val name: String, val frac: Double)

data class SyncInfo(
    val connected: Boolean,
    val needItems: Int,
    val needBytes: Long,
    val completion: Double,
    val lastSeen: String?,
    val files: List<SyncFile> = emptyList(),
) {
    val downloading get() = connected && needItems > 0
}

/** null = nicht konfiguriert oder Laptop nicht erreichbar (aus, oder Handy nicht im Tailscale-Netz). */
fun fetchSyncInfo(): SyncInfo? {
    if (SYNC_URL.isBlank()) return null
    return try {
        val conn = java.net.URL(SYNC_URL).openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 4000
        conn.readTimeout = 6000
        val j = org.json.JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val files = j.optJSONArray("files")
        SyncInfo(
            j.getBoolean("connected"), j.getInt("needItems"), j.getLong("needBytes"),
            j.getDouble("completion"), j.optString("lastSeen").takeIf { it.isNotEmpty() },
            (0 until (files?.length() ?: 0)).map {
                val f = files!!.getJSONObject(it)
                SyncFile(f.getString("name"), f.getDouble("frac"))
            }
        )
    } catch (e: Exception) { null }
}

fun SyncInfo?.describe(): String = when {
    this == null -> "Laptop nicht erreichbar – aus, oder Tailscale aus"
    !connected -> "Syncthing getrennt" + (lastSeen?.let { " seit ${it.substring(11, 16)}" } ?: "") +
        " – Syncthing-App öffnen"
    needItems > 0 -> "Lädt: $needItems Dateien, %.1f GB offen".format(needBytes / 1e9)
    else -> "Alles synchron"
}

/** Laufende Benachrichtigung, solange Syncthing neue Medien aufs Handy lädt: Balken fürs Video und gesamt. */
class SyncNotifyService : Service() {
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(this, NOTIF_ID, build(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (!running) {
            running = true
            scope.launch {
                var misses = 0
                while (true) {
                    val s = fetchSyncInfo()
                    if (s?.downloading == true) {
                        misses = 0
                        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build(s))
                    } else if (++misses >= 3) break  // fertig, getrennt oder Laptop weg
                    delay(3000L)
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun build(s: SyncInfo?): Notification {
        val file = s?.files?.firstOrNull()
        val more = (s?.files?.size ?: 0) - 1
        val views = RemoteViews(packageName, R.layout.notif_sync).apply {
            setTextViewText(
                R.id.file_text,
                file?.let { "${it.name} · ${(it.frac * 100).toInt()} %" + if (more > 0) " (+$more)" else "" }
                    ?: "Warte auf nächste Datei…"
            )
            setProgressBar(R.id.file_bar, 1000, ((file?.frac ?: 0.0) * 1000).toInt(), file == null)
            setTextViewText(
                R.id.total_text,
                s?.let { "Gesamt %.0f %% · %d Dateien · %.1f GB".format(it.completion, it.needItems, it.needBytes / 1e9) }
                    ?: "Verbinde…"
            )
            setProgressBar(R.id.total_bar, 1000, ((s?.completion ?: 0.0) * 10).toInt(), s == null)
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Neue Medien werden geladen")
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(open)
            .build()
    }

    companion object {
        private const val CHANNEL = "sync_download"
        private const val NOTIF_ID = 4711

        fun start(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Sync-Download", NotificationManager.IMPORTANCE_LOW)
            )
            context.startForegroundService(Intent(context, SyncNotifyService::class.java))
        }
    }
}
