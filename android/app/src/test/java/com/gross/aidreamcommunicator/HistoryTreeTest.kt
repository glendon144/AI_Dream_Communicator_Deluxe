package com.gross.aidreamcommunicator

import com.gross.aidreamcommunicator.data.HistoryEntry
import com.gross.aidreamcommunicator.ui.HistoryNode
import com.gross.aidreamcommunicator.ui.HistoryTree
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTreeTest {
    private fun entry(id: Long, url: String, at: String) =
        HistoryEntry(id = id, url = url, title = "t$id", visitedAt = at)

    @Test
    fun domainOfExtractsHost() {
        assertEquals("example.com", HistoryTree.domainOf("https://example.com/page"))
        assertEquals("example.com", HistoryTree.domainOf("http://EXAMPLE.com:8080/x"))
        assertEquals("sub.example.com", HistoryTree.domainOf("https://sub.example.com/"))
    }

    @Test
    fun domainOfFallsBackForBadUrls() {
        assertEquals(HistoryTree.UNKNOWN_DOMAIN, HistoryTree.domainOf("not a url"))
        assertEquals(HistoryTree.UNKNOWN_DOMAIN, HistoryTree.domainOf(""))
        assertEquals(HistoryTree.UNKNOWN_DOMAIN, HistoryTree.domainOf("about:blank"))
    }

    @Test
    fun emptyListBuildsEmpty() {
        assertTrue(HistoryTree.build(emptyList()).isEmpty())
    }

    @Test
    fun groupsByDomainWithCountsCollapsedByDefault() {
        val entries = listOf(
            entry(1, "https://a.com/1", "2026-12-04T01:00:00Z"),
            entry(2, "https://b.com/1", "2026-12-04T02:00:00Z"),
            entry(3, "https://a.com/2", "2026-12-04T03:00:00Z")
        )
        val nodes = HistoryTree.build(entries)
        // Most-recent domain first (a.com @03:00), both collapsed
        assertEquals(2, nodes.size)
        assertEquals(HistoryNode.Header("a.com", 2, false), nodes[0])
        assertEquals(HistoryNode.Header("b.com", 1, false), nodes[1])
    }

    @Test
    fun expandedDomainEmitsPagesNewestFirst() {
        val entries = listOf(
            entry(1, "https://a.com/old", "2026-12-04T01:00:00Z"),
            entry(2, "https://a.com/new", "2026-12-04T03:00:00Z")
        )
        val nodes = HistoryTree.build(entries, setOf("a.com"))
        assertEquals(3, nodes.size)
        assertEquals(HistoryNode.Header("a.com", 2, true), nodes[0])
        assertEquals(HistoryNode.Page(entries[1]), nodes[1])
        assertEquals(HistoryNode.Page(entries[0]), nodes[2])
    }

    @Test
    fun unknownExpandedDomainIsIgnored() {
        val entries = listOf(entry(1, "https://a.com/1", "2026-12-04T01:00:00Z"))
        val nodes = HistoryTree.build(entries, setOf("nope.com"))
        assertEquals(listOf(HistoryNode.Header("a.com", 1, false)), nodes)
    }

    @Test
    fun repeatVisitsAllAppear() {
        val entries = listOf(
            entry(1, "https://a.com/x", "2026-12-04T01:00:00Z"),
            entry(2, "https://a.com/x", "2026-12-04T02:00:00Z")
        )
        val nodes = HistoryTree.build(entries, setOf("a.com"))
        assertEquals(3, nodes.size)
        assertEquals(HistoryNode.Header("a.com", 2, true), nodes[0])
    }
}
