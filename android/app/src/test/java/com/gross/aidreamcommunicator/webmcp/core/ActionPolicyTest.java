package com.gross.aidreamcommunicator.webmcp.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class ActionPolicyTest {

    private static List<WebAction> manifest() throws Exception {
        return WebAction.fromManifest(Fixtures.manifest(), "http://example.org/.well-known/mcp.json",
                WebAction.SRC_SITE_MANIFEST);
    }

    private static WebAction action(String name, String method, String source) {
        WebAction a = new WebAction();
        a.name = name;
        a.method = method;
        a.source = source;
        a.selector = "#x";
        return a;
    }

    @Test
    public void classifiesLikeTheDesktopRelay() throws Exception {
        List<WebAction> actions = manifest();
        assertEquals("navigation", ActionPolicy.classify(Fixtures.byName(actions, "open_kxci")));
        assertEquals("clipboard", ActionPolicy.classify(Fixtures.byName(actions, "copy_install_command")));
        assertEquals("navigation", ActionPolicy.classify(Fixtures.byName(actions, "navigate_sitemap")));
        assertEquals("other", ActionPolicy.classify(Fixtures.byName(actions, "launch_rockets")));
        assertEquals("navigation", ActionPolicy.classify(action("visit_video", "click", "site_manifest")));
        assertEquals("navigation", ActionPolicy.classify(action("view_log", "click", "site_manifest")));
    }

    @Test
    public void navigationAndClipboardAreAllowedWithConfirmation() throws Exception {
        for (String name : new String[]{"open_kxci", "copy_install_command", "navigate_sitemap"}) {
            ActionPolicy.Decision d = ActionPolicy.evaluate(Fixtures.byName(manifest(), name), false);
            assertTrue(name, d.allowed);
            assertTrue(name, d.confirm);
        }
    }

    @Test
    public void unknownActionsAreDeniedByDefault() throws Exception {
        ActionPolicy.Decision d = ActionPolicy.evaluate(Fixtures.byName(manifest(), "launch_rockets"), false);
        assertFalse(d.allowed);
        assertEquals("Unknown actions are denied by policy.", d.reason);
    }

    @Test
    public void unknownActionsNeedTheExplicitSetting() throws Exception {
        ActionPolicy.Decision d = ActionPolicy.evaluate(Fixtures.byName(manifest(), "launch_rockets"), true);
        assertTrue(d.allowed);
        assertTrue(d.confirm);
    }

    @Test
    public void unsupportedMethodsAreDeniedEvenWithTheSetting() throws Exception {
        ActionPolicy.Decision d = ActionPolicy.evaluate(Fixtures.byName(manifest(), "open_shell"), true);
        assertFalse(d.allowed);
        assertEquals("Unknown or unsupported method: exec", d.reason);
    }

    @Test
    public void missingSelectorIsDenied() {
        WebAction a = action("open_x", "click", WebAction.SRC_PAGE_DOM);
        a.selector = " ";
        assertFalse(ActionPolicy.evaluate(a, true).allowed);
    }

    @Test
    public void declaredRiskIsHonouredOnlyForInPageElements() {
        WebAction inPage = action("do_thing", "click", WebAction.SRC_PAGE_DOM);
        inPage.declaredRisk = "navigation";
        assertTrue(ActionPolicy.evaluate(inPage, false).allowed);

        WebAction remote = action("do_thing", "click", WebAction.SRC_SITE_MANIFEST);
        remote.declaredRisk = "navigation";
        assertFalse(ActionPolicy.evaluate(remote, false).allowed);
    }

    @Test
    public void toolsConfirmUnlessMarkedReadOnly() {
        WebAction tool = action("anything", WebAction.METHOD_TOOL, WebAction.SRC_IMPERATIVE_POLYFILL);
        ActionPolicy.Decision d = ActionPolicy.evaluate(tool, false);
        assertTrue(d.allowed);
        assertTrue(d.confirm);
        assertEquals("tool", d.category);

        tool.readOnly = true;
        assertFalse(ActionPolicy.evaluate(tool, false).confirm);
    }

    @Test
    public void formsAlwaysConfirm() {
        WebAction form = action("send", WebAction.METHOD_FORM, WebAction.SRC_DECLARATIVE_FORM);
        ActionPolicy.Decision d = ActionPolicy.evaluate(form, false);
        assertTrue(d.allowed);
        assertTrue(d.confirm);
    }
}
