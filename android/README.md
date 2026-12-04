# AI Dream Communicator — Android Port

Native Kotlin + WebView port of `ai_dream_communicator_deluxe` (Full suite, Room + sync).

## Architecture mapping

| Desktop | Android |
|---|---|
| `ai_navigator.py` (PySide6 QtWebEngine 6-pane) | `MainActivity` + `ViewPager2` + 4 fragments (`BrowserFragment`, `ArchiveFragment`, `MemoryWeaveFragment`, `WebMcpActionsFragment`) + `WebView` |
| `ai_navigator.py` WebMCPActionsPane + `webmcp_relay/` | `webmcp/` engine ported from ai_navigator_android (ActionPolicy/JsCalls/WebAction/ParamValidator/PayloadBuilder/UrlInput/WebMcpBridge/ManifestFetcher + `webmcp_bridge.js`) with a fragment UI |
| `ai_navigator/navigator_rpc.py` Flask POST /rpc | `NavigatorRepository` (Room + OkHttp) — same JSON-RPC methods, SSRF fix ported |
| `storage/search_time_machine.db` + `memory.db` | `AppDatabase` (Room) — entities `ArchivePage`, `Weave`, `DreamCapture` |
| `capture_store.py` atomic `mkstemp+replace` | `CaptureManager` (Room + atomic file via `ContentResolver`) |
| `grab_screenshot.py` QWidget.grab | `WebView.capturePicture()` / `PixelCopy` + MediaStore |
| `PiKit/modules/dream.py` DreamProcessor | `DreamWorker` (WorkManager periodic 300s idle) |
| `PiKit/core.py` 0.0.0.0 transfer listener | `TransferService` (ForegroundService + TLS via `document_transfer` cert, allowlist) |
| `webmcp_relay/manifest.py` http | `ManifestFetcher` (HTTPS only, OkHttp + allowlist `jazz.clonesvr.com`, cache) |
| `packaging/ai_communicator.spec` PyInstaller | Gradle `app/build.gradle.kts` (Room KSP, no secrets bundled) |

## Package structure

```
android/
  settings.gradle.kts
  app/
    build.gradle.kts
    src/main/
      AndroidManifest.xml
      java/com/gross/aidreamcommunicator/
        MainActivity.kt
        ui/
          BrowserFragment.kt
          ArchiveFragment.kt
          MemoryWeaveFragment.kt
          WebMcpActionsFragment.kt
        webmcp/  // ported from ai_navigator_android (Java)
          WebMcpBridge.java, ManifestFetcher.java, core/*.java
        data/
          AppDatabase.kt
          ArchivePage.kt  // ports document_store + archive_pages
          WeaveStore.kt
          DreamDatabase.kt // ports dream.py 6 tables
        network/
          ManifestFetcher.kt
          NavigatorRpc.kt  // ports navigator_rpc allowlist/size cap
          TransferClient.kt // ports document_transfer TLS
        capture/
          CaptureManager.kt
          ScreenshotHelper.kt
      res/layout/
        activity_main.xml
        fragment_browser.xml
```

## Security ports

- `navigator_rpc._validate_out_path` → `NavigatorRpc.validateOutPath()` (rejects `..`, enforces `.opml`, restricts to `getFilesDir()`/cache)
- `navigator_rpc._validate_fetch_url` → `ManifestFetcher.allowlist` (`https` only, blocks `192.168/10/127.0.0.1/169.254.169.254`)
- `packaging data_tree` exclusion → Gradle `android.packaging` excludes `*.key,*.crt,*.db-wal`
- `grab_screenshot` symlink check → `ScreenshotHelper` uses `ContentResolver` no symlink follow

## Room schema (migrates desktop SQLite)

```kotlin
@Entity(tableName = "archive_pages")
data class ArchivePage(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val url: String, val title: String, val capturedAt: String,
  val snippet: String, val html: String, val cleanHtml: String,
  val captureType: String = "page", val selectionText: String? = null,
  val summary: String? = null, val tags: String? = null
)
@Entity(tableName = "weaves")
data class Weave(@PrimaryKey(autoGenerate = true) val id: Long=0, ...)
@Entity(tableName = "session_captures")
data class DreamCapture(...)
```

Desktop `storage/search_time_machine.db` can be imported via `TransferClient` (TLS `pikit.key` now in Android Keystore, not bundled).

## Build

```bash
cd android
./gradlew assembleDebug   # requires Android SDK 34, JDK 17
./gradlew connectedAndroidTest
```

CI: add `tests/test_audit_fixes.py` equivalents as `androidTest` instrumented tests (`ArchivePageDaoTest`, `NavigatorRpcTest`).

## Next steps

1. `core` business logic — port `PiKit/modules/command_processor.py` + `ai_adapter` to Kotlin via `Ktor` OpenAI client or keep Python via Chaquopy if reuse preferred.
2. Dream `LocalExtractor` regex → Kotlin `Regex` + Room FTS.
3. OPML import/export via `aopmlengine` → Kotlin `XmlPullParser`.
4. Add `WebMCP` JS bridge: `WebView.addJavascriptInterface()` mirroring `qt_panes.py:2142 _run_webmcp_js`.
