package com.gross.aidreamcommunicator.opml

import org.junit.Assert.*
import org.junit.Test

class OpmlEngineTest {
    @Test fun stripsIllegalXmlChars() {
        val s = "hello\u0000world\u0001 \u0009 ok \u001F"
        val out = OpmlEngine.xmlStripIllegal(s)
        assertFalse('\u0000' in out)
        assertFalse('\u0001' in out)
        assertTrue('\u0009' in out) // tab allowed
    }

    @Test fun escapesXml() {
        assertEquals("&lt;a &amp; b&gt;", OpmlEngine.xmlEscape("<a & b>"))
        assertEquals("&quot;", OpmlEngine.xmlEscape("\""))
    }

    @Test fun headingsFromHtml() {
        val html = "<h1>Title</h1><p>hi</p><h2>Sub <span>section</span></h2><h2>Second</h2>"
        val h = OpmlEngine.headingsFromHtml(html)
        assertEquals(3, h.size)
        assertEquals(1, h[0].level)
        assertEquals("Title", h[0].text)
        assertEquals("Sub section", h[1].text)
    }

    @Test fun outlineToXmlEscapesAndNests() {
        val doc = OpmlEngine.OpmlDocument(title = "Test & Archive", ownerName = "Glen")
        val top = OpmlEngine.Outline(text = "Page <1>", attrs = mapOf("url" to "https://example.com?a=1&b=2"))
        top.add(OpmlEngine.Outline("Snippet: hi & there"))
        val h = OpmlEngine.Outline("Heading")
        top.add(h)
        doc.add(top)
        val xml = doc.toXml()
        assertTrue(xml.contains("&lt;1&gt;"))
        assertTrue(xml.contains("&amp;"))
        assertTrue(xml.startsWith("<?xml"))
        assertTrue(xml.contains("<outline"))
    }

    @Test fun parseSimpleOpmlRoundTrip() {
        val doc = OpmlEngine.OpmlDocument(title = "Archive")
        val o = OpmlEngine.Outline("My Page", attrs = mapOf("url" to "https://example.com", "captured_at" to "2025-01-01"))
        doc.add(o)
        val xml = doc.toXml()
        val parsed = OpmlEngine.parseOpml(xml)
        assertEquals(1, parsed.size)
        assertEquals("My Page", parsed[0].text)
        assertEquals("https://example.com", parsed[0].attrs["url"])
    }
}
