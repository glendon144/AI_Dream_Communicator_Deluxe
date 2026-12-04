package com.gross.aidreamcommunicator.webmcp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UrlInputTest {

    @Test
    public void keepsExplicitWebUrls() {
        assertEquals("https://example.org/a?b=c", UrlInput.toUrl("  https://example.org/a?b=c "));
        assertEquals("HTTP://Example.org", UrlInput.toUrl("HTTP://Example.org"));
        assertEquals("about:blank", UrlInput.toUrl("about:blank"));
    }

    @Test
    public void addsHttpsToBareHosts() {
        assertEquals("https://example.org", UrlInput.toUrl("example.org"));
        assertEquals("https://example.org/path?q=1", UrlInput.toUrl("example.org/path?q=1"));
        assertEquals("https://example.org:8443/x", UrlInput.toUrl("example.org:8443/x"));
    }

    @Test
    public void usesHttpForLocalAddresses() {
        assertEquals("http://localhost:8080", UrlInput.toUrl("localhost:8080"));
        assertEquals("http://192.168.1.10/admin", UrlInput.toUrl("192.168.1.10/admin"));
    }

    @Test
    public void searchesForEverythingElse() {
        assertEquals("https://duckduckgo.com/?q=what+is+webmcp", UrlInput.toUrl("what is webmcp"));
        assertEquals("https://duckduckgo.com/?q=kittens", UrlInput.toUrl("kittens"));
        assertEquals("https://duckduckgo.com/?q=a%26b%3Dc+d", UrlInput.toUrl("a&b=c d"));
        assertEquals("", UrlInput.toUrl("   "));
        assertEquals("", UrlInput.toUrl(null));
    }

    @Test
    public void dangerousSchemesAreNeverLoadable() {
        String[] blocked = {"javascript:alert(1)", "file:///data/data/x", "content://sms", "intent://x#Intent;end",
                "data:text/html,<script>1</script>", "JAVASCRIPT:alert(1)", "about:config", "ftp://x.test/"};
        for (String url : blocked) {
            assertFalse(url, UrlInput.isLoadable(UrlInput.toUrl(url)));
            assertFalse(url, UrlInput.isLoadable(url));
        }
        assertTrue(UrlInput.isLoadable("https://example.org"));
        assertTrue(UrlInput.isLoadable("http://example.org"));
        assertFalse(UrlInput.isLoadable(null));
    }

    @Test
    public void onlyBenignSchemesMayLeaveTheApp() {
        assertTrue(UrlInput.isExternalHandOff("mailto:a@b.test"));
        assertTrue(UrlInput.isExternalHandOff("tel:+15551234"));
        assertFalse(UrlInput.isExternalHandOff("intent://x#Intent;end"));
        assertFalse(UrlInput.isExternalHandOff("market://details?id=x"));
        assertFalse(UrlInput.isExternalHandOff("file:///x"));
    }

    @Test
    public void computesOrigins() {
        assertEquals("https://example.org", UrlInput.originOf("https://Example.org/a/b?c#d"));
        assertEquals("http://example.org:8080", UrlInput.originOf("http://example.org:8080/"));
        assertEquals("", UrlInput.originOf("about:blank"));
        assertEquals("", UrlInput.originOf("javascript:1"));
        assertEquals("", UrlInput.originOf(null));
    }

    @Test
    public void homepageMatching() {
        assertTrue(UrlInput.isOnHomepage("http://jazz.test/", "http://jazz.test"));
        assertTrue(UrlInput.isOnHomepage("http://jazz.test/page.html", "http://jazz.test/"));
        assertFalse(UrlInput.isOnHomepage("https://jazz.test/", "http://jazz.test"));
        assertFalse(UrlInput.isOnHomepage("http://jazz.test.evil.test/", "http://jazz.test"));
        assertTrue(UrlInput.isOnHomepage("http://a.test/app/x", "http://a.test/app"));
        assertFalse(UrlInput.isOnHomepage("http://a.test/other", "http://a.test/app"));
        assertTrue(UrlInput.isOnHomepage("http://anything.test/", ""));
    }
}
