package com.gross.aidreamcommunicator.webmcp.core;

import org.json.JSONException;
import org.json.JSONObject;

/**
 * Builds the "instruction payload" shown by Preview and handed to the page
 * bridge by Run. For manifest-style actions the shape matches the desktop
 * relay's {@code _instruction_payload}.
 */
public final class PayloadBuilder {
    private PayloadBuilder() {}

    public static JSONObject build(WebAction action, JSONObject args, ActionPolicy.Decision decision) {
        JSONObject p = new JSONObject();
        try {
            if (!decision.allowed) {
                p.put("ok", false);
                p.put("action", action.name);
                p.put("error", decision.reason);
                p.put("risk_category", decision.category);
                return p;
            }
            p.put("ok", true);
            p.put("action", action.name);
            p.put("description", action.description);
            p.put("method", action.method);
            p.put("source", action.source);
            p.put("risk_category", decision.category);
            p.put("safety_note", decision.reason);
            p.put("policy_mode", "user_confirmed_execution");

            if (action.isManifestStyle()) {
                p.put("selector", action.selector);
                p.put("homepage", action.homepage);
                if (action.safety != null) p.put("safety_summary", summariseSafety(action.safety));
                if (WebAction.METHOD_CLICK.equals(action.method)) {
                    p.put("suggested_browser_instruction",
                            "Open homepage, find selector, perform user-visible click.");
                } else {
                    p.put("value", args.opt("value"));
                    p.put("suggested_browser_instruction",
                            "Open homepage, locate selector, set the provided value, "
                                    + "and trigger a user-visible change event.");
                }
            } else {
                p.put("arguments", args);
                if (WebAction.METHOD_FORM.equals(action.method)) {
                    p.put("form_index", action.formIndex);
                    p.put("form_action", action.url);
                    p.put("suggested_browser_instruction",
                            "Fill the named form controls; submit only if the user chooses to.");
                } else {
                    p.put("suggested_browser_instruction",
                            "Call the page-registered tool's execute(arguments) callback.");
                }
            }
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        return p;
    }

    /** Port of policy.summarize_safety. */
    public static String summariseSafety(JSONObject safety) {
        if (safety == null) return "";
        StringBuilder sb = new StringBuilder();
        String[] keys = {"execution", "clipboard", "navigation"};
        for (String key : keys) {
            String v = safety.optString(key, "");
            if (!v.isEmpty()) {
                if (sb.length() > 0) sb.append("; ");
                sb.append(key).append('=').append(v);
            }
        }
        String notes = safety.optString("notes", "");
        if (!notes.isEmpty()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(notes);
        }
        return sb.toString();
    }
}
