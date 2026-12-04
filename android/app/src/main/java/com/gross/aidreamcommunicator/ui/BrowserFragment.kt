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
import com.gross.aidreamcommunicator.databinding.FragmentBrowserBinding
import com.gross.aidreamcommunicator.network.NavigatorRpc

class BrowserFragment : Fragment() {
    private var _binding: FragmentBrowserBinding? = null
    private val binding get() = _binding!!

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentBrowserBinding.inflate(inflater, container, false)
        binding.webView.apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    // Port of _validate_fetch_url allowlist
                    return try {
                        NavigatorRpc.validateFetchUrl(request.url.toString())
                        false
                    } catch (e: Exception) { true }
                }
            }
            loadUrl("https://example.com")
            // Bridge for WebMCP: mirrors qt_panes.py _run_webmcp_js
            addJavascriptInterface(WebMcpBridge(), "AndroidWebMcp")
        }
        binding.fabArchive.setOnClickListener {
            // Archive via CaptureManager (ports capture_store.py atomic)
        }
        return binding.root
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    class WebMcpBridge {
        @android.webkit.JavascriptInterface
        fun postAction(json: String): String = "{\"status\":\"ok\"}"
    }
}
