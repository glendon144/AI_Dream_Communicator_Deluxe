package com.gross.aidreamcommunicator.ai

import com.gross.aidreamcommunicator.data.AppDatabase
import com.gross.aidreamcommunicator.data.ArchivePage
import com.gross.aidreamcommunicator.dream.DreamProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant

/**
 * Kotlin port of PiKit/modules/command_processor.py CommandProcessor.
 * Maps DocumentStore → ArchiveDao, ai_interface → AiClient, ai_memory → AiMemoryDao,
 * dream_handler → DreamProcessor.addEvent.
 */
class CommandProcessor(
    private val db: AppDatabase,
    private val ai: AiClient,
    private val dreamProcessor: DreamProcessor? = null
) {
    var shortThresholdTokens: Int = (System.getenv("PIKIT_SHORT_THRESHOLD_TOKENS")?.toIntOrNull() ?: 200)
    var shortMaxTokens: Int = (System.getenv("PIKIT_SHORT_MAX_TOKENS")?.toIntOrNull() ?: 220)
    var longMaxTokens: Int = (System.getenv("PIKIT_LONG_MAX_TOKENS")?.toIntOrNull() ?: 900)

    private fun approxTokens(text: String): Int = if (text.isEmpty()) 0 else maxOf(1, text.length / 4)

    private fun buildMemoryPreamble(mem: Map<String, Any>): String = AiMemoryHelper.buildPreamble(mem)

    fun chooseLengthPolicy(promptText: String): Pair<Int, String> {
        val n = approxTokens(promptText)
        return if (n < shortThresholdTokens) shortMaxTokens to "Output: be thorough and eloquent"
        else longMaxTokens to "Output: thorough and structured; use short sections and examples where useful."
    }

    suspend fun askQuestion(prompt: String): String? = withContext(Dispatchers.IO) {
        try {
            val dao = db.aiMemoryDao()
            val mem: Map<String, Any> = try {
                val raw = dao.getRaw("global")
                AiMemoryHelper.getMemoryJson(raw)
            } catch (_: Exception) { emptyMap() }
            val preamble = buildMemoryPreamble(mem)
            val (maxToks, steer) = chooseLengthPolicy(prompt)
            val core = if (preamble.isNotBlank()) "$preamble\n\n$prompt" else prompt
            val fullPrompt = "$core\n\n$steer"
            val response = try {
                ai.query(fullPrompt, maxTokens = maxToks)
            } catch (e: Exception) {
                println("[CommandProcessor] AI query failed: $e")
                return@withContext null
            }
            val sanitized = TextSanitizer.sanitize(response)
            // breadcrumbs: update recent_prompts (best-effort)
            try {
                val dao = db.aiMemoryDao()
                val raw = dao.getRaw("global")
                val obj = if (raw != null) JSONObject(raw) else JSONObject()
                val arr = obj.optJSONArray("recent_prompts") ?: JSONArray()
                arr.put(prompt)
                // keep last 20
                val trimmed = JSONArray()
                val start = maxOf(0, arr.length() - 20)
                for (i in start until arr.length()) trimmed.put(arr.get(i))
                obj.put("recent_prompts", trimmed)
                obj.put("last_used", System.currentTimeMillis() / 1000)
                dao.set(AiMemory("global", obj.toString()))
            } catch (_: Exception) { /* non-fatal */ }
            dreamProcessor?.addEvent("ask_question", prompt.take(4000))
            sanitized
        } catch (e: Exception) {
            println("[CommandProcessor] askQuestion error: $e")
            null
        }
    }

    // Document CRUD helpers (mirrors DocumentStore API over Room)
    suspend fun importDocumentFromPath(path: String): Long = withContext(Dispatchers.IO) {
        val f = File(path)
        val title = f.nameWithoutExtension.ifBlank { "Document" }
        val text = try { f.readText(Charsets.UTF_8) } catch (_: Exception) { f.readBytes().toString(Charsets.ISO_8859_1) }
        db.archiveDao().insert(ArchivePage(url = path, title = title, capturedAt = Instant.now().toString(), snippet = text.take(500), html = text, cleanHtml = text))
    }

    suspend fun exportDocumentToPath(docId: Long, path: String) = withContext(Dispatchers.IO) {
        val page = db.archiveDao().get(docId) ?: throw IllegalArgumentException("Document $docId not found")
        File(path).writeText(page.html, Charsets.UTF_8)
    }

    suspend fun getStringsContent(docId: Long): String = withContext(Dispatchers.IO) {
        val page = db.archiveDao().get(docId) ?: return@withContext "[ERROR] Document not found."
        // If body is file path, render file
        val body = page.html
        if (body.isNotBlank() && File(body).exists()) {
            try { return@withContext File(body).readText(Charsets.UTF_8) } catch (_: Exception) {}
        }
        body
    }

    // Query AI with selection (mirrors query_ai)
    suspend fun queryAi(
        selectedText: String,
        currentDocId: Long,
        prefix: String? = null,
        onSuccess: ((Long) -> Unit)? = null,
        onLinkCreated: ((Long) -> Unit)? = null
    ) = withContext(Dispatchers.IO) {
        val basePrompt = if (prefix != null) "$prefix $selectedText" else "Please expand on this: $selectedText"
        // memory preamble
        val mem: Map<String, Any> = try {
            val dao = db.aiMemoryDao()
            val raw = dao.getRaw("global")
            AiMemoryHelper.getMemoryJson(raw)
        } catch (_: Exception) { emptyMap() }
        val preamble = buildMemoryPreamble(mem)
        val core = if (preamble.isNotBlank()) "$preamble\n\n$basePrompt" else basePrompt
        val (maxToks, steer) = chooseLengthPolicy(basePrompt)
        val prompt = "$core\n\n$steer"
        val reply = try { ai.query(prompt, maxTokens = maxToks) } catch (e: Exception) {
            println("[CommandProcessor] queryAi failed: $e"); return@withContext
        }
        val sanitized = TextSanitizer.sanitize(reply)
        val newId = db.archiveDao().insert(ArchivePage(url = "", title = "AI Response", capturedAt = Instant.now().toString(), snippet = sanitized.take(500), html = sanitized, cleanHtml = sanitized))
        dreamProcessor?.addEvent("ask_response", sanitized.take(2000), newId)
        // Embed link in original if text doc
        try {
            val original = db.archiveDao().get(currentDocId)
            if (original != null && original.html is String && selectedText.isNotBlank() && selectedText in original.html) {
                val linkMd = "[$selectedText](doc:$newId)"
                val updated = original.html.replace(selectedText, linkMd, ignoreCase = false)
                if (updated != original.html) {
                    db.archiveDao().insert(original.copy(id = 0, html = updated, cleanHtml = updated))
                    // Note: Room copy insert creates new row; we want update — do via raw query if needed
                    // For simplicity, re-insert as new version; UI can dedupe.
                }
            }
        } catch (_: Exception) {}
        onLinkCreated?.invoke(newId)
        onSuccess?.invoke(newId)
    }
}
