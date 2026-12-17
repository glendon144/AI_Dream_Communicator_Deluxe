package com.gross.aidreamcommunicator.opml

import android.content.Context
import com.gross.aidreamcommunicator.data.AppDatabase
import com.gross.aidreamcommunicator.data.ArchivePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.FileInputStream
import java.io.StringReader
import java.io.StringWriter
import java.time.Instant

/**
 * Port of ai_navigator/aopmlengine.py for Android using XmlPullParser.
 * Exports archive_pages → OPML and imports OPML → archive_pages.
 * Every string is XML 1.0-safe (control chars stripped, entities escaped).
 */
object OpmlEngine {

    // ---- XML safety (mirrors _xml_strip_illegal + saxutils.escape) ----
    fun xmlStripIllegal(s: String): String {
        if (s.isEmpty()) return ""
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val ok = cp == 0x9 || cp == 0xA || cp == 0xD ||
                    (cp in 0x20..0xD7FF) || (cp in 0xE000..0xFFFD) || (cp in 0x10000..0x10FFFF)
            if (ok) out.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    fun xmlEscape(s: String): String {
        val stripped = xmlStripIllegal(s)
        return stripped.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private val H_LEVEL = Regex("^h([1-6])$", RegexOption.IGNORE_CASE)
    private val headingTagRe = Regex("<h([1-6])[^>]*>(.*?)</h[1-6]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val tagStripRe = Regex("<[^>]+>")

    data class Heading(val level: Int, val text: String)

    fun headingsFromHtml(html: String): List<Heading> {
        if (html.isBlank()) return emptyList()
        val out = mutableListOf<Heading>()
        for (m in headingTagRe.findAll(html)) {
            val lvl = m.groupValues[1].toIntOrNull() ?: continue
            val raw = m.groupValues[2].replace(tagStripRe, " ").replace(Regex("\\s+"), " ").trim()
            if (raw.isNotEmpty()) out.add(Heading(lvl, raw))
        }
        return out
    }

    // Minimal outline tree for export
    data class Outline(val text: String, val attrs: Map<String, String> = emptyMap(), val children: MutableList<Outline> = mutableListOf()) {
        fun add(child: Outline) { children.add(child) }
        fun toXml(indent: Int = 2, level: Int = 0): String {
            val pad = " ".repeat(indent * level)
            val allAttrs = mutableMapOf("text" to xmlEscape(text))
            for ((k, v) in attrs) allAttrs[k] = xmlEscape(v)
            val attrStr = allAttrs.entries.joinToString(" ") { (k, v) -> "$k=\"$v\"" }
            if (children.isEmpty()) return "$pad<outline $attrStr/>\n"
            val sb = StringBuilder()
            sb.append("$pad<outline $attrStr>\n")
            for (c in children) sb.append(c.toXml(indent, level + 1))
            sb.append("$pad</outline>\n")
            return sb.toString()
        }
    }

    data class OpmlDocument(val title: String, val ownerName: String? = null, val dateCreated: String = Instant.now().toString(), val outlines: MutableList<Outline> = mutableListOf()) {
        fun add(o: Outline) { outlines.add(o) }
        fun toXml(indent: Int = 2): String {
            val sb = StringBuilder()
            sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            sb.append("<opml version=\"2.0\">\n")
            sb.append("  <head>\n")
            sb.append("    <title>${xmlEscape(title)}</title>\n")
            sb.append("    <dateCreated>${xmlEscape(dateCreated)}</dateCreated>\n")
            sb.append("    <generator>AI Navigator OPML Engine</generator>\n")
            if (ownerName != null) sb.append("    <ownerName>${xmlEscape(ownerName)}</ownerName>\n")
            sb.append("  </head>\n")
            sb.append("  <body>\n")
            for (o in outlines) sb.append(o.toXml(indent, level = 1))
            sb.append("  </body>\n</opml>\n")
            return sb.toString()
        }
    }

    private fun attachHeadings(parent: Outline, html: String) {
        val nodes = headingsFromHtml(html)
        if (nodes.isEmpty()) return
        val stack = mutableListOf<Pair<Int, Outline>>()
        for ((level, text) in nodes) {
            val node = Outline(text)
            while (stack.isNotEmpty() && level <= stack.last().first) stack.removeAt(stack.lastIndex)
            if (stack.isEmpty()) parent.add(node) else stack.last().second.add(node)
            stack.add(level to node)
        }
    }

    /** Export all archive_pages to OPML file atomically. Returns XML string. */
    suspend fun exportArchiveToOpml(context: Context, db: AppDatabase, outPath: String, ownerName: String? = null): String = withContext(Dispatchers.IO) {
        val pages = db.archiveDao().list(limit = 10000, offset = 0)
        val doc = OpmlDocument(title = "AI Navigator Archive", ownerName = ownerName)
        // already ordered by capturedAt DESC from DAO
        for (p in pages) {
            val title = p.title.ifBlank { p.url.ifBlank { "(untitled)" } }
            val top = Outline(text = title, attrs = mapOf("url" to p.url, "captured_at" to p.capturedAt, "_local_id" to p.id.toString()))
            if (p.snippet.isNotBlank()) top.add(Outline(text = "Snippet: ${p.snippet.take(200)}"))
            val body = if (p.cleanHtml.isNotBlank()) p.cleanHtml else p.html
            if (body.isNotBlank()) attachHeadings(top, body)
            doc.add(top)
        }
        val xml = doc.toXml()
        val outFile = File(outPath)
        val tmp = File("$outPath.tmp")
        tmp.parentFile?.mkdirs()
        tmp.writeText(xml, Charsets.UTF_8)
        // atomic replace
        if (outFile.exists()) outFile.delete()
        if (!tmp.renameTo(outFile)) {
            // fallback: copy
            tmp.copyTo(outFile, overwrite = true)
            tmp.delete()
        }
        xml
    }

    /** Export using raw db path (for parity with desktop cli) */
    suspend fun exportArchiveToOpml(db: AppDatabase, outPath: String, ownerName: String? = null): String {
        val pages = db.archiveDao().list(limit = 10000, offset = 0)
        val doc = OpmlDocument(title = "AI Navigator Archive", ownerName = ownerName)
        for (p in pages) {
            val title = p.title.ifBlank { p.url.ifBlank { "(untitled)" } }
            val top = Outline(text = title, attrs = mapOf("url" to p.url, "captured_at" to p.capturedAt, "_local_id" to p.id.toString()))
            if (p.snippet.isNotBlank()) top.add(Outline(text = "Snippet: ${p.snippet.take(200)}"))
            val body = if (p.cleanHtml.isNotBlank()) p.cleanHtml else p.html
            if (body.isNotBlank()) attachHeadings(top, body)
            doc.add(top)
        }
        val xml = doc.toXml()
        val outFile = File(outPath)
        val tmp = File("$outPath.tmp")
        tmp.parentFile?.mkdirs()
        tmp.writeText(xml, Charsets.UTF_8)
        if (outFile.exists()) outFile.delete()
        if (!tmp.renameTo(outFile)) { tmp.copyTo(outFile, overwrite = true); tmp.delete() }
        return xml
    }

    // ---- Import ----
    data class ParsedOutline(val text: String, val attrs: Map<String, String>, val children: List<ParsedOutline>)

    fun parseOpml(xml: String): List<ParsedOutline> {
        // Use standard JVM DOM parser so unit tests run without Android's mocked XmlPullParser
        return try {
            parseWithDom(xml)
        } catch (_: Exception) {
            // Fallback: try XmlPullParser on device (instrumented test)
            parseWithPullParser(xml)
        }
    }

    private fun parseWithDom(xml: String): List<ParsedOutline> {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        // Prevent XXE
        try { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
        try { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) } catch (_: Exception) {}
        try { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) } catch (_: Exception) {}
        val builder = factory.newDocumentBuilder()
        val doc = builder.parse(org.xml.sax.InputSource(StringReader(xml)))
        val bodyList = doc.getElementsByTagName("body")
        val body = if (bodyList.length > 0) bodyList.item(0) else doc.documentElement
        val out = mutableListOf<ParsedOutline>()
        val children = body.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType == org.w3c.dom.Node.ELEMENT_NODE && node.nodeName.equals("outline", ignoreCase = true)) {
                out.add(parseDomOutline(node as org.w3c.dom.Element))
            }
        }
        // If no body (e.g., flat file) collect top-level outlines directly
        if (out.isEmpty()) {
            val all = doc.getElementsByTagName("outline")
            // Only top-level (parent is body or opml) — DOM already handles nesting via recursion
            // If body empty, the first level is direct children of <opml> or <body>
            // Already captured above; else try to find outlines whose parent is not an outline
            for (i in 0 until all.length) {
                val el = all.item(i) as org.w3c.dom.Element
                val parent = el.parentNode
                if (parent != null && parent.nodeName.equals("outline", ignoreCase = true)) continue
                if (parent != null && parent.nodeName.equals("body", ignoreCase = true)) continue // already added
                if (el.parentNode.nodeName.equals("opml", ignoreCase = true) || el.parentNode.nodeName.equals("body", ignoreCase = true)) {
                    if (out.none { it.text == el.getAttribute("text") && it.attrs["url"] == el.getAttribute("url") }) {
                        out.add(parseDomOutline(el))
                    }
                }
            }
        }
        return out
    }

