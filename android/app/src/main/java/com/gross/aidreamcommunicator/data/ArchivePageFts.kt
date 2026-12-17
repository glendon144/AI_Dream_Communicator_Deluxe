package com.gross.aidreamcommunicator.data

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

@Fts4(contentEntity = ArchivePage::class)
@Entity(tableName = "archive_pages_fts")
data class ArchivePageFts(
    @PrimaryKey
    val rowid: Long,
    val title: String,
    val url: String,
    val snippet: String,
    val html: String,
    val cleanHtml: String
)
