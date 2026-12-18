package com.gross.aidreamcommunicator.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "generated_images")
data class GeneratedImage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val docId: Long,
    val prompt: String,
    val modelId: String,
    val timestamp: String,
    val sourcePassage: String,
    val sourceStart: Int,
    val sourceEnd: Int,
    val imagePath: String,
    val publicPath: String
)

@Dao
interface GeneratedImageDao {
    @Insert
    suspend fun insert(image: GeneratedImage): Long

    @Query("SELECT * FROM generated_images WHERE docId = :docId ORDER BY timestamp DESC")
    suspend fun forDoc(docId: Long): List<GeneratedImage>

    @Query("SELECT * FROM generated_images WHERE id = :id")
    suspend fun get(id: Long): GeneratedImage?

    @Query("SELECT * FROM generated_images ORDER BY timestamp DESC LIMIT :limit")
    suspend fun recent(limit: Int = 50): List<GeneratedImage>
}
