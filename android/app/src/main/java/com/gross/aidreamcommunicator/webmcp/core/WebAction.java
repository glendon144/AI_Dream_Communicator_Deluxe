package com.gross.aidreamcommunicator.webmcp.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * A single invocable WebMCP action, normalised from any of the supported
 * discovery sources.
 */
public final class WebAction {
    // Sources.
    /** navigator.modelContext tool captured by AI Navigator's polyfill. */
    public static final String SRC_IMPERATIVE_POLYFILL = "imperative_polyfill";
    /** navigator.modelContext tool recorded while a native implementation handled it. */
    public static final String SRC_IMPERATIVE_NATIVE = "imperative_native";
    /** Tool reported by a native navigator.modelContextTesting API. */
    public static final String SRC_NATIVE_TESTING = "native_testing";
    /** &lt;form toolname=...&gt; declarative tool. */
    public static final String SRC_DECLARATIVE_FORM = "declarative_form";
    /** &lt;script type="application/webmcp+json"&gt; block in the page. */
    public static final String SRC_PAGE_MANIFEST = "page_manifest";
    /** Element carrying data-mcp attributes. */
    public static final String SRC_PAGE_DOM = "page_dom";
    /** /.well-known/mcp.json of the current origin. */
    public static final String SRC_SITE_MANIFEST = "site_manifest";
    /** User-configured fallback manifest (the desktop relay catalogue). */
    public static final String SRC_FALLBACK_MANIFEST = "fallback_manifest";

    // Methods.
    public static final String METHOD_TOOL = "tool";
    public static final String METHOD_FORM = "form";
    public static final String METHOD_CLICK = "click";
    public static final String METHOD_SET_VALUE = "setValueAndChange";

    public String name = "";
    public String description = "";
    public String source = "";
    public String method = "";
    public String selector = "";
    public String url = "";
    /** Page the action belongs to; manifest actions navigate here before running. */
    public String homepage = "";
    /** Risk declared by the page or manifest (untrusted hint). */
    public String declaredRisk = "";
    public String label = "";
    public boolean readOnly;
    public boolean autosubmit;
    public int formIndex = -1;
    /** Manifest-level safety object, when the source is a manifest. */
    public JSONObject safety;
    /** Normalised JSON-Schema-like object: {type, properties, required}. */
    public JSONObject inputSchema = emptySchema();
    /** Definition exactly as discovered, shown by "Inspect". */
    public JSONObject raw = new JSONObject();

    public String id() {
        return source + ":" + name;
    }

    public boolean isManifestStyle() {
        return METHOD_CLICK.equals(method) || METHOD_SET_VALUE.equals(method);
    }

    public boolean fromSiteCatalogue() {
        return SRC_SITE_MANIFEST.equals(source) || SRC_FALLBACK_MANIFEST.equals(source);
    }

    public static String sourceLabel(String source) {
        if (SRC_IMPERATIVE_POLYFILL.equals(source)) return "JS tool (polyfill)";
        if (SRC_IMPERATIVE_NATIVE.equals(source)) return "JS tool (native)";
        if (SRC_NATIVE_TESTING.equals(source)) return "JS tool (native testing API)";
        if (SRC_DECLARATIVE_FORM.equals(source)) return "Form tool";
        if (SRC_PAGE_MANIFEST.equals(source)) return "Page manifest";
        if (SRC_PAGE_DOM.equals(source)) return "data-mcp element";
        if (SRC_SITE_MANIFEST.equals(source)) return "Site manifest";
        if (SRC_FALLBACK_MANIFEST.equals(source)) return "Fallback manifest";
        return source;
    }