    private fun parseDomOutline(el: org.w3c.dom.Element): ParsedOutline {
        val text = el.getAttribute("text") ?: ""
        val attrs = mutableMapOf<String, String>()
        val map = el.attributes
        for (i in 0 until map.length) {
            val attr = map.item(i)
            attrs[attr.nodeName] = attr.nodeValue ?: ""
        }
        val kids = mutableListOf<ParsedOutline>()
        val nodes = el.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n.nodeType == org.w3c.dom.Node.ELEMENT_NODE && n.nodeName.equals("outline", ignoreCase = true)) {
                kids.add(parseDomOutline(n as org.w3c.dom.Element))
            }
        }
        return ParsedOutline(text, attrs, kids)
    }

    private fun parseWithPullParser(xml: String): List<ParsedOutline> {
        val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
        val parser = factory.newPullParser().apply { setInput(StringReader(xml)) }
        val outlines = mutableListOf<ParsedOutline>()
        val stack = mutableListOf<MutableList<ParsedOutline>>()
        stack.add(outlines)
        val attrStack = mutableListOf<MutableMap<String, String>>()
        val textStack = mutableListOf<String>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name.equals("outline", ignoreCase = true)) {
                        val text = parser.getAttributeValue(null, "text") ?: ""
                        val attrs = mutableMapOf<String, String>()
                        for (i in 0 until parser.attributeCount) {
                            val n = parser.getAttributeName(i) ?: continue
                            val v = parser.getAttributeValue(i) ?: ""
                            attrs[n] = v
                        }
                        textStack.add(text)
                        attrStack.add(attrs)
                        stack.add(mutableListOf())
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name.equals("outline", ignoreCase = true)) {
                        val children = stack.removeAt(stack.lastIndex)
                        val text = textStack.removeAt(textStack.lastIndex)
                        val attrs = attrStack.removeAt(attrStack.lastIndex)
                        val node = ParsedOutline(text, attrs, children.toList())
                        stack.last().add(node)
                    }
                }
            }
            event = parser.next()
        }
        return outlines
    }

    fun parseOpmlFile(file: File): List<ParsedOutline> {
        return parseOpml(file.readText(Charsets.UTF_8))
    }

    /** Import OPML file into archive_pages. Returns count inserted. */
    suspend fun importOpmlFile(file: File, db: AppDatabase): Int = withContext(Dispatchers.IO) {
        val outlines = parseOpmlFile(file)
        var count = 0
        for (o in outlines) {
            // top-level outline is a page; children may be snippets/headings — skip those for import
            val url = o.attrs["url"] ?: o.attrs["htmlUrl"] ?: ""
            val title = o.text.ifBlank { url }
            if (title.isBlank() && url.isBlank()) continue
            val capturedAt = o.attrs["captured_at"] ?: o.attrs["created"] ?: Instant.now().toString()
            // collect snippet from child "Snippet: ..."
            val snippet = o.children.firstOrNull { it.text.startsWith("Snippet:") }?.text?.removePrefix("Snippet:")?.trim() ?: ""
            // avoid exact duplicate: check url already exists
            val dup = try {
                db.archiveDao().searchLike("%$url%", 1, 0).any { it.url == url && it.title == title }
            } catch (_: Exception) { false }
            if (dup) continue
            val page = ArchivePage(url = url, title = title, capturedAt = capturedAt, snippet = snippet, html = "", cleanHtml = "", captureType = "opml_import")
            db.archiveDao().insert(page)
            count++
        }
        count
    }
}
