package com.gross.aidreamcommunicator.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "archive_pages")
data class ArchivePage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val capturedAt: String,
    val snippet: String,
    val html: String,
    val cleanHtml: String,
    val captureType: String = "page",
    val selectionText: String? = null,
    val summary: String? = null,
    val tags: String? = null,
    val note: String? = null
)
