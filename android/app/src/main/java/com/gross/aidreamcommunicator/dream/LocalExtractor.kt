package com.gross.aidreamcommunicator.dream

/**
 * Port of PiKit/modules/dream.py LocalExtractor (v1).
 * Deliberately simple: recurrence, phrase detection, lightweight heuristics.
 * No LLM calls.
 */
class LocalExtractor {

    // Mirrors dream.py PREFERENCE_PATTERNS (5 regexes, case-insensitive, group 0)
    private val preferencePatterns = listOf(
        Regex("""\bI prefer\b(.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bI like\b(.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bI want\b(.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bI need\b(.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bremember\b(.+)""", RegexOption.IGNORE_CASE)
    )

    private val openLoopPatterns = listOf(
        Regex("""\bTODO\b[:\- ](.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bneed to\b(.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bshould\b(.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bnext task\b[:\- ](.+)""", RegexOption.IGNORE_CASE),
        Regex("""\bcome back to\b(.+)""", RegexOption.IGNORE_CASE)
    )

    private val entityPattern = Regex("""\b[A-Z][A-Za-z0-9_\-]{2,}\b""")

    private val stopWords = setOf(
        "this","that","with","from","have","will","would","there","their",
        "about","which","into","should","could","while","where","being"
    )

    data class Memory(val type: String, val subject: String, val predicate: String, val objectText: String, val confidence: Double)
    data class OpenLoop(val description: String, val confidence: Double)
    data class Extraction(
        val topics: List<String>,
        val memories: List<Memory>,
        val openLoops: List<OpenLoop>,
        val salience: Double,
        val textClean: String,
        val lower: String
    )

    fun extract(text: String): Extraction {
        val textClean = text.split(Regex("\\s+")).joinToString(" ").trim()
        val lower = textClean.lowercase()
        val topics = extractTopics(textClean)
        val memories = extractCandidateMemories(textClean)
        val openLoops = extractOpenLoops(textClean)
        val salience = computeSalience(textClean, topics, memories, openLoops)
        return Extraction(topics, memories, openLoops, salience, textClean, lower)
    }

    private fun extractTopics(text: String): List<String> {
        val entities = entityPattern.findAll(text).map { it.value }.filter { it.length > 2 }.toList()
        val words = Regex("""\b[a-zA-Z][a-zA-Z0-9_\-]{3,}\b""").findAll(text.lowercase()).map { it.value }.toList()
        val counts = mutableMapOf<String, Int>()
        for (w in words) {
            if (w in stopWords) continue
            counts[w] = (counts[w] ?: 0) + 1
        }
        val repeated = counts.filter { it.value >= 2 }.keys
        val combined = (entities + repeated).toSet().sorted()
        return combined.take(12)
    }

    private fun extractCandidateMemories(text: String): List<Memory> {
        val memories = mutableListOf<Memory>()
        for (pat in preferencePatterns) {
            for (m in pat.findAll(text)) {
                val fragment = m.value.trim()
                memories.add(Memory("preference", "user", "expressed", fragment, 0.75))
            }
        }
        if ("project" in text.lowercase()) {
            memories.add(Memory("project", "session", "mentions", text.take(180), 0.60))
        }
        if ("sqlite" in text.lowercase()) {
            memories.add(Memory("technical_fact", "session", "mentions", "SQLite is relevant in current work.", 0.65))
        }
        return memories.take(8)
    }

    private fun extractOpenLoops(text: String): List<OpenLoop> {
        val loops = mutableListOf<OpenLoop>()
        for (pat in openLoopPatterns) {
            for (m in pat.findAll(text)) {
                val desc = m.value.trim()
                loops.add(OpenLoop(desc.take(220), 0.72))
            }
        }
        if ("let's write" in text.lowercase()) {
            loops.add(OpenLoop("Implementation work has been requested.", 0.80))
        }
        return loops.take(6)
    }

    private fun computeSalience(text: String, topics: List<String>, memories: List<Memory>, openLoops: List<OpenLoop>): Double {
        var base = minOf(text.length / 300.0, 1.0) * 0.25
        base += minOf(topics.size * 0.05, 0.30)
        base += minOf(memories.size * 0.10, 0.25)
        base += minOf(openLoops.size * 0.10, 0.20)
        val rounded = minOf(base, 1.0)
        return Math.round(rounded * 1000.0) / 1000.0
    }
}
