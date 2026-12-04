package com.gross.aidreamcommunicator.ui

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
import kotlinx.coroutines.launch

class BrowserFragment : Fragment() {
    private var _binding: FragmentBrowserBinding? = null
    private val binding get() = _binding!!
    private var pendingUrl: String? = null
    private var lastLoadWasArchived = false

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

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentBrowserBinding.inflate(inflater, container, false)
        binding.webView.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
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

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    if (lastLoadWasArchived) return
                    if (!url.startsWith("http://") && !url.startsWith("https://")) return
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
            loadUrl(pendingUrl ?: "https://example.com")
            pendingUrl = null
            // Bridge for WebMCP: mirrors qt_panes.py _run_webmcp_js
            addJavascriptInterface(WebMcpBridge(), "AndroidWebMcp")
        }
        binding.fabArchive.setOnClickListener { archiveCurrentPage() }
        return binding.root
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

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    class WebMcpBridge {
        @android.webkit.JavascriptInterface
        fun postAction(json: String): String = "{\"status\":\"ok\"}"
    }
}
