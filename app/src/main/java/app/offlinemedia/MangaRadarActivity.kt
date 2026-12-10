package app.offlinemedia

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Manga-Radar: follows series via the public MangaUpdates database (newest chapter number only, no
 * content) and reads them in a built-in browser that blocks ads/pop-ups and remembers the last page
 * per series, so "Weiter" continues where you left off and the read chapter is tracked from the URL.
 */
class MangaRadarActivity : ComponentActivity() {

    data class Series(
        val id: Long,
        val title: String,
        val cover: String,
        val latest: Double? = null,
        val read: Double? = null,
        val lastUrl: String? = null,
        val checkedAt: Long = 0L,
        val seen: Double? = null, // newest release number when the series was last opened
        val release: String? = null, // "Kap. 235 · LINE Webtoon · 24.02.2025"
        val groupId: Long? = null, // who published the newest release (MangaUpdates group)
        val groupName: String? = null,
    ) {
        // Not "latest > read": reader sites and MangaUpdates often number differently (e.g. per season).
        val hasNew get() = latest != null && latest != seen
    }

    private val prefs by lazy { getSharedPreferences("manga_radar", MODE_PRIVATE) }
    private val series = mutableStateListOf<Series>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        series.addAll(load())
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = MinimalColors.TextPrimary, onPrimary = MinimalColors.PillActiveFg,
                    background = MinimalColors.Bg, onBackground = MinimalColors.TextPrimary,
                    surface = MinimalColors.SurfaceElevated, onSurface = MinimalColors.TextPrimary,
                    onSurfaceVariant = MinimalColors.TextSecondary,
                )
            ) { RadarScreen() }
        }
    }

    // ---- storage ----------------------------------------------------------------------------
    private fun load(): List<Series> = runCatching {
        val arr = JSONArray(prefs.getString("series", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Series(
                id = o.getLong("id"), title = o.optString("title"), cover = o.optString("cover"),
                latest = o.optDouble("latest").takeUnless { it.isNaN() },
                read = o.optDouble("read").takeUnless { it.isNaN() },
                lastUrl = o.optString("lastUrl").ifBlank { null },
                checkedAt = o.optLong("checkedAt"),
                seen = o.optDouble("seen").takeUnless { it.isNaN() },
                release = o.optString("release").ifBlank { null },
                groupId = o.optLong("groupId").takeIf { it != 0L },
                groupName = o.optString("groupName").ifBlank { null },
            )
        }
    }.getOrDefault(emptyList())

    private fun save() {
        val arr = JSONArray()
        series.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id); put("title", s.title); put("cover", s.cover)
                s.latest?.let { put("latest", it) }; s.read?.let { put("read", it) }
                s.lastUrl?.let { put("lastUrl", it) }; put("checkedAt", s.checkedAt)
                s.seen?.let { put("seen", it) }
                s.release?.let { put("release", it) }; s.groupId?.let { put("groupId", it) }; s.groupName?.let { put("groupName", it) }
            })
        }
        prefs.edit().putString("series", arr.toString()).apply()
    }

    private fun update(id: Long, f: (Series) -> Series) {
        val i = series.indexOfFirst { it.id == id }
        if (i >= 0) { series[i] = f(series[i]); save() }
    }

    // ---- MangaUpdates -----------------------------------------------------------------------
    private fun http(url: String, body: String? = null): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 15_000
        c.setRequestProperty("Accept", "application/json")
        if (body != null) {
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        return c.inputStream.use { JSONObject(it.bufferedReader().readText()) }
    }

    private suspend fun searchSeries(q: String): List<Series> = withContext(Dispatchers.IO) {
        val res = http(API + "/series/search", JSONObject().put("search", q).put("perpage", 25).toString())
        val arr = res.optJSONArray("results") ?: JSONArray()
        (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i).getJSONObject("record")
            val year = r.optString("year").takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
            val type = r.optString("type").takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""
            Series(
                id = r.getLong("series_id"),
                title = r.optString("title") + year + type,
                cover = r.optJSONObject("image")?.optJSONObject("url")?.optString("thumb") ?: "",
            )
        }
    }

    data class Pick(val s: Series, val year: String, val rating: Double, val desc: String)

    /** Best-rated Fantasy-Action series of a type (Manhwa / Manga / Novel), cached for a day. */
    private suspend fun topPicks(type: String): List<Pick> = withContext(Dispatchers.IO) {
        val cached = prefs.getString("top_$type", null)
        val fresh = System.currentTimeMillis() - prefs.getLong("topAt_$type", 0L) < 24 * 3600_000L
        val json = if (cached != null && fresh) JSONObject(cached) else http(
            API + "/series/search",
            JSONObject().put("type", JSONArray().put(type))
                .put("genre", JSONArray().put("Action").put("Fantasy"))
                .put("orderby", "rating").put("perpage", 100).toString()
        ).also { prefs.edit().putString("top_$type", it.toString()).putLong("topAt_$type", System.currentTimeMillis()).apply() }
        val arr = json.optJSONArray("results") ?: JSONArray()
        (0 until arr.length()).map { i ->
            val r = arr.getJSONObject(i).getJSONObject("record")
            Pick(
                s = Series(
                    id = r.getLong("series_id"), title = r.optString("title"),
                    cover = r.optJSONObject("image")?.optJSONObject("url")?.optString("thumb") ?: "",
                ),
                year = r.optString("year"),
                rating = r.optDouble("bayesian_rating", 0.0),
                desc = r.optString("description").replace(Regex("<[^>]*>|\\[|\\]\\([^)]*\\)|[*_#]"), " ")
                    .replace(Regex("\\s+"), " ").trim(),
            )
        }
    }

    /** Website the publishing group lists on MangaUpdates (official publisher or translation group). */
    private suspend fun groupSite(groupId: Long?): String? = groupId?.let { id ->
        runCatching { withContext(Dispatchers.IO) { http("$API/groups/$id").optJSONObject("social")?.optString("site") } }
            .getOrNull()?.takeIf { it.startsWith("http") }
    }

    private fun hidden(): Set<String> = prefs.getStringSet("hidden", emptySet()) ?: emptySet()

    /** Chapter count & status text for the info page. */
    private suspend fun details(id: Long): Pair<String, String> = withContext(Dispatchers.IO) {
        val d = http("$API/series/$id")
        val status = d.optString("status").replace(Regex("[*\\\\]"), "").replace(Regex("\\s+"), " ").trim()
        // "652 Chapters (Ongoing) … S3: 235 Chapters" → total is the first count; latest_chapter can be per-season
        val total = Regex("(\\d+)\\s+Chapters?", RegexOption.IGNORE_CASE).find(status)?.groupValues?.get(1)
        val latest = d.optDouble("latest_chapter").takeUnless { it.isNaN() }
        val count = when {
            total != null -> "$total Kapitel" + (latest?.let { " · neuestes Release: ${fmt(it)}" } ?: "")
            latest != null -> "neuestes Release: Kapitel ${fmt(latest)}"
            else -> "Kapitelzahl unbekannt"
        }
        val genres = d.optJSONArray("genres")?.let { a -> (0 until a.length()).joinToString(", ") { a.getJSONObject(it).optString("genre") } } ?: ""
        count to listOf(status, genres).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    private suspend fun refreshAll(): Int = withContext(Dispatchers.IO) {
        var failed = 0
        for (s in series.toList()) {
            runCatching { http("$API/series/${s.id}").optDouble("latest_chapter").takeUnless { it.isNaN() } }
                .onSuccess { latest ->
                    withContext(Dispatchers.Main) { update(s.id) { it.copy(latest = latest ?: it.latest, checkedAt = System.currentTimeMillis()) } }
                }
                .onFailure { failed++ }
            // Newest release & who published it, so you know where the new chapter is.
            runCatching {
                val rel = http(API + "/releases/search", JSONObject().put("search", s.id.toString()).put("search_type", "series")
                    .put("orderby", "date").put("asc", "desc").put("perpage", 1).toString())
                    .optJSONArray("results")?.optJSONObject(0)?.optJSONObject("record") ?: return@runCatching
                val g = rel.optJSONArray("groups")?.optJSONObject(0)
                val date = rel.optString("release_date").split("-").reversed().joinToString(".")
                val text = listOf("Kap. " + rel.optString("chapter"), g?.optString("name").orEmpty(), date).filter { it.isNotBlank() }.joinToString(" · ")
                withContext(Dispatchers.Main) {
                    update(s.id) { it.copy(release = text, groupId = g?.optLong("group_id")?.takeIf { id -> id != 0L }, groupName = g?.optString("name")) }
                }
            }
        }
        failed
    }

    // ---- UI ---------------------------------------------------------------------------------
    @Composable
    private fun RadarScreen() {
        var reading by remember { mutableStateOf<Series?>(null) }
        var searching by remember { mutableStateOf(false) }
        var discovering by remember { mutableStateOf(false) }
        var edit by remember { mutableStateOf<Series?>(null) }
        var refreshing by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()

        fun refresh() {
            if (refreshing || series.isEmpty()) return
            refreshing = true
            scope.launch {
                val failed = refreshAll()
                refreshing = false
                if (failed > 0) Toast.makeText(this@MangaRadarActivity, "$failed Serien nicht erreichbar (offline?)", Toast.LENGTH_SHORT).show()
            }
        }
        LaunchedEffect(Unit) {
            val oldest = series.minOfOrNull { it.checkedAt } ?: Long.MAX_VALUE
            if (System.currentTimeMillis() - oldest > 6 * 3600_000L) refresh()
        }

        val r = reading
        when {
            r != null -> {
                LaunchedEffect(r.id) { update(r.id) { it.copy(seen = it.latest) } }
                Browser(r) { reading = null }
            }
            searching -> SearchScreen(onClose = { searching = false }) { s ->
                if (series.none { it.id == s.id }) {
                    series.add(0, s.copy(title = s.title.substringBefore(" (").substringBefore(" · ")))
                    save(); refresh()
                }
                searching = false
            }
            discovering -> DiscoverScreen(onClose = { discovering = false }) { s ->
                if (series.none { it.id == s.id }) { series.add(0, s); save(); refresh() }
            }
            else -> Column(Modifier.fillMaxSize().background(MinimalColors.Bg).statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { finish() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = MinimalColors.TextPrimary) }
                    Text("Manga-Radar", color = MinimalColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { discovering = true }) { Icon(Icons.Filled.Explore, "Entdecken", tint = MinimalColors.TextPrimary) }
                    IconButton(onClick = { refresh() }) { Icon(Icons.Filled.Refresh, "Aktualisieren", tint = MinimalColors.TextPrimary) }
                    IconButton(onClick = { searching = true }) { Icon(Icons.Filled.Add, "Serie hinzufügen", tint = MinimalColors.TextPrimary) }
                }
                if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MinimalColors.TextPrimary, trackColor = MinimalColors.Hairline)
                if (series.isEmpty()) {
                    Text(
                        "Noch keine Serien.\nMit dem Kompass die besten Fantasy-Action-Manhwa entdecken oder mit + nach Namen suchen.",
                        color = MinimalColors.TextSecondary, fontSize = 15.sp, modifier = Modifier.padding(24.dp)
                    )
                }
                val sorted = series.sortedWith(compareByDescending<Series> { it.hasNew }.thenBy { it.title.lowercase() })
                LazyColumn(Modifier.fillMaxSize()) {
                    items(sorted, key = { it.id }) { s -> SeriesRow(s, onOpen = {
                        // First visit: start on the publishing group's own site instead of a web search.
                        if (s.lastUrl != null || s.groupId == null) reading = s
                        else scope.launch { reading = s.copy(lastUrl = groupSite(s.groupId)) }
                    }, onLong = { edit = s }) }
                }
            }
        }

        edit?.let { s ->
            EditDialog(s, onDismiss = { edit = null }, onOpenUrl = { url -> edit = null; reading = s.copy(lastUrl = url) })
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun SeriesRow(s: Series, onOpen: () -> Unit, onLong: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = onOpen, onLongClick = onLong).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = s.cover.ifBlank { null }, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp, 68.dp).clip(RoundedCornerShape(6.dp)).background(MinimalColors.SurfaceElevated)
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, color = MinimalColors.TextPrimary, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val readTxt = s.read?.let { "gelesen bis ${fmt(it)}" } ?: "noch nicht gelesen"
                val newTxt = s.latest?.let { " · neuestes Release: ${fmt(it)}" } ?: ""
                Text(readTxt + newTxt, color = MinimalColors.TextSecondary, fontSize = 13.sp)
                s.release?.let { Text("neu: $it", color = MinimalColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (s.lastUrl == null) Text(if (s.groupId != null) "Tippen öffnet die Seite von ${s.groupName}" else "Tippen, um eine Lese-Seite zu suchen", color = MinimalColors.TextMuted, fontSize = 12.sp)
            }
            if (s.hasNew) Box(Modifier.size(10.dp).clip(CircleShape).background(MinimalColors.ProgressRed))
        }
    }

    @Composable
    private fun EditDialog(s: Series, onDismiss: () -> Unit, onOpenUrl: (String) -> Unit) {
        val scope = rememberCoroutineScope()
        var chapter by remember { mutableStateOf(s.read?.let { fmt(it) } ?: "") }
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(s.title) },
            text = {
                Column {
                    OutlinedTextField(chapter, { chapter = it }, label = { Text("Gelesen bis Kapitel") }, singleLine = true)
                    s.release?.let { Text("Neuestes Release: $it", fontSize = 13.sp, color = MinimalColors.TextSecondary, modifier = Modifier.padding(top = 8.dp)) }
                    if (s.groupId != null) TextButton(onClick = {
                        scope.launch {
                            val site = groupSite(s.groupId)
                            if (site != null) onOpenUrl(site)
                            else Toast.makeText(this@MangaRadarActivity, "${s.groupName ?: "Die Gruppe"} hat keine Website hinterlegt", Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Zur Seite von ${s.groupName ?: "der Gruppe"} wechseln") }
                    TextButton(onClick = { update(s.id) { it.copy(lastUrl = null) }; onDismiss() }) { Text("Lese-Seite vergessen") }
                    TextButton(onClick = { series.removeAll { it.id == s.id }; save(); onDismiss() }) {
                        Text("Serie entfernen", color = MinimalColors.ProgressRed)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { update(s.id) { it.copy(read = chapter.replace(',', '.').toDoubleOrNull()) }; onDismiss() }) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        )
    }

    @Composable
    private fun SearchScreen(onClose: () -> Unit, onPick: (Series) -> Unit) {
        var q by remember { mutableStateOf("") }
        var results by remember { mutableStateOf<List<Series>>(emptyList()) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        BackHandler { onClose() }
        Column(Modifier.fillMaxSize().background(MinimalColors.Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = MinimalColors.TextPrimary) }
                OutlinedTextField(q, { q = it }, placeholder = { Text("Serie suchen …") }, singleLine = true, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    if (q.isBlank()) return@TextButton
                    busy = true
                    scope.launch {
                        results = runCatching { searchSeries(q.trim()) }.getOrElse {
                            Toast.makeText(this@MangaRadarActivity, "Suche fehlgeschlagen (offline?)", Toast.LENGTH_SHORT).show(); emptyList()
                        }
                        busy = false
                    }
                }) { Text("Suchen", color = MinimalColors.TextPrimary) }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MinimalColors.TextPrimary, trackColor = MinimalColors.Hairline)
            LazyColumn(Modifier.fillMaxSize()) {
                items(results, key = { it.id }) { s -> SeriesRow(s, onOpen = { onPick(s) }, onLong = { onPick(s) }) }
            }
        }
    }

    @Composable
    private fun DiscoverScreen(onClose: () -> Unit, onFollow: (Series) -> Unit) {
        var picks by remember { mutableStateOf<List<Pick>?>(null) }
        var type by remember { mutableStateOf(prefs.getString("discoverType", "Manhwa") ?: "Manhwa") }
        var hide by remember { mutableStateOf(hidden()) }
        var info by remember { mutableStateOf<Pick?>(null) }
        fun hideIt(p: Pick, done: Boolean) {
            hide = hide + p.s.id.toString()
            prefs.edit().putStringSet("hidden", hide).apply()
            if (done) prefs.edit().putStringSet("done", (prefs.getStringSet("done", emptySet()) ?: emptySet()) + p.s.id.toString()).apply()
        }
        info?.let { p ->
            InfoScreen(p, following = series.any { it.id == p.s.id }, onClose = { info = null },
                onFollow = { onFollow(p.s) }, onDone = { hideIt(p, true); info = null }, onNope = { hideIt(p, false); info = null })
            return
        }
        BackHandler { onClose() }
        LaunchedEffect(type) {
            picks = null
            prefs.edit().putString("discoverType", type).apply()
            picks = runCatching { topPicks(type) }.getOrElse {
                Toast.makeText(this@MangaRadarActivity, "Liste nicht ladbar (offline?)", Toast.LENGTH_SHORT).show(); emptyList()
            }
        }
        Column(Modifier.fillMaxSize().background(MinimalColors.Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = MinimalColors.TextPrimary) }
                Column {
                    Text("Top Fantasy-Action", color = MinimalColors.TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("Antippen = Infos · + folgen · ✕ ausblenden", color = MinimalColors.TextSecondary, fontSize = 12.sp)
                }
            }
            Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Manhwa" to "Manhwa", "Manga" to "Manga", "Novel" to "Web-/Light-Novels").forEach { (key, label) ->
                    val on = type == key
                    Text(
                        label, fontSize = 13.sp,
                        color = if (on) MinimalColors.PillActiveFg else MinimalColors.TextSecondary,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (on) MinimalColors.PillActiveBg else MinimalColors.SurfaceElevated)
                            .clickable { type = key }.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
            val list = picks
            if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MinimalColors.TextPrimary, trackColor = MinimalColors.Hairline)
            LazyColumn(Modifier.fillMaxSize()) {
                val visible = list.orEmpty().filter { it.s.id.toString() !in hide }
                items(visible.size, key = { visible[it].s.id }) { i ->
                    val p = visible[i]
                    val following = series.any { it.id == p.s.id }
                    Row(Modifier.fillMaxWidth().clickable { info = p }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.Top) {
                        AsyncImage(
                            model = p.s.cover.ifBlank { null }, contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(64.dp, 92.dp).clip(RoundedCornerShape(6.dp)).background(MinimalColors.SurfaceElevated)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${i + 1}. ${p.s.title}", color = MinimalColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("★ ${"%.1f".format(p.rating)}" + (if (p.year.isNotBlank()) " · ${p.year}" else ""), color = MinimalColors.TextSecondary, fontSize = 12.sp)
                            if (p.desc.isNotBlank()) Text(p.desc, color = MinimalColors.TextMuted, fontSize = 12.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(onClick = { if (!following) onFollow(p.s) }) {
                                Icon(if (following) Icons.Filled.Check else Icons.Filled.Add, if (following) "Folgst du" else "Folgen", tint = MinimalColors.TextPrimary)
                            }
                            if (!following) IconButton(onClick = { hideIt(p, false) }) { Icon(Icons.Filled.Close, "Ausblenden", tint = MinimalColors.TextMuted) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun InfoScreen(p: Pick, following: Boolean, onClose: () -> Unit, onFollow: () -> Unit, onDone: () -> Unit, onNope: () -> Unit) {
        var chapters by remember { mutableStateOf<String?>(null) }
        var extra by remember { mutableStateOf("") }
        BackHandler { onClose() }
        LaunchedEffect(p.s.id) { runCatching { details(p.s.id) }.onSuccess { chapters = it.first; extra = it.second } }
        Column(
            Modifier.fillMaxSize().background(MinimalColors.Bg).statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück", tint = MinimalColors.TextPrimary) }
            Row(Modifier.padding(horizontal = 16.dp)) {
                AsyncImage(
                    model = p.s.cover.ifBlank { null }, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(110.dp, 160.dp).clip(RoundedCornerShape(8.dp)).background(MinimalColors.SurfaceElevated)
                )
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(p.s.title, color = MinimalColors.TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                    Text("★ ${"%.1f".format(p.rating)}" + (if (p.year.isNotBlank()) " · ${p.year}" else ""), color = MinimalColors.TextSecondary, fontSize = 14.sp)
                    Text(chapters ?: "Kapitel werden geladen …", color = MinimalColors.TextPrimary, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (following) Text("✓ Du folgst dieser Serie", color = MinimalColors.TextSecondary)
                else {
                    Button(onClick = onFollow, modifier = Modifier.fillMaxWidth()) { Text("Folgen & lesen") }
                    OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Schon gelesen") }
                    OutlinedButton(onClick = onNope, modifier = Modifier.fillMaxWidth()) { Text("Kein Interesse") }
                }
                if (p.desc.isNotBlank()) Text(p.desc, color = MinimalColors.TextPrimary, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp))
                if (extra.isNotBlank()) Text(extra, color = MinimalColors.TextSecondary, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Composable
    private fun Browser(start: Series, onClose: () -> Unit) {
        var web by remember { mutableStateOf<WebView?>(null) }
        var loading by remember { mutableStateOf(true) }
        val live = series.firstOrNull { it.id == start.id } ?: start
        BackHandler { web?.takeIf { it.canGoBack() }?.goBack() ?: onClose() }
        Column(Modifier.fillMaxSize().background(MinimalColors.Bg).statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().background(MinimalColors.Bar), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Schließen", tint = MinimalColors.TextPrimary) }
                Text(live.title, color = MinimalColors.TextPrimary, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    live.read?.let { "Kap. ${fmt(it)}" } ?: "", color = MinimalColors.TextSecondary, fontSize = 13.sp,
                    modifier = Modifier.padding(end = 14.dp)
                )
            }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = MinimalColors.TextPrimary, trackColor = Color.Transparent)
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true // most reader sites load their pages with JS
                        settings.domStorageEnabled = true
                        settings.setSupportMultipleWindows(false) // window.open pop-ups go nowhere
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? =
                                if (isAd(req.url)) WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0))) else null

                            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                                val u = req.url
                                if (u.scheme != "http" && u.scheme != "https") return true // intent:// & app links from ads
                                if (isAd(u)) return true
                                // Redirect ads swap the whole page for another site without a tap: block those.
                                val cur = view.url?.let { Uri.parse(it).host }
                                return !req.hasGesture() && cur != null && site(cur) != site(u.host ?: "")
                            }

                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) { loading = true }
                            override fun onPageFinished(view: WebView, url: String) { loading = false }

                            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                                if (url.startsWith("http") && !url.contains("duckduckgo.com")) {
                                    val ch = chapterOf(url)
                                    update(start.id) { s -> s.copy(lastUrl = url, read = ch?.let { maxOf(it, s.read ?: 0.0) } ?: s.read) }
                                }
                            }
                        }
                        val first = start.lastUrl ?: "https://duckduckgo.com/?q=" + URLEncoder.encode(start.title, "UTF-8")
                        loadUrl(first)
                        web = this
                    }
                },
                onRelease = { it.destroy() },
            )
        }
    }

    companion object {
        private const val API = "https://api.mangaupdates.com/v1"

        // ponytail: small hand-picked list of ad/pop-under networks, plus pop-up & redirect blocking above;
        // extend it when a site still shows ads.
        private val AD_HOSTS = listOf(
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com", "googletagmanager.com",
            "google-analytics.com", "amazon-adsystem.com", "adnxs.com", "taboola.com", "outbrain.com", "criteo.com",
            "popads.net", "popcash.net", "propellerads.com", "propellerclick.com", "exoclick.com", "exosrv.com",
            "juicyads.com", "trafficjunky.net", "adsterra.com", "adsterratech.com", "hilltopads.net", "a-ads.com",
            "mgid.com", "revcontent.com", "clickadu.com", "onclickads.net", "onclckmn.com", "adcash.com",
            "monetag.com", "richpush.co", "pushnami.com", "highperformanceformat.com", "profitablecpmrate.com",
            "effectivegatecpm.com", "realsrv.com", "magsrv.com", "tsyndicate.com", "dtscout.com", "yandex.ru",
            "histats.com", "disqusads.com", "ad-maven.com", "bidgear.com", "galaksion.com", "admaven.com",
        )

        fun isAd(u: Uri): Boolean {
            val h = u.host?.lowercase() ?: return false
            return AD_HOSTS.any { h == it || h.endsWith(".$it") }
        }

        /** "img.site.com" → "site.com" (good enough to tell "same site" from "redirect to another site"). */
        fun site(host: String): String = host.lowercase().split('.').takeLast(2).joinToString(".")

        private val CHAPTER = Regex("""(?i)(?<![a-z])(?:chapter|chap|kapitel|episode|ep|ch|c)[\s\-_/.]*(\d+(?:[.\-]\d+)?)(?!\d)""")

        /** Chapter number from a reader URL: …/solo-leveling/chapter-112 → 112.0, …/ch-45.5 → 45.5 */
        fun chapterOf(url: String): Double? {
            val path = Uri.parse(url).path ?: url
            return CHAPTER.findAll(path).lastOrNull()?.groupValues?.get(1)?.replace('-', '.')?.toDoubleOrNull()
        }

        fun fmt(d: Double): String = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
    }
}
