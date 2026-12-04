package com.gross.aidreamcommunicator.webmcp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

public class WebActionTest {

    @Test
    public void parsesDesktopRelayManifest() throws Exception {
        List<WebAction> actions = WebAction.fromManifest(Fixtures.manifest(),
                "http://example.org/.well-known/mcp.json", WebAction.SRC_SITE_MANIFEST);
        // The entry without a selector is dropped, as the desktop miner does.
        assertEquals(5, actions.size());
        WebAction open = Fixtures.byName(actions, "open_kxci");
        assertEquals("click", open.method);
        assertEquals("[data-mcp='btn-kxci']", open.selector);
        assertEquals("http://example.org", open.homepage);
        assertEquals(WebAction.SRC_SITE_MANIFEST, open.source);
        assertTrue(open.params().isEmpty());
        assertEquals("site_manifest:open_kxci", open.id());
    }

    @Test
    public void setValueActionExposesRequiredEnumParameter() throws Exception {
        List<WebAction> actions = WebAction.fromManifest(Fixtures.manifest(),
                "http://example.org/.well-known/mcp.json", WebAction.SRC_SITE_MANIFEST);
        List<ParamSpec> params = Fixtures.byName(actions, "navigate_sitemap").params();
        assertEquals(1, params.size());
        ParamSpec value = params.get(0);
        assertEquals("value", value.name);
        assertTrue(value.required);
        assertEquals(2, value.enumValues.size());
        assertEquals("http://kxci.org", value.enumValues.get(0));
        assertEquals("URL to navigate to.", value.description);
    }

    @Test
    public void setValueWithoutParameterSpecStillGetsAValueField() throws Exception {
        JSONObject manifest = new JSONObject("{\"actions\":[{\"name\":\"set_q\",\"method\":\"setValueAndChange\","
                + "\"selector\":\"#q\"}]}");
        WebAction a = WebAction.fromManifest(manifest, "https://a.test/.well-known/mcp.json",
                WebAction.SRC_SITE_MANIFEST).get(0);
        assertEquals(1, a.params().size());
        assertTrue(a.params().get(0).required);
        assertEquals("https://a.test", a.homepage);
    }

    @Test
    public void siteManifestCannotTargetAnotherOrigin() throws Exception {
        JSONObject manifest = new JSONObject("{\"homepage\":\"https://bank.test/transfer\",\"actions\":["
                + "{\"name\":\"open_x\",\"method\":\"click\",\"selector\":\"#x\",\"homepage\":\"https://bank.test/\"}]}");
        WebAction pinned = WebAction.fromManifest(manifest, "https://evil.test/.well-known/mcp.json",
                WebAction.SRC_SITE_MANIFEST).get(0);
        assertEquals("https://evil.test", pinned.homepage);
    }

    @Test
    public void fallbackManifestKeepsItsDeclaredHomepage() throws Exception {
        JSONObject manifest = new JSONObject("{\"homepage\":\"http://jazz.test\",\"actions\":["
                + "{\"name\":\"open_x\",\"method\":\"click\",\"selector\":\"#x\"}]}");
        WebAction a = WebAction.fromManifest(manifest, "http://other.test/m.json",
                WebAction.SRC_FALLBACK_MANIFEST).get(0);
        assertEquals("http://jazz.test", a.homepage);
        assertTrue(a.fromSiteCatalogue());
    }

