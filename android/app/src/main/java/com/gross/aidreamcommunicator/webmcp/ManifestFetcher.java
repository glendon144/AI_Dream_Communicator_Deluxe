package com.gross.aidreamcommunicator.webmcp;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fetches WebMCP site manifests ({@code /.well-known/mcp.json}).
 *
 * The request carries no cookies or credentials, is size- and time-limited,
 * and its body is only ever parsed as JSON.
 */
public final class ManifestFetcher {
    public static final class Result {
        public JSONObject manifest;
        /** Human-readable reason when {@link #manifest} is null. */
        public String error = "";
        public String url = "";
    }

    public interface Callback {
        void onResult(Result result);
    }

    private static final int MAX_BYTES = 512 * 1024;
    private static final int TIMEOUT_MS = 8000;

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Result> cache = new HashMap<>();

    public ManifestFetcher() {}

    public void fetch(final String url, boolean force, final Callback callback) {
        if (!force) {
            Result cached = cache.get(url);
            if (cached != null) {
                callback.onResult(cached);
                return;
            }
        }
        if (executor.isShutdown()) return;
        executor.execute(() -> {
            final Result result = load(url);
            main.post(() -> {
                cache.put(url, result);
                callback.onResult(result);
            });
        });
    }

    /** Releases the worker thread; later fetches are ignored. */
    public void shutdown() {
        executor.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    public static Result load(String url) {
        Result result = new Result();
        result.url = url;
        HttpURLConnection conn = null;
        try {
            URL target = new URL(url);
            String protocol = target.getProtocol();
            if (!"http".equals(protocol) && !"https".equals(protocol)) {
                result.error = "unsupported scheme";
                return result;
            }
            conn = (HttpURLConnection) target.openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(TIMEOUT_MS);
            conn.setInstanceFollowRedirects(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "AIDreamCommunicator-Android/1.0 (WebMCP manifest fetch)");
            int status = conn.getResponseCode();
            if (status != 200) {
                result.error = "HTTP " + status;
                return result;
            }
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] chunk = new byte[8192];
            int n;
            while ((n = in.read(chunk)) > 0) {
                buffer.write(chunk, 0, n);
                if (buffer.size() > MAX_BYTES) {
                    result.error = "manifest larger than " + (MAX_BYTES / 1024) + " KB";
                    return result;
                }
            }
            Object parsed = new JSONTokener(buffer.toString("UTF-8")).nextValue();
            if (parsed instanceof JSONObject && ((JSONObject) parsed).optJSONArray("actions") != null) {
                result.manifest = (JSONObject) parsed;
            } else {
                result.error = "not a WebMCP manifest (no \"actions\" array)";
            }
        } catch (Exception e) {
            String message = e.getMessage();
            result.error = e.getClass().getSimpleName() + (message == null ? "" : ": " + message);
        } finally {
            if (conn != null) conn.disconnect();
        }
        return result;
    }
}
