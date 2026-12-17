package com.gross.aidreamcommunicator.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ArchiveDao {
    // List views must not load large html/cleanHtml blobs into CursorWindow (2MB limit).
    // LA Times is 1.5MB and html+cleanHtml duplication is 3MB per row → SQLiteBlobTooBig.
    // These queries project html/cleanHtml as empty strings; detail uses get().
    @Query("SELECT id, url, title, capturedAt, snippet, '' as html, '' as cleanHtml, captureType, selectionText, summary, tags, note FROM archive_pages ORDER BY capturedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun list(limit: Int = 100, offset: Int = 0): List<ArchivePage>

    @Query("SELECT id, url, title, capturedAt, snippet, '' as html, '' as cleanHtml, captureType, selectionText, summary, tags, note FROM archive_pages WHERE title LIKE :q OR url LIKE :q OR snippet LIKE :q ORDER BY capturedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun searchLike(q: String, limit: Int, offset: Int): List<ArchivePage>

    // Room FTS search — mirrors desktop SQLite FTS when available; falls back to LIKE via search() wrapper
    @Query("SELECT archive_pages.id as id, archive_pages.url as url, archive_pages.title as title, archive_pages.capturedAt as capturedAt, archive_pages.snippet as snippet, '' as html, '' as cleanHtml, archive_pages.captureType as captureType, archive_pages.selectionText as selectionText, archive_pages.summary as summary, archive_pages.tags as tags, archive_pages.note as note FROM archive_pages JOIN archive_pages_fts ON archive_pages.id = archive_pages_fts.rowid WHERE archive_pages_fts MATCH :query ORDER BY capturedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun searchFts(query: String, limit: Int, offset: Int): List<ArchivePage>

    @Query("SELECT id, url, title, capturedAt, snippet, '' as html, '' as cleanHtml, captureType, selectionText, summary, tags, note FROM archive_pages WHERE title LIKE :q OR url LIKE :q OR snippet LIKE :q ORDER BY capturedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun legacySearch(q: String, limit: Int, offset: Int): List<ArchivePage>

    // Detail fetch keeps html but truncates on read to survive pre-migration large rows (3MB > CursorWindow).
    @Query("SELECT id, url, title, capturedAt, snippet, substr(html,1,500000) as html, substr(cleanHtml,1,500000) as cleanHtml, captureType, selectionText, summary, tags, note FROM archive_pages WHERE id = :id")
    suspend fun get(id: Long): ArchivePage?

    @Insert
    suspend fun insert(page: ArchivePage): Long

    @Query("SELECT id, url, title, capturedAt, snippet, '' as html, '' as cleanHtml, captureType, selectionText, summary, tags, note FROM archive_pages ORDER BY capturedAt DESC")
    fun observeAll(): Flow<List<ArchivePage>>

    // Convenience: try FTS, fall back to LIKE on syntax error (e.g. special chars)
    suspend fun search(q: String, limit: Int, offset: Int): List<ArchivePage> {
        return try {
            // FTS query: escape quotes, add wildcard
            val ftsQ = q.trim().removeSurrounding("%").let { it.replace("\"", "\"\"") }
            if (ftsQ.isBlank()) return legacySearch(q, limit, offset)
            searchFts("\"$ftsQ\"*", limit, offset).ifEmpty { legacySearch(q, limit, offset) }
        } catch (_: Exception) {
            legacySearch(q, limit, offset)
        }
    }
}

@Dao
interface WeaveDao {
    @Insert suspend fun insert(weave: Weave): Long
    @Query("SELECT * FROM weaves ORDER BY capturedAt DESC LIMIT :k")
    suspend fun recent(k: Int): List<Weave>
}

@Dao
interface HistoryDao {
    @Insert
    suspend fun insert(entry: HistoryEntry): Long

    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 500")
    fun observeAll(): Flow<List<HistoryEntry>>

    @Query("DELETE FROM history")
    suspend fun clear()
}

@Dao
interface DreamCaptureDao {
    @Insert suspend fun insert(capture: DreamCapture): Long
    @Query("SELECT * FROM session_captures WHERE id = :id")
    suspend fun get(id: Long): DreamCapture?
}
