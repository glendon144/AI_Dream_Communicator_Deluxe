package com.gross.aidreamcommunicator

/** An explicit, offline Dream pass over a user-selected passage. */
object Dream {
    private val preference = Regex("""\b(I prefer|I like|I want|I need|remember)\b.+""",RegexOption.IGNORE_CASE)
    private val loop = Regex("""\b(TODO|need to|should|next task|come back to)\b.+""",RegexOption.IGNORE_CASE)
    private val entity = Regex("""\b[A-Z][A-Za-z0-9_-]{2,}\b""")
    fun capsule(source: Long, text: String): String = buildString {
        appendLine("# Dream capsule · document #$source")
        fun section(title: String, values: List<String>) {
            appendLine("\n## $title")
            values.ifEmpty { listOf("None found") }.forEach { appendLine("- "+it.take(220)) }
        }
        section("Recurring topics",entity.findAll(text).map { it.value }.groupingBy { it }
            .eachCount().filterValues { it>1 }.entries.sortedByDescending { it.value }
            .take(10).map { it.key+" ("+it.value+")" })
        section("Possible preferences",preference.findAll(text).take(8).map { it.value }.toList())
        section("Open loops",loop.findAll(text).take(6).map { it.value }.toList())
    }
}
