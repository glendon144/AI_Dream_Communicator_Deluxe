package com.gross.aidreamcommunicator.dream

import com.gross.aidreamcommunicator.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Port of PiKit/modules/dream.py DreamProcessor.
 * Queue + batch processing + salience → topic/memory/loop entities + session capsule.
 * No LLM calls.
 */
class DreamProcessor(
    private val db: AppDatabase,
    private val idleSeconds: Long = 300,
    private val loopSleepMs: Long = 3000
) {
    private val extractor = LocalExtractor()
    private val eventQueue = ConcurrentLinkedQueue<DreamEvent>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var authorized = false
    @Volatile private var lastActivityMs = System.currentTimeMillis()
    @Volatile private var running = false

    data class DreamEvent(
        val eventType: String,
        val sourceDocId: Long?,
        val contentSnippet: String,
        val metadataJson: String? = null
    )

    fun authorize(enabled: Boolean) {
        authorized = enabled
        lastActivityMs = System.currentTimeMillis()
    }

    fun isAuthorized(): Boolean = authorized

    fun noteUserActivity() {
        lastActivityMs = System.currentTimeMillis()
    }

    fun addEvent(eventType: String, contentSnippet: String, sourceDocId: Long? = null, metadataJson: String? = null) {
        noteUserActivity()
        eventQueue.add(DreamEvent(eventType, sourceDocId, contentSnippet.take(4000), metadataJson))
    }

    fun start() {
        if (running) return
        running = true
        scope.launch {
            while (running) {
                try {
                    flushQueue()
                    processUnprocessed()
                    if (authorized && idleLongEnough()) {
                        buildSessionCapsule()
                        lastActivityMs = System.currentTimeMillis()
                    }
                } catch (e: Exception) {
                    println("[DreamProcessor] Error: $e")
                }
                delay(loopSleepMs)
            }
        }
    }

    fun stop() { running = false }

    suspend fun forceDreamPass(): String {
        flushQueue()
        processUnprocessed()
        return buildSessionCapsule()
    }

    suspend fun getLatestCapsule(): String? = db.sessionCapsuleDao().latestCapsule()

    private fun idleLongEnough(): Boolean = (System.currentTimeMillis() - lastActivityMs) >= idleSeconds * 1000

    private fun nowStr(): String = DateTimeFormatter.ISO_INSTANT.format(Instant.now()).let { it.replace("Z","") }.take(19).let { it.replace("T"," ") }.ifEmpty { Instant.now().toString().take(19) }

    // Use Instant for ISO
    private fun nowIso(): String = Instant.now().toString()

    private fun sha1(text: String): String {
        val md = MessageDigest.getInstance("SHA-1")
        return md.digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private suspend fun flushQueue() {
        while (true) {
            val ev = eventQueue.poll() ?: break
            db.sessionEventDao().insert(
                SessionEvent(
                    timestamp = nowIso(),
                    eventType = ev.eventType,
                    sourceDocId = ev.sourceDocId,
                    contentSnippet = ev.contentSnippet,
                    contentHash = sha1(ev.contentSnippet),
                    metadataJson = ev.metadataJson,
                    processedFlag = 0
                )
            )
        }
    }

    private suspend fun processUnprocessed() {
        val rows = db.sessionEventDao().fetchUnprocessed(50)
        if (rows.isEmpty()) return
        val ids = mutableListOf<Long>()
        for (row in rows) {
            val extracted = extractor.extract(row.contentSnippet)
            val salience = extracted.salience
            for (topic in extracted.topics) {
                upsertTopic(topic, salience)
            }
            for (mem in extracted.memories) {
                db.candidateMemoryDao().insert(
                    CandidateMemory(
                        createdAt = nowIso(), updatedAt = nowIso(),
                        memoryType = mem.type, subject = mem.subject, predicate = mem.predicate,
                        objectText = mem.objectText, confidence = mem.confidence,
                        salience = salience,
                        sourceEventIds = JSONArray(listOf(row.id)).toString()
                    )
                )
            }
            for (loop in extracted.openLoops) {
                val related = if (row.sourceDocId != null) JSONArray(listOf(row.sourceDocId)).toString() else JSONArray().toString()
                val existing = db.openLoopDao().findByDescription(loop.description)
                if (existing != null) {
                    val oldSet = try { JSONArray(existing.relatedDocIds).let { arr -> (0 until arr.length()).map { arr.getLong(it) }.toSet() } } catch (_: Exception) { emptySet() }
                    val newSet = if (row.sourceDocId != null) oldSet + row.sourceDocId else oldSet
                    db.openLoopDao().updateLoop(
                        existing.id, nowIso(), JSONArray(newSet.sorted()).toString(),
                        maxOf(loop.confidence, existing.priority), maxOf(loop.confidence, existing.confidence)
                    )
                } else {
                    db.openLoopDao().insert(
                        OpenLoopEntity(
                            createdAt = nowIso(), updatedAt = nowIso(),
                            description = loop.description,
                            relatedDocIds = related,
                            priority = salience, confidence = loop.confidence
                        )
                    )
                }
            }
            ids.add(row.id)
        }
        db.sessionEventDao().markProcessed(ids)
    }

    private suspend fun upsertTopic(label: String, salienceDelta: Double) {
        val dao = db.topicClusterDao()
        val existing = dao.getByLabel(label)
        if (existing != null) {
            val oldKeywords = try { JSONArray(existing.keywordsJson).let { arr -> (0 until arr.length()).map { arr.getString(it) }.toSet() } } catch (_: Exception) { setOf(label) }
            val merged = (oldKeywords + label).sorted()
            dao.updateCluster(existing.id, JSONArray(merged).toString(), existing.occurrenceCount + 1, nowIso(), existing.salience + 0.05 + salienceDelta)
        } else {
            dao.insert(TopicCluster(label = label, keywordsJson = JSONArray(listOf(label)).toString(), occurrenceCount = 1, firstSeen = nowIso(), lastSeen = nowIso(), salience = 0.05 + salienceDelta))
        }
    }

    private suspend fun buildSessionCapsule(): String {
        val topics = db.topicClusterDao().top(8)
        val loops = db.openLoopDao().openLoops(6)
        val memories = db.candidateMemoryDao().recentCandidates(8)
        val lines = mutableListOf<String>()
        lines.add("Dream Capsule")
        lines.add("Generated: ${nowIso()}")
        lines.add("")
        if (topics.isNotEmpty()) {
            lines.add("Top topics:")
            for (r in topics) lines.add("- ${r.label} (count=${r.occurrenceCount}, salience=${"%.2f".format(r.salience)})")
            lines.add("")
        }
        if (memories.isNotEmpty()) {
            lines.add("Candidate memories:")
            for (r in memories) lines.add("- [${r.memoryType}] ${r.objectText} (confidence=${"%.2f".format(r.confidence)}, salience=${"%.2f".format(r.salience)})")
            lines.add("")
        }
        if (loops.isNotEmpty()) {
            lines.add("Open loops:")
            for (r in loops) lines.add("- ${r.description} (priority=${"%.2f".format(r.priority)}, confidence=${"%.2f".format(r.confidence)})")
            lines.add("")
        }
        val capsuleText = lines.joinToString("\n").trim()
        val expiry = Instant.now().plus(72, ChronoUnit.HOURS).toString()
        db.sessionCapsuleDao().insert(SessionCapsule(createdAt = nowIso(), scope = "current_session", capsuleText = capsuleText, sourceEventIds = JSONArray().toString(), expiryTime = expiry))
        return capsuleText
    }
}
