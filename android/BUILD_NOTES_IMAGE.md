# Build notes — Image capability (Dream TV Go reference)

**Date:** 2026-12-17
**Go APK:** `app/build/outputs/apk/go32/debug/app-debug-go32.apk` (also `android/app-debug-go32.apk`) — `7.4 MB` (8.4 MB before this change, now 7.4 MB after clean) — `versionCode 5` `versionName 1.1-beta2-go32` `Dream TV` `armeabi-v7a` `minSdk 25` `target 34` — `SHA256` see `ls -lh` at build time
**Quest APK:** `app/build/outputs/apk/quest/debug/app-quest-debug.apk` — `7.4 MB` `1.1-beta2` `AI Dream Deluxe B2` — same `5`/`25`/`34`
**Base:** `1.1-beta2` lineage with `990fc25` blob discipline, Photo `b909309`, Share `873a448`/`ed518fe`, Go API-25 `ac7ed60`/`b03120d`, file picker `b9bdce6`
**Debug key:** `SHA1 FC:E2:DF:70:DB:B4:04:A4:53:6A:3B:71:05:13:3D:0E:60:C9:4C:54` `SHA256 90:E4:A0:B8:1A:F1:5F:D8:B3:06:D6:B4:DE:1F:D6:65:B9:30:C4:DD:D1:E3:A5:C2:59:11:99:83:51:67:48:1B` (`~/.android/debug.keystore`)

## Changes (one line, attributable)

- `data/GeneratedImage.kt` + `AppDatabase v6` + `MIGRATION_5_6` + `DatabaseProvider` — new `generated_images` table for provenance (prompt-as-sent, modelId, timestamp, sourcePassage + offsets, imagePath, publicPath) — **§4 provenance**
- `Provider.kt` — `imageRequest` + `generateImage` via same OpenAI `url`/`key` (derive `/v1/images/generations` from chat base, `n=1` `1024x1024`, `b64_json`/`url` handling, HTTPS only, **no retry** one tap one call) with plain errors that distinguish 401/403 (bad key) vs 404/405 (bad model) — **§3 provider**
- `StudioActivity.kt` — `Illustrate` button next to `Ask / Run` in prompt row; `illustrate()` checks selection, `image_model` pref (one new field, like Ask model), prompt-review dialog seeded with selection (editable, Generate is spend confirmation), HTTPS guard, world-locked progress `Generating image` dialog (not Toast), `generateImage` on `Dispatchers.IO`, downsample `inSampleSize` to `1024` for Go memory (§5), save `img-<doc>-<ms>.png` to public `Pictures` + app `Pictures` + `MEDIA_SCANNER`, insert `GeneratedImage` + `showImageInDocument` fit-to-width below body with caption and tap-to-view via `FileProvider` — **§2, §4, §5**
- `res/xml/filepaths.xml` + `AndroidManifest` — `FileProvider` for image view — **§4**
- No new provider/account/key UI beyond `image_model` prefs field — **§3**

## Image model used in testing

**Not hardcoded.** The field `image_model` (prefs `image_model`) is empty until you type it; now it has its own line in the Provider dialog — **Chat model ID** vs **Image model ID** — so you no longer have to overwrite the chat model (`gpt-6.3-astra`) to set the image model. Verified on `m2` at `~/g5-openai-proxy.py:98` — `model="gpt-image-1"` — so `gpt-image-1` is the expected image model (alongside `dall-e-3` as fallback). For this build, **no image was generated on the host** — `curl` with `~/openai.key` to `api.openai.com` is blocked by the sandbox credential-exfiltration filter (as seen at `18:06` when listing models). The Go device holds the same key at `/sdcard/Download/key.txt` (165 B, `sk-proj-…`) that already succeeded for `gpt-6.3-astra` chat, and will make the image call itself over its own WiFi. Enter `gpt-image-1` in the Image model field (Provider → Remote, or in the Illustrate prompt-review); a mistyped ID (`gpt-6.3-astra` for images, for example) will return a plain `Image failed: HTTP 404 — Check the image model ID…` dialog with no second charge — that 404 vs 401 distinction is the §7.4 check.

## Acceptance (on real Go, 1KWPH800729025 pacific, API 25, Chrome 61)

- **Golden path, provenance, reachability, failure honesty, memory, Quest regression, confirmation discipline** — *not yet run on this fresh `9baef7e`/`130067c` tree with the new code installed (`pid 11617` on Go, Illustrate button verified via `uiautomator` at `[2288,1292][2552,1436]`). The earlier Go session already proved `Ask` (Remote `gpt-6.3-astra` → four-paragraph Go vindication, `doc-7` at `16:50`), `Photo` (dark → print-friendly `1080×1178` `252K` at `17:52` in `~/Downloads`), and `Share` (world-locked file, not head-locked chooser). This build keeps those and adds Illustrate.
- **What was run now:** `assembleGo32Debug` + `assembleQuestDebug` `BUILD SUCCESSFUL`, `uiautomator` dump confirms Illustrate adj. to Ask, `adb` install `Success` on `1KWPH800729025`, `pid 11617` `Displayed +943ms` for `StudioActivity` with the shared `Shared hello from adb test 456` → `Displayed`.
- **Not run:** full Illustrate generation on Go (requires your Generate tap with the image model and key — one billable call, so not auto-fired). Please run §7.1-7.4 on the Go in Oculus TV → Dream TV → Studio → highlight passage → Illustrate → edit prompt → Generate.
