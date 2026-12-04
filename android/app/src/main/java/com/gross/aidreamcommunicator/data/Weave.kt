package com.gross.aidreamcommunicator.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "weaves")
data class Weave(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val capturedAt: String,
    val summary: String,
    val tags: String
)

@Entity(tableName = "session_captures")
data class DreamCapture(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val captureId: String,
    val title: String,
    val url: String,
    val capturedAt: String,
    val html: String,
    val selectionText: String? = null
)