    static JSONObject emptySchema() {
        JSONObject schema = new JSONObject();
        try {
            schema.put("type", "object");
            schema.put("properties", new JSONObject());
            schema.put("required", new JSONArray());
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return schema;
    }

    // ------------------------------------------------------------------
    // Parsing
    // ------------------------------------------------------------------

    /** Parses the JSON produced by {@code __aiNavWebMCP.scan()}. */
    public static List<WebAction> fromScan(JSONObject scan) {
        List<WebAction> out = new ArrayList<>();
        if (scan == null) return out;
        String pageUrl = scan.optString("url", "");
        JSONArray actions = scan.optJSONArray("actions");
        if (actions == null) return out;
        for (int i = 0; i < actions.length(); i++) {
            JSONObject item = actions.optJSONObject(i);
            if (item == null) continue;
            String source = item.optString("source", "");
            WebAction action;
            if (SRC_PAGE_MANIFEST.equals(source)) {
                action = fromManifestAction(item.optJSONObject("raw"), pageUrl, null, SRC_PAGE_MANIFEST);
            } else {
                action = fromScanItem(item, pageUrl);
            }
            if (action != null) out.add(action);
        }
        return out;
    }

    private static boolean isInPageSource(String source) {
        return SRC_IMPERATIVE_POLYFILL.equals(source) || SRC_IMPERATIVE_NATIVE.equals(source)
                || SRC_NATIVE_TESTING.equals(source) || SRC_DECLARATIVE_FORM.equals(source)
                || SRC_PAGE_DOM.equals(source);
    }

    private static WebAction fromScanItem(JSONObject item, String pageUrl) {
        String name = item.optString("name", "").trim();
        String method = item.optString("method", "");
        if (name.isEmpty() || method.isEmpty()) return null;
        // The scan is serialised inside the page, so a page script can forge
        // it. Only in-page sources may come from a scan: manifest sources
        // carry extra trust (they may navigate the tab to their homepage) and
        // are only ever assigned natively, by fromManifest.
        String source = item.optString("source", "");
        if (!isInPageSource(source)) return null;
        WebAction a = new WebAction();
        a.name = name;
        a.description = item.optString("description", "");
        a.source = source;
        a.method = method;
        a.selector = item.optString("selector", "");
        a.url = item.optString("url", "");
        a.homepage = pageUrl;
        a.declaredRisk = item.optString("risk", "");
        a.label = item.optString("label", "");
        a.readOnly = item.optBoolean("readOnly", false);
        a.autosubmit = item.optBoolean("autosubmit", false);
        a.formIndex = item.optInt("formIndex", -1);
        a.inputSchema = normaliseSchema(item.optJSONObject("inputSchema"));
        a.raw = item;
        return a;
    }

    /**
     * Parses a WebMCP site manifest ({@code /.well-known/mcp.json}) in the
     * format used by the desktop webmcp_relay.
     */
    public static List<WebAction> fromManifest(JSONObject manifest, String manifestUrl, String source) {
        List<WebAction> out = new ArrayList<>();
        if (manifest == null) return out;
        String origin = UrlInput.originOf(manifestUrl);
        String homepage = manifest.optString("homepage", "");
        // A manifest discovered at an origin may only target that origin:
        // otherwise site A could describe clicks to be performed on site B.
        // The user-configured fallback manifest is trusted as written.
        boolean pin = SRC_SITE_MANIFEST.equals(source);
        if (homepage.isEmpty() || (pin && !origin.equals(UrlInput.originOf(homepage)))) homepage = origin;
        if (pin) {
            JSONArray list = manifest.optJSONArray("actions");
            for (int i = 0; list != null && i < list.length(); i++) {
                JSONObject item = list.optJSONObject(i);
                if (item != null) item.remove("homepage");
            }
        }
        JSONObject safety = manifest.optJSONObject("safety");
        JSONArray actions = manifest.optJSONArray("actions");
        if (actions == null) return out;
        for (int i = 0; i < actions.length(); i++) {
            WebAction a = fromManifestAction(actions.optJSONObject(i), homepage, safety, source);
            if (a != null) out.add(a);
        }
        return out;
    }

    static WebAction fromManifestAction(JSONObject item, String homepage, JSONObject safety, String source) {
        if (item == null) return null;
        String name = item.optString("name", item.optString("action", "")).trim();
        String selector = item.optString("selector", "").trim();
        if (name.isEmpty() || selector.isEmpty()) return null;
        WebAction a = new WebAction();
        a.name = name;
        a.description = item.optString("description", "");
        a.source = source;
        a.method = item.optString("method", METHOD_CLICK);
        a.selector = selector;
        a.url = item.optString("url", "");
        a.homepage = item.optString("homepage", homepage == null ? "" : homepage);
        a.declaredRisk = item.optString("risk", item.optString("risk_category", ""));
        a.safety = safety;
        a.raw = item;

        // Desktop format: "parameters": {"value": {type, description, enum, default}}
        JSONObject schema = emptySchema();
        JSONObject parameters = item.optJSONObject("parameters");
        try {
            if (parameters != null) schema.put("properties", parameters);
            if (METHOD_SET_VALUE.equals(a.method)) {
                if (parameters == null || !parameters.has("value")) {
                    JSONObject props = parameters != null ? parameters : new JSONObject();
                    props.put("value", new JSONObject().put("type", "string"));
                    schema.put("properties", props);
                }
                schema.put("required", new JSONArray().put("value"));
            }
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        a.inputSchema = schema;
        return a;
    }

    static JSONObject normaliseSchema(JSONObject schema) {
        JSONObject out = emptySchema();
        if (schema == null) return out;
        try {
            JSONObject props = schema.optJSONObject("properties");
            if (props != null) out.put("properties", props);
            JSONArray required = schema.optJSONArray("required");
            if (required != null) out.put("required", required);
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return out;
    }

    // ------------------------------------------------------------------
    // Parameters
    // ------------------------------------------------------------------

    public List<ParamSpec> params() {
        List<ParamSpec> out = new ArrayList<>();
        JSONObject props = inputSchema.optJSONObject("properties");
        if (props == null) return out;
        JSONArray required = inputSchema.optJSONArray("required");
        Iterator<String> keys = props.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            JSONObject spec = props.optJSONObject(key);
            if (spec == null) spec = new JSONObject();
            ParamSpec p = new ParamSpec();
            p.name = key;
            Object type = spec.opt("type");
            if (type instanceof JSONArray) {
                // e.g. ["string", "null"]: take the first non-null entry.
                JSONArray types = (JSONArray) type;
                for (int i = 0; i < types.length(); i++) {
                    String t = types.optString(i, "");
                    if (!t.isEmpty() && !"null".equals(t)) {
                        p.type = t;
                        break;
                    }
                }
            } else if (type instanceof String && !((String) type).isEmpty()) {
                p.type = (String) type;
            }
            p.description = spec.optString("description", spec.optString("title", ""));
            JSONArray enums = spec.optJSONArray("enum");
            if (enums != null) {
                for (int i = 0; i < enums.length(); i++) {
                    Object v = enums.opt(i);
                    p.enumValues.add(v == null || v == JSONObject.NULL ? "" : String.valueOf(v));
                }
            }
            JSONArray labels = spec.optJSONArray("enumLabels");
            if (labels != null) {
                for (int i = 0; i < labels.length(); i++) p.enumLabels.add(labels.optString(i, ""));
            }
            if (spec.has("default") && !spec.isNull("default")) {
                p.defaultValue = String.valueOf(spec.opt("default"));
            }
            if (required != null) {
                for (int i = 0; i < required.length(); i++) {
                    if (key.equals(required.optString(i))) p.required = true;
                }
            }
            out.add(p);
        }
        return out;
    }
}
