package app.offlinemedia

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.util.Xml
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipFile

/**
 * Built-in EPUB reader: spine chapters are served straight out of the zip into a WebView
 * and paginated with CSS columns. Typography/theme are CSS variables set from Kotlin.
 * All network access is blocked.
 */
class ReaderActivity : ComponentActivity() {
    private class Theme(val name: String, val bg: Long, val fg: Long, val link: String, val light: Boolean)
    private class TocEntry(val title: String, val path: String, val anchor: String?, val depth: Int)
    private enum class Panel { NONE, SETTINGS, TOC }

    private lateinit var zip: ZipFile
    private lateinit var spine: List<String>
    private var toc: List<TocEntry> = emptyList()
    private lateinit var cumSize: LongArray // cumSize[i] = bytes before chapter i; last = total
    private lateinit var web: WebView
    private lateinit var key: String
    private var chapter = 0
    private var pendingFrac = 0f // -1 = last page of the chapter
    private var pendingAnchor: String? = null
    private val prefs by lazy { getSharedPreferences("offlinemedia_reader", MODE_PRIVATE) }

    // Settings (persisted)
    private var fontPx by mutableIntStateOf(19)
    private var fontIdx by mutableIntStateOf(0)
    private var lineIdx by mutableIntStateOf(1)
    private var marginIdx by mutableIntStateOf(1)
    private var justify by mutableStateOf(false)
    private var themeIdx by mutableIntStateOf(0)
    private var brightness by mutableFloatStateOf(-1f) // -1 = system
    private var allowItalic by mutableStateOf(false)
    private var keepOn by mutableStateOf(true)
    private var volumeKeys by mutableStateOf(true)

    // UI state
    private var overlay by mutableStateOf(false)
    private var panel by mutableStateOf(Panel.NONE)
    private var pageInfo by mutableStateOf("")
    private var bookPct by mutableFloatStateOf(0f)
    private var currentFrac = 0f