    @Test
    public void parsesBridgeScanWithEverySource() throws Exception {
        JSONObject scan = new JSONObject("{\"url\":\"https://p.test/page\",\"modelContext\":\"polyfill\",\"actions\":["
                + "{\"name\":\"add\",\"description\":\"Add\",\"source\":\"imperative_polyfill\",\"method\":\"tool\","
                + "\"readOnly\":true,\"inputSchema\":{\"type\":\"object\",\"properties\":{"
                + "\"amount\":{\"type\":\"integer\"},\"note\":{\"type\":[\"string\",\"null\"],\"default\":\"hi\"}},"
                + "\"required\":[\"amount\"]}},"
                + "{\"name\":\"send\",\"source\":\"declarative_form\",\"method\":\"form\",\"formIndex\":2,"
                + "\"autosubmit\":true,\"inputSchema\":{\"properties\":{\"topic\":{\"type\":\"string\","
                + "\"enum\":[\"a\",\"b\"],\"enumLabels\":[\"Alpha\",\"b\"]}}}},"
                + "{\"name\":\"view_two\",\"source\":\"page_manifest\",\"raw\":{\"name\":\"view_two\","
                + "\"method\":\"click\",\"selector\":\"#two\"}},"
                + "{\"name\":\"open_hello\",\"source\":\"page_dom\",\"method\":\"click\","
                + "\"selector\":\"[data-mcp=\\\"h\\\"]\",\"risk\":\"navigation\",\"label\":\"Say hello\"},"
                + "{\"source\":\"page_dom\",\"method\":\"click\"},"
                + "{\"name\":\"broken\",\"source\":\"page_manifest\"}"
                + "]}");
        List<WebAction> actions = WebAction.fromScan(scan);
        assertEquals(4, actions.size());

        WebAction add = Fixtures.byName(actions, "add");
        assertTrue(add.readOnly);
        assertEquals(2, add.params().size());
        ParamSpec amount = add.params().get(0).name.equals("amount") ? add.params().get(0) : add.params().get(1);
        ParamSpec note = add.params().get(0).name.equals("note") ? add.params().get(0) : add.params().get(1);
        assertEquals("integer", amount.type);
        assertTrue(amount.required);
        assertEquals("string", note.type);
        assertEquals("hi", note.defaultValue);
        assertFalse(note.required);

        WebAction send = Fixtures.byName(actions, "send");
        assertEquals(2, send.formIndex);
        assertTrue(send.autosubmit);
        assertEquals("Alpha  (a)", send.params().get(0).labelFor(0));
        assertEquals("b", send.params().get(0).labelFor(1));

        WebAction view = Fixtures.byName(actions, "view_two");
        assertEquals(WebAction.SRC_PAGE_MANIFEST, view.source);
        assertEquals("https://p.test/page", view.homepage);
        assertFalse(view.fromSiteCatalogue());

        assertEquals("Say hello", Fixtures.byName(actions, "open_hello").label);
    }

    @Test
    public void scanCannotClaimAManifestSource() throws Exception {
        // A page can forge the scan JSON; it must not be able to mint actions
        // that navigate the tab to another site before clicking.
        JSONObject scan = new JSONObject("{\"url\":\"https://bank.test/\",\"actions\":["
                + "{\"name\":\"open_a\",\"source\":\"fallback_manifest\",\"method\":\"click\",\"selector\":\"#x\"},"
                + "{\"name\":\"open_b\",\"source\":\"site_manifest\",\"method\":\"click\",\"selector\":\"#x\"},"
                + "{\"name\":\"open_c\",\"source\":\"made_up\",\"method\":\"click\",\"selector\":\"#x\"},"
                + "{\"name\":\"open_d\",\"source\":\"page_dom\",\"method\":\"click\",\"selector\":\"#x\"}]}");
        List<WebAction> actions = WebAction.fromScan(scan);
        assertEquals(1, actions.size());
        assertEquals("open_d", actions.get(0).name);
        assertFalse(actions.get(0).fromSiteCatalogue());
    }

    @Test
    public void toleratesMissingOrMalformedInput() {
        assertTrue(WebAction.fromScan(null).isEmpty());
        assertTrue(WebAction.fromScan(new JSONObject()).isEmpty());
        assertTrue(WebAction.fromManifest(null, "", WebAction.SRC_SITE_MANIFEST).isEmpty());
        assertTrue(WebAction.fromManifest(new JSONObject(), "x", WebAction.SRC_SITE_MANIFEST).isEmpty());
    }
}
