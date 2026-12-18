package com.gross.aidreamcommunicator

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.gross.aidreamcommunicator.data.DatabaseProvider
import kotlinx.coroutines.*
import java.io.File

class StudioActivity: AppCompatActivity() {
    private val db by lazy { Library.get(this) }
    private val prefs by lazy { getSharedPreferences("studio", MODE_PRIVATE) }
    private val column by lazy { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } }
    private val heading by lazy { field("Document title") }
    private val body by lazy { EditText(this).apply {
        hint = "Write, paste or import a document"
        gravity = Gravity.TOP
        textSize = 17f
        setHorizontallyScrolling(false)
        isSaveEnabled = false
    } }
    private val prompt by lazy { field("Question or $ HELP") }
    private val status by lazy { TextView(this) }
    private var doc = Doc()
    private var speech: TextToSpeech? = null
    private var ready = false
    private var busy = false
    private var secret = ""
    private var mode = "PiKit"
    private var profile = "Local"
    private lateinit var piRow: View
    private lateinit var funkitRow: View
    private fun switchMode(to: String) {
        mode = to
        if (::piRow.isInitialized) piRow.visibility = if (mode=="PiKit") View.VISIBLE else View.GONE
        if (::funkitRow.isInitialized) funkitRow.visibility = if (mode=="FunKit") View.VISIBLE else View.GONE
        update()
    }
    private fun field(label: String) = EditText(this).apply { hint = label; setSingleLine() }
    private fun note(s: String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun removeDocument() {
        val id = doc.id
        require(!busy) { "Wait for the pending reply" }
        require(id != 0L) { "No saved document selected" }
        dialog("Delete document #$id?").setMessage("This removes the text and saved voice from this device. Replies, exported files and archive snapshots are kept.")
            .setPositiveButton("Delete"){ _,_ ->
                db.remove(id)
                audioFile(id).delete()
                show(Doc())
                prompt.text.clear()
            }.show()
    }
    private fun dialog(title: String) = AlertDialog.Builder(this).setTitle(title).setNegativeButton("Cancel",null)
    private fun scroll(view: View) = ScrollView(this).apply { addView(view) }
    private fun group(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        views.forEach { addView(it) }
    }
    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { runCatching(action).onFailure { note(it.message ?: "Action failed") } }
    }
    private fun row(vararg views: View) = HorizontalScrollView(this).apply {
        addView(LinearLayout(context).apply { views.forEach { addView(it) } })
    }
    private fun current() = doc.copy(title=heading.text.toString(),body=body.text.toString())
    private fun show(value: Doc) {
        doc = value
        heading.setText(value.title)
        body.setText(value.body)
        lastSelection = null
        lastSelectionRange = null
        prefs.edit().putLong("last",value.id).apply()
        update()
    }
    // Status also identifies the parent of the open response.
    private fun update() {
        status.text = "  $mode   ·   "+(if(doc.id==0L) "New document" else "#"+doc.id)+
            (if(doc.parent>0) "   ↳ #"+doc.parent else "")+"   ·   $profile"+if(busy) "   ·   Asking…" else ""
    }
    private fun save() {
        val value = current()
        if (value == doc) return
        doc = value.copy(id=db.save(value))
        prefs.edit().putLong("last",doc.id).apply()
        update()
    }
    private fun open(id: Long) { save(); show(db.read(id)) }
    // Preserve last non-empty selection so Ask/Illustrate don't send the whole doc when body loses focus to the prompt field.
    // The body EditText clears its selection when prompt gets focus, which previously made selected() return the full body.
    private var lastSelection: String? = null
    private var lastSelectionRange: Pair<Int,Int>? = null
    private fun rememberSelection() {
        val s = body.selectionStart
        val e = body.selectionEnd
        if (s>=0 && e> s) {
            val (a,b) = listOf(s,e).sorted()
            lastSelection = body.text.substring(a,b)
            lastSelectionRange = a to b
        }
    }
    private fun selected(): String {
        val s = body.selectionStart
        val e = body.selectionEnd
        if (s>=0 && e> s) {
            val (a,b) = listOf(s,e).sorted()
            val cur = body.text.substring(a,b)
            lastSelection = cur
            lastSelectionRange = a to b
            return cur
        }
        // Body lost focus to prompt — use cached selection if we have one and it still matches the current text
        lastSelection?.let { cached ->
            if (cached.isNotBlank() && body.text.toString().contains(cached)) return cached
        }
        return body.text.toString()
    }
    private fun selectedRange(): Pair<Int,Int>? {
        val s = body.selectionStart
        val e = body.selectionEnd
        if (s>=0 && e> s) {
            val (a,b) = listOf(s,e).sorted()
            return a to b
        }
        return lastSelectionRange
    }

    private fun isPacific(): Boolean = android.os.Build.DEVICE == "pacific" || android.os.Build.MODEL == "Pacific"

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        mode = state?.getString("mode") ?: intent.getStringExtra("mode") ?: "PiKit"
        profile = prefs.getString("profile","Local")!!
        if (isPacific()) column.setPadding(8,4,8,4) else column.setPadding(18,12,18,12)
        setContentView(column)
        if (isPacific()) {
            // Compact Ask button and fields for Go's small window
            try {
                heading.textSize = 14f
                body.textSize = 14f
                prompt.textSize = 14f
                status.textSize = 12f
            } catch (_: Throwable) {}
        }
        val pi = row(button("Outline"){ tree() },button("To OPML"){ convert() },
            button("Import"){ importFile.launch(arrayOf("*/*")) },button("Export"){ export() },
            button("Dream"){ dream() },button("Archive"){ archive() }).also { piRow = it }
        val funkit = row(button("Provider"){ providers() },button("Speak"){ speak() },
            button("Stop"){ speech?.stop(); player?.pause() },button("Save voice"){ speak(true) },
            button("Play"){ play() },button("WAV"){ exportVoice() },button("Memory"){ memory() },button("Parent"){ if(doc.parent>0) open(doc.parent) else note("No parent") },
            button("Replies"){ listDocs(parent=doc.id.takeIf { it>0 } ?: error("Save first")) }).also { funkitRow = it }
        fun switch(to: String) = switchMode(to)
        // Top nav — Back is always visible so you can exit PiKit/FunKit without closing the app
        val backBtn = button("← Back"){
            when (mode) {
                "FunKit" -> switch("PiKit")
                "PiKit" -> listDocs() // Back from PiKit opens Docs so you can bail without reopening the app
                else -> switch("PiKit")
            }
        }
        // Long-press Back always goes to Docs, short-press toggles FunKit→PiKit
        backBtn.setOnLongClickListener { listDocs(); true }
        column.addView(row(backBtn,button("PiKit"){ switch("PiKit") },button("FunKit"){ switch("FunKit") },
            button("Docs"){ listDocs() },button("New"){ save(); show(Doc()) },button("Save"){ save(); require(doc.id>0) { "Write something first" }; note("Saved #"+doc.id) },button("Delete"){ removeDocument() },button("📷 Photo"){ takeScreenshot() },button("↗ Share"){ shareDocument() }))
        column.addView(status)
        column.addView(pi)
        column.addView(funkit)
        column.addView(heading)
        // Clear row for heading — protects against paste floods without reopening the app
        column.addView(row(button("Clear title"){ heading.text.clear(); note("Title cleared") },
            button("Clear prompt"){ prompt.text.clear(); note("Prompt cleared") },
            button("Clear body"){ body.text.clear(); lastSelection=null; lastSelectionRange=null; note("Body cleared") },
            button("Clear all"){
                dialog("Clear all fields?").setMessage("Erase title, body and prompt? This does not delete the saved document — just the on-screen fields.")
                    .setPositiveButton("Clear"){ _,_ -> heading.text.clear(); body.text.clear(); prompt.text.clear(); lastSelection=null; lastSelectionRange=null; note("Cleared") }
                    .setNegativeButton("Cancel", null).show()
            }))
        column.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        column.addView(LinearLayout(this).apply {
            addView(prompt,LinearLayout.LayoutParams(0,-2,1f))
            addView(button("Ask / Run"){ command() })
            addView(button("Illustrate"){ illustrate() })
        })
        switch(mode)
        // Remember selection so Ask/Illustrate don't fall back to full doc when body loses focus to prompt
        body.setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) rememberSelection() }
        // Handle incoming share (ACTION_SEND) — document sharing flow
        handleShareIntent(intent)
        val id = state?.getLong("id") ?: intent.getLongExtra("id",prefs.getLong("last",0))
        if(id>0) show(db.read(id))
        prompt.setText(state?.getString("prompt").orEmpty())
        speech = TextToSpeech(this) { ready = it==TextToSpeech.SUCCESS }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            ?: intent.clipData?.getItemAt(0)?.text?.toString()
        val title = intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: text?.lines()?.firstOrNull()?.take(80) ?: "Shared"
        var body = text ?: ""
        // If sharing a file URI, read it
        if (body.isEmpty()) {
            val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: intent.clipData?.getItemAt(0)?.uri
            if (uri != null) {
                try {
                    body = contentResolver.openInputStream(uri)?.bufferedReader()?.use { r ->
                        val buf = CharArray(900001)
                        var n = 0
                        while (n < buf.size) {
                            val c = r.read(buf, n, buf.size - n)
                            if (c < 0) break
                            n += c
                        }
                        String(buf, 0, n)
                    } ?: ""
                } catch (_: Exception) { }
            }
        }
        if (body.isNotBlank()) {
            show(Doc(title = title, body = body))
            save()
            note("Imported shared content (${body.length} chars)")
        }
    }

    private fun shareDocument() {
        val cur = current()
        if (cur.body.isBlank() && cur.title.isBlank()) {
            note("Nothing to share")
            return
        }
        // Go (pacific) VR: system chooser is head-locked and doesn't accept 3DoF controller.
        // Use file-based sharing that's world-locked in Oculus TV.
        if (isPacific()) {
            try {
                if (android.os.Build.VERSION.SDK_INT >= 23) {
                    val perm = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                    if (androidx.core.content.ContextCompat.checkSelfPermission(this, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(perm), 1002)
                    }
                }
                val pubDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    ?: getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                pubDir?.mkdirs()
                val safeTitle = cur.title.take(40).replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "doc" }
                val file = File(pubDir, "$safeTitle-${System.currentTimeMillis()}.txt")
                file.writeText(cur.title + "\n\n" + cur.body)
                sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)))
                val msg = "Document saved to Download/${file.name}\n\nFull path:\n${file.absolutePath}\n\nFind it in Files → Download or pull via:\nadb pull \"${file.absolutePath}\" ~/Downloads/"
                AlertDialog.Builder(this).setTitle("Document shared").setMessage(msg).setPositiveButton("OK", null)
                    .setNegativeButton("Open Folder") { _, _ ->
                        try {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(Uri.parse("file://${pubDir?.absolutePath}"), "resource/folder")
                            }
                            startActivity(intent)
                        } catch (_: Exception) { }
                    }.show()
                note("Shared to Download/${file.name}")
                return
            } catch (e: Exception) {
                // Fall through to chooser as fallback
                note("File share failed: ${e.message} — trying system chooser")
            }
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, cur.title)
            putExtra(Intent.EXTRA_TEXT, cur.body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT)
        }
        try {
            startActivity(Intent.createChooser(send, "Share document"))
        } catch (e: Exception) {
            note("No share target: ${e.message}")
        }
    }
    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when (mode) {
            "FunKit" -> switchMode("PiKit")
            "PiKit" -> runCatching { listDocs() }.onFailure { super.onBackPressed() }
            else -> super.onBackPressed()
        }
    }
    override fun onPause() {
        runCatching { save() }.onFailure { note("Save failed: "+it.message) }
        super.onPause()
    }
    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putLong("id",doc.id)
        out.putString("mode",mode)
        out.putString("prompt",prompt.text.toString())
    }
    override fun onDestroy() { player?.release(); speech?.shutdown(); super.onDestroy() }

    private fun listDocs(query: String="",parent: Long?=null) {
        save()
        val entries = db.list(query,parent)
        val search = field("Title or full text").apply { setText(query) }
        dialog(if(parent==null) "Documents" else "Replies").setView(search)
            .setPositiveButton("Search"){ _,_ -> listDocs(search.text.toString()) }
            .setItems(entries.map { "#"+it.first+"   "+it.second }.toTypedArray()){ _,i -> open(entries[i].first) }.show()
    }
    private fun archive() {
        save()
        lifecycleScope.launch {
            runCatching {
                val pages = DatabaseProvider.get(this@StudioActivity).archiveDao().list(30)
                if(pages.isEmpty()) note("No archived pages")
                else dialog("Recent captures").setItems(pages.map { it.title }.toTypedArray()){ _,i ->
                    lifecycleScope.launch {
                        runCatching { open(withContext(Dispatchers.IO) { db.capture(pages[i]) }) }
                            .onFailure { note("Could not open capture") }
                    }
                }.show()
            }.onFailure { note("Could not read archive") }
        }
    }
    private val importFile = registerForActivityResult(OpenDocument()) { uri ->
        if(uri!=null) lifecycleScope.launch {
            runCatching {
                val text = withContext(Dispatchers.IO) {
                    requireNotNull(contentResolver.openInputStream(uri)).bufferedReader().use {
                        val buffer = CharArray(900001)
                        var n = 0
                        while(n<buffer.size) {
                            val count = it.read(buffer,n,buffer.size-n)
                            if(count<0) break
                            n+=count
                        }
                        String(buffer,0,n).also { s -> require(!s.contains('\u0000') && s.toByteArray().size<=900000) }
                    }
                }
                save()
                show(Doc(title=uri.lastPathSegment?.substringAfterLast('/') ?: "Import",body=text))
                save()
            }.onFailure { note("Choose UTF-8 text or OPML up to 900 KB") }
        }
    }
    private var pendingTokenEdit: EditText? = null
    private val pickTokenFile = registerForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val raw = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }?.trim() ?: ""
                // API keys are single line; take first non-empty line, strip whitespace/BOM
                val key = raw.lines().firstOrNull { it.isNotBlank() }?.trim()?.replace("\uFEFF","") ?: raw.trim()
                if (key.length > 8192) throw IllegalArgumentException("File too large for API key (${key.length} chars)")
                pendingTokenEdit?.setText(key)
                pendingTokenEdit?.setSelection(key.length)
                note("Loaded key from file (${key.length} chars)")
            } catch (e: Exception) {
                note("Could not read file: ${e.message}")
            }
            pendingTokenEdit = null
        }
    }

    private val exportFile = registerForActivityResult(CreateDocument("text/plain")) { uri ->
        if(uri!=null) runCatching { requireNotNull(contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(doc.body) } }
            .onFailure { note("Export failed") }
    }
    private fun export() {
        save()
        exportFile.launch(doc.title.substringBeforeLast('.')+if(doc.body.contains("<opml")) ".opml" else ".txt")
    }
    private fun dream() {
        val text = selected()
        require(text.isNotBlank()) { "Select or enter text first" }
        save()
        show(Doc(title="Dream · "+doc.title,body=Dream.capsule(doc.id,text),parent=doc.id))
        save()
    }
    private fun convert() {
        val entries = Outline.fromText(selected())
        require(entries.isNotEmpty()) { "Add text first" }
        save()
        show(Doc(title=doc.title+" outline",body=Outline.write(doc.title,entries),parent=doc.id))
        save()
        tree()
    }
    private fun tree() {
        val entries = Outline.parse(body.text.toString()).toMutableList()
        val closed = mutableSetOf<Int>()
        val list = ListView(this)
        dialog("Outline · hold to edit").setView(list).show()
        fun refresh() {
            val visible = mutableListOf<Int>()
            var hideBelow = Int.MAX_VALUE
            entries.forEachIndexed { i,node ->
                if(node.depth <= hideBelow) {
                    visible.add(i)
                    hideBelow = if(i in closed) node.depth else Int.MAX_VALUE
                }
            }
            fun branch(i: Int) = (entries.getOrNull(i+1)?.depth ?: -1)>entries[i].depth
            val labels = visible.map { i ->
                "    ".repeat(entries[i].depth)+(if(!branch(i)) "• " else if(i in closed) "▸ " else "▾ ")+
                    entries[i].title+if(entries[i].link!=null) " ↗" else ""
            }
            val position = list.firstVisiblePosition.coerceAtLeast(0)
            list.adapter = ArrayAdapter(this,android.R.layout.simple_list_item_1,labels)
            list.setSelection(position)
            fun edit(i: Int) {
                val node = entries[i]
                val label = field("Node").apply { setText(node.title) }
                val child = field("Optional child")
                val builder = dialog("Edit node").setView(group(label,child)).setPositiveButton("Apply"){ _,_ ->
                    entries[i] = node.copy(attrs=node.attrs+("text" to label.text.toString()))
                    if(child.text.isNotBlank()) entries.add(i+1,Entry(node.depth+1,mapOf("text" to child.text.toString())))
                    body.setText(Outline.write(heading.text.toString(),entries))
                    closed.clear()
                    refresh()
                }
                node.link?.let { link ->
                    builder.setMessage(link)
                    if(Uri.parse(link).scheme in listOf("https","http")) builder.setNeutralButton("Open link"){ _,_ ->
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link))) }.onFailure { note("No browser") }
                    }
                }
                builder.show()
            }
            list.setOnItemClickListener { _,_,p,_ ->
                val i = visible[p]
                if(branch(i)) { if(!closed.add(i)) closed.remove(i); refresh() } else edit(i)
            }
            list.setOnItemLongClickListener { _,_,p,_ -> edit(visible[p]); true }
        }
        refresh()
    }

    private fun memory() {
        val input = EditText(this).apply {
            hint = "What should the model remember?"
            setText(prefs.getString("memory:$profile",""))
        }
        dialog("$profile instructions").setMessage("Included with each Ask for this profile. Clear to disable.")
            .setView(scroll(input)).setPositiveButton("Save"){ _,_ ->
                prefs.edit().putString("memory:$profile",input.text.toString().trim()).apply()
            }.show()
    }
    private val exportAudio = registerForActivityResult(CreateDocument("audio/wav")) { uri ->
        if(uri!=null) lifecycleScope.launch {
            runCatching {
                val file = audioFile(doc.id)
                withContext(Dispatchers.IO) {
                    requireNotNull(contentResolver.openOutputStream(uri)).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                }
            }.onFailure { note("Audio export failed") }
        }
    }
    private fun exportVoice() {
        require(audioFile(doc.id).exists()) { "Save voice first" }
        exportAudio.launch("FunKit-"+doc.id+".wav")
    }

    private fun takeScreenshot() {
        try {
            // Ensure storage permission on Go API 25 (WRITE_EXTERNAL_STORAGE is dangerous since 23)
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                val perm = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                if (androidx.core.content.ContextCompat.checkSelfPermission(this, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    androidx.core.app.ActivityCompat.requestPermissions(this, arrayOf(perm), 1001)
                }
            }
            // Print-friendly capture — Alfred noted dark-on-black doesn't survive off-device.
            // Render heading + body as black-on-white, like the document Share path saves clean text.
            val printView = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(android.graphics.Color.WHITE)
                val pad = (16 * resources.displayMetrics.density).toInt()
                setPadding(pad, pad, pad, pad)
            }
            val titleView = TextView(this).apply {
                text = heading.text.toString().ifBlank { "Untitled" }
                setTextColor(android.graphics.Color.BLACK)
                textSize = 20f
                setTypeface(null, android.graphics.Typeface.BOLD)
            }
            val bodyView = TextView(this).apply {
                text = body.text.toString().ifBlank { "(empty document)" }
                setTextColor(android.graphics.Color.BLACK)
                textSize = 15f
                // Allow wrapping, same as body EditText
            }
            val gap = (12 * resources.displayMetrics.density).toInt()
            printView.addView(titleView, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = gap })
            printView.addView(bodyView, LinearLayout.LayoutParams(-1, -2))
            // Measure at screen width for readable line length
            val width = (resources.displayMetrics.widthPixels * 0.9).toInt().coerceIn(720, 1080)
            val widthSpec = View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            printView.measure(widthSpec, heightSpec)
            printView.layout(0, 0, printView.measuredWidth, printView.measuredHeight)
            if (printView.measuredWidth == 0 || printView.measuredHeight == 0) {
                note("View not ready")
                return
            }
            val bitmap = Bitmap.createBitmap(printView.measuredWidth, printView.measuredHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(android.graphics.Color.WHITE)
            printView.draw(canvas)
            val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: File(filesDir, "Pictures")
            dir.mkdirs()
            val base = if (doc.id != 0L) "doc-${doc.id}" else "doc-new"
            val file = File(dir, "$base-${System.currentTimeMillis()}.png")
            java.io.FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
            bitmap.recycle()
            var publicPath: String? = null
            var publicOk = false
            try {
                val pubDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                pubDir?.mkdirs()
                if (pubDir != null) {
                    val pubFile = File(pubDir, file.name)
                    file.copyTo(pubFile, overwrite = true)
                    publicPath = pubFile.absolutePath
                    publicOk = true
                    sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(pubFile)))
                }
            } catch (_: Exception) { }
            val msg = if (publicOk) "Photo saved to Pictures/${file.name}\n\nFull path:\n${publicPath}\n\nAlso at:\n${file.absolutePath}"
                      else "Photo saved to\n${file.absolutePath}\n\n(Public Pictures copy needs Storage permission — also found in Files → Android → data → com.gross.aidreamcommunicator.beta2 → Pictures)"
            // Toast is easy to miss in VR (Oculus TV overlay is head-locked); also show a dialog
            note(msg)
            AlertDialog.Builder(this).setTitle("📷 Photo saved").setMessage(msg).setPositiveButton("OK", null).show()
        } catch (e: Exception) {
            val msg = "Photo failed: ${e.message}"
            note(msg)
            AlertDialog.Builder(this).setTitle("Photo failed").setMessage(msg).setPositiveButton("OK", null).show()
        }
    }

    private fun providers(pending: (() -> Unit)? = null) {
        val names = arrayOf("Local","Remote")
        dialog("Provider").setItems(names){ _,i ->
            val name = names[i]
            val endpoint = field("Server, /v1 or chat completions URL").apply {
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
                setText(prefs.getString(name+"url",""))
            }
            val model = field("Chat model ID").apply { setText(prefs.getString(name+"model","")) }
            val imageModel = field("Image model ID (e.g. gpt-image-1)").apply { setText(prefs.getString("image_model","")) }
            var reused = name==profile && secret.isNotEmpty()
            val token = field("API key · session only").apply {
                inputType = 129
                isSaveEnabled = false
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
                }
                if(name==profile) setText(secret)
            }
            val error = TextView(this).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
            val pickRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(token, LinearLayout.LayoutParams(0, -2, 1f))
                addView(button("Pick file") {
                    pendingTokenEdit = token
                    // Quest SAF can hide Downloads when filtering text/* — use */* so every file shows; still tolerates .txt
                    pickTokenFile.launch(arrayOf("*/*"))
                }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = (8 * resources.displayMetrics.density).toInt() })
            }
            val autoRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(button("Load key.txt") {
                    try {
                        val candidates = listOf(
                            java.io.File(filesDir, "key.txt"),
                            getExternalFilesDir(null)?.let { java.io.File(it, "key.txt") },
                            java.io.File("/data/local/tmp/key.txt"),
                            java.io.File("/sdcard/Download/key.txt"),
                            java.io.File("/sdcard/Documents/key.txt"),
                            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.let { java.io.File(it, "key.txt") }
                        ).filterNotNull()
                        val f = candidates.firstOrNull { it.exists() && it.canRead() }
                        if (f == null) {
                            error.text = "No key.txt found. Tried:\n" + candidates.joinToString("\n") { it.absolutePath } + "\n\nPush with:\nadb push ~/openai.key /sdcard/Download/key.txt\nor:\nadb push ~/openai.key /sdcard/Android/data/com.gross.aidreamcommunicator.beta2/files/key.txt"
                            return@button
                        }
                        val raw = f.readText().trim()
                        val key = raw.lines().firstOrNull { it.isNotBlank() }?.trim()?.replace("\uFEFF","") ?: raw.trim()
                        if (key.length > 8192) throw IllegalArgumentException("File too large (${key.length})")
                        token.setText(key)
                        token.setSelection(key.length)
                        note("Loaded key from ${f.absolutePath} (${key.length} chars)")
                    } catch (e: Exception) {
                        error.text = "Could not read key.txt: ${e.message}"
                    }
                }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = (8 * resources.displayMetrics.density).toInt() })
            }
            val help = if(i==0) "For Quinn use your Mac’s address, e.g. http://m6:8080. Loopback points to this phone. Leave the key blank for HTTP."
                else "Use https://api.openai.com/v1 for OpenAI. Keys are session-only — reenter after closing the editor, or use Pick file / Load key.txt."
            val form = dialog(name).setMessage(help)
                .setView(scroll(group(endpoint,model,imageModel,pickRow,autoRow,error)))
                .setPositiveButton(if(pending==null) "Use" else "Continue",null).show()
            form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val provider = runCatching {
                    Provider.configure(i==1,endpoint.text.toString(),model.text.toString(),token.text.toString())
                }.getOrElse {
                    error.text = it.message ?: "Check the provider settings."
                    return@setOnClickListener
                }
                if (reused && provider.key==secret && provider.url!=prefs.getString(name+"url","")) {
                    token.text.clear()
                    reused=false
                    error.text = "Server changed. Reenter the key for this server."
                    return@setOnClickListener
                }
                profile=name
                secret=provider.key
                val trimmedImageModel = imageModel.text.toString().trim()
                prefs.edit().putString("profile",name).putString(name+"url",provider.url)
                    .putString(name+"model",provider.model).putBoolean(name+"needsKey",secret.isNotEmpty())
                    .putString("image_model", trimmedImageModel).apply()
                update()
                form.dismiss()
                if(pending==null) {
                    val suffix = if (trimmedImageModel.isNotBlank()) " · image $trimmedImageModel" else ""
                    note("$name saved · "+provider.model + suffix)
                }
                else runCatching { pending() }.onFailure { note(it.message ?: "Could not resume Ask") }
            }
        }.show()
    }
    private fun command() {
        val input = prompt.text.toString().trim()
        val cmd = input.removePrefix("$").trim()
        val arg = cmd.substringAfter(' ',"").trim()
        if(!input.startsWith("$")) { ask(input); return }
        when(cmd.substringBefore(' ').uppercase()) {
            "LIST","SEARCH" -> listDocs(arg)
            "OPEN" -> open(arg.toLong())
            "NEW" -> { save(); show(Doc()); heading.setText(arg); save() }
            "SAVE" -> save()
            "ASK" -> ask(arg)
            "SPEAK" -> speak()
            "OPML" -> convert()
            "DREAM" -> dream()
            "TREE" -> tree()
            "PROVIDER" -> providers()
            else -> dialog("FunKit commands").setMessage("$ LIST [filter]\n$ OPEN id\n$ NEW title\n$ SAVE\n$ ASK question\n$ SPEAK\n$ OPML\n$ TREE\n$ DREAM\n$ PROVIDER").show()
        }
    }
    private fun illustrate() {
        // Use cached selection so we don't send the whole doc when body lost focus to prompt
        rememberSelection()
        val passage = selected()
        if (passage.isBlank()) {
            note("Highlight a passage to illustrate")
            return
        }
        val docId = doc.id
        val range = selectedRange()
        val s = range?.first ?: 0
        val e = range?.second ?: passage.length
        // Prompt review — seeded with selection, user edits, Generate is spend confirmation (brief §2)
        val promptField = EditText(this).apply {
            setText(passage)
            setSelection(0, passage.length)
            hint = "Edit the image prompt"
            minLines = 3
            gravity = Gravity.TOP
        }
        val imageModelKey = "image_model"
        val currentImageModel = prefs.getString(imageModelKey, "") ?: ""
        val modelField = EditText(this).apply {
            hint = "Image model ID (e.g. dall-e-3, gpt-image-1)"
            setText(currentImageModel)
        }
        val error = TextView(this).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val clearPromptBtn = button("Clear prompt") { promptField.text.clear(); promptField.requestFocus() }
        val promptGroup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@StudioActivity).apply { text = "Prompt (seeded from ${passage.length} chars — only your selection, not the whole doc)"; textSize = 11f })
            addView(promptField)
            addView(clearPromptBtn, LinearLayout.LayoutParams(-2,-2).apply { topMargin = (4 * resources.displayMetrics.density).toInt() })
            addView(TextView(this@StudioActivity).apply {
                text = "${passage.length} chars will be sent — Cancel backs out without charge"
                textSize = 10f; setTextColor(0xFF666666.toInt())
            })
        }
        val modelGroup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@StudioActivity).apply { text = "Image model"; textSize = 12f })
            addView(modelField)
        }
        val form = dialog("Illustrate").setTitle("Illustrate — ${passage.length} chars selected").setMessage("Review the prompt — nothing is sent until you tap Generate. Cancel or Back backs out without charge. One tap, one image.")
            .setView(scroll(group(promptGroup, modelGroup, error)))
            .setPositiveButton("Generate", null).setNegativeButton("Cancel", null).setNeutralButton("Clear", null).show()
        // Neutral Clear clears the prompt without dismissing — lets you bail on junk without sending
        form.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { promptField.text.clear() }
        form.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val prompt = promptField.text.toString().trim()
            val imageModel = modelField.text.toString().trim()
            if (prompt.isBlank()) {
                error.text = "Enter a prompt"
                return@setOnClickListener
            }
            if (imageModel.isBlank()) {
                error.text = "Enter an image model ID"
                return@setOnClickListener
            }
            // Save image model for next time — same surface as Ask model
            prefs.edit().putString(imageModelKey, imageModel).apply()
            val address = prefs.getString(profile+"url","").orEmpty()
            if (address.isBlank() || (prefs.getBoolean(profile+"needsKey",false) && secret.isBlank())) {
                providers { illustrate() }
                return@setOnClickListener
            }
            // HTTPS only (brief §3)
            if (address.startsWith("http://")) {
                error.text = "Image generation requires HTTPS. Use https://api.openai.com/v1"
                return@setOnClickListener
            }
            val provider = try {
                Provider.configure(profile=="Remote", address, prefs.getString(profile+"model","") ?: "", secret)
            } catch (e: Exception) {
                error.text = e.message ?: "Check provider"
                return@setOnClickListener
            }
            form.dismiss()
            // World-locked progress (brief §5) — dialog, not Toast (Go head-locked Toast is missed)
            val progress = dialog("Generating image").setMessage("Calling ${imageModel} — one image, one charge…").setCancelable(false).show()
            busy = true; update()
            lifecycleScope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        provider.generateImage(prompt, imageModel)
                    }
                    // Downsample on load for Go memory (brief §5 — 990fc25 generalized)
                    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    val maxW = 1024 // display width on Go
                    var sample = 1
                    while (opts.outWidth / sample > maxW) sample *= 2
                    val decodeOpts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                        ?: error("Could not decode image")
                    // Save to public Pictures + Archive (brief §4)
                    val timestamp = java.time.Instant.now().toString()
                    val safeDoc = docId.takeIf { it != 0L } ?: 0L
                    val filename = "img-${safeDoc}-${System.currentTimeMillis()}.png"
                    val pubDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    pubDir?.mkdirs()
                    val publicFile = File(pubDir, filename)
                    val appDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: File(filesDir, "Pictures")
                    appDir.mkdirs()
                    val appFile = File(appDir, filename)
                    // Write both; public is primary for Gallery/MTP/adb pull
                    java.io.FileOutputStream(publicFile).use { it.write(bytes) }
                    java.io.FileOutputStream(appFile).use { it.write(bytes) }
                    sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(publicFile)))
                    // Provenance record (brief §4 — prompt-as-sent, model, timestamp, anchor)
                    val rec = com.gross.aidreamcommunicator.data.GeneratedImage(
                        docId = safeDoc, prompt = prompt, modelId = imageModel, timestamp = timestamp,
                        sourcePassage = passage, sourceStart = s, sourceEnd = e,
                        imagePath = appFile.absolutePath, publicPath = publicFile.absolutePath
                    )
                    val imageId = withContext(Dispatchers.IO) { com.gross.aidreamcommunicator.data.DatabaseProvider.get(this@StudioActivity).generatedImageDao().insert(rec) }
                    progress.dismiss()
                    // Insert image adjacent to passage — show in document view
                    showImageInDocument(bmp, rec, publicFile)
                    note("Image saved to Pictures/${filename} (#${imageId})")
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    progress.dismiss()
                    val reason = e.message ?: "Image generation failed"
                    // Plain in-app message, no retry (brief §3)
                    if (!isFinishing && !isDestroyed) {
                        // World-locked dialog (brief §5)
                        dialog("Image failed").setMessage(reason + "\n\nNo second charge — one tap, one call. Check the API key and image model ID.")
                            .setPositiveButton("Edit") { _, _ -> illustrate() }.setNegativeButton("Dismiss", null).show()
                    }
                } finally { busy = false; update() }
            }
        }
    }

    private fun showImageInDocument(bmp: android.graphics.Bitmap, rec: com.gross.aidreamcommunicator.data.GeneratedImage, file: File) {
        // Display the image fit-to-width (Go display) below the body, with provenance caption
        try {
            val imageView = android.widget.ImageView(this).apply {
                setImageBitmap(bmp)
                adjustViewBounds = true
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                // Memory: tag the bitmap for later recycle if needed
                tag = rec.id
            }
            val caption = TextView(this).apply {
                text = "Image #${rec.id} · ${rec.modelId} · ${rec.timestamp.take(19)} · prompt: \"${rec.prompt.take(80)}\" · from: \"${rec.sourcePassage.take(40)}…\""
                textSize = 11f
                setTextColor(0xFF666666.toInt())
                setPadding((8 * resources.displayMetrics.density).toInt(), 4, (8 * resources.displayMetrics.density).toInt(), (8 * resources.displayMetrics.density).toInt())
            }
            // Insert adjacent to body — add to column below body
            val idx = column.indexOfChild(body)
            if (idx >= 0) {
                column.addView(imageView, idx + 1, LinearLayout.LayoutParams(-1, -2))
                column.addView(caption, idx + 2, LinearLayout.LayoutParams(-1, -2))
            } else {
                column.addView(imageView)
                column.addView(caption)
            }
            // Tap image to open full file
            imageView.setOnClickListener {
                try {
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
                    startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, "image/png"); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) })
                } catch (_: Exception) {
                    note("Image at ${file.absolutePath}")
                }
            }
        } catch (e: Exception) {
            note("Could not display image: ${e.message}")
        }
    }

    private fun ask(question: String, context: String = selected()) {
        require(!busy && question.isNotBlank()) { "Enter a question and wait for any pending reply" }
        val address = prefs.getString(profile+"url","").orEmpty()
        val model = prefs.getString(profile+"model","").orEmpty()
        if(model.isBlank() || address.isBlank() || (prefs.getBoolean(profile+"needsKey",false) && secret.isBlank())) {
            providers { ask(question,context) }
            return
        }
        val provider = Provider.configure(profile=="Remote",address,model,secret)
        val memory = prefs.getString("memory:$profile","").orEmpty()
        val message = listOf(memory,question).filter { it.isNotBlank() }.joinToString("\n\n")
        save()
        val parent = doc.id
        val warning = if(provider.url.startsWith("http:")) "\nUnencrypted HTTP. Use only on a trusted connection." else ""
        dialog("Send to "+provider.model+"?").setMessage(provider.url+"\nQuestion and "+context.length+" characters of context. Profile instructions: "+memory.length+" characters."+warning)
            .setPositiveButton("Send"){ _,_ ->
                busy=true
                update()
                lifecycleScope.launch {
                    try {
                        val answer = withContext(Dispatchers.IO) { provider.ask(message,context) }
                        val reply = Doc(title=question.take(80),body=answer,parent=parent)
                        val id = db.save(reply)
                        if(doc.id==parent && current()==doc) { open(id); prompt.text.clear() }
                        else note("Saved response #"+id)
                    } catch(e: CancellationException) {
                        throw e
                    } catch(e: Exception) {
                        val reason = when(e) {
                            is java.net.UnknownHostException -> "Server name not found. Check the address and network."
                            is java.net.ConnectException -> "Could not connect. Check the host, port and server listener. 127.0.0.1 means this phone."
                            is java.net.SocketTimeoutException -> "Server timed out. Check its status or select a shorter passage."
                            is org.json.JSONException -> "Expected a chat completions response. Check the endpoint."
                            else -> e.message ?: "Request failed."
                        }
                        if(!isFinishing && !isDestroyed) dialog("Ask failed").setMessage(reason)
                            .setPositiveButton("Edit provider"){ _,_ -> providers { ask(question,context) } }.show()
                    }
                    finally { busy=false; update() }
                }
            }.show()
    }

    private var player: android.media.MediaPlayer? = null
    private fun audioFile(id: Long) = File(filesDir,"speech-$id.wav")
    private fun play() {
        val file = audioFile(doc.id)
        require(file.exists()) { "Save voice first" }
        player?.release()
        player = android.media.MediaPlayer().apply { setDataSource(file.path); prepare(); start() }
    }
    private fun speak(record: Boolean=false) {
        check(ready) { "Speech engine unavailable" }
        val text = selected()
        require(text.isNotBlank()) { "Select or enter text" }
        val tts = requireNotNull(speech)
        val limit = TextToSpeech.getMaxSpeechInputLength()
        if(!record) {
            text.chunked(limit).forEachIndexed { i,chunk ->
                check(tts.speak(chunk,if(i==0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,null,"read$i")==0)
            }
            return
        }
        require(text.length<=limit) { "Select up to $limit characters to save voice" }
        save()
        val file = audioFile(doc.id)
        val temp = File.createTempFile("voice",".wav",cacheDir)
        tts.setOnUtteranceProgressListener(object: UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) {
                if(id==temp.name) {
                    val ok = temp.renameTo(file)
                    runOnUiThread { note(if(ok) "Voice saved" else "Save failed") }
                }
            }
            override fun onError(id: String) { temp.delete(); runOnUiThread { note("Speech failed") } }
        })
        check(tts.synthesizeToFile(text,null,temp,temp.name)==0)
    }
}
