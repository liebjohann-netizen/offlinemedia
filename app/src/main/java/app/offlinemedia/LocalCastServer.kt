package app.offlinemedia

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class CastSuggestion(
    val relativePath: String,
    val title: String,
    val folder: String,
    val durationText: String,
    val thumbnailPath: String?,
)

/**
 * Lightweight local Wi-Fi streaming server (HTTP with Range 206 support).
 * Lets any browser on the same Wi-Fi (Laptop, iPad, Phone, Smart-TV) watch or listen
 * to the currently playing local media file — zero cloud, zero DRM, instant seeking,
 * bidirectional remote control, and in-browser Endscreen rating + next-video picker.
 */
object LocalCastServer {
    private val pool = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null
    @Volatile private var running = false
    @Volatile private var port: Int = 8765

    @Volatile var currentFile: File? = null
        private set
    @Volatile var currentTitle: String = ""
        private set
    @Volatile var currentIsAudio: Boolean = false
        private set
    @Volatile var startPositionSec: Long = 0L
        private set
    @Volatile var targetSpeed: Float = 1.0f
        private set
    // Seed with timestamp-derived value so stale browser tabs from earlier app runs never match v
    private val mediaVersion = AtomicInteger(((System.currentTimeMillis() / 1000L) % 90_000L).toInt() * 10 + 1)

    private val cmdSeq = AtomicInteger(0)
    @Volatile private var lastCmd: String = ""

    /** Last playback state reported by the active browser tab for the current media. */
    @Volatile var remotePosMs: Long = -1L
        private set
    @Volatile var remoteDurMs: Long = 0L
        private set
    @Volatile var remoteEnded: Boolean = false
        private set
    @Volatile var remotePaused: Boolean = false
        private set
    @Volatile var remoteSpeed: Float = 1.0f
        private set
    private val remoteReportSeq = AtomicInteger(0)

    fun getRemoteReportSeq(): Int = remoteReportSeq.get()

    // Active tab tracking so stale/background tabs cannot ping-pong remotePosMs
    private val stateLock = Any()
    private var activeClientId: String = ""
    private var activeClientSeenMs: Long = 0L
    private var activeClientPlaying: Boolean = false

    // Bidirectional rating & next-video state (synced between phone & browser)
    @Volatile private var awaitingRating: Boolean = false
    @Volatile private var currentRatingWire: String = ""
    @Volatile private var suggestions: List<CastSuggestion> = emptyList()
    private var pendingRating: Pair<Int, String>? = null
    private var pendingNextPath: Pair<Int, String>? = null
    private var pendingFinishRequestVersion: Int = -1

    private val lastClientSeenMs = AtomicLong(0L)
    @Volatile private var lastClientLabel: String = ""

    fun isRunning(): Boolean = running

    fun isClientConnected(): Boolean =
        running && (System.currentTimeMillis() - lastClientSeenMs.get()) < 8_000L

    fun getClientLabel(): String = if (isClientConnected()) lastClientLabel else ""

    fun getUrl(): String? {
        if (!running) return null
        val ip = findLocalIpv4() ?: return null
        return "http://$ip:$port"
    }

    @Synchronized
    fun start(
        file: File,
        title: String,
        isAudio: Boolean,
        positionSec: Long,
        speed: Float = 1.0f,
    ): String? {
        updateMedia(file, title, isAudio, positionSec, speed = speed)
        if (running && serverSocket != null && !serverSocket!!.isClosed) {
            return getUrl()
        }
        val sock = try {
            ServerSocket(8765)
        } catch (_: Exception) {
            try {
                ServerSocket(0)
            } catch (_: Exception) {
                return null
            }
        }
        serverSocket = sock
        port = sock.localPort
        running = true
        lastClientSeenMs.set(0L)
        lastClientLabel = ""

        pool.execute {
            while (running && !sock.isClosed) {
                try {
                    val client = sock.accept()
                    pool.execute { handleClient(client) }
                } catch (_: Exception) {
                    if (!running) break
                }
            }
        }
        return getUrl()
    }