    private val theme get() = THEMES[themeIdx]

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(EXTRA_PATH) ?: return finish()
        key = intent.getStringExtra(EXTRA_KEY) ?: path
        val title = intent.getStringExtra(EXTRA_TITLE) ?: ""
        try {
            zip = ZipFile(path)
            val book = parseBook(zip)
            spine = book.first
            toc = book.second
        } catch (_: Exception) {
            spine = emptyList()
        }
        if (spine.isEmpty()) {
            Toast.makeText(this, "Buch konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
            return finish()
        }
        cumSize = LongArray(spine.size + 1)
        spine.forEachIndexed { i, p -> cumSize[i + 1] = cumSize[i] + (zip.getEntry(p)?.size ?: 0L).coerceAtLeast(1L) }
        chapter = prefs.getInt("ch_$key", 0).coerceIn(spine.indices)
        pendingFrac = prefs.getFloat("fr_$key", 0f)
        loadSettings()

        web = WebView(this).apply {
            // MATCH_PARENT, not Compose's default wrap_content: otherwise CSS vh resolves to 0 and pagination collapses
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            isHorizontalScrollBarEnabled = false
            isVerticalScrollBarEnabled = false
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.textZoom = 100
            settings.useWideViewPort = false
            settings.loadWithOverviewMode = false
            addJavascriptInterface(Bridge(), "Reader")
            webViewClient = Client()
        }
        applyWindow()

        setContent {
            val t = theme
            BackHandler(enabled = panel != Panel.NONE) { panel = Panel.NONE }
            LaunchedEffect(overlay, panel, themeIdx) {
                applyWindow()
                web.evaluateJavascript("window.R&&R.setLocked(${panel != Panel.NONE})", null)
            }
            Box(Modifier.fillMaxSize().background(Color(t.bg))) {
                AndroidView({ web }, Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding())
                if (overlay) {
                    TopBar(title)
                    BottomBar(Modifier.align(Alignment.BottomCenter))
                }
                if (panel == Panel.SETTINGS) {
                    Box(
                        Modifier.fillMaxSize()
                            .background(Color(0x66000000))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { panel = Panel.NONE }
                    )
                    SettingsPanel(Modifier.align(Alignment.BottomCenter))
                }
                if (panel == Panel.TOC) TocPanel()
            }
        }
        load(chapter)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::zip.isInitialized) try { zip.close() } catch (_: Exception) {}
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (volumeKeys && ::web.isInitialized && panel == Panel.NONE) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> { web.evaluateJavascript("R.next()", null); return true }
                KeyEvent.KEYCODE_VOLUME_UP -> { web.evaluateJavascript("R.prev()", null); return true }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (volumeKeys && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) return true
        return super.onKeyUp(keyCode, event)
    }

    // ---------- navigation ----------

    private fun load(index: Int) {
        chapter = index
        web.loadUrl("https://$HOST/" + Uri.encode(spine[index], "/"))
    }

    private fun open(path: String, anchor: String?) {
        val idx = spine.indexOf(path)
        if (idx < 0) return
        if (idx == chapter && anchor != null) {
            web.evaluateJavascript("R.jump(${JSONObject.quote(anchor)})", null)
        } else {
            pendingFrac = 0f
            pendingAnchor = anchor
            load(idx)
        }
    }

    /** Jump to a whole-book position (0..1), weighted by chapter byte size. */
    private fun seekBook(pct: Float) {
        val target = (pct * cumSize.last()).toLong()
        val idx = (0 until spine.size).firstOrNull { target < cumSize[it + 1] } ?: (spine.size - 1)
        val frac = ((target - cumSize[idx]).toFloat() / (cumSize[idx + 1] - cumSize[idx])).coerceIn(0f, 1f)
        if (idx == chapter) web.evaluateJavascript("R.seek($frac)", null)
        else { pendingFrac = frac; pendingAnchor = null; load(idx) }
    }

    // ---------- settings ----------

    private fun loadSettings() {
        fontPx = prefs.getInt("font", 19)
        fontIdx = prefs.getInt("fontFamily", 0).coerceIn(FONTS.indices)
        lineIdx = prefs.getInt("lineHeight", 1).coerceIn(LINE_HEIGHTS.indices)
        marginIdx = prefs.getInt("margin", 1).coerceIn(MARGINS.indices)
        justify = prefs.getBoolean("justify", false)
        themeIdx = prefs.getInt("theme", 0).coerceIn(THEMES.indices)
        brightness = prefs.getFloat("brightness", -1f)
        allowItalic = prefs.getBoolean("allowItalic", false)
        keepOn = prefs.getBoolean("keepOn", true)
        volumeKeys = prefs.getBoolean("volumeKeys", true)
    }

    private fun saveAndApply() {
        prefs.edit()
            .putInt("font", fontPx).putInt("fontFamily", fontIdx).putInt("lineHeight", lineIdx)
            .putInt("margin", marginIdx).putBoolean("justify", justify).putInt("theme", themeIdx)
            .putFloat("brightness", brightness).putBoolean("allowItalic", allowItalic)
            .putBoolean("keepOn", keepOn).putBoolean("volumeKeys", volumeKeys)
            .apply()
        applyWindow()
        web.evaluateJavascript("R.style(${styleJson()})", null)
    }

    private fun applyWindow() {
        web.setBackgroundColor(theme.bg.toInt())
        window.attributes = window.attributes.apply {
            screenBrightness = if (brightness < 0f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE else brightness.coerceIn(0.02f, 1f)
        }
        if (keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            // dark bars are shown over the page while the menu is open
            isAppearanceLightStatusBars = theme.light && !overlay && panel == Panel.NONE
            isAppearanceLightNavigationBars = theme.light && !overlay && panel == Panel.NONE
        }
    }

    private fun styleJson(): String = JSONObject().apply {
        put("bg", hex(theme.bg)); put("fg", hex(theme.fg)); put("link", theme.link)
        put("fs", "${fontPx}px"); put("lh", LINE_HEIGHTS[lineIdx].second.toString())
        put("m", "${MARGINS[marginIdx].second}px"); put("font", FONTS[fontIdx].second)
        put("align", if (justify) "justify" else "left")
        put("italic", allowItalic)
    }.toString()

    // ---------- JS bridge ----------

    private inner class Bridge {
        @JavascriptInterface fun ready() = runOnUiThread {
            val anchor = pendingAnchor?.let { JSONObject.quote(it) } ?: "null"
            pendingAnchor = null
            web.evaluateJavascript("R.init($pendingFrac,$anchor,${styleJson()});R.setLocked(${panel != Panel.NONE})", null)
        }

        @JavascriptInterface fun onPage(page: Int, pages: Int) = runOnUiThread {
            currentFrac = if (pages > 1) page.toFloat() / (pages - 1) else 0f
            prefs.edit().putInt("ch_$key", chapter).putFloat("fr_$key", currentFrac).apply()
            pageInfo = "Seite ${page + 1} von $pages · Kapitel ${chapter + 1}/${spine.size}"
            val size = cumSize[chapter + 1] - cumSize[chapter]
            bookPct = ((cumSize[chapter] + currentFrac * size) / cumSize.last()).coerceIn(0f, 1f)
            BookStore.saveProgress(this@ReaderActivity, key, bookPct)
        }

        @JavascriptInterface fun edge(dir: Int) = runOnUiThread {
            if (panel != Panel.NONE) return@runOnUiThread
            val next = chapter + dir
            if (next in spine.indices) {
                pendingFrac = if (dir < 0) -1f else 0f
                load(next)
            } else if (dir > 0) {
                Toast.makeText(this@ReaderActivity, "Ende des Buchs", Toast.LENGTH_SHORT).show()
            }
        }

        @JavascriptInterface fun toggle() = runOnUiThread {
            if (panel != Panel.NONE) panel = Panel.NONE else overlay = !overlay
        }
    }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            if (request.url.host == HOST) open(request.url.path.orEmpty().removePrefix("/"), request.url.fragment)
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
            if (path.startsWith("__fonts/")) {
                val fontName = path.removePrefix("__fonts/")
                val fontMime = if (fontName.endsWith(".otf")) "font/otf" else "font/ttf"
                return runCatching { response(fontMime, assets.open("fonts/$fontName")) }
                    .getOrElse { WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null, null) }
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

    // ---------- UI ----------

    @Composable
    private fun TopBar(title: String) {
        Row(
            Modifier.fillMaxWidth().background(MinimalColors.Bar).statusBarsPadding().padding(end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { finish() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = MinimalColors.TextPrimary)
            }
            Text(
                title, color = MinimalColors.TextPrimary, fontSize = 15.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { panel = if (panel == Panel.TOC) Panel.NONE else Panel.TOC }) {
                Icon(Icons.AutoMirrored.Filled.List, "Inhalt", tint = MinimalColors.TextPrimary)
            }
            TextButton(onClick = { panel = if (panel == Panel.SETTINGS) Panel.NONE else Panel.SETTINGS }) {
                Text("Aa", color = MinimalColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Medium)
            }
        }
    }

    @Composable
    private fun BottomBar(modifier: Modifier) {
        var dragging by remember { mutableStateOf<Float?>(null) }
        Column(
            modifier.fillMaxWidth().background(MinimalColors.Bar).navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp)
        ) {
            ThinSeekBar(
                fraction = dragging ?: bookPct,
                scrubbing = dragging != null,
                onScrub = { dragging = it },
                onScrubEnd = { dragging?.let { seekBook(it) }; dragging = null },
                color = MinimalColors.TextPrimary,
            )
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                Text(pageInfo, color = MinimalColors.TextSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("${((dragging ?: bookPct) * 100).toInt()} %", color = MinimalColors.TextSecondary, fontSize = 12.sp)
            }
        }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun SettingsPanel(modifier: Modifier) {
        Column(
            modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                .background(MinimalColors.Surface)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Section("Farbschema") {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    THEMES.forEachIndexed { i, th ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.size(44.dp).clip(CircleShape).background(Color(th.bg))
                                    .border(if (i == themeIdx) 2.dp else 1.dp, if (i == themeIdx) MinimalColors.TextPrimary else MinimalColors.Hairline, CircleShape)
                                    .clickable { themeIdx = i; saveAndApply() },
                                contentAlignment = Alignment.Center
                            ) { Text("Aa", color = Color(th.fg), fontSize = 14.sp, fontFamily = FontFamily.Serif) }
                            Text(th.name, color = MinimalColors.TextSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
            Section("Schriftgröße") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("A−", false) { fontPx = (fontPx - 1).coerceAtLeast(12); saveAndApply() }
                    Text("$fontPx", color = MinimalColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 8.dp))
                    Pill("A+", false) { fontPx = (fontPx + 1).coerceAtMost(36); saveAndApply() }
                }
            }
            Section("Schrift") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FONTS.forEachIndexed { i, f -> Pill(f.first, i == fontIdx) { fontIdx = i; saveAndApply() } }
                }
            }
            Section("Zeilenabstand") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LINE_HEIGHTS.forEachIndexed { i, l -> Pill(l.first, i == lineIdx) { lineIdx = i; saveAndApply() } }
                }
            }
            Section("Ränder") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MARGINS.forEachIndexed { i, m -> Pill(m.first, i == marginIdx) { marginIdx = i; saveAndApply() } }
                }
            }
            Section("Ausrichtung") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Linksbündig", !justify) { justify = false; saveAndApply() }
                    Pill("Blocksatz", justify) { justify = true; saveAndApply() }
                }
            }
            Section("Helligkeit") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    var bDrag by remember { mutableStateOf(false) }
                    Box(Modifier.weight(1f)) {
                        ThinSeekBar(
                            fraction = if (brightness < 0f) 0.5f else brightness,
                            scrubbing = bDrag,
                            onScrub = { bDrag = true; brightness = it; applyWindow() },
                            onScrubEnd = { bDrag = false; saveAndApply() },
                            color = MinimalColors.TextPrimary,
                        )
                    }
                    Spacer(Modifier.size(12.dp))
                    Pill("System", brightness < 0f) { brightness = -1f; saveAndApply() }
                }
            }
            Toggle("Kursivschrift", allowItalic) { allowItalic = it; saveAndApply() }
            Toggle("Bildschirm anlassen", keepOn) { keepOn = it; saveAndApply() }
            Toggle("Mit Lautstärketasten blättern", volumeKeys) { volumeKeys = it; saveAndApply() }
        }
    }

    @Composable
    private fun TocPanel() {
        val entries = toc.ifEmpty { spine.mapIndexed { i, p -> TocEntry("Abschnitt ${i + 1}", p, null, 0) } }
        val current = entries.indexOfLast { spine.indexOf(it.path) in 0..chapter }.coerceAtLeast(0)
        Column(
            Modifier.fillMaxSize().background(MinimalColors.Bg).statusBarsPadding().navigationBarsPadding()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { panel = Panel.NONE }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = MinimalColors.TextPrimary)
                }
                Text("Inhalt", color = MinimalColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            }
            LazyColumn(state = rememberLazyListState((current - 3).coerceAtLeast(0)), modifier = Modifier.fillMaxHeight()) {
                itemsIndexed(entries) { i, e ->
                    Text(
                        e.title,
                        color = if (i == current) MinimalColors.TextPrimary else MinimalColors.TextSecondary,
                        fontWeight = if (i == current) FontWeight.Medium else FontWeight.Normal,
                        fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                            .clickable { panel = Panel.NONE; overlay = false; open(e.path, e.anchor) }
                            .padding(start = (20 + 16 * e.depth.coerceAtMost(3)).dp, end = 20.dp, top = 13.dp, bottom = 13.dp)
                    )
                }
            }
        }
    }

    @Composable
    private fun Section(label: String, content: @Composable () -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, color = MinimalColors.TextMuted, fontSize = 12.sp)
            content()
        }
    }

    @Composable
    private fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
        Box(
            Modifier.clip(RoundedCornerShape(50))
                .background(if (selected) MinimalColors.PillActiveBg else MinimalColors.SurfaceElevated)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 9.dp)
        ) {
            Text(label, color = if (selected) MinimalColors.PillActiveFg else MinimalColors.TextPrimary, fontSize = 14.sp)
        }
    }

    @Composable
    private fun Toggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = MinimalColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = checked, onCheckedChange = onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MinimalColors.PillActiveFg, checkedTrackColor = MinimalColors.PillActiveBg,
                    uncheckedThumbColor = MinimalColors.TextSecondary, uncheckedTrackColor = MinimalColors.SurfaceElevated,
                    uncheckedBorderColor = MinimalColors.Hairline,
                )
            )
        }
    }

    companion object {
        const val EXTRA_PATH = "path"
        const val EXTRA_KEY = "key"
        const val EXTRA_TITLE = "title"
        private const val HOST = "book.local"
        private val HEAD_CLOSE = Regex("</head>", RegexOption.IGNORE_CASE)
        private const val INJECT =
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no\"/><link rel=\"stylesheet\" href=\"https://$HOST/__reader.css\"/><script src=\"https://$HOST/__reader.js\"></script>"

        private val THEMES = listOf(
            Theme("Dunkel", 0xFF111113, 0xFFDCDCE0, "#A9B8E8", false),
            Theme("Schwarz", 0xFF000000, 0xFFC4C4C8, "#9DB0E0", false),
            Theme("Sepia", 0xFFF3EAD7, 0xFF4A3B2A, "#7A4B1E", true),
            Theme("Hell", 0xFFFAFAF7, 0xFF1C1C1E, "#2B5BB5", true),
        )
        private val FONTS = listOf(
            "Serif" to "'Noto Serif', Georgia, serif",
            "Sans" to "Roboto, 'Noto Sans', sans-serif",
            "Palatino" to "'ReaderPalatino', Georgia, serif",
            "Inter" to "'ReaderInter', sans-serif",
        )
        private val LINE_HEIGHTS = listOf("Eng" to 1.4, "Normal" to 1.6, "Weit" to 1.85)
        private val MARGINS = listOf("Schmal" to 14, "Normal" to 24, "Breit" to 40)

        private fun hex(c: Long) = String.format("#%06X", c and 0xFFFFFF)

        private val MIME = mapOf(
            "xhtml" to "application/xhtml+xml", "xml" to "application/xhtml+xml",
            "html" to "text/html", "htm" to "text/html", "css" to "text/css",
            "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png",
            "gif" to "image/gif", "webp" to "image/webp", "svg" to "image/svg+xml",
            "ttf" to "font/ttf", "otf" to "font/otf", "woff" to "font/woff", "woff2" to "font/woff2",
        )

        /** container.xml → OPF → (spine paths, table of contents from NCX or EPUB3 nav). */
        private fun parseBook(zip: ZipFile): Pair<List<String>, List<TocEntry>> {
            val opfPath = xmlTags(zip, "META-INF/container.xml")
                .firstOrNull { it.first == "rootfile" }?.second?.get("full-path") ?: return emptyList<String>() to emptyList()
            val dir = opfPath.substringBeforeLast('/', "")
            val items = HashMap<String, String>()
            val refs = ArrayList<String>()
            var ncx: String? = null
            var nav: String? = null
            for ((tag, attrs) in xmlTags(zip, opfPath)) {
                when (tag) {
                    "item" -> {
                        val id = attrs["id"]; val href = attrs["href"] ?: continue
                        if (id != null) items[id] = href
                        if (attrs["media-type"] == "application/x-dtbncx+xml") ncx = href
                        if (attrs["properties"]?.split(' ')?.contains("nav") == true) nav = href
                    }
                    "itemref" -> attrs["idref"]?.let { refs += it }
                }
            }
            val spine = refs.mapNotNull { items[it] }
                .map { resolve(dir, Uri.decode(it.substringBefore('#'))) }
                .filter { zip.getEntry(it) != null }
                .distinct()
            val toc = runCatching {
                ncx?.let { parseNcx(zip, resolve(dir, Uri.decode(it))) }
                    ?: nav?.let { parseNav(zip, resolve(dir, Uri.decode(it))) }
            }.getOrNull().orEmpty().filter { it.path in spine }
            return spine to toc
        }

        private fun tocEntry(baseFile: String, href: String, title: String, depth: Int): TocEntry {
            val target = resolve(baseFile.substringBeforeLast('/', ""), Uri.decode(href.substringBefore('#')))
            return TocEntry(title.trim().replace(Regex("\\s+"), " "), target, href.substringAfter('#', "").ifEmpty { null }, depth)
        }

        private fun parseNcx(zip: ZipFile, path: String): List<TocEntry> {
            val out = ArrayList<TocEntry>()
            var depth = -1
            var label = StringBuilder()
            var inText = false
            pull(zip, path) { p, event ->
                val name = p.name?.substringAfter(':')
                when (event) {
                    XmlPullParser.START_TAG -> when (name) {
                        "navPoint" -> { depth++; label = StringBuilder() }
                        "text" -> inText = true
                        "content" -> if (depth >= 0) p.getAttributeValue(null, "src")?.let { out += tocEntry(path, it, label.toString(), depth) } // skips pageList/navList
                    }
                    XmlPullParser.END_TAG -> when (name) {
                        "navPoint" -> depth--
                        "text" -> inText = false
                    }
                    XmlPullParser.TEXT -> if (inText && depth >= 0) label.append(p.text)
                }
            }
            return out
        }

        private fun parseNav(zip: ZipFile, path: String): List<TocEntry> {
            val out = ArrayList<TocEntry>()
            var depth = -1
            var href: String? = null
            val label = StringBuilder()
            pull(zip, path) { p, event ->
                val name = p.name?.substringAfter(':')
                when (event) {
                    XmlPullParser.START_TAG -> when (name) {
                        "ol" -> depth++
                        "a" -> { href = p.getAttributeValue(null, "href"); label.setLength(0) }
                    }
                    XmlPullParser.END_TAG -> when (name) {
                        "ol" -> depth--
                        "a" -> { href?.let { out += tocEntry(path, it, label.toString(), depth.coerceAtLeast(0)) }; href = null }
                    }
                    XmlPullParser.TEXT -> if (href != null) label.append(p.text)
                }
            }
            return out
        }

        private fun pull(zip: ZipFile, path: String, onEvent: (XmlPullParser, Int) -> Unit) {
            val entry = zip.getEntry(path) ?: return
            zip.getInputStream(entry).use { input ->
                val p = Xml.newPullParser()
                p.setFeature(Xml.FEATURE_RELAXED, true)
                p.setInput(input, null)
                var e = p.eventType
                while (e != XmlPullParser.END_DOCUMENT) {
                    onEvent(p, e)
                    e = p.next()
                }
            }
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
            val out = ArrayList<Pair<String, Map<String, String>>>()
            pull(zip, path) { p, e ->
                if (e == XmlPullParser.START_TAG) {
                    val attrs = (0 until p.attributeCount).associate { p.getAttributeName(it).substringAfter(':') to p.getAttributeValue(it) }
                    out += p.name.substringAfter(':') to attrs
                }
            }
            return out
        }

        private val READER_CSS = """
            @font-face{font-family:'ReaderPalatino';src:url('https://$HOST/__fonts/P052-Roman.otf') format('opentype');font-weight:400;font-style:normal}
            @font-face{font-family:'ReaderPalatino';src:url('https://$HOST/__fonts/P052-Bold.otf') format('opentype');font-weight:700;font-style:normal}
            @font-face{font-family:'ReaderPalatino';src:url('https://$HOST/__fonts/P052-Italic.otf') format('opentype');font-weight:400;font-style:italic}
            @font-face{font-family:'ReaderPalatino';src:url('https://$HOST/__fonts/P052-BoldItalic.otf') format('opentype');font-weight:700;font-style:italic}
            @font-face{font-family:'ReaderInter';src:url('https://$HOST/__fonts/Inter-Regular.ttf') format('truetype');font-weight:400;font-style:normal}
            @font-face{font-family:'ReaderInter';src:url('https://$HOST/__fonts/Inter-Bold.ttf') format('truetype');font-weight:700;font-style:normal}
            @font-face{font-family:'ReaderInter';src:url('https://$HOST/__fonts/Inter-Italic.ttf') format('truetype');font-weight:400;font-style:italic}
            @font-face{font-family:'ReaderInter';src:url('https://$HOST/__fonts/Inter-BoldItalic.ttf') format('truetype');font-weight:700;font-style:italic}
            html{height:100vh!important;overflow:hidden!important;background:var(--bg,#111113)!important}
            html.no-italic,html.no-italic *{font-style:normal!important}
            body{margin:0!important;height:100vh!important;box-sizing:border-box!important;padding:36px var(--m,24px)!important;
              width:auto!important;max-width:none!important;column-width:calc(100vw - 2*var(--m,24px))!important;
              column-gap:calc(2*var(--m,24px))!important;column-fill:auto!important;background:transparent!important;
              color:var(--fg,#DCDCE0)!important;font-family:var(--font,serif)!important;font-size:var(--fs,19px)!important;
              line-height:var(--lh,1.6)!important;overflow-wrap:break-word}
            body *{max-width:100%!important;box-sizing:border-box}
            img,svg,figure,table{break-inside:avoid}
            body *{color:inherit!important;background-color:transparent!important;border-color:rgba(128,128,128,.35)!important}
            body *:not(pre):not(code):not(tt):not(kbd){font-family:inherit!important}
            p,li,dd,blockquote,div{line-height:inherit!important}
            p,li,dd,blockquote{text-align:var(--align,left)!important;-webkit-hyphens:auto;hyphens:auto}
            a{color:var(--link,#A9B8E8)!important}
            img,video{max-width:100%!important;max-height:calc(100vh - 80px)!important;height:auto!important;object-fit:contain}
            svg{max-width:100%!important;max-height:calc(100vh - 80px)!important}
        """.trimIndent()

        private val READER_JS = """
            (function(){
              var page=0,pages=1,W=1,locked=false;
              function layout(){W=window.innerWidth;pages=Math.max(1,Math.round(document.documentElement.scrollWidth/W));}
              function go(p){page=Math.max(0,Math.min(pages-1,p));window.scrollTo(page*W,0);Reader.onPage(page,pages);}
              function frac(){return pages>1?page/(pages-1):0;}
              function css(s){
                var r=document.documentElement;
                for(var k in s){
                  if(k==='italic') r.classList.toggle('no-italic',!s[k]);
                  else r.style.setProperty('--'+k,s[k]);
                }
              }
              function anchorPage(id){var el=id&&document.getElementById(id);if(!el)return -1;
                return Math.floor((el.getBoundingClientRect().left+window.scrollX+1)/W);}
              window.R={
                init:function(f,id,s){css(s);layout();var a=anchorPage(id);go(a>=0?a:(f<0?pages-1:Math.round(f*(pages-1))));},
                style:function(s){var f=frac();css(s);layout();go(Math.round(f*(pages-1)));},
                seek:function(f){go(Math.round(f*(pages-1)));},
                jump:function(id){var a=anchorPage(id);if(a>=0)go(a);},
                next:function(){if(locked)return;if(page>=pages-1)Reader.edge(1);else go(page+1);},
                prev:function(){if(locked)return;if(page<=0)Reader.edge(-1);else go(page-1);},
                setLocked:function(v){locked=!!v;}
              };
              var sx=0,sy=0;
              document.addEventListener('touchstart',function(e){if(locked)return;sx=e.touches[0].clientX;sy=e.touches[0].clientY;},{passive:true});
              document.addEventListener('touchend',function(e){
                if(locked)return;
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
