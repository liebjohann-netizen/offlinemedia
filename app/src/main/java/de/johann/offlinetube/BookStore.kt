package de.johann.offlinetube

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

    private fun loadMetaMap(root: File): Map<String, Pair<String, String>> {
        val metaFile = File(root, ".books-meta.json")
        if (!metaFile.exists()) return emptyMap()
        return try {
            val obj = JSONObject(metaFile.readText(Charsets.UTF_8))
            val out = HashMap<String, Pair<String, String>>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val item = obj.optJSONObject(k) ?: continue
                val g = item.optString("genre", "")
                val l = item.optString("lang", "")
                out[k] = g to l
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun scanBooks(context: Context): List<BookItem> {
        val result = mutableListOf<BookItem>()
        val p = prefs(context)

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
                            metaEntry != null && metaEntry.first.isNotBlank() -> metaEntry.first
                            parts.size >= 3 -> parts[0]
                            root.name.equals("Mangas", ignoreCase = true) -> "Mangas"
                            else -> "Bücher"
                        }
                        val lang = metaEntry?.second?.lowercase() ?: ""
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

    fun markOpened(context: Context, key: String) {
        prefs(context).edit().putLong("open_$key", System.currentTimeMillis()).apply()
    }

    fun toggleRead(context: Context, key: String): Boolean {
        val next = !prefs(context).getBoolean("read_$key", false)
        prefs(context).edit().putBoolean("read_$key", next).apply()
        return next
    }

    fun getOrExtractEpubCover(context: Context, bookFile: File): File? {
        if (!bookFile.extension.equals("epub", ignoreCase = true)) return null
        val cacheDir = File(context.cacheDir, "book_covers").apply { mkdirs() }
        val key = bookFile.absolutePath.hashCode().toUInt().toString(16)
        val cached = File(cacheDir, "$key.img")
        val noCoverMarker = File(cacheDir, "$key.none")
        if (cached.exists() && cached.length() > 0L) return cached
        if (noCoverMarker.exists()) return null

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
        if (book.extension.equals("epub", ignoreCase = true)) {
            context.startActivity(Intent(context, ReaderActivity::class.java).apply {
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
