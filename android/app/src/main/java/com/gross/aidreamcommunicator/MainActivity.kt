package com.gross.aidreamcommunicator

import android.content.res.Configuration
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.tabs.TabLayoutMediator
import com.gross.aidreamcommunicator.databinding.ActivityMainBinding
import com.gross.aidreamcommunicator.ui.ArchiveFragment
import com.gross.aidreamcommunicator.ui.BrowserFragment
import com.gross.aidreamcommunicator.ui.MemoryWeaveFragment
import com.gross.aidreamcommunicator.ui.WebMcpActionsFragment

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    // Never hold fragment instances across recreation: FragmentManager restores
    // the previous instances after rotation, so every button would talk to a
    // detached fragment. Instead fragments are captured + wired in onAttachFragment,
    // which runs for both fresh and restored fragments.
    private var browserFragment: BrowserFragment? = null
    private var archiveFragment: ArchiveFragment? = null
    private var memoryFragment: MemoryWeaveFragment? = null
    private var webMcpFragment: WebMcpActionsFragment? = null

    private val tabTitles = listOf("Browser", "Archive", "Memory", "WebMCP")

    override fun onCreateOptionsMenu(menu: android.view.Menu): Boolean {
        for (mode in listOf("PiKit", "FunKit")) {
            menu.add(mode).apply {
                setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
                setOnMenuItemClickListener {
                    startActivity(android.content.Intent(this@MainActivity, StudioActivity::class.java).putExtra("mode",mode))
                    true
                }
            }
        }
        menu.add("Capture selection or page").setOnMenuItemClickListener {
            browserFragment?.toStudio(false)
            true
        }
        menu.add("Map page links in PiKit").setOnMenuItemClickListener {
            browserFragment?.toStudio(true)
            true
        }

        return true
    }

    private fun isPacific(): Boolean = android.os.Build.DEVICE == "pacific" || android.os.Build.MODEL == "Pacific"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logWebViewVersion()
        if (isPacific()) {
            // Go's head-locked 2D window is small; shrink chrome so tabs/buttons are visible without scrolling
            // and make the window world-lockable when launched from Unknown Sources (resizeableActivity).
            window.decorView.post {
                try {
                    // Reduce WebView text zoom for Go's low DPI virtual screen
                    // BrowserFragment will also apply textZoom 85 when it creates the WebView.
                } catch (_: Throwable) {}
            }
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        if (isPacific()) {
            // Compact Go layout: smaller toolbar, smaller tab text, tighter URL bar
            try {
                binding.toolbar.layoutParams.height = (56 * 0.75).toInt().let { (56 * resources.displayMetrics.density * 0.7).toInt() }
                binding.toolbar.requestLayout()
                binding.tabLayout.tabMode = com.google.android.material.tabs.TabLayout.MODE_FIXED
                // Reduce text size via style
                binding.urlBar.textSize = 14f
                binding.btnGo.textSize = 12f
                binding.btnArchive.textSize = 12f
                binding.btnRecover.textSize = 12f
            } catch (_: Throwable) {}
        }
        binding.viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = tabTitles.size
            override fun createFragment(position: Int): Fragment = when (position) {
                0 -> BrowserFragment()
                1 -> ArchiveFragment()
                2 -> MemoryWeaveFragment()
                else -> WebMcpActionsFragment()
            }
        }
        // Keep the browser WebView (and its WebMCP bridge) alive while on other tabs.
        binding.viewPager.offscreenPageLimit = 3

        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
            tab.text = tabTitles[pos]
        }.attach()

        binding.urlBar.setOnEditorActionListener { _, _, _ ->
            goToUrl()
            true
        }
        binding.btnGo.setOnClickListener { goToUrl() }
        binding.btnArchive.setOnClickListener {
            binding.viewPager.currentItem = 0
            browserFragment?.archiveCurrentPage()
        }
        binding.btnRecover.setOnClickListener {
            binding.viewPager.currentItem = 1
        }

        applyLandscapeCollapse()
    }

    /**
     * In landscape the header (toolbar + tabs + URL + buttons) eats most of
     * the screen, so it collapses on upward scroll and re-expands on downward
     * scroll (scroll|enterAlways|snap on every AppBar child, none pinned).
     * In portrait the header stays fixed.
     */
    private fun applyLandscapeCollapse() {
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val flags = if (landscape) {
            AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
                AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or
                AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
        } else 0
        for (i in 0 until binding.appBar.childCount) {
            val child = binding.appBar.getChildAt(i)
            val lp = child.layoutParams as AppBarLayout.LayoutParams
            if (lp.scrollFlags != flags) {
                lp.scrollFlags = flags
                child.layoutParams = lp
            }
        }
        if (!landscape) binding.appBar.setExpanded(true, false)
    }

    override fun onAttachFragment(fragment: Fragment) {
        super.onAttachFragment(fragment)
        when (fragment) {
            is BrowserFragment -> browserFragment = fragment
            is ArchiveFragment -> archiveFragment = fragment
            is MemoryWeaveFragment -> memoryFragment = fragment
            is WebMcpActionsFragment -> webMcpFragment = fragment
        }
        wireFragments()
    }

    /** Idempotent: safe to call after every attach, in any order. */
    private fun wireFragments() {
        val browser = browserFragment ?: return
        archiveFragment?.onItemClick = { page ->
            browser.loadArchivedPage(page.html, page.url)
            binding.viewPager.currentItem = 0
        }
        memoryFragment?.onPageClick = { url ->
            browser.navigateTo(url)
            binding.viewPager.currentItem = 0
        }
        webMcpFragment?.let {
            it.browser = browser
            it.onShowBrowser = { binding.viewPager.currentItem = 0 }
        }
    }

    private fun goToUrl() {
        val raw = binding.urlBar.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return
        binding.viewPager.currentItem = 0
        browserFragment?.navigateTo(raw)
    }

    private fun logWebViewVersion() {
        try {
            val pkg = android.webkit.WebView.getCurrentWebViewPackage()
            android.util.Log.i("DreamGo", "WebView package=${pkg?.packageName} versionName=${pkg?.versionName} versionCode=${pkg?.versionName}")
        } catch (e: Throwable) {
            android.util.Log.w("DreamGo", "getCurrentWebViewPackage failed: $e")
        }
        try {
            val pkg2 = androidx.webkit.WebViewCompat.getCurrentWebViewPackage(this)
            android.util.Log.i("DreamGo", "WebViewCompat package=${pkg2?.packageName} versionName=${pkg2?.versionName}")
        } catch (e: Throwable) {
            android.util.Log.w("DreamGo", "WebViewCompat failed: $e")
        }
        try {
            val ua = android.webkit.WebSettings.getDefaultUserAgent(this)
            android.util.Log.i("DreamGo", "WebView UA=$ua")
        } catch (e: Throwable) {
            android.util.Log.w("DreamGo", "getDefaultUserAgent failed: $e")
        }
    }
}
