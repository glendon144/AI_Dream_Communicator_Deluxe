# AI Dream Deluxe for Android • 1.1 beta 2

This standalone Android Studio project extends the Kotlin project in glendon144/AI_Dream_Communicator_Deluxe at 749e217. It keeps the browser, Archive, Memory history and WebMCP tabs. Two toolbar actions open the same document editor with different tools. Android Back returns to the browser.

## Try a complete session

1. Visit a page and choose **⋮ → Capture selection or page**. The editor opens a local document with its URL. Without a selection it uses visible page text (up to 180,000 UTF-16 code units). **Archive** saves the HTML snapshot and creates a text document. The PiKit Archive button recovers the 30 most recent snapshots.
2. For a structural map, choose **⋮ → Map page links in PiKit** on a live page. Choose **Outline**, tap a branch to fold it, or hold a row to edit the label, insert a child or open its HTTP(S) link with the system browser. **Import** accepts UTF-8 OPML, Markdown or text up to 900 KB. **To OPML** converts headings, indented lists and Markdown links into a linked child document. Export uses the system file picker.
3. Try **PiKit → Dream** on a note containing “I prefer Jazz” and “TODO: practice Jazz”. It creates a local capsule of recurring terms, possible preferences and open tasks. Select a passage first to limit the input.
4. Enter your question and tap **Ask / Run**. For first use choose Local or Remote. For Quinn on your M6 enter its reachable host and port, for example `http://m6:8080` if that name resolves from the phone. Supply the model ID served by llama-server. Leave the key empty for unencrypted HTTP. For Baseten use `https://inference.baseten.co/v1`, the model ID from your account and your API key. Both server roots and /v1 addresses expand to a complete chat endpoint. You can also paste a full chat completions URL.
5. Choose **Continue**, review the full URL and context size and tap **Send**. If setup was opened manually through Provider, choose **Use** and then Ask. A selected passage or the whole document accompanies the question. **Parent** and **Replies** follow linked answers. **Memory** sets optional profile instructions. Keys stay in memory. When the key is needed again, Ask reopens setup. Keep the editor open until the reply arrives. If the request fails choose **Edit provider** to correct settings without retyping the question.
6. Swipe the tool rows horizontally for additional actions. **Speak** reads the selection or document through Android text-to-speech. Choose an offline voice in Android settings if needed. **Save voice** renders one passage per document up to the engine input limit. **Play** replays it and **WAV** exports it. Availability and audio format depend on the device engine.
7. **Docs** searches titles and bodies. Swipe the top row to Delete a document while keeping replies and archive snapshots. Edits save on pause and when changing documents. Type **$ HELP** for commands. The document database is app-private and independent of desktop storage. Export important files before uninstalling.

## Build and test

Use JDK 17, Android SDK 34, Build Tools 34.0.0 and the included Gradle 8.7 wrapper. Set ANDROID_HOME or configure local.properties. Run:

    ./gradlew assembleDebug testDebugUnitTest
    ./gradlew connectedDebugAndroidTest

The second command requires a device or emulator. The APK is under app/build/outputs/apk/debug/. Minimum Android 8.0. Debug builds use com.gross.aidreamcommunicator.beta2 so the original Deluxe installation and data stay separate. Upgrade this beta only with the same signing key.

## Scope

This is a mobile implementation of the main document workflows. It does not include desktop SQLite migration, peer transfers, background Dream consolidation, Piper voice models, desktop automation, image generation, full command parity, or live Gemini, Gopher and IPFS retrieval. Mapping inspects up to 500 links already on the page without crawling their targets. The outline editor preserves node attributes and nesting, and regenerates the OPML head on edits. Keep original files for custom metadata or namespaces. No model, endpoint credential or desktop database is bundled.
