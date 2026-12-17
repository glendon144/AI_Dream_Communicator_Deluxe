package com.gross.aidreamcommunicator.webmcp;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;

import com.gross.aidreamcommunicator.webmcp.core.JsCalls;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Native half of the WebMCP page bridge for one WebView.
 *
 * Primary traffic is native-to-page via {@link WebView#evaluateJavascript}.
 * When the page's JS has access to window.__aiNavBridge (injected via
 * addJavascriptInterface), asynchronous tool results are pushed immediately
 * via that interface instead of polling. Mirrors the desktop
 * qt_panes.py _run_webmcp_js polling approach with an addJavascriptInterface
 * fast-path.
 */
public final class WebMcpBridge {
    public interface JsonCallback {
        void onResult(JSONObject result);
    }

    private static final long POLL_INTERVAL_MS = 150;
    private static final long CALL_TIMEOUT_MS = 60_000;

    private static String script;

    private final WebView web;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Pending> pending = new HashMap<>();
    private boolean documentStart;
    private boolean disposed;
    private int nextCall = 1;

    private static final class Pending {
        JsonCallback callback;
        long deadline;
    }

    public WebMcpBridge(Context context, WebView web) {
        this.web = web;
        loadScript(context);
        // Fast-path JS interface: page JS calls window.__aiNavBridge.postResult(callId, json)
        // to deliver results without polling. Safe to add repeatedly; WebView keeps one per name.
        try {
            web.addJavascriptInterface(new JsBridge(), "__aiNavBridge");
        } catch (Throwable t) {
            // addJavascriptInterface may be unavailable in tests
        }
        // Preferred: run before any page script, so feature detection such as
        // `'modelContext' in navigator` sees the compatibility layer.
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                WebViewCompat.addDocumentStartJavaScript(web, script, Collections.singleton("*"));
                documentStart = true;
            }
        } catch (Throwable t) {
            documentStart = false;
        }
    }

    /**
     * Javascript interface for the fast-path. Called from the page's JS world
     * (webmcp_bridge.js tryNotifyNative). Named __aiNavBridge in JS.
     * Mirrors desktop _run_webmcp_js bridge but pushes rather than polls.
     */
    public final class JsBridge {
        @JavascriptInterface
        public void postResult(String callId, String json) {
            handler.post(() -> onNativeResult(callId, json));
        }
    }

    /** Called on the main thread when JS pushes a result via the interface. */
    void onNativeResult(String callId, String json) {
        if (disposed) return;
        Pending p = pending.get(callId);
        if (p == null) return;
        // Parse the entry JSON (same shape as poll returns: {done:true, ok, result/error})
        JSONObject state = JsCalls.decodeObject(json);
        if (state == null) {
            // Try double-decoded (evaluateJavascript quoting)
            Object v = JsCalls.decodeValue(json);
            if (v instanceof String) state = JsCalls.decodeObject((String) v);
        }
        if (state == null) return;
        // If the page already marked done, finish immediately; otherwise keep polling
        // as fallback (but settle already set done=true, so we finish).
        if (state.optBoolean("done", true)) {
            state.remove("done");
            finish(callId, state);
        } else {
            finish(callId, state);
        }
    }

    private static synchronized void loadScript(Context context) {
        if (script != null) return;
        try {
            InputStream in = context.getAssets().open("webmcp_bridge.js");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) out.write(chunk, 0, n);
            in.close();
            script = out.toString("UTF-8");
        } catch (Exception e) {
            throw new IllegalStateException("webmcp_bridge.js missing from assets", e);
        }
    }

    /** True when the script is guaranteed to run before page scripts. */
    public boolean injectsAtDocumentStart() {
        return documentStart;
    }

    /**
     * Fallback injection for WebViews without document-start support. Safe to
     * call repeatedly: the script is idempotent per document.
     */
    public void injectNow() {
        if (disposed) return;
        web.evaluateJavascript(script, null);
    }

    /**
     * Call before the WebView is destroyed. Stops watchdogs and polling so
     * nothing touches the dead WebView; in-flight calls are dropped silently.
     */
    public void dispose() {
        disposed = true;
        handler.removeCallbacksAndMessages(null);
        pending.clear();
    }

    private interface RawCallback {
        /** @param value the evaluateJavascript result, or null when the WebView never answered. */
        void onValue(String value, boolean answered);
    }

    private static final long EVAL_TIMEOUT_MS = 1500;

    /**
     * evaluateJavascript with a watchdog. Modern WebViews silently drop the
     * callback of a script issued while the document is being replaced, so a
     * missing answer is detected and, for idempotent calls, retried.
     *
     * @param retries extra attempts; must be 0 for calls with side effects.
     */
    private void eval(final String js, final int retries, final RawCallback callback) {
        if (disposed) return;
        final boolean[] settled = {false};
        final Runnable watchdog = () -> {
            if (settled[0]) return;
            settled[0] = true;
            if (retries > 0) {
                eval(js, retries - 1, callback);
            } else {
                callback.onValue(null, false);
            }
        };
        handler.postDelayed(watchdog, EVAL_TIMEOUT_MS);
        web.evaluateJavascript(js, value -> {
            if (settled[0] || disposed) return;
            settled[0] = true;
            handler.removeCallbacks(watchdog);
            callback.onValue(value, true);
        });
    }

    public void scan(final JsonCallback callback) {
        eval(JsCalls.scan(), 3, (value, answered) -> {
            JSONObject scan = JsCalls.decodeObject(value);
            if (scan == null && answered && !documentStart) {
                // Bridge not present yet (e.g. document replaced): inject and retry once.
                injectNow();
                eval(JsCalls.scan(), 2, (retry, a2) -> callback.onResult(JsCalls.decodeObject(retry)));
                return;
            }
            callback.onResult(scan);
        });
    }

    public void revision(final JsonCallback callback) {
        eval(JsCalls.rev(), 1, (value, answered) -> {
            Object decoded = JsCalls.decodeValue(value);
            JSONObject o = new JSONObject();
            try {
                o.put("rev", decoded instanceof Number ? ((Number) decoded).intValue() : -1);
            } catch (JSONException ignored) {
                // cannot happen
            }
            callback.onResult(o);
        });
    }

    public void runDom(JSONObject payload, final JsonCallback callback) {
        // Not retried: a click must never be performed twice.
        eval(JsCalls.runDom(payload), 0, (value, answered) -> {
            JSONObject result = JsCalls.decodeObject(value);
            if (result != null) {
                callback.onResult(result);
            } else {
                callback.onResult(error(answered ? "bridge_unavailable"
                        : "no_response: the page did not answer (it may be navigating). Nothing was retried."));
            }
        });
    }

    public void invokeTool(String name, JSONObject args, JsonCallback callback) {
        String id = newCall(callback);
        start(id, JsCalls.invokeTool(id, name, args));
    }

    public void invokeForm(int formIndex, String toolName, JSONObject args, boolean submit, JsonCallback callback) {
        String id = newCall(callback);
        start(id, JsCalls.invokeForm(id, formIndex, toolName, args, submit));
    }

    /** The document is being replaced; in-flight calls can no longer report. */
    public void onPageStarted() {
        if (pending.isEmpty()) return;
        List<Pending> lost = new ArrayList<>(pending.values());
        pending.clear();
        for (Pending p : lost) {
            JSONObject o = new JSONObject();
            try {
                o.put("ok", true);
                o.put("navigated", true);
                o.put("note", "The page navigated before a result was returned.");
            } catch (JSONException ignored) {
                // cannot happen
            }
            p.callback.onResult(o);
        }
    }

    private String newCall(JsonCallback callback) {
        String id = "c" + (nextCall++) + "_" + Long.toHexString(System.nanoTime());
        Pending p = new Pending();
        p.callback = callback;
        p.deadline = System.currentTimeMillis() + CALL_TIMEOUT_MS;
        pending.put(id, p);
        return id;
    }

    private void start(final String id, String js) {
        // Not retried: the tool or form must not be invoked twice. If the
        // answer is lost, polling tells us whether the call was registered.
        eval(js, 0, (value, answered) -> {
            if (answered && JsCalls.decodeValue(value) == null) {
                finish(id, error("bridge_unavailable"));
                return;
            }
            handler.postDelayed(() -> poll(id), 30);
        });
    }

    private void poll(final String id) {
        final Pending p = pending.get(id);
        if (p == null) return;
        if (System.currentTimeMillis() > p.deadline) {
            finish(id, error("timeout: the page did not return a result within 60 s"));
            return;
        }
        eval(JsCalls.poll(id), 0, (value, answered) -> {
            if (!pending.containsKey(id)) return;
            JSONObject state = JsCalls.decodeObject(value);
            if (state != null && state.optBoolean("done", false)) {
                state.remove("done");
                finish(id, state);
            } else {
                handler.postDelayed(() -> poll(id), POLL_INTERVAL_MS);
            }
        });
    }

    private void finish(String id, JSONObject result) {
        Pending p = pending.remove(id);
        if (p != null) p.callback.onResult(result);
    }

    private static JSONObject error(String message) {
        JSONObject o = new JSONObject();
        try {
            o.put("ok", false);
            o.put("error", message);
        } catch (JSONException ignored) {
            // cannot happen
        }
        return o;
    }
}
