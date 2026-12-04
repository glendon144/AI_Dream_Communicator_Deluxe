package com.gross.aidreamcommunicator.capture

/**
 * Port of ai_navigator/navigator_rpc.py sanitize_html_for_reader.
 * Strips active content from recovered snapshots: scripts, iframes,
 * event-handler attributes, risky preload links, and javascript: URLs.
 * Plain external links (<a href="https://...">) are preserved.
 */
object HtmlSanitizer {
    private val scriptRe = Regex("<script.*?</script>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val iframeRe = Regex("<iframe.*?</iframe>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val riskyLinkRe = Regex(
        """<link[^>]+rel=['"]?(preload|dns-prefetch|preconnect|modulepreload)['"]?[^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val onAttrRe = Regex(
        """\son\w+\s*=\s*(['"]).*?\1""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val jsHrefRe = Regex(
        """href\s*=\s*(['"])javascript:.*?\1""",
        RegexOption.IGNORE_CASE
    )

    fun sanitizeForReader(rawHtml: String): String {
        var cleaned = scriptRe.replace(rawHtml, "")
        cleaned = iframeRe.replace(cleaned, "")
        cleaned = riskyLinkRe.replace(cleaned, "")
        cleaned = onAttrRe.replace(cleaned, "")
        cleaned = jsHrefRe.replace(cleaned, "href=\"#\"")
        return cleaned
    }
}
