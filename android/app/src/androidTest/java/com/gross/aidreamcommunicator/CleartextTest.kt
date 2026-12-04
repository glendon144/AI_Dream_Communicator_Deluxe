package com.gross.aidreamcommunicator

import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The app is a general-purpose browser: http:// pages (e.g. WebMCP manifest
 * homepages) must load without ERR_CLEARTEXT_NOT_PERMITTED. Runs on-device.
 */
@RunWith(AndroidJUnit4::class)
class CleartextTest {
    @Test
    fun httpPageLoadsWithoutCleartextError() {
        val instr = InstrumentationRegistry.getInstrumentation()
        val app = instr.targetContext
        val latch = CountDownLatch(1)
        var error: String? = null
        var finishedUrl: String? = null
        var webView: WebView? = null
        instr.runOnMainSync {
            webView = WebView(app).apply {
                settings.javaScriptEnabled = true
                webViewClient = object : WebViewClient() {
                    override fun onReceivedError(
                        view: WebView, request: WebResourceRequest, err: WebResourceError
                    ) {
                        if (request.isForMainFrame && error == null) {
                            error = err.description?.toString()
                            latch.countDown()
                        }
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        if (error == null && finishedUrl == null) {
                            finishedUrl = url
                            latch.countDown()
                        }
                    }
                }
                loadUrl("http://example.com/")
            }
        }
        try {
            assertTrue("timed out loading http page", latch.await(45, TimeUnit.SECONDS))
            assertNull("http load failed: $error", error)
            assertNotNull(finishedUrl)
        } finally {
            instr.runOnMainSync { webView?.destroy() }
        }
    }
}
