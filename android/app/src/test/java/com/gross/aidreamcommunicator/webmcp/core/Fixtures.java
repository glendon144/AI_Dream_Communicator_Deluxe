package com.gross.aidreamcommunicator.webmcp.core;

import org.json.JSONObject;

final class Fixtures {
    private Fixtures() {}

    /** Same shape as the manifest the desktop relay consumes. */
    static final String MANIFEST = "{"
            + "\"mcp_version\":\"0.2\",\"name\":\"example.org\",\"title\":\"Example\","
            + "\"homepage\":\"http://example.org\","
            + "\"safety\":{\"execution\":\"none\",\"clipboard\":\"user_initiated_only\","
            + "\"navigation\":\"user_visible_only\",\"notes\":\"No automatic execution.\"},"
            + "\"actions\":["
            + "{\"name\":\"open_kxci\",\"description\":\"Open the KXCI radio button.\",\"method\":\"click\","
            + "\"selector\":\"[data-mcp='btn-kxci']\"},"
            + "{\"name\":\"copy_install_command\",\"description\":\"Copy.\",\"method\":\"click\","
            + "\"selector\":\"[data-mcp='copy-install']\"},"
            + "{\"name\":\"navigate_sitemap\",\"description\":\"Choose a page.\",\"method\":\"setValueAndChange\","
            + "\"selector\":\"select.combobox[name='SiteMap']\",\"parameters\":{\"value\":{\"type\":\"string\","
            + "\"description\":\"URL to navigate to.\",\"enum\":[\"http://kxci.org\",\"http://radio.azpm.org/jazz\"]}}},"
            + "{\"name\":\"launch_rockets\",\"description\":\"?\",\"method\":\"click\",\"selector\":\"#go\"},"
            + "{\"name\":\"open_shell\",\"description\":\"?\",\"method\":\"exec\",\"selector\":\"#x\"},"
            + "{\"name\":\"no_selector\",\"method\":\"click\"}"
            + "]}";

    static JSONObject manifest() throws Exception {
        return new JSONObject(MANIFEST);
    }

    static WebAction byName(java.util.List<WebAction> actions, String name) {
        for (WebAction a : actions) if (a.name.equals(name)) return a;
        throw new AssertionError("no action named " + name);
    }
}
