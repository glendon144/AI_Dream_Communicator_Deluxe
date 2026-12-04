package com.gross.aidreamcommunicator.capture

import android.content.Context
import com.gross.aidreamcommunicator.data.AppDatabase
import com.gross.aidreamcommunicator.data.ArchivePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant

/**
 * Port of capture_store.py: atomic capture + handoff.
 * Uses Room (replaces SQLite) and atomic file via Context.filesDir.
 */
class CaptureManager(private val context: Context, private val db: AppDatabase) {
    suspend fun saveCapture(url: String, title: String, html: String, captureType: String = "page"): Long = withContext(Dispatchers.IO) {
        val page = ArchivePage(
            url = url, title = title, capturedAt = Instant.now().toString(),
            snippet = html.take(500).replace(Regex("<[^>]+>"), " "),
            html = html, cleanHtml = html, captureType = captureType
        )
        db.archiveDao().insert(page)
    }

    suspend fun queuePikitHandoff(captureId: Long) = withContext(Dispatchers.IO) {
        // Atomic write: create temp then rename - mirrors queue_pikit_handoff mkstemp+replace
        val dir = context.getDir("pikit_handoff", Context.MODE_PRIVATE)
        val tmp = File.createTempFile("dream-capture-", ".json.tmp", dir)
        tmp.writeText("""{"version":1,"kind":"dream_capture","id":$captureId}""")
        val dest = java.io.File(dir, "dream-capture-$captureId-${android.os.Process.myPid()}.json")
        tmp.renameTo(dest)
    }
}
