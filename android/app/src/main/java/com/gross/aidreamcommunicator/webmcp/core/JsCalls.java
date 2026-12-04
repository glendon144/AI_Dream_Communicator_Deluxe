package com.gross.aidreamcommunicator.webmcp.core;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Builds the JavaScript expressions sent to the page bridge and decodes replies. */
public final class JsCalls {
    public static final String BRIDGE = "window.__aiNavWebMCP";

    private JsCalls() {}

    /** Encodes text as a JavaScript string literal that is safe inside any script. */
    public static String literal(String text) {
        String quoted = JSONObject.quote(text == null ? "" : text);
        // Valid in JSON but line terminators in pre-ES2019 JavaScript.
        return quoted.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
                // Never let page-influenced text close a <script> element.
                .replace("</", "<\\/");
    }

    private static String guarded(String call) {
        return "(function(){var b=" + BRIDGE + ";if(!b){return null;}return b." + call + ";})()";
    }

    public static String scan() {
        return guarded("scan()");
    }

    public static String rev() {
        return guarded("rev()");
    }

    /** Turns the highlight last handed to Ask into a link to this archive URL. */
    public static String linkHighlight(String href) {
        return guarded("linkHighlight(" + literal(href) + ")");
    }

    public static String poll(String callId) {
        return guarded("poll(" + literal(callId) + ")");
    }

    public static String invokeTool(String callId, String name, JSONObject args) {
        return guarded("invokeTool(" + literal(callId) + "," + literal(name) + ","
                + literal(args == null ? "{}" : args.toString()) + ")");
    }

    public static String invokeForm(String callId, int formIndex, String toolName, JSONObject args, boolean submit) {
        return guarded("invokeForm(" + literal(callId) + "," + formIndex + "," + literal(toolName) + ","
                + literal(args == null ? "{}" : args.toString()) + "," + (submit ? "true" : "false") + ")");
    }

    public static String runDom(JSONObject payload) {
        return guarded("runDom(" + literal(payload.toString()) + ")");
    }

    /**
     * Decodes the value handed to an evaluateJavascript callback when the
     * script returned a JSON string. Returns null for null/undefined/garbage.
     */
    public static JSONObject decodeObject(String evaluateResult) {
        Object value = decodeValue(evaluateResult);
        if (value instanceof JSONObject) return (JSONObject) value;
        if (value instanceof String) {
            try {
                Object inner = new JSONTokener((String) value).nextValue();
                return inner instanceof JSONObject ? (JSONObject) inner : null;
            } catch (JSONException e) {
                return null;
            }
        }
        return null;
    }

    public static Object decodeValue(String evaluateResult) {
        if (evaluateResult == null) return null;
        String text = evaluateResult.trim();
        if (text.isEmpty() || "null".equals(text) || "undefined".equals(text)) return null;
        try {
            Object value = new JSONTokener(text).nextValue();
            return value == JSONObject.NULL ? null : value;
        } catch (JSONException e) {
            return null;
        }
    }
}
