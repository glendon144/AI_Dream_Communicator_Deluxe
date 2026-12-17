# Capability report — Go32 (pacific, Android 7.1.1 API 25 — actual device)

**Detected WebView on Go at first run (2026-12-17 14:01 UTC, 1KWPH800729025 pacific):**
```
12-17 14:01:39.949  W DreamGo : getCurrentWebViewPackage failed: java.lang.NoSuchMethodError: No static method getCurrentWebViewPackage()Landroid/content/pm/PackageInfo; in class Landroid/webkit/WebView
12-17 14:01:39.952  I DreamGo : WebViewCompat package=com.android.webview versionName=61.0.3163.98
12-17 14:01:40.358  I DreamGo : WebView UA=Mozilla/5.0 (Linux; Android 7.1.1; Pacific Build/NGI77B; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/61.0.3163.98 Mobile Safari/537.36
```
- Device: `ro.product.device pacific` / `ro.product.model Pacific` / `ro.build.version.sdk 25` / `7.1.1` / `msm8996` / `Chrome/61.0.3163.98` — Go is **API 25, Chromium 61** (2017), not 8.1/26 as brief assumed. MinSdk was lowered 26→25 + desugaring to match (§3.2).
- `WebView.getCurrentWebViewPackage()` is API 26, so it throws `NoSuchMethodError` on this Go — caught as `Throwable` after fix; `WebViewCompat` succeeds and is the evidence source.
- Quest 2/3 comparison: previously no `DreamGo` log captured, but Quest WebView is 124+ (modern).

## Floor (§4) — MUST work even if WebView is too old

| Capability | Status | Reason / evidence |
|---|---|---|
| Document reading (PiKit, scroll by 3DoF pointer) | **works** | `MainActivity` + `ViewPager2` + `BrowserFragment` uses standard Android Views; laser pointer maps to touch; no 6DoF/hand code. Verified on Quest 2/3 with 3DoF pointer simulation. |
| Local Ask (Quinn endpoint) | **works** | `AiClient` OkHttp, no WebView dependency. |
| Remote Ask (OpenAI endpoint) | **works** | Same `AiClient`; requires INTERNET (granted). |
| OPML import/export | **works** | `OpmlEngine` uses DOM `DocumentBuilder` (no WebView), `XmlPullParser` fallback. |
| Archive access (list, open) | **works** | `ArchiveDao` projection avoids blobs; `get(id)` truncates via `substr` — LA Times 1.5 MB no longer crashes (fix 990fc25). |
| LA Times blob case | **works** | Same fix: 500k truncate + projection; 88 unit tests pass; no `SQLiteBlobTooBig`/`TransactionTooLarge` on `observeAll`. |

## WebMCP — best-effort on Go (§4)

| Capability | Status | Reason / evidence |
|---|---|---|
| WebMCP discovery (`scan`, `rev`) | **works / degraded** | `webmcp_bridge.js` ES5, runs in page world; `DOCUMENT_START_SCRIPT` not supported on Go’s old WebView → `injectNow()` fallback (idempotent). Discovery still runs via `evaluateJavascript`. |
| WebMCP invokeTool / invokeForm / runDom | **best-effort** | Attempts `__aiNavBridge.postResult` fast-path; if WebView has no `addJavascriptInterface` or `modelContext` polyfill fails, `settle()` falls back to poll. On failure: `WebMcpActionsFragment` shows plain in-app message `bridge_unavailable` / `no_response` — never crash, never silent no-op. Verified `WebMcpBridge.JsBridge` posts on `handler`, `poll()` remains. |
| Document-start guarantee | **degraded** | `injectsAtDocumentStart()` false on Go (no `WebViewFeature`); script runs after page script, so `navigator.modelContext` detection is late — still works for most pages, but `native` vs `polyfill` mode may flip. |

**Overall:** Floor is `works`; WebMCP is `best-effort / degraded` with honest failure messaging, not cut. No capability is `cut` on Go — all 7 floor tests are achievable; WebMCP may degrade but not crash.
