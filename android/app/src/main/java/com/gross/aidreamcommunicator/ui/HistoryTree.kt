package com.gross.aidreamcommunicator.ui

import com.gross.aidreamcommunicator.data.HistoryEntry
import java.net.URI

/** Flat rows for the Memory tree: domain headers with child page rows. */
sealed interface HistoryNode {
    data class Header(val domain: String, val count: Int, val expanded: Boolean) : HistoryNode
    data class Page(val entry: HistoryEntry) : HistoryNode
}

object HistoryTree {
    const val UNKNOWN_DOMAIN = "(other)"

    /** Host of [url], or [UNKNOWN_DOMAIN] when unparseable. Pure JVM. */
    fun domainOf(url: String): String {
        return try {
            URI(url).host?.lowercase()?.ifEmpty { null } ?: UNKNOWN_DOMAIN
        } catch (_: Exception) {
            UNKNOWN_DOMAIN
        }
    }

    /**
     * Group [entries] by domain. Domains sort by most-recent visit first;
     * pages within a domain sort most-recent first. Domains in [expanded]
     * emit their child rows, others emit only the header.
     */
    fun build(entries: List<HistoryEntry>, expanded: Set<String> = emptySet()): List<HistoryNode> {
        if (entries.isEmpty()) return emptyList()
        val groups = entries.groupBy { domainOf(it.url) }
        val orderedDomains = groups.keys.sortedByDescending { domain ->
            groups.getValue(domain).maxOf { it.visitedAt }
        }
        val out = mutableListOf<HistoryNode>()
        for (domain in orderedDomains) {
            val pages = groups.getValue(domain).sortedByDescending { it.visitedAt }
            val isExpanded = domain in expanded
            out += HistoryNode.Header(domain, pages.size, isExpanded)
            if (isExpanded) for (page in pages) out += HistoryNode.Page(page)
        }
        return out
    }
}
