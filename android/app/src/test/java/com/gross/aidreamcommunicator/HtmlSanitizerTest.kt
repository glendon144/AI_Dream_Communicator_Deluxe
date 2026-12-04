package com.gross.aidreamcommunicator

import com.gross.aidreamcommunicator.capture.HtmlSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlSanitizerTest {
    @Test
    fun stripsScriptBlocks() {
        val raw = "<p>hi</p><script>alert('x')</script><p>bye</p>"
        val out = HtmlSanitizer.sanitizeForReader(raw)
        assertFalse(out.contains("<script", ignoreCase = true))
        assertFalse(out.contains("alert"))
        assertTrue(out.contains("<p>hi</p>"))
        assertTrue(out.contains("<p>bye</p>"))
    }

    @Test
    fun stripsMultilineUppercaseScript() {
        val raw = "<SCRIPT type=\"text/javascript\">\nvar a = 1;\n</SCRIPT><div>ok</div>"
        val out = HtmlSanitizer.sanitizeForReader(raw)
        assertFalse(out.contains("SCRIPT", ignoreCase = true))
        assertTrue(out.contains("<div>ok</div>"))
    }

    @Test
    fun stripsIframes() {
        val raw = "<iframe src=\"https://evil.example/x\"></iframe><p>content</p>"
        val out = HtmlSanitizer.sanitizeForReader(raw)
        assertFalse(out.contains("iframe", ignoreCase = true))
        assertTrue(out.contains("<p>content</p>"))
    }

    @Test
    fun stripsEventHandlerAttributes() {
        val raw = "<body onload=\"steal()\"><img src=\"a.png\" onerror=\"evil()\"><p onclick='x()'>t</p></body>"
        val out = HtmlSanitizer.sanitizeForReader(raw)
        assertFalse(out.contains("onload", ignoreCase = true))
        assertFalse(out.contains("onerror", ignoreCase = true))
        assertFalse(out.contains("onclick", ignoreCase = true))
        assertTrue(out.contains("<img src=\"a.png\">"))
    }

    @Test
    fun neutralizesJavascriptHrefsButKeepsExternalLinks() {
        val raw = "<a href=\"javascript:alert(1)\">bad</a><a href=\"https://example.com/p\">good</a>"
        val out = HtmlSanitizer.sanitizeForReader(raw)
        assertFalse(out.contains("javascript:", ignoreCase = true))
        assertTrue(out.contains("href=\"#\""))
        assertTrue(out.contains("href=\"https://example.com/p\""))
    }

    @Test
    fun stripsRiskyPreloadLinksKeepsStylesheet() {
        val raw = "<link rel=\"preload\" href=\"x.js\"><link rel=\"stylesheet\" href=\"s.css\">"
        val out = HtmlSanitizer.sanitizeForReader(raw)
        assertFalse(out.contains("preload"))
        assertTrue(out.contains("stylesheet"))
    }

    @Test
    fun emptyAndPlainInput() {
        assertEquals("", HtmlSanitizer.sanitizeForReader(""))
        val plain = "<h1>Title</h1><p>Just text.</p>"
        assertEquals(plain, HtmlSanitizer.sanitizeForReader(plain))
    }
}
