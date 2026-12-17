package com.gross.aidreamcommunicator.ai

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import org.json.JSONObject

@Entity(tableName = "ai_memory")
data class AiMemory(
    @PrimaryKey val key: String,
    val value: String // JSON string
)

@Dao
interface AiMemoryDao {
    @Query("SELECT value FROM ai_memory WHERE `key` = :key LIMIT 1")
    suspend fun getRaw(key: String): String?

    @Query("SELECT * FROM ai_memory WHERE `key` = :key LIMIT 1")
    suspend fun get(key: String): AiMemory?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun set(memory: AiMemory)

    @Query("DELETE FROM ai_memory WHERE `key` = :key")
    suspend fun delete(key: String)
}

object AiMemoryHelper {
    fun getMemoryJson(raw: String?): Map<String, Any> {
        if (raw == null) return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, Any>()
            for (k in obj.keys()) map[k] = obj.get(k)
            map
        } catch (_: Exception) { emptyMap() }
    }

    fun buildPreamble(mem: Map<String, Any>): String {
        if (mem.isEmpty()) return ""
        val parts = mutableListOf<String>()
        (mem["persona"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add("Persona: $it") }
        (mem["style"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add("Style: $it") }
        val rules = mem["rules"]
        val rulesStr = when (rules) {
            is List<*> -> rules.filterIsInstance<String>().joinToString("; ")
            is String -> rules
            else -> null
        }
        if (!rulesStr.isNullOrBlank()) parts.add("Rules: $rulesStr")
        return parts.joinToString("\n").trim()
    }
}
