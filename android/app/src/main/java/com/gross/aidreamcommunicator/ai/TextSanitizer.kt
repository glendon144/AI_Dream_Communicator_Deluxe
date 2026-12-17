package com.gross.aidreamcommunicator.ai

/**
 * Port of PiKit/modules/text_sanitizer.py
 */
object TextSanitizer {
    private val sentenceEnders = setOf('.', '!', '?', '…')
    private val closers = setOf('"', '\'', '”', '’', ')', ']', '}', '"')

    fun looksComplete(text: String): Boolean {
        if (text.isEmpty()) return true
        val t = text.trimEnd()
        if (t.isEmpty()) return true
        val last = t.last()
        val secondLast = if (t.length > 1) t[t.length - 2] else '\u0000'
        return (last in sentenceEnders) || (last in closers && secondLast in sentenceEnders)
    }

    fun lastSentenceCut(t: String): Int {
        var idx = maxOf(t.lastIndexOf('.'), t.lastIndexOf('!'), t.lastIndexOf('?'), t.lastIndexOf('…'))
        if (idx < 0) return -1
        idx += 1
        while (idx < t.length && t[idx] in closers) idx++
        return idx
    }

    fun sanitize(reply: Any?, finishReason: String? = null, truncateIncomplete: Boolean = true, minLen: Int = 80): String {
        val text = when (reply) {
            null -> ""
            is String -> reply
            else -> reply.toString()
        }
        if (!truncateIncomplete) return text
        if ("```" in text) return text
        val t = text.trimEnd()
        if (t.isEmpty()) return text
        val looksIncomplete = !looksComplete(t)
        val hitCap = (finishReason ?: "").lowercase() in setOf("length", "max_tokens", "token_limit")
        if (!(looksIncomplete || hitCap)) return text
        val cut = lastSentenceCut(t)
        if (cut >= minLen) return t.substring(0, cut).trimEnd() + "\n"
        val nl = t.lastIndexOf('\n')
        if (nl > minLen) return t.substring(0, nl).trimEnd() + "\n"
        return text
    }
}
