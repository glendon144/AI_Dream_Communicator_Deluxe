package com.gross.aidreamcommunicator.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ArchivePage::class, Weave::class, DreamCapture::class],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun archiveDao(): ArchiveDao
    abstract fun weaveDao(): WeaveDao
    abstract fun dreamDao(): DreamCaptureDao
}
