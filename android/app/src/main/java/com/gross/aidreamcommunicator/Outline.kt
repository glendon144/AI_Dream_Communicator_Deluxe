package com.gross.aidreamcommunicator

import org.xml.sax.Attributes
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import javax.xml.parsers.SAXParserFactory

data class Entry(val depth: Int, val attrs: Map<String,String>) {
    val title get() = attrs["text"] ?: attrs["title"].orEmpty()
    val link get() = listOf("_href","url","htmlUrl","xmlUrl","href").firstNotNullOfOrNull { attrs[it] }
}

object Outline {
    fun parse(xml: String): List<Entry> {
        require(!xml.contains("<!DOCTYPE", true)) { "DTD declarations are unsupported" }
        val items = mutableListOf<Entry>()
        val parser = SAXParserFactory.newInstance().newSAXParser()
        parser.parse(xml.byteInputStream(), object: DefaultHandler() {
            var level = 0
            override fun resolveEntity(publicId: String?, systemId: String?) = throw SAXException("External reference")
            override fun startElement(uri: String?, local: String?, name: String, a: Attributes) {
                if (name != "outline") return
                require(level < 64 && items.size < 5000) { "Outline exceeds mobile limits" }
                items += Entry(level++, (0 until a.length).associate { a.getQName(it) to a.getValue(it) })
            }
            override fun endElement(uri: String?, local: String?, name: String) {
                if (name == "outline") level--
            }
        })
        require(items.isNotEmpty()) { "No outline entries found" }
        return items
    }

    private fun escape(s: String) = s.replace("&","&amp;").replace("<","&lt;")
        .replace(">","&gt;").replace("\"","&quot;").replace("\n","&#10;").replace("\r","&#13;").replace("\t","&#9;")

    fun write(title: String, items: List<Entry>) = buildString {
        append("<opml version=\"2.0\"><head><title>"+escape(title)+"</title></head><body>\n")
        var open = 0
        for (item in items) {
            require(item.depth in 0..open)
            while (open > item.depth) { append("</outline>\n"); open-- }
            append("<outline")
            item.attrs.forEach { (k,v) -> append(" "+k+"=\""+escape(v)+"\"") }
            append(">\n")
            open++
        }
        repeat(open) { append("</outline>\n") }
        append("</body></opml>")
    }

    fun fromText(text: String): List<Entry> {
        val levels = mutableListOf<Int>()
        val link = Regex("""\[([^]]+)]\(([^)]+)\)""")
        return text.lineSequence().filter { it.isNotBlank() }.map { line ->
            val raw = line.replace("\t","    ")
            val trimmed = raw.trim()
            val indent = if (trimmed.startsWith("#")) trimmed.takeWhile { it=='#' }.length-1
                else 10 + raw.length-raw.trimStart().length
            while (levels.isNotEmpty() && levels.last() >= indent) levels.removeAt(levels.lastIndex)
            levels.add(indent)
            val label = trimmed.replaceFirst(Regex("""^(#+|[-*+] |\d+[.)] )\s*"""),"")
            val match = link.matchEntire(label)
            val attrs = mutableMapOf("text" to (match?.groupValues?.get(1) ?: label))
            val url = match?.groupValues?.get(2) ?: label.takeIf { it.startsWith("http") }
            if (url != null) attrs["_href"] = url
            Entry(levels.lastIndex, attrs)
        }.toList()
    }
}
