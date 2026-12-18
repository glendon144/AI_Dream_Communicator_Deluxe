package com.gross.aidreamcommunicator.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // Truncate any existing large html/cleanHtml that would exceed CursorWindow (2MB).
        // html+cleanHtml duplication for LA Times was 3MB per row → SQLiteBlobTooBig.
        db.execSQL("UPDATE archive_pages SET html = substr(html,1,500000), cleanHtml = substr(cleanHtml,1,500000) WHERE length(html) > 500000 OR length(cleanHtml) > 500000")
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `generated_images` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `docId` INTEGER NOT NULL, `prompt` TEXT NOT NULL, `modelId` TEXT NOT NULL, `timestamp` TEXT NOT NULL, `sourcePassage` TEXT NOT NULL, `sourceStart` INTEGER NOT NULL, `sourceEnd` INTEGER NOT NULL, `imagePath` TEXT NOT NULL, `publicPath` TEXT NOT NULL)")
    }
}

@Database(
    entities = [
        ArchivePage::class, ArchivePageFts::class,
        Weave::class, DreamCapture::class, HistoryEntry::class,
        AiMemory::class,
        SessionEvent::class, CandidateMemory::class, TopicCluster::class,
        OpenLoopEntity::class, SessionCapsule::class, PromotionLog::class,
        GeneratedImage::class
    ],
    version = 6,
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
    abstract fun generatedImageDao(): GeneratedImageDao
}
