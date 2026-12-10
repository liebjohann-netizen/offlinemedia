package app.offlinemedia

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

data class BookItem(
    val file: File,
    val relativePath: String,
    val genre: String,
    val language: String, // "de", "en", etc.
    val title: String,
    val author: String,
    val extension: String,
    val sizeBytes: Long,
    val lastOpenedAt: Long,
    val isRead: Boolean,
    val isKept: Boolean = false,
    val progressFraction: Float = 0f,
    val description: String = "",
    val subjects: List<String> = emptyList(),
)

private data class BookMetaEntry(
    val genre: String,
    val lang: String,
    val description: String,
    val subjects: List<String>,
)

object BookStore {
    private const val PREFS_NAME = "offlinemedia_books_prefs"
    val BOOK_ROOTS = listOf(
        "/storage/emulated/0/Documents/Buecher",
        "/storage/emulated/0/Documents/Mangas",
    )
    private val BOOK_EXTS = setOf("epub", "pdf", "cbz", "cbr", "mobi")

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun loadMetaMap(root: File): Map<String, BookMetaEntry> {
        val metaFile = File(root, ".books-meta.json")
        if (!metaFile.exists()) return emptyMap()
        return try {
            val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
            val out = HashMap<String, BookMetaEntry>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val item = obj.optJSONObject(k) ?: continue
                val g = item.optString("genre", "")
                val l = item.optString("lang", "")
                val d = item.optString("desc", "").ifBlank {
                    item.optString("description", "").ifBlank { item.optString("summary", "") }
                }
                val subjsArr = item.optJSONArray("subjects")
                val subjs = if (subjsArr != null) {
                    (0 until subjsArr.length()).mapNotNull { i -> subjsArr.optString(i).trim().takeIf { it.isNotEmpty() } }
                } else emptyList()
                out[k] = BookMetaEntry(g, l, d, subjs)
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    /**
     * Reads description & subjects directly from an EPUB's OPF when not already in .books-meta.json
     * (e.g. manually added EPUBs). Safe to call on Dispatchers.IO.
     */
    fun readEpubDetails(book: BookItem): Pair<String, List<String>> {
        if (book.description.isNotBlank() && book.subjects.isNotEmpty()) {
            return book.description to book.subjects
        }
        if (!book.file.extension.equals("epub", ignoreCase = true) || !book.file.exists()) {
            return book.description to book.subjects
        }
        return try {
            ZipFile(book.file).use { zip ->
                val opf = zip.entries().toList().firstOrNull { !it.isDirectory && it.name.endsWith(".opf", ignoreCase = true) }
                    ?: return book.description to book.subjects
                val xml = zip.getInputStream(opf).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val desc = book.description.ifBlank {
                    val m = Regex("<dc:description[^>]*>(.*?)</dc:description>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .find(xml)
                    m?.groupValues?.getOrNull(1)
                        ?.replace(Regex("<[^>]+>"), " ")
                        ?.replace("&amp;", "&")?.replace("&lt;", "<")?.replace("&gt;", ">")
                        ?.replace("&quot;", "\"")?.replace("&#39;", "'")
                        ?.replace(Regex("\\s+"), " ")
                        ?.trim()
                        .orEmpty()
                }
                val subjects = book.subjects.ifEmpty {
                    val seen = LinkedHashSet<String>()
                    Regex("<dc:subject[^>]*>(.*?)</dc:subject>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .findAll(xml)
                        .mapNotNull { m ->
                            m.groupValues[1]
                                .replace(Regex("<[^>]+>"), "")
                                .replace("&amp;", "&")
                                .substringBefore("--")
                                .trim()
                                .takeIf { it.isNotEmpty() && !it.equals("fiction", true) && !it.equals("text", true) }
                        }
                        .forEach { s ->
                            if (seen.size < 5 && seen.none { it.equals(s, ignoreCase = true) }) seen.add(s)
                        }
                    seen.toList()
                }
                desc to subjects
            }
        } catch (_: Exception) {
            book.description to book.subjects
        }
    }

    fun scanBooks(context: Context): List<BookItem> {
        val result = mutableListOf<BookItem>()
        val p = prefs(context)
        restoreStateIfEmpty(context)

        for (rootPath in BOOK_ROOTS) {
            val root = File(rootPath)
            if (!root.exists() || !root.isDirectory) continue
            val metaMap = loadMetaMap(root)

            fun walk(dir: File) {
                val children = dir.listFiles() ?: return
                for (f in children) {
                    if (f.name.startsWith(".")) continue
                    if (f.isDirectory) {
                        walk(f)
                    } else if (f.isFile && !f.name.contains(".syncthing.")) {
                        val ext = f.extension.lowercase()
                        if (ext !in BOOK_EXTS) continue
                        val rel = f.relativeTo(root).path
                        val parts = rel.split(File.separatorChar)
                        // Expected structure: <Genre>/<Book Title - Author>/<Book>.epub
                        val metaEntry = metaMap[rel]
                        val genre = when {
                            metaEntry != null && metaEntry.genre.isNotBlank() -> metaEntry.genre
                            root.name.equals("Mangas", ignoreCase = true) -> "Mangas" // also Mihon's local/ & downloads/
                            parts.size >= 2 -> parts[0]
                            else -> "Bücher"
                        }
                        val lang = metaEntry?.lang?.lowercase() ?: ""
                        val parentName = f.parentFile?.takeIf { it != root }?.name ?: ""
                        val (title, author) = parseTitleAndAuthor(f.nameWithoutExtension, parentName)
                        result.add(
                            BookItem(
                                file = f,
                                relativePath = rel,
                                genre = genre,
                                language = lang,
                                title = title,
                                author = author,
                                extension = ext.uppercase(),
                                sizeBytes = f.length(),
                                lastOpenedAt = p.getLong("open_$rel", 0L),
                                isRead = p.getBoolean("read_$rel", false),
                                isKept = p.getBoolean("keep_$rel", false),
                                progressFraction = p.getFloat("pct_$rel", 0f).coerceIn(0f, 1f),
                                description = metaEntry?.description ?: "",
                                subjects = metaEntry?.subjects ?: emptyList(),
                            )
                        )
                    }
                }
            }
            walk(root)
        }
        return result
    }

    private fun parseTitleAndAuthor(fileStem: String, parentFolderName: String): Pair<String, String> {
        val sepIdx = parentFolderName.lastIndexOf(" - ")
        if (sepIdx > 0) {
            val folderTitle = parentFolderName.substring(0, sepIdx).trim()
            val folderAuthor = parentFolderName.substring(sepIdx + 3).trim()
            if (folderTitle.isNotEmpty() && folderAuthor.isNotEmpty()) {
                return folderTitle to folderAuthor
            }
        }
        val fileSep = fileStem.lastIndexOf(" - ")
        if (fileSep > 0) {
            return fileStem.substring(0, fileSep).trim() to fileStem.substring(fileSep + 3).trim()
        }
        return fileStem.trim() to ""
    }

    /** Deletes the book file (and its own folder once no book is left in it; genre/root folders stay). */
    fun deleteBook(context: Context, book: BookItem) {
        coverCacheFile(context, book.file).delete()
        book.file.delete()
        val dir = book.file.parentFile ?: return
        val roots = BOOK_ROOTS.map { File(it).absolutePath }
        val isBookFolder = dir.absolutePath !in roots && dir.parentFile?.absolutePath !in roots
        val hasBooksLeft = dir.walkTopDown().any { it.isFile && it.extension.lowercase() in BOOK_EXTS }
        if (isBookFolder && !hasBooksLeft) dir.deleteRecursively()
        prefs(context).edit()
            .remove("read_${book.relativePath}")
            .remove("keep_${book.relativePath}")
            .remove("open_${book.relativePath}")
            .remove("pct_${book.relativePath}")
            .apply()
        writeState(context)
    }

    fun markOpened(context: Context, key: String) {
        prefs(context).edit().putLong("open_$key", System.currentTimeMillis()).apply()
    }

    fun saveProgress(context: Context, key: String, fraction: Float) {
        prefs(context).edit()
            .putFloat("pct_$key", fraction.coerceIn(0f, 1f))
            .putLong("open_$key", System.currentTimeMillis())
            .apply()
    }

    fun toggleRead(context: Context, key: String): Boolean {
        val next = !prefs(context).getBoolean("read_$key", false)
        prefs(context).edit().putBoolean("read_$key", next).apply { if (!next) remove("keep_$key") }.apply()
        writeState(context)
        return next
    }

    /** Finished and worth keeping: stays on phone + laptop in the "Gelesen" shelf. */
    fun keepBook(context: Context, key: String) {
        prefs(context).edit().putBoolean("read_$key", true).putBoolean("keep_$key", true).apply()
        writeState(context)
    }

    // Read/kept state is mirrored into the synced book folder, so the laptop has it and a phone reset loses nothing.
    private val stateFile get() = File(BOOK_ROOTS[0], ".offlinemedia-books.json")

    private fun writeState(context: Context) {
        val all = prefs(context).all
        fun keys(prefix: String) = org.json.JSONArray(all.filter { it.key.startsWith(prefix) && it.value == true }.keys.map { it.removePrefix(prefix) }.sorted())
        runCatching {
            stateFile.writeText(JSONObject().put("version", 1).put("read", keys("read_")).put("kept", keys("keep_")).toString(2))
        }
    }

    private fun restoreStateIfEmpty(context: Context) {
        val p = prefs(context)
        if (p.all.keys.any { it.startsWith("read_") } || !stateFile.exists()) return
        runCatching {
            val obj = JSONObject(stateFile.readText())
            val e = p.edit()
            obj.optJSONArray("read")?.let { a -> for (i in 0 until a.length()) e.putBoolean("read_" + a.getString(i), true) }
            obj.optJSONArray("kept")?.let { a -> for (i in 0 until a.length()) e.putBoolean("keep_" + a.getString(i), true) }
            e.apply()
        }
    }

    private fun coverCacheFile(context: Context, bookFile: File): File {
        val cacheDir = File(context.cacheDir, "book_covers").apply { mkdirs() }
        return File(cacheDir, bookFile.absolutePath.hashCode().toUInt().toString(16) + ".img")
    }

    /** Cover only if already extracted (cheap, for category tiles). */
    fun cachedCover(context: Context, bookFile: File): File? =
        coverCacheFile(context, bookFile).takeIf { it.exists() && it.length() > 0L }

    fun getOrExtractEpubCover(context: Context, bookFile: File): File? {
        val cached = coverCacheFile(context, bookFile)
        val noCoverMarker = File(cached.path.removeSuffix(".img") + ".none")
        if (cached.exists() && cached.length() > 0L) return cached
        if (noCoverMarker.exists()) return null
        if (bookFile.extension.equals("pdf", ignoreCase = true)) {
            return try {
                android.os.ParcelFileDescriptor.open(bookFile, android.os.ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    android.graphics.pdf.PdfRenderer(fd).use { r ->
                        r.openPage(0).use { page ->
                            val w = 240
                            val bmp = android.graphics.Bitmap.createBitmap(w, (w * page.height / page.width).coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
                            bmp.eraseColor(android.graphics.Color.WHITE)
                            page.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            cached.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                        }
                    }
                }
                cached
            } catch (_: Exception) {
                runCatching { noCoverMarker.createNewFile() }
                null
            }
        }
        if (bookFile.extension.equals("cbz", ignoreCase = true)) {
            return try {
                ZipFile(bookFile).use { zip ->
                    val first = PdfActivity.comicPages(zip).firstOrNull() ?: error("no pages")
                    val (bmp, _) = PdfActivity.decodeComicPage(zip, first, 240)
                    cached.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                }
                cached
            } catch (_: Exception) {
                runCatching { noCoverMarker.createNewFile() }
                null
            }
        }
        if (!bookFile.extension.equals("epub", ignoreCase = true)) return null

        return try {
            ZipFile(bookFile).use { zip ->
                val entries = zip.entries().toList().filter { !it.isDirectory }
                val imageEntries = entries.filter { e ->
                    val n = e.name.lowercase()
                    n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp")
                }
                val coverEntry = imageEntries.firstOrNull { it.name.lowercase().contains("cover") }
                    ?: imageEntries.maxByOrNull { it.size }
                if (coverEntry != null && coverEntry.size in 1024L..(5L * 1024L * 1024L)) {
                    zip.getInputStream(coverEntry).use { input ->
                        cached.outputStream().use { out -> input.copyTo(out) }
                    }
                    cached
                } else {
                    noCoverMarker.createNewFile()
                    null
                }
            }
        } catch (_: Exception) {
            try {
                noCoverMarker.createNewFile()
            } catch (_: Exception) {
            }
            null
        }
    }

    fun openBookInReader(context: Context, book: BookItem) {
        markOpened(context, book.relativePath)
        val viewer = when (book.extension.lowercase()) {
            "epub" -> ReaderActivity::class.java
            "pdf", "cbz" -> PdfActivity::class.java
            else -> null
        }
        if (viewer != null) {
            context.startActivity(Intent(context, viewer).apply {
                putExtra(ReaderActivity.EXTRA_PATH, book.file.absolutePath)
                putExtra(ReaderActivity.EXTRA_KEY, book.relativePath)
                putExtra(ReaderActivity.EXTRA_TITLE, book.title)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            book.file
        )
        val mime = when (book.extension.lowercase()) {
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "cbz" -> "application/vnd.comicbook+zip"
            "cbr" -> "application/vnd.comicbook-rar"
            else -> "*/*"
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Keine Reader-App für ${book.extension} gefunden",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
