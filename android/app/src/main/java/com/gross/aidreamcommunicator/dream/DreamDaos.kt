package com.gross.aidreamcommunicator.dream

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface SessionEventDao {
    @Insert suspend fun insert(event: SessionEvent): Long
    @Query("SELECT * FROM session_events WHERE processedFlag = 0 ORDER BY id ASC LIMIT :limit")
    suspend fun fetchUnprocessed(limit: Int = 50): List<SessionEvent>
    @Query("UPDATE session_events SET processedFlag = 1 WHERE id IN (:ids)")
    suspend fun markProcessed(ids: List<Long>)
    @Query("SELECT * FROM session_events ORDER BY id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<SessionEvent>
}

@Dao
interface CandidateMemoryDao {
    @Insert suspend fun insert(m: CandidateMemory): Long
    @Query("SELECT * FROM candidate_memories WHERE status = 'candidate' ORDER BY salience DESC, confidence DESC, updatedAt DESC LIMIT :limit")
    suspend fun recentCandidates(limit: Int): List<CandidateMemory>
}

@Dao
interface TopicClusterDao {
    @Query("SELECT * FROM topic_clusters WHERE label = :label LIMIT 1")
    suspend fun getByLabel(label: String): TopicCluster?
    @Insert suspend fun insert(c: TopicCluster): Long
    @Query("UPDATE topic_clusters SET keywordsJson = :keywordsJson, occurrenceCount = :count, lastSeen = :lastSeen, salience = :salience WHERE id = :id")
    suspend fun updateCluster(id: Long, keywordsJson: String, count: Int, lastSeen: String, salience: Double)
    @Query("SELECT * FROM topic_clusters ORDER BY salience DESC, occurrenceCount DESC, lastSeen DESC LIMIT :limit")
    suspend fun top(limit: Int): List<TopicCluster>
}

@Dao
interface OpenLoopDao {
    @Query("SELECT * FROM open_loops WHERE resolvedFlag = 0 AND description = :desc LIMIT 1")
    suspend fun findByDescription(desc: String): OpenLoopEntity?
    @Insert suspend fun insert(e: OpenLoopEntity): Long
    @Query("UPDATE open_loops SET updatedAt = :updatedAt, relatedDocIds = :relatedDocIds, priority = :priority, confidence = :confidence WHERE id = :id")
    suspend fun updateLoop(id: Long, updatedAt: String, relatedDocIds: String, priority: Double, confidence: Double)
    @Query("SELECT * FROM open_loops WHERE resolvedFlag = 0 ORDER BY priority DESC, updatedAt DESC LIMIT :limit")
    suspend fun openLoops(limit: Int): List<OpenLoopEntity>
}

@Dao
interface SessionCapsuleDao {
    @Insert suspend fun insert(c: SessionCapsule): Long
    @Query("SELECT capsuleText FROM session_capsules ORDER BY createdAt DESC LIMIT 1")
    suspend fun latestCapsule(): String?
    @Query("SELECT * FROM session_capsules ORDER BY createdAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<SessionCapsule>
}

@Dao
interface PromotionLogDao {
    @Insert suspend fun insert(l: PromotionLog): Long
}
