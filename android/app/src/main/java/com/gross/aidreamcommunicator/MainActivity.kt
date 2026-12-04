package com.gross.aidreamcommunicator

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayoutMediator
import com.gross.aidreamcommunicator.databinding.ActivityMainBinding
import com.gross.aidreamcommunicator.ui.ArchiveFragment
import com.gross.aidreamcommunicator.ui.BrowserFragment
import com.gross.aidreamcommunicator.ui.MemoryWeaveFragment
import com.gross.aidreamcommunicator.ui.WebMcpActionsFragment

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private val browserFragment = BrowserFragment()
    private val archiveFragment = ArchiveFragment().apply {
        onItemClick = { page ->
            browserFragment.loadArchivedPage(page.html, page.url)
            binding.viewPager.currentItem = 0
        }
    }
    private val memoryFragment = MemoryWeaveFragment().apply {
        onPageClick = { url ->
            browserFragment.navigateTo(url)
            binding.viewPager.currentItem = 0
        }
    }
    private val webMcpFragment = WebMcpActionsFragment().apply {
        browser = browserFragment
        onShowBrowser = { binding.viewPager.currentItem = 0 }
    }

    private val tabTitles = listOf("Browser", "Archive", "Memory", "WebMCP")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        binding.viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = tabTitles.size
            override fun createFragment(position: Int) = when (position) {
                0 -> browserFragment
                1 -> archiveFragment
                2 -> memoryFragment
                else -> webMcpFragment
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
            browserFragment.archiveCurrentPage()
        }
        binding.btnRecover.setOnClickListener {
            binding.viewPager.currentItem = 1
        }
    }

    private fun goToUrl() {
        val raw = binding.urlBar.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) return
        binding.viewPager.currentItem = 0
        browserFragment.navigateTo(raw)
    }
}