    fun updateMedia(
        file: File,
        title: String,
        isAudio: Boolean,
        positionSec: Long,
        speed: Float = targetSpeed,
        forceReload: Boolean = false,
    ) {
        val changed = currentFile?.absolutePath != file.absolutePath
        currentFile = file
        currentTitle = title
        currentIsAudio = isAudio
        startPositionSec = positionSec.coerceAtLeast(0L)
        targetSpeed = speed.coerceIn(0.25f, 3.0f)
        if (changed || forceReload) {
            mediaVersion.incrementAndGet()
            synchronized(stateLock) {
                remotePosMs = -1L
                remoteDurMs = 0L
                remoteEnded = false
                remotePaused = false
                remoteSpeed = targetSpeed
                awaitingRating = false
                currentRatingWire = ""
                pendingRating = null
                pendingNextPath = null
                pendingFinishRequestVersion = -1
                activeClientId = ""
                activeClientSeenMs = 0L
                activeClientPlaying = false
            }
        }
    }

    fun setSuggestions(list: List<CastSuggestion>) {
        suggestions = list
    }

    fun setRatingState(awaiting: Boolean, ratingWire: String) {
        awaitingRating = awaiting
        currentRatingWire = ratingWire
    }

    fun consumePendingRating(): String? = synchronized(stateLock) {
        val p = pendingRating ?: return@synchronized null
        pendingRating = null
        if (p.first == mediaVersion.get()) p.second else null
    }

    fun consumePendingNext(): String? = synchronized(stateLock) {
        val p = pendingNextPath ?: return@synchronized null
        pendingNextPath = null
        if (p.first == mediaVersion.get()) p.second else null
    }

    fun consumePendingFinishRequest(): Boolean = synchronized(stateLock) {
        val match = pendingFinishRequestVersion == mediaVersion.get()
        pendingFinishRequestVersion = -1
        match
    }

    fun sendRemoteCommand(cmd: String) {
        if (cmd.startsWith("speed:")) {
            cmd.removePrefix("speed:").toFloatOrNull()?.let { r ->
                targetSpeed = r.coerceIn(0.25f, 3.0f)
                remoteSpeed = targetSpeed
            }
        }
        lastCmd = cmd
        cmdSeq.incrementAndGet()
    }

