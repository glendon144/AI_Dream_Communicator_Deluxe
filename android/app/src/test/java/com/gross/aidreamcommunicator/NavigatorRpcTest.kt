package com.gross.aidreamcommunicator

import com.gross.aidreamcommunicator.network.NavigatorRpc
import com.gross.aidreamcommunicator.network.RpcException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NavigatorRpcTest {
    @get:Rule
    val tmp = TemporaryFolder()

    // --- normalizeUrl ---

    @Test
    fun normalizePrependsHttps() {
        assertEquals("https://example.com", NavigatorRpc.normalizeUrl("example.com"))
        assertEquals("https://example.com/x", NavigatorRpc.normalizeUrl("  example.com/x  "))
    }

    @Test
    fun normalizeKeepsScheme() {
        assertEquals("http://example.com", NavigatorRpc.normalizeUrl("http://example.com"))
        assertEquals("https://a.b/c", NavigatorRpc.normalizeUrl("https://a.b/c"))
    }

    // --- validateFetchUrl ---

    @Test
    fun allowsPublicHttpHttps() {
        assertEquals("https://example.com/p", NavigatorRpc.validateFetchUrl("https://example.com/p"))
        assertEquals("http://example.com/", NavigatorRpc.validateFetchUrl("http://example.com/"))
    }

    @Test
    fun blocksNonHttpSchemes() {
        for (url in listOf("file:///etc/passwd", "ftp://example.com/f", "javascript:alert(1)", "not a url")) {
            try {
                NavigatorRpc.validateFetchUrl(url)
                fail("should block $url")
            } catch (e: RpcException) {
                assertEquals(-32007, e.code)
            }
        }
    }

    @Test
    fun blocksLoopbackPrivateAndMetadata() {
        for (url in listOf(
            "http://127.0.0.1/x",
            "http://localhost/x",
            "http://0.0.0.0/x",
            "http://169.254.169.254/latest/",
            "http://192.168.1.1/admin",
            "http://10.0.0.5/"
        )) {
            try {
                NavigatorRpc.validateFetchUrl(url)
                fail("should block $url")
            } catch (e: RpcException) {
                assertEquals(-32007, e.code)
            }
        }
    }

    // --- validateOutPath ---

    @Test
    fun blocksTraversalAndEnforcesOpml() {
        try {
            NavigatorRpc.validateOutPath(tmp.root, "../../evil.opml")
            fail("should block ..")
        } catch (e: RpcException) {
            assertEquals(-32007, e.code)
        }
        try {
            NavigatorRpc.validateOutPath(tmp.root, "evil.txt")
            fail("should block non-opml")
        } catch (e: RpcException) {
            assertEquals(-32007, e.code)
        }
    }

    @Test
    fun acceptsSafeRelativeOpml() {
        val out = NavigatorRpc.validateOutPath(tmp.root, "archive_export.opml")
        assertTrue(out.path.startsWith(tmp.root.canonicalPath))
        assertEquals("opml", out.extension.lowercase())
    }
}
