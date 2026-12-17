package com.gross.aidreamcommunicator.capture

import android.content.Context
import com.gross.aidreamcommunicator.data.AppDatabase
import com.gross.aidreamcommunicator.data.ArchivePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import com.gross.aidreamcommunicator.Library

/** Archive first. An interrupted PiKit handoff can be retried by archive ID.
 * Truncates html/cleanHtml to 500k chars (~1MB per row) to avoid
 * android.database.sqlite.SQLiteBlobTooBigException: CursorWindow 2MB limit.
 * LA Times homepage is ~1.5MB, and html+cleanHtml duplication would be ~3MB per row. */
class CaptureManager(private val context: Context, private val db: AppDatabase) {
    companion object {
        const val MAX_HTML_CHARS = 500_000
        const val MAX_SNIPPET_CHARS = 500
    }

    private fun truncateForDb(raw: String): String {
        if (raw.length <= MAX_HTML_CHARS) return raw
        // Keep head and tail for debugging, but ensure we stay under limit
        return raw.take(MAX_HTML_CHARS)
    }

    suspend fun saveCapture(url: String, title: String, html: String, captureType: String = "page"): Long = withContext(Dispatchers.IO) {
        val safeHtml = truncateForDb(html)
        // cleanHtml is a placeholder for sanitized reader view — store truncated safeHtml to avoid duplication bloat
        // Real sanitized version is generated on demand via HtmlSanitizer when viewing.
        val page = ArchivePage(
            url = url, title = title, capturedAt = Instant.now().toString(),
            snippet = html.take(MAX_SNIPPET_CHARS).replace(Regex("<[^>]+>"), " ").trim().take(MAX_SNIPPET_CHARS),
            html = safeHtml, cleanHtml = safeHtml, captureType = captureType
        )
        db.archiveDao().insert(page)
    }

    suspend fun queuePikitHandoff(captureId: Long) = withContext(Dispatchers.IO) {
        Library.get(context).capture(requireNotNull(db.archiveDao().get(captureId)))
    }
}