    @Synchronized
    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        lastClientSeenMs.set(0L)
        lastClientLabel = ""
        synchronized(stateLock) {
            activeClientId = ""
            activeClientSeenMs = 0L
            activeClientPlaying = false
            pendingRating = null
            pendingNextPath = null
            pendingFinishRequestVersion = -1
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { sock ->
            try {
                sock.soTimeout = 15_000
                val reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                val requestLine = reader.readLine() ?: return
                val parts = requestLine.split(" ")
                if (parts.size < 2) return
                val method = parts[0].uppercase()
                val rawPath = parts[1].substringBefore('?')
                val query = parts[1].substringAfter('?', "")

                var rangeHeader: String? = null
                var userAgent = ""
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val k = line.substring(0, idx).trim().lowercase()
                        val v = line.substring(idx + 1).trim()
                        if (k == "range") rangeHeader = v
                        else if (k == "user-agent") userAgent = v
                    }
                }

                lastClientSeenMs.set(System.currentTimeMillis())
                lastClientLabel = parseDeviceLabel(userAgent)

                val out = sock.getOutputStream()
                when (rawPath) {
                    "/", "/index.html" -> servePlayerHtml(out)
                    "/status" -> {
                        readRemoteState(query)
                        serveStatusJson(out)
                    }
                    "/rate" -> {
                        handleRemoteRate(query)
                        serveStatusJson(out)
                    }
                    "/next" -> {
                        handleRemoteNext(query)
                        serveStatusJson(out)
                    }
                    "/finish" -> {
                        handleRemoteFinish(query)
                        serveStatusJson(out)
                    }
                    "/thumb" -> serveSuggestionThumb(out, query)
                    "/media" -> serveMediaFile(out, method == "HEAD", rangeHeader)
                    else -> sendSimple(out, "404 Not Found", "text/plain; charset=utf-8", "Not Found".toByteArray())
                }
            } catch (_: Exception) {
                // Client disconnected mid-stream (normal on seek/close)
            }
        }
    }

    private fun parseQuery(query: String): Map<String, String> =
        query.split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i > 0) {
                val k = it.substring(0, i)
                val v = runCatching { URLDecoder.decode(it.substring(i + 1), "UTF-8") }.getOrDefault(it.substring(i + 1))
                k to v
            } else null
        }.toMap()

    private fun readRemoteState(query: String) {
        val q = parseQuery(query)
        val curVer = mediaVersion.get()
        // Ignore reports for a previous media item or legacy tabs without a client ID.
        if (q["v"]?.toIntOrNull() != curVer) return
        val cid = q["cid"]?.trim().orEmpty()
        if (cid.isEmpty()) return
        val pos = q["pos"]?.toDoubleOrNull() ?: return
        val paused = q["paused"] == "1"
        val ended = q["ended"] == "1"
        val now = System.currentTimeMillis()

        synchronized(stateLock) {
            val activeFresh = activeClientId.isNotEmpty() && (now - activeClientSeenMs) < 6_000L
            val isSameClient = cid == activeClientId
            val shouldAccept = when {
                !activeFresh -> true
                isSameClient -> true
                ended && !activeClientPlaying -> true
                !paused && !activeClientPlaying -> true // A playing tab may take over from a paused tab
                else -> false // Never let a second tab overwrite an actively playing tab
            }
            if (!shouldAccept) return

            activeClientId = cid
            activeClientSeenMs = now
            activeClientPlaying = !paused && !ended
            remotePosMs = (pos * 1000).toLong().coerceAtLeast(0L)
            q["dur"]?.toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }?.let {
                remoteDurMs = (it * 1000).toLong()
            }
            if (ended) remoteEnded = true
            q["paused"]?.let { remotePaused = paused }
            q["rate"]?.toFloatOrNull()?.takeIf { it in 0.25f..3.0f }?.let { remoteSpeed = it }
            remoteReportSeq.incrementAndGet()
        }
    }

    private fun handleRemoteRate(query: String) {
        val q = parseQuery(query)
        val curVer = mediaVersion.get()
        if (q["v"]?.toIntOrNull() != curVer) return
        val rating = q["rating"]?.lowercase() ?: return
        if (rating !in setOf("dislike", "neutral", "like")) return
        synchronized(stateLock) {
            currentRatingWire = rating
            awaitingRating = false
            pendingRating = curVer to rating
        }
    }

    private fun handleRemoteNext(query: String) {
        val q = parseQuery(query)
        val curVer = mediaVersion.get()
        if (q["v"]?.toIntOrNull() != curVer) return
        val idx = q["i"]?.toIntOrNull() ?: return
        val item = suggestions.getOrNull(idx) ?: return
        synchronized(stateLock) {
            pendingNextPath = curVer to item.relativePath
        }
    }

    private fun handleRemoteFinish(query: String) {
        val q = parseQuery(query)
        val curVer = mediaVersion.get()
        if (q["v"]?.toIntOrNull() != curVer) return
        synchronized(stateLock) {
            remoteEnded = true
            remotePaused = true
            awaitingRating = true
            pendingFinishRequestVersion = curVer
        }
    }

    private fun serveSuggestionThumb(out: OutputStream, query: String) {
        val idx = parseQuery(query)["i"]?.toIntOrNull()
        val path = idx?.let { suggestions.getOrNull(it)?.thumbnailPath }
        val f = path?.let { File(it) }?.takeIf { it.exists() && it.isFile }
        if (f == null) {
            sendSimple(out, "404 Not Found", "text/plain; charset=utf-8", ByteArray(0))
            return
        }
        val mime = when (f.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "image/jpeg"
        }
        val bytes = runCatching { f.readBytes() }.getOrNull() ?: ByteArray(0)
        sendSimple(out, "200 OK", mime, bytes)
    }

    private fun jsonEscape(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", " ")
        .replace("\r", "")

    private fun effectiveStartSec(): Long {
        val pos = remotePosMs
        return if (pos > 0L) pos / 1000L else startPositionSec
    }

    private fun serveStatusJson(out: OutputStream) {
        val escapedTitle = jsonEscape(currentTitle)
        val escapedCmd = jsonEscape(lastCmd)
        val rateStr = String.format(Locale.US, "%.2f", targetSpeed)
        val suggJson = suggestions.mapIndexed { idx, s ->
            val hasThumb = s.thumbnailPath?.let { File(it).exists() } == true
            """{"i":$idx,"title":"${jsonEscape(s.title)}","folder":"${jsonEscape(s.folder)}","dur":"${jsonEscape(s.durationText)}","thumb":$hasThumb}"""
        }.joinToString(",")
        val json = """{"version":${mediaVersion.get()},"title":"$escapedTitle","isAudio":$currentIsAudio,"startSec":${effectiveStartSec()},"rate":$rateStr,"cmdSeq":${cmdSeq.get()},"cmd":"$escapedCmd","ended":$remoteEnded,"awaitingRating":$awaitingRating,"rating":"${jsonEscape(currentRatingWire)}","suggestions":[$suggJson]}"""
        sendSimple(out, "200 OK", "application/json; charset=utf-8", json.toByteArray(Charsets.UTF_8))
    }

    private fun servePlayerHtml(out: OutputStream) {
        val safeTitle = currentTitle
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        val mediaTag = if (currentIsAudio) {
            """<audio id="player" controls autoplay playsinline preload="metadata" src="/media?v=${mediaVersion.get()}"></audio>"""
        } else {
            """<video id="player" controls autoplay playsinline preload="metadata" src="/media?v=${mediaVersion.get()}"></video>"""
        }
        val initialStart = effectiveStartSec()
        val html = """
            <!DOCTYPE html>
            <html lang="de">
            <head>
              <meta charset="utf-8"/>
              <meta name="viewport" content="width=device-width,initial-scale=1"/>
              <title>$safeTitle · OfflineMedia Cast</title>
              <style>
                *{box-sizing:border-box}
                body{margin:0;background:#0a0a0c;color:#f2f2f4;font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif;min-height:100vh;display:flex;flex-direction:column}
                header{display:flex;align-items:center;justify-content:space-between;gap:10px;padding:12px 16px;background:#101013;border-bottom:1px solid #26262c}
                .title{font-size:15px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;flex:1;min-width:0}
                .hactions{display:flex;align-items:center;gap:8px;flex-shrink:0}
                .badge{font-size:11px;color:#a1a1aa;background:#1b1b20;border:1px solid #26262c;padding:5px 10px;border-radius:99px}
                .hbtn{font-size:12px;font-weight:600;color:#f2f2f4;background:#1b1b20;border:1px solid #32323a;padding:6px 12px;border-radius:8px;cursor:pointer}
                .hbtn:hover{background:#26262e}
                main{flex:1;display:flex;align-items:center;justify-content:center;padding:12px;position:relative}
                video{width:100%;max-width:1280px;max-height:calc(100vh - 82px);background:#000;border-radius:12px;outline:none}
                audio{width:100%;max-width:520px}
                .endscreen{position:fixed;inset:0;background:rgba(10,10,12,0.95);z-index:20;overflow-y:auto;display:none;padding:20px 16px 32px}
                .endscreen.open{display:flex;justify-content:center;align-items:flex-start}
                .endbox{width:100%;max-width:760px;display:flex;flex-direction:column;gap:18px;margin-top:8px}
                .endhead{display:flex;align-items:center;gap:10px;flex-wrap:wrap}
                .endpill{font-size:12px;font-weight:600;padding:4px 10px;border-radius:8px;background:#1b1b20;border:1px solid #2e2e36;color:#d4d4d8}
                .endpill.done{background:rgba(74,222,128,0.16);border-color:rgba(74,222,128,0.4);color:#86efac}
                .endtitle{font-size:16px;font-weight:600;flex:1;min-width:180px}
                .card{background:#141418;border:1px solid #26262c;border-radius:14px;padding:16px;display:flex;flex-direction:column;gap:12px}
                .card-label{font-size:12px;font-weight:600;color:#a1a1aa;text-transform:uppercase;letter-spacing:0.04em}
                .rate-row{display:grid;grid-template-columns:repeat(3,1fr);gap:10px}
                .rate-btn{appearance:none;border:1px solid #2e2e36;background:#1b1b20;color:#f2f2f4;border-radius:12px;padding:14px 8px;font-size:15px;font-weight:600;cursor:pointer;display:flex;flex-direction:column;align-items:center;gap:6px;transition:transform .08s,background .15s,border-color .15s}
                .rate-btn:hover{background:#25252d;border-color:#444450}
                .rate-btn:active{transform:scale(0.97)}
                .rate-btn.active{background:#f2f2f4;color:#0a0a0c;border-color:#f2f2f4}
                .rate-emoji{font-size:24px;line-height:1}
                .rate-note{font-size:12px;color:#a1a1aa;line-height:1.4}
                .sugg-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(210px,1fr));gap:12px}
                .sugg-card{background:#141418;border:1px solid #26262c;border-radius:12px;overflow:hidden;cursor:pointer;text-align:left;padding:0;color:inherit;display:flex;flex-direction:column;transition:border-color .15s,transform .08s}
                .sugg-card:hover{border-color:#52525e}
                .sugg-card:active{transform:scale(0.98)}
                .sugg-thumb{position:relative;aspect-ratio:16/9;background:#0a0a0c;width:100%;display:flex;align-items:center;justify-content:center;color:#71717a;font-size:24px}
                .sugg-thumb img{width:100%;height:100%;object-fit:cover;display:block}
                .sugg-dur{position:absolute;right:6px;bottom:6px;background:rgba(0,0,0,0.78);color:#fff;font-size:11px;font-weight:600;padding:2px 6px;border-radius:4px}
                .sugg-body{padding:10px 12px;display:flex;flex-direction:column;gap:4px}
                .sugg-title{font-size:13px;font-weight:600;line-height:1.3;display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden}
                .sugg-folder{font-size:11px;color:#8a8a93}
              </style>
            </head>
            <body>
              <header>
                <div class="title" id="title">$safeTitle</div>
                <div class="hactions">
                  <button class="hbtn" id="btnFinish" type="button">Fertig &amp; Bewerten</button>
                  <div class="badge">OfflineMedia</div>
                </div>
              </header>
              <main>$mediaTag</main>

              <div class="endscreen" id="endscreen">
                <div class="endbox">
                  <div class="endhead">
                    <span class="endpill" id="endPill">Bewertung ausstehend</span>
                    <div class="endtitle" id="endTitle">$safeTitle</div>
                    <button class="hbtn" id="btnReplay" type="button">Nochmal</button>
                  </div>

                  <div class="card">
                    <div class="card-label">Wie hat es dir gefallen?</div>
                    <div class="rate-row">
                      <button class="rate-btn" data-rating="dislike" type="button"><span class="rate-emoji">👎</span><span>Schlecht</span></button>
                      <button class="rate-btn" data-rating="neutral" type="button"><span class="rate-emoji">😐</span><span>Mittel</span></button>
                      <button class="rate-btn" data-rating="like" type="button"><span class="rate-emoji">👍</span><span>Gut</span></button>
                    </div>
                    <div class="rate-note" id="rateNote">Erst nach deiner Bewertung wird das Video als geschaut markiert &amp; gelöscht.</div>
                  </div>

                  <div id="suggWrap" style="display:none">
                    <div class="card-label" style="margin-bottom:10px">Als Nächstes</div>
                    <div class="sugg-grid" id="suggGrid"></div>
                  </div>
                </div>
              </div>

              <script>
                const p = document.getElementById('player');
                const endEl = document.getElementById('endscreen');
                const endPill = document.getElementById('endPill');
                const endTitle = document.getElementById('endTitle');
                const rateNote = document.getElementById('rateNote');
                const suggWrap = document.getElementById('suggWrap');
                const suggGrid = document.getElementById('suggGrid');
                const rateBtns = Array.from(document.querySelectorAll('.rate-btn'));

                const cid = Math.random().toString(36).slice(2, 10);
                let startSec = $initialStart;
                let targetRate = ${String.format(Locale.US, "%.2f", targetSpeed)};
                let curVersion = ${mediaVersion.get()};
                let curIsAudio = $currentIsAudio;
                let lastCmdSeq = ${cmdSeq.get()};
                let soughtInitial = false;
                let polling = false;
                let lastSuggKey = '';
                let localEnded = false;

                function applyInitial() {
                  if (targetRate > 0) {
                    try { p.playbackRate = targetRate; } catch (e) {}
                  }
                  if (!soughtInitial) {
                    soughtInitial = true;
                    if (startSec > 2 && p.duration && startSec < p.duration - 3) {
                      p.currentTime = startSec;
                    }
                  }
                }
                p.addEventListener('loadedmetadata', applyInitial);
                p.addEventListener('play', () => {
                  localEnded = false;
                  endEl.classList.remove('open');
                  if (targetRate > 0 && Math.abs((p.playbackRate || 1) - targetRate) > 0.01) {
                    try { p.playbackRate = targetRate; } catch (e) {}
                  }
                });

                function exitVideoFullscreen() {
                  try {
                    if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
                    else if (document.webkitFullscreenElement && document.webkitExitFullscreen) document.webkitExitFullscreen();
                    if (p.webkitDisplayingFullscreen && p.webkitExitFullscreen) p.webkitExitFullscreen();
                  } catch (e) {}
                }

                function updateRatingUi(rating, awaiting) {
                  rateBtns.forEach(b => b.classList.toggle('active', b.dataset.rating === rating));
                  if (rating) {
                    const labels = { like: 'Gut 👍', neutral: 'Mittel 😐', dislike: 'Schlecht 👎' };
                    endPill.textContent = '✓ Bewertet · ' + (labels[rating] || rating);
                    endPill.classList.add('done');
                    rateNote.textContent = 'Bewertung gespeichert – Video wurde als geschaut markiert.';
                  } else if (awaiting) {
                    endPill.textContent = 'Bewertung ausstehend';
                    endPill.classList.remove('done');
                    rateNote.textContent = 'Erst nach deiner Bewertung wird das Video als geschaut markiert & gelöscht.';
                  }
                }

                function renderSuggestions(list) {
                  const key = curVersion + ':' + JSON.stringify(list || []);
                  if (key === lastSuggKey) return;
                  lastSuggKey = key;
                  suggGrid.innerHTML = '';
                  if (!list || !list.length) {
                    suggWrap.style.display = 'none';
                    return;
                  }
                  suggWrap.style.display = 'block';
                  list.forEach(item => {
                    const btn = document.createElement('button');
                    btn.type = 'button';
                    btn.className = 'sugg-card';
                    const thumbHtml = item.thumb
                      ? '<img src="/thumb?v=' + curVersion + '&i=' + item.i + '" alt=""/>'
                      : '▶';
                    const durHtml = item.dur ? '<span class="sugg-dur">' + item.dur + '</span>' : '';
                    btn.innerHTML =
                      '<div class="sugg-thumb">' + thumbHtml + durHtml + '</div>' +
                      '<div class="sugg-body">' +
                        '<div class="sugg-title"></div>' +
                        '<div class="sugg-folder"></div>' +
                      '</div>';
                    btn.querySelector('.sugg-title').textContent = item.title || '';
                    btn.querySelector('.sugg-folder').textContent = item.folder || '';
                    btn.addEventListener('click', () => {
                      fetch('/next?v=' + curVersion + '&i=' + item.i, {cache: 'no-store'})
                        .then(() => setTimeout(poll, 250))
                        .catch(() => {});
                    });
                    suggGrid.appendChild(btn);
                  });
                }

                function openEndscreen() {
                  localEnded = true;
                  exitVideoFullscreen();
                  endEl.classList.add('open');
                }

                rateBtns.forEach(btn => {
                  btn.addEventListener('click', () => {
                    const r = btn.dataset.rating;
                    updateRatingUi(r, false);
                    fetch('/rate?v=' + curVersion + '&rating=' + encodeURIComponent(r), {cache: 'no-store'})
                      .then(res => res.json())
                      .then(s => { updateRatingUi(s.rating, s.awaitingRating); renderSuggestions(s.suggestions); })
                      .catch(() => {});
                  });
                });

                document.getElementById('btnFinish').addEventListener('click', () => {
                  p.pause();
                  openEndscreen();
                  fetch('/finish?v=' + curVersion, {cache: 'no-store'})
                    .then(res => res.json())
                    .then(s => { updateRatingUi(s.rating, s.awaitingRating); renderSuggestions(s.suggestions); })
                    .catch(() => {});
                });

                document.getElementById('btnReplay').addEventListener('click', () => {
                  localEnded = false;
                  endEl.classList.remove('open');
                  p.currentTime = 0;
                  p.play().catch(() => {});
                });

                p.addEventListener('ended', () => {
                  openEndscreen();
                  poll();
                });

                async function poll() {
                  if (polling) return;
                  polling = true;
                  try {
                    const q = 'cid=' + cid
                      + '&v=' + curVersion
                      + '&pos=' + (p.currentTime || 0).toFixed(1)
                      + '&dur=' + (isFinite(p.duration) ? p.duration.toFixed(1) : 0)
                      + '&ended=' + ((p.ended || localEnded) ? 1 : 0)
                      + '&paused=' + (p.paused ? 1 : 0)
                      + '&rate=' + (p.playbackRate || 1).toFixed(2);
                    const r = await fetch('/status?' + q, {cache: 'no-store'});
                    const s = await r.json();
                    if (s.version !== curVersion) {
                      if (Boolean(s.isAudio) !== Boolean(curIsAudio)) {
                        location.reload();
                        return;
                      }
                      curVersion = s.version;
                      startSec = s.startSec || 0;
                      targetRate = s.rate || 1;
                      soughtInitial = false;
                      localEnded = false;
                      endEl.classList.remove('open');
                      document.getElementById('title').textContent = s.title || '';
                      endTitle.textContent = s.title || '';
                      document.title = (s.title || 'OfflineMedia') + ' · OfflineMedia Cast';
                      updateRatingUi('', false);
                      renderSuggestions(s.suggestions);
                      p.src = '/media?v=' + curVersion;
                      p.load();
                      p.play().catch(() => {});
                      return;
                    }
                    renderSuggestions(s.suggestions);
                    if (s.ended || s.awaitingRating || localEnded) {
                      endEl.classList.add('open');
                      updateRatingUi(s.rating, s.awaitingRating);
                    }
                    if (s.cmdSeq !== lastCmdSeq) {
                      lastCmdSeq = s.cmdSeq;
                      const c = s.cmd || '';
                      if (c === 'toggle') { if (p.paused) p.play().catch(()=>{}); else p.pause(); }
                      else if (c === 'play') { p.play().catch(()=>{}); }
                      else if (c === 'pause') { p.pause(); }
                      else if (c === 'back15') { p.currentTime = Math.max(0, p.currentTime - 15); }
                      else if (c === 'fwd15') { p.currentTime = Math.min(p.duration || 1e9, p.currentTime + 15); }
                      else if (c.startsWith('skip:')) {
                        const d = parseFloat(c.slice(5));
                        if (!isNaN(d)) p.currentTime = Math.max(0, Math.min(p.duration || 1e9, p.currentTime + d));
                      } else if (c.startsWith('seek:')) {
                        const t = parseFloat(c.slice(5));
                        if (!isNaN(t)) p.currentTime = Math.max(0, Math.min(p.duration || 1e9, t));
                      } else if (c.startsWith('speed:')) {
                        const rate = parseFloat(c.slice(6));
                        if (!isNaN(rate) && rate > 0) {
                          targetRate = rate;
                          p.playbackRate = rate;
                        }
                      } else if (c === 'replay') {
                        localEnded = false;
                        endEl.classList.remove('open');
                        p.currentTime = 0;
                        p.play().catch(()=>{});
                      }
                      setTimeout(poll, 120);
                    }
                  } catch (e) {} finally {
                    polling = false;
                  }
                }
                setInterval(poll, 1500);
                ['play', 'pause', 'seeked', 'ratechange'].forEach(ev => p.addEventListener(ev, poll));
              </script>
            </body>
            </html>
        """.trimIndent()
        sendSimple(out, "200 OK", "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8))
    }

    private fun serveMediaFile(out: OutputStream, headOnly: Boolean, rangeHeader: String?) {
        val file = currentFile
        if (file == null || !file.exists() || !file.isFile) {
            sendSimple(out, "404 Not Found", "text/plain; charset=utf-8", "No active media".toByteArray())
            return
        }
        val length = file.length()
        val mime = guessMime(file.extension.lowercase())

        var start = 0L
        var end = (length - 1L).coerceAtLeast(0L)
        var partial = false

        if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sPart = spec.substring(0, dash).trim()
                val ePart = spec.substring(dash + 1).trim()
                val parsedStart = sPart.toLongOrNull()
                val parsedEnd = ePart.toLongOrNull()
                if (parsedStart != null) {
                    start = parsedStart.coerceIn(0L, (length - 1L).coerceAtLeast(0L))
                    if (parsedEnd != null) {
                        end = parsedEnd.coerceIn(start, (length - 1L).coerceAtLeast(0L))
                    }
                    partial = true
                } else if (parsedEnd != null) {
                    start = (length - parsedEnd).coerceAtLeast(0L)
                    partial = true
                }
            }
        }

        val contentLen = if (length == 0L) 0L else (end - start + 1L)
        val sb = StringBuilder()
        sb.append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
        sb.append("Content-Type: $mime\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("Content-Length: $contentLen\r\n")
        if (partial) {
            sb.append("Content-Range: bytes $start-$end/$length\r\n")
        }
        sb.append("Cache-Control: no-store\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
        out.flush()
        if (headOnly || contentLen <= 0L) return

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buf = ByteArray(65_536)
            var remaining = contentLen
            while (remaining > 0L && running) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = raf.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
            out.flush()
        }
    }

    private fun sendSimple(out: OutputStream, status: String, contentType: String, body: ByteArray) {
        val header = "HTTP/1.1 $status\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(body)
        out.flush()
    }

    private fun guessMime(ext: String): String = when (ext) {
        "mp4", "m4v" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a", "m4b" -> "audio/mp4"
        "ogg", "opus" -> "audio/ogg"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    private fun parseDeviceLabel(ua: String): String {
        val u = ua.lowercase()
        return when {
            "ipad" in u -> "iPad"
            "iphone" in u -> "iPhone"
            "macintosh" in u || "mac os" in u -> "Mac"
            "windows" in u -> "Windows-PC"
            "android" in u -> "Android"
            "smart-tv" in u || "tizen" in u || "web0s" in u -> "Smart-TV"
            "linux" in u -> "Laptop / Linux"
            else -> "Browser"
        }
    }

    fun findLocalIpv4(): String? {
        var fallback: String? = null
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (iface in ifaces.toList()) {
                if (!iface.isUp || iface.isLoopback) continue
                val name = iface.name.lowercase()
                for (addr in iface.inetAddresses.toList()) {
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                    val ip = addr.hostAddress ?: continue
                    if (name.startsWith("wlan") || name.startsWith("eth") || ip.startsWith("192.168.") || ip.startsWith("10.")) {
                        return ip
                    }
                    if (fallback == null) fallback = ip
                }
            }
        } catch (_: Exception) {
        }
        return fallback
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        return try {
            val hints = mapOf(EncodeHintType.MARGIN to 1)
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
                }
            }
            bmp.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            bmp
        } catch (_: Exception) {
            null
        }
    }
}
