package com.gross.aidreamcommunicator.capture

import android.content.Context
import com.gross.aidreamcommunicator.data.AppDatabase
import com.gross.aidreamcommunicator.data.ArchivePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import com.gross.aidreamcommunicator.Library

/** Archive first. An interrupted PiKit handoff can be retried by archive ID. */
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
        Library.get(context).capture(requireNotNull(db.archiveDao().get(captureId)))
    }
}
