package com.gross.aidreamcommunicator.webmcp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Collections;
import java.util.List;

public class PayloadBuilderTest {

    private static List<WebAction> manifest() throws Exception {
        return WebAction.fromManifest(Fixtures.manifest(), "http://example.org/.well-known/mcp.json",
                WebAction.SRC_SITE_MANIFEST);
    }

    @Test
    public void clickPayloadMatchesRelayShape() throws Exception {
        WebAction a = Fixtures.byName(manifest(), "open_kxci");
        JSONObject p = PayloadBuilder.build(a, new JSONObject(), ActionPolicy.evaluate(a, false));
        assertTrue(p.getBoolean("ok"));
        assertEquals("open_kxci", p.getString("action"));
        assertEquals("click", p.getString("method"));
        assertEquals("[data-mcp='btn-kxci']", p.getString("selector"));
        assertEquals("http://example.org", p.getString("homepage"));
        assertEquals("Open homepage, find selector, perform user-visible click.",
                p.getString("suggested_browser_instruction"));
        assertEquals("execution=none; clipboard=user_initiated_only; navigation=user_visible_only; "
                + "No automatic execution.", p.getString("safety_summary"));
        assertFalse(p.has("value"));
    }

    @Test
    public void setValuePayloadCarriesTheValue() throws Exception {
        WebAction a = Fixtures.byName(manifest(), "navigate_sitemap");
        ParamValidator.Result v = ParamValidator.validate(a, Collections.singletonMap("value", "http://kxci.org"));
        JSONObject p = PayloadBuilder.build(a, v.args, ActionPolicy.evaluate(a, false));
        assertEquals("setValueAndChange", p.getString("method"));
        assertEquals("http://kxci.org", p.getString("value"));
    }

    @Test
    public void deniedActionYieldsErrorPayloadWithoutSelector() throws Exception {
        WebAction a = Fixtures.byName(manifest(), "launch_rockets");
        JSONObject p = PayloadBuilder.build(a, new JSONObject(), ActionPolicy.evaluate(a, false));
        assertFalse(p.getBoolean("ok"));
        assertEquals("Unknown actions are denied by policy.", p.getString("error"));
        assertFalse(p.has("selector"));
    }

    @Test
    public void toolPayloadCarriesArguments() throws Exception {
        WebAction t = new WebAction();
        t.name = "add";
        t.method = WebAction.METHOD_TOOL;
        t.source = WebAction.SRC_IMPERATIVE_POLYFILL;
        JSONObject args = new JSONObject().put("amount", 3);
        JSONObject p = PayloadBuilder.build(t, args, ActionPolicy.evaluate(t, false));
        assertTrue(p.getBoolean("ok"));
        assertEquals(3, p.getJSONObject("arguments").getInt("amount"));
        assertFalse(p.has("selector"));
    }
}
