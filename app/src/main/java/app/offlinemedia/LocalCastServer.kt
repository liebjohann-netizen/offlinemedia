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
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight local Wi-Fi streaming server (HTTP with Range 206 support).
 * Lets any browser on the same Wi-Fi (Laptop, iPad, Phone, Smart-TV) watch or listen
 * to the currently playing local media file — zero cloud, zero DRM, instant seeking.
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
    private val mediaVersion = AtomicInteger(0)

    private val cmdSeq = AtomicInteger(0)
    @Volatile private var lastCmd: String = ""

    /** Last playback state reported by the browser for the current media (version-tagged). */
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
            remotePosMs = -1L
            remoteDurMs = 0L
            remoteEnded = false
            remotePaused = false
            remoteSpeed = targetSpeed
        }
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
                    "/media" -> serveMediaFile(out, method == "HEAD", rangeHeader)
                    else -> sendSimple(out, "404 Not Found", "text/plain; charset=utf-8", "Not Found".toByteArray())
                }
            } catch (_: Exception) {
                // Client disconnected mid-stream (normal on seek/close)
            }
        }
    }

    private fun readRemoteState(query: String) {
        val q = query.split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i > 0) it.substring(0, i) to it.substring(i + 1) else null
        }.toMap()
        // Ignore reports for a previous media item (browser not yet reloaded).
        if (q["v"]?.toIntOrNull() != mediaVersion.get()) return
        val pos = q["pos"]?.toDoubleOrNull() ?: return
        remotePosMs = (pos * 1000).toLong().coerceAtLeast(0L)
        q["dur"]?.toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }?.let { remoteDurMs = (it * 1000).toLong() }
        if (q["ended"] == "1") remoteEnded = true
        q["paused"]?.let { remotePaused = (it == "1") }
        q["rate"]?.toFloatOrNull()?.takeIf { it in 0.25f..3.0f }?.let { remoteSpeed = it }
    }

    private fun serveStatusJson(out: OutputStream) {
        val escapedTitle = currentTitle
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        val escapedCmd = lastCmd
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        val rateStr = String.format(java.util.Locale.US, "%.2f", targetSpeed)
        val json = """{"version":${mediaVersion.get()},"title":"$escapedTitle","isAudio":$currentIsAudio,"startSec":$startPositionSec,"rate":$rateStr,"cmdSeq":${cmdSeq.get()},"cmd":"$escapedCmd"}"""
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
                header{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:14px 18px;background:#101013;border-bottom:1px solid #26262c}
                .title{font-size:15px;font-weight:600;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
                .badge{font-size:11px;color:#a1a1aa;background:#1b1b20;border:1px solid #26262c;padding:4px 9px;border-radius:99px;flex-shrink:0}
                main{flex:1;display:flex;align-items:center;justify-content:center;padding:12px}
                video{width:100%;max-width:1280px;max-height:calc(100vh - 88px);background:#000;border-radius:12px;outline:none}
                audio{width:100%;max-width:520px}
              </style>
            </head>
            <body>
              <header>
                <div class="title" id="title">$safeTitle</div>
                <div class="badge">OfflineMedia · WLAN-Stream</div>
              </header>
              <main>$mediaTag</main>
              <script>
                const p = document.getElementById('player');
                let startSec = $startPositionSec;
                let targetRate = ${String.format(java.util.Locale.US, "%.2f", targetSpeed)};
                let curVersion = ${mediaVersion.get()};
                let curIsAudio = $currentIsAudio;
                let lastCmdSeq = ${cmdSeq.get()};
                let soughtInitial = false;
                let polling = false;
                function applyInitial() {
                  if (targetRate > 0) {
                    try { p.playbackRate = targetRate; } catch (e) {}
                  }
                  if (!soughtInitial && startSec > 2 && p.duration && startSec < p.duration - 3) {
                    p.currentTime = startSec;
                    soughtInitial = true;
                  }
                }
                p.addEventListener('loadedmetadata', applyInitial);
                p.addEventListener('play', () => {
                  if (targetRate > 0 && Math.abs((p.playbackRate || 1) - targetRate) > 0.01) {
                    try { p.playbackRate = targetRate; } catch (e) {}
                  }
                });
                async function poll() {
                  if (polling) return;
                  polling = true;
                  try {
                    const q = 'v=' + curVersion
                      + '&pos=' + (p.currentTime || 0).toFixed(1)
                      + '&dur=' + (isFinite(p.duration) ? p.duration.toFixed(1) : 0)
                      + '&ended=' + (p.ended ? 1 : 0)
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
                      document.getElementById('title').textContent = s.title || '';
                      document.title = (s.title || 'OfflineMedia') + ' · OfflineMedia Cast';
                      p.src = '/media?v=' + curVersion;
                      p.load();
                      p.play().catch(() => {});
                      return;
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
                        p.currentTime = 0;
                        p.play().catch(()=>{});
                      }
                      setTimeout(poll, 120);
                    }
                  } catch (e) {} finally {
                    polling = false;
                  }
                }
                setInterval(poll, 500);
                ['play', 'pause', 'seeked', 'ratechange', 'ended'].forEach(ev => p.addEventListener(ev, poll));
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
