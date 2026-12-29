package com.vision.ai.skills

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Xiaoyaosearch-inspired lightweight local semantic/token file searcher.
 * Indexes MediaStore documents/media plus Downloads folder with fuzzy token scoring.
 */
object LocalFileSearch {

    private val STOP_WORDS = setOf("find", "search", "my", "the", "a", "an", "file", "files", "mera", "meri", "dhoondo", "dhundo", "show", "me")

    fun search(context: Context, rawQuery: String, limit: Int = 12): List<FileSearchResult> {
        val tokens = tokenize(rawQuery)
        if (tokens.isEmpty()) return emptyList()

        val found = LinkedHashMap<String, FileSearchResult>()

        // 1. Query MediaStore.Files (fast system index)
        try {
            val uri = MediaStore.Files.getContentUri("external")
            val projection = arrayOf(
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.MIME_TYPE,
                MediaStore.Files.FileColumns.SIZE
            )
            context.contentResolver.query(uri, projection, null, null, "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC")?.use { cursor ->
                val nameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                var scanned = 0
                while (cursor.moveToNext() && scanned < 2500) {
                    scanned++
                    val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                    val path = if (dataCol >= 0) cursor.getString(dataCol).orEmpty() else ""
                    val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    if (name.isBlank() || path.isBlank()) continue
                    val score = scoreMatch(name, path, mime, tokens)
                    if (score > 0) {
                        found[path] = FileSearchResult(name, path, mime, size, score)
                    }
                }
            }
        } catch (_: Exception) {}

        // 2. Quick scan Downloads & Documents directly (catches non-indexed APKs/PDFs)
        listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        ).forEach { dir ->
            try {
                if (dir?.exists() == true && dir.isDirectory) {
                    dir.walkTopDown().maxDepth(2).filter { it.isFile }.take(600).forEach { file: File ->
                        if (!found.containsKey(file.absolutePath)) {
                            val ext = file.extension.lowercase()
                            val score = scoreMatch(file.name, file.absolutePath, ext, tokens)
                            if (score > 0) {
                                found[file.absolutePath] = FileSearchResult(
                                    name = file.name,
                                    path = file.absolutePath,
                                    mimeType = ext,
                                    sizeBytes = file.length(),
                                    score = score
                                )
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        return found.values
            .sortedWith(compareByDescending<FileSearchResult> { it.score }.thenBy { it.name.length })
            .take(limit)
    }

    fun formatSummary(results: List<FileSearchResult>, query: String): String {
        if (results.isEmpty()) return "No files found matching '$query'. Check storage permission."
        return buildString {
            append("Found ${results.size} file(s) for '$query':\n")
            results.take(6).forEach { f ->
                val kb = (f.sizeBytes / 1024L).coerceAtLeast(1L)
                val sizeLabel = if (kb >= 1024L) "${kb / 1024L} MB" else "$kb KB"
                append("• ${f.name} ($sizeLabel)\n  ${f.path}\n")
            }
        }.trim()
    }

    private fun tokenize(query: String): List<String> = query
        .lowercase()
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= 2 && it !in STOP_WORDS }

    private fun scoreMatch(name: String, path: String, mime: String, tokens: List<String>): Int {
        val n = name.lowercase()
        val p = path.lowercase()
        val m = mime.lowercase()
        var score = 0
        for (t in tokens) {
            when {
                n == t -> score += 20
                n.startsWith(t) -> score += 12
                n.contains(t) -> score += 8
                m.contains(t) -> score += 6
                p.contains(t) -> score += 3
                // Synonym boosts
                t == "photo" || t == "image" || t == "pic" -> if (m.contains("image") || n.endsWith(".jpg") || n.endsWith(".png")) score += 5
                t == "doc" || t == "document" -> if (m.contains("pdf") || n.endsWith(".pdf") || n.endsWith(".docx") || n.endsWith(".txt")) score += 5
                t == "video" -> if (m.contains("video") || n.endsWith(".mp4")) score += 5
                t == "music" || t == "song" || t == "audio" -> if (m.contains("audio") || n.endsWith(".mp3")) score += 5
            }
        }
        return score
    }
}
