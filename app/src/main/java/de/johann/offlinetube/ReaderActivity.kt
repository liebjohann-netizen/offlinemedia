package de.johann.offlinetube

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.util.Xml
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Minimal built-in EPUB reader: each spine chapter is served straight out of the zip
 * into a WebView and paginated with CSS columns. All network access is blocked.
 */
class ReaderActivity : ComponentActivity() {
    private lateinit var zip: ZipFile
    private lateinit var spine: List<String>
    private lateinit var web: WebView
    private lateinit var key: String
    private var chapter = 0
    private var pendingFrac = 0f // -1 = last page of the chapter
    private val prefs by lazy { getSharedPreferences("offlinemedia_reader", MODE_PRIVATE) }

    private var fontPx by mutableIntStateOf(19)
    private var overlay by mutableStateOf(false)
    private var pageInfo by mutableStateOf("")

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH) ?: return finish()
        key = intent.getStringExtra(EXTRA_KEY) ?: path
        val title = intent.getStringExtra(EXTRA_TITLE) ?: ""
        try {
            zip = ZipFile(path)
            spine = parseSpine(zip)
        } catch (_: Exception) {
            spine = emptyList()
        }
        if (spine.isEmpty()) {
            Toast.makeText(this, "Buch konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
            return finish()
        }
        chapter = prefs.getInt("ch_$key", 0).coerceIn(spine.indices)
        pendingFrac = prefs.getFloat("fr_$key", 0f)
        fontPx = prefs.getInt("font", 19)

        web = WebView(this).apply {
            setBackgroundColor(BG)
            isHorizontalScrollBarEnabled = false
            isVerticalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.textZoom = 100
            addJavascriptInterface(Bridge(), "Reader")
            webViewClient = Client()
        }

        setContent {
            Box(Modifier.fillMaxSize().background(MinimalColors.Bg)) {
                AndroidView({ web }, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding())
                if (overlay) {
                    Row(
                        Modifier.fillMaxWidth().background(MinimalColors.Bar).statusBarsPadding(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { finish() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = MinimalColors.TextPrimary)
                        }
                        Text(
                            title, color = MinimalColors.TextPrimary, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                            .background(MinimalColors.Bar).navigationBarsPadding().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(pageInfo, color = MinimalColors.TextSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { setFont(fontPx - 1) }) { Text("A−", color = MinimalColors.TextPrimary, fontSize = 15.sp) }
                        TextButton(onClick = { setFont(fontPx + 1) }) { Text("A+", color = MinimalColors.TextPrimary, fontSize = 19.sp) }
                    }
                }
            }
        }
        load(chapter)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::zip.isInitialized) try { zip.close() } catch (_: Exception) {}
    }

    private fun load(index: Int) {
        chapter = index
        web.loadUrl("https://$HOST/" + Uri.encode(spine[index], "/"))
    }

    private fun setFont(px: Int) {
        fontPx = px.coerceIn(12, 34)
        prefs.edit().putInt("font", fontPx).apply()
        web.evaluateJavascript("R.font($fontPx)", null)
    }

    private inner class Bridge {
        @JavascriptInterface fun ready() = runOnUiThread {
            web.evaluateJavascript("R.init($pendingFrac,$fontPx)", null)
        }

        @JavascriptInterface fun onPage(page: Int, pages: Int) = runOnUiThread {
            val frac = if (pages > 1) page.toFloat() / (pages - 1) else 0f
            prefs.edit().putInt("ch_$key", chapter).putFloat("fr_$key", frac).apply()
            pageInfo = "Kapitel ${chapter + 1}/${spine.size} · Seite ${page + 1}/$pages"
        }

        @JavascriptInterface fun edge(dir: Int) = runOnUiThread {
            val next = chapter + dir
            if (next in spine.indices) {
                pendingFrac = if (dir < 0) -1f else 0f
                load(next)
            } else if (dir > 0) {
                Toast.makeText(this@ReaderActivity, "Ende des Buchs", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface fun toggle() = runOnUiThread { overlay = !overlay }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.host == HOST) {
                val idx = spine.indexOf(request.url.path.orEmpty().removePrefix("/"))
                if (idx >= 0) { pendingFrac = 0f; load(idx) }
            }
            return true // never leave the book
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
            val url = request.url
            if (url.host != HOST) return response("text/plain", ByteArrayInputStream(ByteArray(0)))
            val path = url.path.orEmpty().removePrefix("/")
            when (path) {
                "__reader.css" -> return response("text/css", READER_CSS.byteInputStream())
                "__reader.js" -> return response("application/javascript", READER_JS.byteInputStream())
            }
            val entry = zip.getEntry(path) ?: return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null)
            val ext = path.substringAfterLast('.', "").lowercase()
            val mime = MIME[ext] ?: "application/octet-stream"
            if (ext in setOf("xhtml", "html", "htm", "xml")) {
                val html = zip.getInputStream(entry).use { it.readBytes().toString(Charsets.UTF_8) }
                val injected = HEAD_CLOSE.replaceFirst(html, INJECT + "</head>")
                return response(mime, injected.byteInputStream())
            }
            return response(mime, zip.getInputStream(entry))
        }

        private fun response(mime: String, data: InputStream) = WebResourceResponse(mime, "utf-8", data)
    }

    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_KEY = "key"
        const val EXTRA_TITLE = "title"
        private const val HOST = "book.local"
        private const val BG = 0xFF111113.toInt()
        private val HEAD_CLOSE = Regex("</head>", RegexOption.IGNORE_CASE)
        private const val INJECT =
            "<link rel=\"stylesheet\" href=\"https://$HOST/__reader.css\"/><script src=\"https://$HOST/__reader.js\"></script>"

        private val MIME = mapOf(
            "xhtml" to "application/xhtml+xml", "xml" to "application/xhtml+xml",
            "html" to "text/html", "htm" to "text/html", "css" to "text/css",
            "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png",
            "gif" to "image/gif", "webp" to "image/webp", "svg" to "image/svg+xml",
            "ttf" to "font/ttf", "otf" to "font/otf", "woff" to "font/woff", "woff2" to "font/woff2",
        )

        /** container.xml → OPF → spine hrefs as zip entry paths. */
        fun parseSpine(zip: ZipFile): List<String> {
            val opfPath = xmlTags(zip, "META-INF/container.xml")
                .firstOrNull { it.first == "rootfile" }?.second?.get("full-path") ?: return emptyList()
            val dir = opfPath.substringBeforeLast('/', "")
            val items = HashMap<String, String>()
            val refs = ArrayList<String>()
            for ((tag, attrs) in xmlTags(zip, opfPath)) {
                when (tag) {
                    "item" -> { val id = attrs["id"]; val href = attrs["href"]; if (id != null && href != null) items[id] = href }
                    "itemref" -> attrs["idref"]?.let { refs += it }
                }
            }
            return refs.mapNotNull { items[it] }
                .map { resolve(dir, Uri.decode(it.substringBefore('#'))) }
                .filter { zip.getEntry(it) != null }
                .distinct()
        }

        fun resolve(dir: String, href: String): String {
            val out = ArrayList<String>()
            for (seg in (if (dir.isEmpty()) href else "$dir/$href").split('/')) {
                when (seg) {
                    "", "." -> {}
                    ".." -> if (out.isNotEmpty()) out.removeAt(out.size - 1)
                    else -> out += seg
                }
            }
            return out.joinToString("/")
        }

        private fun xmlTags(zip: ZipFile, path: String): List<Pair<String, Map<String, String>>> {
            val entry = zip.getEntry(path) ?: return emptyList()
            val out = ArrayList<Pair<String, Map<String, String>>>()
            zip.getInputStream(entry).use { input ->
                val p = Xml.newPullParser()
                p.setInput(input, null)
                while (p.next() != XmlPullParser.END_DOCUMENT) {
                    if (p.eventType != XmlPullParser.START_TAG) continue
                    val attrs = (0 until p.attributeCount).associate { p.getAttributeName(it).substringAfter(':') to p.getAttributeValue(it) }
                    out += p.name.substringAfter(':') to attrs
                }
            }
            return out
        }

        private val READER_CSS = """
            html{height:100vh!important;overflow:hidden!important;background:#111113!important}
            body{margin:0!important;height:100vh!important;box-sizing:border-box!important;padding:40px 24px!important;
              width:auto!important;max-width:none!important;column-width:calc(100vw - 48px)!important;column-gap:48px!important;
              column-fill:auto!important;background:transparent!important;color:#DCDCE0!important;
              font-family:Georgia,'Noto Serif',serif;line-height:1.55;text-align:justify;hyphens:auto;-webkit-hyphens:auto;overflow-wrap:break-word}
            *{color:inherit!important;background-color:transparent!important;border-color:#333!important}
            a{color:#A9B8E8!important}
            img,svg,video{max-width:100%!important;max-height:calc(100vh - 80px)!important;height:auto!important;object-fit:contain}
        """.trimIndent()

        private val READER_JS = """
            (function(){
              var page=0,pages=1,W=1;
              function layout(){W=window.innerWidth;pages=Math.max(1,Math.round(document.documentElement.scrollWidth/W));}
              function go(p){page=Math.max(0,Math.min(pages-1,p));window.scrollTo(page*W,0);Reader.onPage(page,pages);}
              function frac(){return pages>1?page/(pages-1):0;}
              window.R={
                init:function(f,fs){document.body.style.fontSize=fs+'px';layout();go(f<0?pages-1:Math.round(f*(pages-1)));},
                font:function(fs){var f=frac();document.body.style.fontSize=fs+'px';layout();go(Math.round(f*(pages-1)));},
                next:function(){if(page>=pages-1)Reader.edge(1);else go(page+1);},
                prev:function(){if(page<=0)Reader.edge(-1);else go(page-1);}
              };
              var sx=0,sy=0;
              document.addEventListener('touchstart',function(e){sx=e.touches[0].clientX;sy=e.touches[0].clientY;},{passive:true});
              document.addEventListener('touchend',function(e){
                var t=e.changedTouches[0],dx=t.clientX-sx,dy=t.clientY-sy;
                if(Math.abs(dx)>50&&Math.abs(dx)>Math.abs(dy)){if(dx<0)R.next();else R.prev();return;}
                if(Math.abs(dx)>10||Math.abs(dy)>10||(e.target.closest&&e.target.closest('a')))return;
                e.preventDefault();
                var x=t.clientX/W;if(x<0.3)R.prev();else if(x>0.7)R.next();else Reader.toggle();
              });
              window.addEventListener('resize',function(){var f=frac();layout();go(Math.round(f*(pages-1)));});
              window.addEventListener('load',function(){Reader.ready();});
            })();
        """.trimIndent()
    }
}
