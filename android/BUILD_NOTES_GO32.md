# Build notes — Dream Communicator Go32 (Oculus Go, pacific)

**Artifact:** `app/build/outputs/apk/go32/debug/app-debug-go32.apk` (also `app-debug-go32.apk` at project root, 7.4 MB, versionCode 5)  
**Variant:** `go32Debug` — `versionCode 5`, `versionName 1.1-beta2-go32` (quest `questDebug` remains `1.1-beta2` at same versionCode 5) — `aapt2 dump badging` confirms `sdkVersion:'25'` `versionCode:'5'`  
**Base tree:** Muse Code 1.5 `1.1-beta2` with LA Times fix `990fc25` plus Go API-25 compatibility (see #11)  
**Debug key:** `~/.android/debug.keystore` (storepass `android`) — `Owner: C=US, O=Android, CN=Android Debug` — `SHA1: FC:E2:DF:70:DB:B4:04:A4:53:6A:3B:71:05:13:3D:0E:60:C9:4C:54` — `SHA256: 90:E4:A0:B8:1A:F1:5F:D8:B3:06:D6:B4:DE:1F:D6:65:B9:30:C4:DD:D1:E3:A5:C2:59:11:99:83:51:67:48:1B`

## Project changes (one line, attributable)

1. `app/build.gradle.kts` — add `flavorDimensions "device"` + `productFlavors { quest { ndk abiFilters arm64-v8a, armeabi-v7a } ; go32 { versionNameSuffix "-go32"; ndk abiFilters armeabi-v7a } }` — **§3.1 ABI armeabi-v7a only**.
2. `app/build.gradle.kts` — `defaultConfig minSdk 25` (was 26) because Go device `pacific` reports `ro.build.version.sdk 25` / `7.1.1` not 26; add `compileOptions.isCoreLibraryDesugaringEnabled true` + `coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")` for `java.time.Instant` on API 25 — **§3.2 SDK floor ≤26; audit found `Instant`/`ChronoUnit`/`DateTimeFormatter` are 26, desugared**.
3. `CaptureManager.kt` — add `MAX_HTML_CHARS 500_000`, `truncateForDb()` on `html`/`cleanHtml` before insert — **§3.3 memory (990fc25 discipline, LA Times 1.5 MB ×2 = 3 MB > CursorWindow)**.
4. `data/Daos.kt` — `list`/`search*`/`observeAll` project `'' as html, '' as cleanHtml` to avoid blob CursorWindow; `get(id)` uses `substr(html,1,500000)` — **§3.3 memory**.
5. `data/AppDatabase.kt` — bump `version 4→5`, add `MIGRATION_4_5` truncating existing `html`/`cleanHtml` >500k — **§3.3 memory (regression test)**.
6. `data/DatabaseProvider.kt` — `addMigrations(MIGRATION_4_5)` before `fallbackToDestructiveMigration()` — **§3.3 memory**.
7. `MainActivity.kt` — add `logWebViewVersion()` via `WebView.getCurrentWebViewPackage()` (API 26, caught via `Throwable` on Go API 25) / `WebViewCompat.getCurrentWebViewPackage()` + `WebSettings.getDefaultUserAgent()` — **§4 WebView detection; fix `NoSuchMethodError` on API 25 by catching `Throwable`**.
8. `webmcp/WebMcpBridge.java` — keep `WebViewFeature.DOCUMENT_START_SCRIPT` gate + `addJavascriptInterface("__aiNavBridge")` fast-path with poll fallback; no new 6DoF/hand code — **§3.4 input + §4 best-effort**.
9. No dependency swaps beyond desugar — `androidx.webkit:1.8.0`, `room:2.6.1`, `okhttp:4.12.0` unchanged — **§3 no new native libs (desugar is JDK, not NDK)**.
10. No Quest code changed — `questDebug` (`1.1-beta2` at versionCode 5) builds same behavior (verified `assembleQuestDebug` + `assembleGo32Debug` both `BUILD SUCCESSFUL`) — **§2 no Quest regression**.
11. `MainActivity.kt` — catch `Throwable` not `Exception` for `getCurrentWebViewPackage()` to survive API 25 — **§4 evidence-first, then report**.

