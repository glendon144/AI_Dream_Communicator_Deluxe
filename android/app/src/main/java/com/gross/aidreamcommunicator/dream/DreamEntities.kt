package com.gross.aidreamcommunicator.dream

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "session_events", indices = [Index(value = ["processedFlag", "timestamp"])])
data class SessionEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: String,
    val eventType: String,
    val sourceDocId: Long?,
    val contentSnippet: String,
    val contentHash: String,
    val metadataJson: String?,
    val processedFlag: Int = 0
)

@Entity(tableName = "candidate_memories", indices = [Index(value = ["status", "updatedAt"])])
data class CandidateMemory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: String,
    val updatedAt: String,
    val memoryType: String,
    val subject: String?,
    val predicate: String?,
    val objectText: String?,
    val confidence: Double = 0.0,
    val salience: Double = 0.0,
    val sourceEventIds: String,
    val status: String = "candidate"
)

@Entity(tableName = "topic_clusters", indices = [Index(value = ["label"], unique = true)])
data class TopicCluster(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val keywordsJson: String,
    val occurrenceCount: Int = 1,
    val firstSeen: String,
    val lastSeen: String,
    val salience: Double = 0.0
)

@Entity(tableName = "open_loops", indices = [Index(value = ["resolvedFlag", "updatedAt"])])
data class OpenLoopEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: String,
    val updatedAt: String,
    val description: String,
    val relatedDocIds: String,
    val priority: Double = 0.0,
    val confidence: Double = 0.0,
    val resolvedFlag: Int = 0
)

@Entity(tableName = "session_capsules")
data class SessionCapsule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: String,
    val scope: String,
    val capsuleText: String,
    val sourceEventIds: String,
    val expiryTime: String?
)

@Entity(tableName = "promotion_log")
data class PromotionLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: String,
    val candidateMemoryId: Long,
    val action: String,
    val targetDocId: Long?,
    val notes: String?
)
