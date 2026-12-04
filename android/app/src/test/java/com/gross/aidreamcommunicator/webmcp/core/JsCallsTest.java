package com.gross.aidreamcommunicator.webmcp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class JsCallsTest {

    @Test
    public void literalEscapesQuotesAndLineTerminators() {
        String lit = JsCalls.literal("a\"b\\c\nd e f</script>");
        assertTrue(lit.startsWith("\"") && lit.endsWith("\""));
        assertFalse(lit.contains("\n"));
        assertFalse(lit.contains(" "));
        assertFalse(lit.contains(" "));
        assertFalse(lit.contains("</script"));
        assertTrue(lit.contains("\\\""));
        assertTrue(lit.contains("\\u2028"));
    }

    @Test
    public void hostileNamesCannotBreakOutOfTheCall() throws Exception {
        String js = JsCalls.invokeTool("c1", "x\");alert(1);(\"", new JSONObject().put("k", "');alert(2);//"));
        // The only unescaped double quotes are the literal delimiters: 3 literals = 6 quotes.
        int unescaped = 0;
        for (int i = 0; i < js.length(); i++) {
            if (js.charAt(i) == '"') {
                int backslashes = 0;
                for (int j = i - 1; j >= 0 && js.charAt(j) == '\\'; j--) backslashes++;
                if (backslashes % 2 == 0) unescaped++;
            }
        }
        assertEquals(6, unescaped);
    }

    @Test
    public void callsAreGuardedAgainstAMissingBridge() {
        assertTrue(JsCalls.scan().contains("if(!b){return null;}"));
        assertTrue(JsCalls.poll("c1").contains("b.poll(\"c1\")"));
        assertTrue(JsCalls.invokeForm("c2", 3, "send", null, true).contains("b.invokeForm(\"c2\",3,\"send\",\"{}\",true)"));
    }

    @Test
    public void decodesEvaluateJavascriptResults() {
        // evaluateJavascript hands back a JSON-encoded string when the script returns a string.
        JSONObject o = JsCalls.decodeObject("\"{\\\"ok\\\":true,\\\"n\\\":2}\"");
        assertTrue(o.optBoolean("ok"));
        assertEquals(2, o.optInt("n"));
        assertEquals(7, JsCalls.decodeObject("{\"n\":7}").optInt("n"));
        assertNull(JsCalls.decodeObject("null"));
        assertNull(JsCalls.decodeObject(null));
        assertNull(JsCalls.decodeObject(""));
        assertNull(JsCalls.decodeObject("\"not json\""));
        assertNull(JsCalls.decodeObject("12"));
        assertEquals(12, JsCalls.decodeValue("12"));
        assertEquals("started", JsCalls.decodeValue("\"started\""));
    }
}
