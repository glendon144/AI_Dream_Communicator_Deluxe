package com.gross.aidreamcommunicator.webmcp.core;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.List;
import java.util.Map;

/** Validates and type-coerces the raw text entered in the parameter form. */
public final class ParamValidator {

    public static final class Result {
        public boolean ok;
        public String error = "";
        public JSONObject args = new JSONObject();
        /** Populated when an enum check failed (mirrors the relay's allowed_values). */
        public JSONArray allowedValues;

        public JSONObject toErrorPayload() {
            JSONObject o = new JSONObject();
            try {
                o.put("ok", false);
                o.put("error", error);
                if (allowedValues != null) o.put("allowed_values", allowedValues);
            } catch (JSONException impossible) {
                throw new IllegalStateException(impossible);
            }
            return o;
        }
    }

    private ParamValidator() {}

    public static Result validate(WebAction action, Map<String, String> raw) {
        Result result = new Result();
        List<ParamSpec> specs = action.params();
        try {
            for (ParamSpec spec : specs) {
                String text = raw == null ? null : raw.get(spec.name);
                boolean isBoolean = "boolean".equals(spec.type);
                if (text == null || (text.isEmpty() && !isBoolean)) {
                    if (spec.required) {
                        result.error = "Missing required parameter: " + spec.name;
                        if (spec.hasEnum()) result.allowedValues = new JSONArray(spec.enumValues);
                        return result;
                    }
                    continue;
                }
                if (spec.hasEnum() && !spec.enumValues.contains(text)) {
                    result.error = "Invalid value for " + action.name + ": " + text;
                    result.allowedValues = new JSONArray(spec.enumValues);
                    return result;
                }
                Object value = coerce(spec, text);
                if (value == null) {
                    result.error = "Parameter " + spec.name + " must be of type " + spec.type;
                    return result;
                }
                result.args.put(spec.name, value);
            }
        } catch (JSONException e) {
            result.error = "Could not encode parameters: " + e.getMessage();
            return result;
        }
        result.ok = true;
        return result;
    }

    private static Object coerce(ParamSpec spec, String text) {
        String type = spec.type;
        if ("boolean".equals(type)) {
            if ("true".equalsIgnoreCase(text)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(text) || text.isEmpty()) return Boolean.FALSE;
            return null;
        }
        if ("integer".equals(type)) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if ("number".equals(type)) {
            try {
                String t = text.trim();
                if (t.matches("-?\\d{1,18}")) return Long.parseLong(t);
                double d = Double.parseDouble(t);
                if (Double.isNaN(d) || Double.isInfinite(d)) return null;
                return d;
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if ("array".equals(type) || "object".equals(type)) {
            try {
                Object parsed = new JSONTokener(text).nextValue();
                if ("array".equals(type) && parsed instanceof JSONArray) return parsed;
                if ("object".equals(type) && parsed instanceof JSONObject) return parsed;
                return null;
            } catch (JSONException e) {
                return null;
            }
        }
        return text;
    }
}
