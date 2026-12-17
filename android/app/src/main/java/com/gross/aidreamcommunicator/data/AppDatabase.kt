package com.gross.aidreamcommunicator.data

import androidx.room.Database
import androidx.room.RoomDatabase
import com.gross.aidreamcommunicator.ai.AiMemory
import com.gross.aidreamcommunicator.ai.AiMemoryDao
import com.gross.aidreamcommunicator.dream.CandidateMemory
import com.gross.aidreamcommunicator.dream.CandidateMemoryDao
import com.gross.aidreamcommunicator.dream.OpenLoopDao
import com.gross.aidreamcommunicator.dream.OpenLoopEntity
import com.gross.aidreamcommunicator.dream.PromotionLog
import com.gross.aidreamcommunicator.dream.PromotionLogDao
import com.gross.aidreamcommunicator.dream.SessionCapsule
import com.gross.aidreamcommunicator.dream.SessionCapsuleDao
import com.gross.aidreamcommunicator.dream.SessionEvent
import com.gross.aidreamcommunicator.dream.SessionEventDao
import com.gross.aidreamcommunicator.dream.TopicCluster
import com.gross.aidreamcommunicator.dream.TopicClusterDao

@Database(
    entities = [
        ArchivePage::class, ArchivePageFts::class,
        Weave::class, DreamCapture::class, HistoryEntry::class,
        AiMemory::class,
        SessionEvent::class, CandidateMemory::class, TopicCluster::class,
        OpenLoopEntity::class, SessionCapsule::class, PromotionLog::class
    ],
    version = 4,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun archiveDao(): ArchiveDao
    abstract fun weaveDao(): WeaveDao
    abstract fun dreamDao(): DreamCaptureDao
    abstract fun historyDao(): HistoryDao
    abstract fun aiMemoryDao(): AiMemoryDao
    abstract fun sessionEventDao(): SessionEventDao
    abstract fun candidateMemoryDao(): CandidateMemoryDao
    abstract fun topicClusterDao(): TopicClusterDao
    abstract fun openLoopDao(): OpenLoopDao
    abstract fun sessionCapsuleDao(): SessionCapsuleDao
    abstract fun promotionLogDao(): PromotionLogDao
}
