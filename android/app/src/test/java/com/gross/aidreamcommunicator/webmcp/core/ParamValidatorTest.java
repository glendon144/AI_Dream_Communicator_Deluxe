package com.gross.aidreamcommunicator.webmcp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

public class ParamValidatorTest {

    private static WebAction sitemap() throws Exception {
        return Fixtures.byName(WebAction.fromManifest(Fixtures.manifest(),
                "http://example.org/.well-known/mcp.json", WebAction.SRC_SITE_MANIFEST), "navigate_sitemap");
    }

    private static WebAction tool(String properties, String required) throws Exception {
        JSONObject scan = new JSONObject("{\"url\":\"https://p.test/\",\"actions\":[{\"name\":\"t\","
                + "\"source\":\"imperative_polyfill\",\"method\":\"tool\",\"inputSchema\":{\"properties\":"
                + properties + ",\"required\":" + required + "}}]}");
        return WebAction.fromScan(scan).get(0);
    }

    private static Map<String, String> map(String... kv) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    @Test
    public void acceptsValidEnumValue() throws Exception {
        ParamValidator.Result r = ParamValidator.validate(sitemap(), map("value", "http://kxci.org"));
        assertTrue(r.ok);
        assertEquals("http://kxci.org", r.args.getString("value"));
    }

    @Test
    public void rejectsValueOutsideEnumAndListsAllowedValues() throws Exception {
        ParamValidator.Result r = ParamValidator.validate(sitemap(), map("value", "http://example.invalid"));
        assertFalse(r.ok);
        assertEquals("Invalid value for navigate_sitemap: http://example.invalid", r.error);
        JSONObject payload = r.toErrorPayload();
        assertFalse(payload.getBoolean("ok"));
        assertEquals(2, payload.getJSONArray("allowed_values").length());
    }

    @Test
    public void rejectsMissingRequiredValue() throws Exception {
        ParamValidator.Result r = ParamValidator.validate(sitemap(), map());
        assertFalse(r.ok);
        assertEquals("Missing required parameter: value", r.error);
        assertEquals(2, r.allowedValues.length());
        assertFalse(ParamValidator.validate(sitemap(), map("value", "")).ok);
        assertFalse(ParamValidator.validate(sitemap(), null).ok);
    }

    @Test
    public void coercesTypes() throws Exception {
        WebAction t = tool("{\"n\":{\"type\":\"integer\"},\"x\":{\"type\":\"number\"},\"b\":{\"type\":\"boolean\"},"
                + "\"s\":{\"type\":\"string\"},\"a\":{\"type\":\"array\"},\"o\":{\"type\":\"object\"}}", "[]");
        ParamValidator.Result r = ParamValidator.validate(t, map("n", "42", "x", "1.5", "b", "true",
                "s", "007", "a", "[1,2]", "o", "{\"k\":\"v\"}"));
        assertTrue(r.error, r.ok);
        assertEquals(42L, r.args.getLong("n"));
        assertEquals(1.5, r.args.getDouble("x"), 0.0);
        assertTrue(r.args.get("b") instanceof Boolean);
        assertEquals("007", r.args.get("s"));
        assertTrue(r.args.get("a") instanceof JSONArray);
        assertEquals("v", r.args.getJSONObject("o").getString("k"));
    }

    @Test
    public void rejectsBadNumbersAndBadJson() throws Exception {
        WebAction t = tool("{\"n\":{\"type\":\"integer\"},\"a\":{\"type\":\"array\"}}", "[]");
        assertEquals("Parameter n must be of type integer", ParamValidator.validate(t, map("n", "4.5")).error);
        assertEquals("Parameter a must be of type array", ParamValidator.validate(t, map("a", "{}")).error);
        assertEquals("Parameter a must be of type array", ParamValidator.validate(t, map("a", "[1,")).error);
        WebAction num = tool("{\"x\":{\"type\":\"number\"}}", "[]");
        assertFalse(ParamValidator.validate(num, map("x", "NaN")).ok);
        assertFalse(ParamValidator.validate(num, map("x", "abc")).ok);
    }

    @Test
    public void omitsEmptyOptionalsButKeepsBooleans() throws Exception {
        WebAction t = tool("{\"s\":{\"type\":\"string\"},\"b\":{\"type\":\"boolean\"}}", "[]");
        ParamValidator.Result r = ParamValidator.validate(t, map("s", "", "b", "false"));
        assertTrue(r.ok);
        assertFalse(r.args.has("s"));
        assertFalse(r.args.getBoolean("b"));
    }

    @Test
    public void actionWithoutParametersValidatesToEmptyArgs() throws Exception {
        WebAction open = Fixtures.byName(WebAction.fromManifest(Fixtures.manifest(),
                "http://example.org/.well-known/mcp.json", WebAction.SRC_SITE_MANIFEST), "open_kxci");
        ParamValidator.Result r = ParamValidator.validate(open, map("stray", "x"));
        assertTrue(r.ok);
        assertEquals(0, r.args.length());
    }
}
