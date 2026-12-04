package com.gross.aidreamcommunicator.webmcp.core;

/**
 * Local safety policy. Ported from the desktop {@code webmcp_relay/policy.py}
 * and the browser-side validation in {@code ai_navigator.py}, then extended
 * for the tool and form sources that only exist in the Android build.
 *
 * Every execution additionally requires the user to tap Run; nothing in this
 * app invokes an action on its own.
 */
public final class ActionPolicy {
    public static final String CAT_NAVIGATION = "navigation";
    public static final String CAT_CLIPBOARD = "clipboard";
    public static final String CAT_TOOL = "tool";
    public static final String CAT_FORM = "form";
    public static final String CAT_OTHER = "other";

    public static final class Decision {
        public final boolean allowed;
        public final String category;
        public final String reason;
        /** Whether Run must show a confirmation dialog first. */
        public final boolean confirm;

        Decision(boolean allowed, String category, String reason, boolean confirm) {
            this.allowed = allowed;
            this.category = category;
            this.reason = reason;
            this.confirm = confirm;
        }
    }

    private ActionPolicy() {}

    public static String classify(WebAction action) {
        if (WebAction.METHOD_TOOL.equals(action.method)) return CAT_TOOL;
        if (WebAction.METHOD_FORM.equals(action.method)) return CAT_FORM;
        String name = action.name == null ? "" : action.name;
        if (name.startsWith("copy_")) return CAT_CLIPBOARD;
        if (name.startsWith("open_") || name.startsWith("visit_") || name.startsWith("view_")
                || name.contains("navigation")) {
            return CAT_NAVIGATION;
        }
        if (WebAction.METHOD_SET_VALUE.equals(action.method)) return CAT_NAVIGATION;
        // The desktop miner trusts data-mcp-risk on in-page elements only.
        if (!action.fromSiteCatalogue()) {
            if (CAT_NAVIGATION.equals(action.declaredRisk)) return CAT_NAVIGATION;
            if (CAT_CLIPBOARD.equals(action.declaredRisk)) return CAT_CLIPBOARD;
        }
        return CAT_OTHER;
    }

    /**
     * @param allowUncategorised user setting; when false, click actions that
     *                           are neither navigation nor clipboard are denied
     *                           exactly as on the desktop.
     */
    public static Decision evaluate(WebAction action, boolean allowUncategorised) {
        String category = classify(action);
        String method = action.method;

        if (WebAction.METHOD_TOOL.equals(method)) {
            if (action.readOnly) {
                return new Decision(true, category,
                        "The page marks this tool read-only (readOnlyHint); it runs page-provided code.", false);
            }
            return new Decision(true, category,
                    "Runs page-provided code with the arguments you enter.", true);
        }
        if (WebAction.METHOD_FORM.equals(method)) {
            return new Decision(true, category,
                    "Fills the page's form. Submitting sends the data to the site.", true);
        }
        if (!WebAction.METHOD_CLICK.equals(method) && !WebAction.METHOD_SET_VALUE.equals(method)) {
            return new Decision(false, category, "Unknown or unsupported method: " + method, true);
        }
        if (action.selector == null || action.selector.trim().isEmpty()) {
            return new Decision(false, category, "WebMCP action is missing a selector.", true);
        }
        if (CAT_CLIPBOARD.equals(category)) {
            return new Decision(true, category,
                    "Clipboard actions require user initiation. The click is user-visible; "
                            + "the WebView may still refuse the clipboard write.", true);
        }
        if (CAT_NAVIGATION.equals(category)) {
            return new Decision(true, category,
                    "Navigation actions are user-visible only and run in the current tab.", true);
        }
        if (allowUncategorised) {
            return new Decision(true, category,
                    "Uncategorised action allowed by your setting. Review the selector before running.", true);
        }
        return new Decision(false, category, "Unknown actions are denied by policy.", true);
    }
}
