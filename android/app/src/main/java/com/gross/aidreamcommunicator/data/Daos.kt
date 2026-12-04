package com.gross.aidreamcommunicator.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ArchiveDao {
    @Query("SELECT * FROM archive_pages ORDER BY capturedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun list(limit: Int = 100, offset: Int = 0): List<ArchivePage>

    @Query("SELECT * FROM archive_pages WHERE title LIKE :q OR url LIKE :q OR snippet LIKE :q ORDER BY capturedAt DESC LIMIT :limit OFFSET :offset")
    suspend fun search(q: String, limit: Int, offset: Int): List<ArchivePage>

    @Query("SELECT * FROM archive_pages WHERE id = :id")
    suspend fun get(id: Long): ArchivePage?

    @Insert
    suspend fun insert(page: ArchivePage): Long

    @Query("SELECT * FROM archive_pages ORDER BY capturedAt DESC")
    fun observeAll(): Flow<List<ArchivePage>>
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
