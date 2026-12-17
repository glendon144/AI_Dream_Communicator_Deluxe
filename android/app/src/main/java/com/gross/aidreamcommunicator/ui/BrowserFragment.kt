package com.gross.aidreamcommunicator.ui
import com.gross.aidreamcommunicator.*

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.gross.aidreamcommunicator.capture.CaptureManager
import com.gross.aidreamcommunicator.capture.HtmlSanitizer
import com.gross.aidreamcommunicator.data.DatabaseProvider
import com.gross.aidreamcommunicator.data.HistoryEntry
import com.gross.aidreamcommunicator.databinding.FragmentBrowserBinding
import com.gross.aidreamcommunicator.network.NavigatorRpc
import com.gross.aidreamcommunicator.webmcp.WebMcpBridge
import kotlinx.coroutines.launch

class BrowserFragment : Fragment() {
    private var _binding: FragmentBrowserBinding? = null
    private val binding get() = _binding!!
    private var pendingUrl: String? = null
    private var lastLoadWasArchived = false
    private var webMcpBridge: WebMcpBridge? = null
    private var afterLiveLoad: (() -> Unit)? = null
    private var skipNextHistory = false

    fun isViewReady(): Boolean = _binding != null
    fun currentWebUrl(): String? = _binding?.webView?.url
    fun toStudio(map: Boolean) {
        val web = _binding?.webView ?: return
        val title = web.title.orEmpty()
        val url = web.url.orEmpty()
        val script = if (map) """Array.from(document.links).slice(0,500).map(a=>[(a.innerText||a.href).slice(0,250),a.href.slice(0,2048)])"""
            else """(String(window.getSelection())||document.body.innerText).slice(0,180000)"""
        web.evaluateJavascript(script) { json ->
            val ctx = context ?: return@evaluateJavascript
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    val content = if (map) {
                        val links = org.json.JSONArray(json)
                        val entries = mutableListOf(Entry(0,mapOf("text" to title,"_href" to url)))
                        repeat(links.length()) {
                            val link = links.getJSONArray(it)
                            entries += Entry(1,mapOf("text" to link.getString(0),"_href" to link.getString(1)))
                        }
                        Outline.write(title,entries)
                    } else url+"\n\n"+(org.json.JSONTokener(json).nextValue() as String)
                    val id = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        Library.get(ctx).save(Doc(title=title,body=content))
                    }
                    startActivity(android.content.Intent(ctx,StudioActivity::class.java).putExtra("id",id))
                } catch (e: Exception) {
                    android.widget.Toast.makeText(ctx,"Capture failed: "+e.message,1).show()
                }
            }
        }
    }

    /** Public entry for MainActivity URL bar. Safe to call before view exists. */
    fun navigateTo(rawUrl: String) {
        val url = NavigatorRpc.normalizeUrl(rawUrl)
        try {
            NavigatorRpc.validateFetchUrl(url)
        } catch (e: Exception) {
            android.widget.Toast.makeText(requireContext(), "Blocked: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val wv = _binding?.webView
        lastLoadWasArchived = false
        if (wv != null) {
            wv.settings.javaScriptEnabled = true
            wv.loadUrl(url)
        } else pendingUrl = url
    }

    /**
     * Restore an archived snapshot stripped of active content.
     * JS is disabled for the recovered load (external links still work);
     * live browsing via [navigateTo] re-enables it.
     */
    fun loadArchivedPage(html: String, baseUrl: String?) {
        val wv = _binding?.webView ?: return
        lastLoadWasArchived = true
        val clean = HtmlSanitizer.sanitizeForReader(html)
        wv.settings.javaScriptEnabled = false
        wv.loadDataWithBaseURL(baseUrl, clean, "text/html", "utf-8", null)
    }

    private fun isPacific(): Boolean = android.os.Build.DEVICE == "pacific" || android.os.Build.MODEL == "Pacific"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentBrowserBinding.inflate(inflater, container, false)
        binding.webView.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            if (isPacific()) {
                // Go's virtual screen is small; reduce zoom so pages fit without huge ASK FAB
                settings.textZoom = 85
                // FAB would be huge on Go's low DPI; shrink it
                binding.fabArchive.customSize = (56 * 0.75 * resources.displayMetrics.density).toInt().let { (40 * resources.displayMetrics.density).toInt() }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    // A tapped link leaves any recovered snapshot: this is a live load
                    lastLoadWasArchived = false
                    // Port of _validate_fetch_url allowlist
                    return try {
                        NavigatorRpc.validateFetchUrl(request.url.toString())
                        false
                    } catch (e: Exception) { true }
                }

                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    webMcpBridge?.onPageStarted()
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    if (lastLoadWasArchived) return
                    if (!url.startsWith("http://") && !url.startsWith("https://")) return
                    afterLiveLoad?.let { cb -> afterLiveLoad = null; cb() }
                    if (skipNextHistory) {
                        skipNextHistory = false
                        return
                    }
                    val title = view.title ?: url
                    lifecycleScope.launch {
                        try {
                            DatabaseProvider.get(requireContext()).historyDao().insert(
                                HistoryEntry(url = url, title = title, visitedAt = java.time.Instant.now().toString())
                            )
                        } catch (_: Exception) { /* history is best-effort */ }
                    }
                }
            }
            // Native half of the WebMCP page bridge (port of ai_navigator_android).
            // Attached before the first load so document-start injection applies.
            webMcpBridge = WebMcpBridge(requireContext(), this)
            val restored = savedInstanceState?.getBundle(KEY_WEBVIEW)?.let { restoreState(it); true } ?: false
            if (restored) {
                skipNextHistory = true // don't log the rotation restore as a new visit
            } else {
                loadUrl(pendingUrl ?: "https://example.com")
            }
            pendingUrl = null
        }
        binding.fabArchive.setOnClickListener { archiveCurrentPage() }
        return binding.root
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _binding?.webView?.let {
            val bundle = Bundle()
            it.saveState(bundle)
            outState.putBundle(KEY_WEBVIEW, bundle)
        }
    }

    companion object {
        private const val KEY_WEBVIEW = "browser_webview_state"
    }

    /** Archive current WebView page into Room + queue PiKit handoff. */
    fun archiveCurrentPage() {
        val wv = _binding?.webView ?: run {
            android.widget.Toast.makeText(requireContext(), "Browser not ready", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val url = wv.url ?: run {
            android.widget.Toast.makeText(requireContext(), "Nothing to archive", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val title = wv.title ?: url
        wv.evaluateJavascript("(function(){return document.documentElement.outerHTML})()") { html ->
            // evaluateJavascript returns a JSON-encoded string; decode it
            val unescaped = try {
                if (html == null || html == "null") ""
                else org.json.JSONTokener(html).nextValue() as? String ?: html
            } catch (_: Exception) { html?.trim('"') ?: "" }
            lifecycleScope.launch {
                try {
                    val db = DatabaseProvider.get(requireContext())
                    val mgr = CaptureManager(requireContext(), db)
                    val id = mgr.saveCapture(url, title, unescaped.ifEmpty { "<html></html>" })
                    mgr.queuePikitHandoff(id)
                    android.widget.Toast.makeText(requireContext(), "Archived #$id", android.widget.Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    android.widget.Toast.makeText(requireContext(), "Archive failed: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onDestroyView() {
        webMcpBridge?.dispose()
        webMcpBridge = null
        afterLiveLoad = null
        super.onDestroyView()
        _binding = null
    }

    // ---- WebMCP hooks (used by WebMcpActionsFragment via MainActivity) ----

    fun webMcpScan(cb: WebMcpBridge.JsonCallback) {
        webMcpBridge?.scan(cb)
    }

    fun webMcpRunDom(payload: org.json.JSONObject, cb: WebMcpBridge.JsonCallback) {
        webMcpBridge?.runDom(payload, cb)
    }

    fun webMcpInvokeTool(name: String, args: org.json.JSONObject, cb: WebMcpBridge.JsonCallback) {
        webMcpBridge?.invokeTool(name, args, cb)
    }

    fun webMcpInvokeForm(
        formIndex: Int, toolName: String, args: org.json.JSONObject, submit: Boolean,
        cb: WebMcpBridge.JsonCallback
    ) {
        webMcpBridge?.invokeForm(formIndex, toolName, args, submit, cb)
    }

    /** Navigate to [url], then run [onLoaded] once the live page finishes. */
    fun navigateThen(url: String, onLoaded: () -> Unit) {
        try {
            NavigatorRpc.validateFetchUrl(url)
        } catch (e: Exception) {
            android.widget.Toast.makeText(requireContext(), "Blocked: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        afterLiveLoad = onLoaded
        val wv = _binding?.webView
        lastLoadWasArchived = false
        if (wv != null) {
            wv.settings.javaScriptEnabled = true
            wv.loadUrl(url)
        } else {
            pendingUrl = url
        }
    }
}
