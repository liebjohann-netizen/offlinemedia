package app.offlinemedia

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * Built-in PDF viewer on Android's own PdfRenderer: continuous vertical pages, pinch zoom,
 * night mode (inverted), remembered page. On Android 15+ a "Text" mode reflows the page text
 * so it reads like an e-book (extracted lazily, page by page).
 * Also reads comics/manhwa (.cbz = zip of images): same vertical list, no gaps, no inversion.
 */
class PdfActivity : ComponentActivity() {
    private lateinit var fd: ParcelFileDescriptor
    private lateinit var renderer: PdfRenderer
    private var zip: ZipFile? = null
    private var images: List<ZipEntry> = emptyList()
    private val comic get() = zip != null
    private val lock = Mutex() // PdfRenderer allows only one open page at a time
    private val prefs by lazy { getSharedPreferences("offlinemedia_reader", MODE_PRIVATE) }
    private val canExtractText = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(ReaderActivity.EXTRA_PATH) ?: return finish()
        val key = intent.getStringExtra(ReaderActivity.EXTRA_KEY) ?: path
        val title = intent.getStringExtra(ReaderActivity.EXTRA_TITLE) ?: ""
        try {
            if (path.endsWith(".cbz", ignoreCase = true)) {
                val z = ZipFile(path).also { zip = it }
                images = comicPages(z)
            } else {
                fd = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(fd)
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Datei konnte nicht geöffnet werden", Toast.LENGTH_SHORT).show()
            return finish()
        }
        val pageCount = if (comic) images.size else renderer.pageCount
        if (pageCount == 0) return finish()
        val start = prefs.getInt("pdf_$key", 0).coerceIn(0, pageCount - 1)
        setContent { PdfScreen(title, key, pageCount, start) }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::renderer.isInitialized) runCatching { renderer.close() }
        if (::fd.isInitialized) runCatching { fd.close() }
        zip?.let { runCatching { it.close() } }
    }

    private suspend fun renderPage(index: Int, widthPx: Int): Pair<Bitmap, Float> = withContext(Dispatchers.IO) {
        zip?.let { z -> return@withContext lock.withLock { decodeComicPage(z, images[index], widthPx) } }
        lock.withLock {
            val page = renderer.openPage(index)
            try {
                val ratio = page.height.toFloat() / page.width
                val bmp = Bitmap.createBitmap(widthPx, (widthPx * ratio).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp to ratio
            } finally {
                page.close()
            }
        }
    }

    private suspend fun pageText(index: Int): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return@withContext ""
        lock.withLock {
            val page = renderer.openPage(index)
            try {
                reflow(page.textContents.joinToString("\n") { it.text })
            } finally {
                page.close()
            }
        }
    }

    @Composable
    private fun PdfScreen(title: String, key: String, pageCount: Int, start: Int) {
        val listState = rememberLazyListState(start)
        val scope = rememberCoroutineScope()
        var scale by remember { mutableFloatStateOf(1f) }
        var offsetX by remember { mutableFloatStateOf(0f) }
        var bars by remember { mutableStateOf(false) }
        var night by remember { mutableStateOf(prefs.getBoolean("pdfNight", true)) }
        var textMode by remember { mutableStateOf(!comic && canExtractText && prefs.getBoolean("pdfText_$key", false)) }
        var dragPage by remember { mutableStateOf<Float?>(null) }
        val ratios = remember { mutableStateMapOf<Int, Float>() }
        val fontSp = prefs.getInt("font", 19)

        LaunchedEffect(Unit) {
            snapshotFlow { listState.firstVisibleItemIndex }.collect { pageIdx ->
                prefs.edit().putInt("pdf_$key", pageIdx).apply()
                val pct = if (pageCount <= 1) 1f else (pageIdx.toFloat() / (pageCount - 1)).coerceIn(0f, 1f)
                BookStore.saveProgress(this@PdfActivity, key, pct)
            }
        }

        val bg = if (night) Color(0xFF111113) else Color(0xFF26262A)
        BoxWithConstraints(Modifier.fillMaxSize().background(bg)) {
            val widthPx = constraints.maxWidth
            val quality = if (scale > 2.4f) 3 else if (scale > 1.5f) 2 else 1

            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(if (textMode || comic) 0.dp else 6.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offsetX }
                    .pointerInput(textMode) {
                        // Two fingers: zoom (consumed before the list sees it). One finger while zoomed: pan sideways.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            do {
                                val ev = awaitPointerEvent(PointerEventPass.Initial)
                                val pressed = ev.changes.count { it.pressed }
                                if (!textMode && pressed >= 2) {
                                    scale = (scale * ev.calculateZoom()).coerceIn(1f, 10f)
                                    val m = (scale - 1f) * size.width / 2f
                                    offsetX = if (scale <= 1.01f) 0f else (offsetX + ev.calculatePan().x * scale).coerceIn(-m, m)
                                    ev.changes.forEach { it.consume() }
                                } else if (scale > 1f && pressed == 1) {
                                    val m = (scale - 1f) * size.width / 2f
                                    offsetX = (offsetX + ev.calculatePan().x * scale).coerceIn(-m, m)
                                }
                            } while (ev.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(textMode) {
                        detectTapGestures(
                            onTap = { bars = !bars },
                            onDoubleTap = {
                                if (!textMode) {
                                    scale = if (scale > 1.1f) 1f else 2f
                                    offsetX = 0f
                                }
                            }
                        )
                    }
            ) {
                items(pageCount) { i ->
                    if (textMode) TextPage(i, night, fontSp) else ImagePage(i, widthPx * quality, ratios, night)
                }
            }

            val current = (dragPage?.let { (it * (pageCount - 1)).toInt() } ?: listState.firstVisibleItemIndex) + 1
            if (bars) {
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
                    if (canExtractText && !comic) {
                        TextButton(onClick = {
                            textMode = !textMode
                            scale = 1f; offsetX = 0f
                            prefs.edit().putBoolean("pdfText_$key", textMode).apply()
                        }) {
                            Text(if (textMode) "Seiten" else "Text", color = MinimalColors.TextPrimary, fontSize = 15.sp)
                        }
                    }
                    IconButton(onClick = { night = !night; prefs.edit().putBoolean("pdfNight", night).apply() }) {
                        Icon(
                            if (night) Icons.Filled.DarkMode else Icons.Outlined.DarkMode,
                            "Nachtmodus", tint = MinimalColors.TextPrimary
                        )
                    }
                }
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(MinimalColors.Bar)
                        .navigationBarsPadding().padding(horizontal = 20.dp, vertical = 6.dp)
                ) {
                    ThinSeekBar(
                        fraction = dragPage ?: (listState.firstVisibleItemIndex.toFloat() / (pageCount - 1).coerceAtLeast(1)),
                        scrubbing = dragPage != null,
                        onScrub = { dragPage = it },
                        onScrubEnd = {
                            dragPage?.let { f -> scope.launch { listState.scrollToItem((f * (pageCount - 1)).toInt()) } }
                            dragPage = null
                        },
                        color = MinimalColors.TextPrimary,
                    )
                    Text(
                        "Seite $current von $pageCount", color = MinimalColors.TextSecondary, fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            } else {
                Box(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(50)).background(Color(0x99000000))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("$current / $pageCount", color = Color(0xCCFFFFFF), fontSize = 11.sp) }
            }
        }
    }

    @Composable
    private fun ImagePage(index: Int, widthPx: Int, ratios: MutableMap<Int, Float>, night: Boolean) {
        var bmp by remember(index, widthPx) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(index, widthPx) {
            val (b, r) = renderPage(index, widthPx)
            ratios[index] = r
            bmp = b.asImageBitmap()
        }
        val ratio = ratios[index] ?: ratios.values.firstOrNull() ?: 1.414f
        Box(Modifier.fillMaxWidth().aspectRatio(1f / ratio).background(if (night || comic) Color(0xFF1A1A1D) else Color.White)) {
            bmp?.let {
                Image(
                    it, contentDescription = null, contentScale = ContentScale.FillWidth,
                    colorFilter = if (night && !comic) INVERT else null, modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    @Composable
    private fun TextPage(index: Int, night: Boolean, fontSp: Int) {
        var text by remember(index) { mutableStateOf<String?>(null) }
        LaunchedEffect(index) { text = pageText(index) }
        val fg = if (night) Color(0xFFDCDCE0) else Color(0xFFE8E8EC)
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
            val t = text
            when {
                t == null -> Text(" ", fontSize = fontSp.sp)
                t.isBlank() -> Text(
                    "Seite ${index + 1}: kein Text (Bild oder gescannte Seite)",
                    color = MinimalColors.TextMuted, fontSize = 12.sp
                )
                else -> Text(t, color = fg, fontSize = fontSp.sp, lineHeight = (fontSp * 1.6f).sp, fontFamily = FontFamily.Serif)
            }
            Text(
                "— ${index + 1} —", color = MinimalColors.TextMuted, fontSize = 11.sp, fontWeight = FontWeight.Light,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
            )
        }
    }

    companion object {
        /** Soft inversion: white page → near-black, black text → light grey. */
        private val INVERT = ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -0.86f, 0f, 0f, 0f, 237f,
                    0f, -0.86f, 0f, 0f, 237f,
                    0f, 0f, -0.86f, 0f, 237f,
                    0f, 0f, 0f, 1f, 0f,
                )
            )
        )

        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "avif")

        /** Image entries of a .cbz in reading order (natural sort: 2.jpg before 10.jpg). */
        fun comicPages(zip: ZipFile): List<ZipEntry> = zip.entries().toList()
            .filter { !it.isDirectory && it.name.substringAfterLast('.').lowercase() in IMAGE_EXTS && !it.name.contains("__MACOSX") }
            .sortedBy { e -> e.name.lowercase().replace(Regex("\\d+")) { it.value.padStart(10, '0') } }

        /** Decodes one comic page, downsampled to about [widthPx] (never upscaled; FillWidth scales it). */
        fun decodeComicPage(zip: ZipFile, entry: ZipEntry, widthPx: Int): Pair<Bitmap, Float> {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= widthPx) sample *= 2
            // ponytail: RGB_565 halves memory for very tall webtoon strips; switch to ARGB_8888 if banding shows
            val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.RGB_565 }
            val bmp = zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, opts) }
                ?: Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565)
            return bmp to bmp.height.toFloat() / bmp.width.coerceAtLeast(1)
        }

        /** Turns PDF line-by-line text into flowing paragraphs (joins wrapped lines, removes hyphenation). */
        fun reflow(raw: String): String {
            val lines = raw.replace("\r", "").lines().map { it.trim() }
            val maxLen = lines.maxOfOrNull { it.length } ?: 0
            val sb = StringBuilder()
            for (line in lines) {
                if (line.isEmpty()) {
                    if (sb.isNotEmpty() && !sb.endsWith("\n\n")) sb.append("\n\n")
                    continue
                }
                if (sb.isNotEmpty() && !sb.endsWith("\n")) {
                    if (sb.endsWith("-") && sb.length > 1 && sb[sb.length - 2].isLetter()) sb.setLength(sb.length - 1) else sb.append(' ')
                }
                sb.append(line)
                // short line ending a sentence → paragraph end
                if (line.length < maxLen * 0.6 && line.last() in ".!?:\"“”»«") sb.append("\n\n")
            }
            return sb.toString().trim()
        }
    }
}
