package com.gross.aidreamcommunicator

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayoutMediator
import com.gross.aidreamcommunicator.databinding.ActivityMainBinding
import com.gross.aidreamcommunicator.ui.ArchiveFragment
import com.gross.aidreamcommunicator.ui.BrowserFragment
import com.gross.aidreamcommunicator.ui.FunKitFragment
import com.gross.aidreamcommunicator.ui.MemoryWeaveFragment
import com.gross.aidreamcommunicator.ui.PiKitFragment

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding

    private val tabs = listOf(
        "Browser" to { BrowserFragment() },
        "Archive" to { ArchiveFragment() },
        "Memory" to { MemoryWeaveFragment() },
        "PiKit" to { PiKitFragment() },
        "FunKit" to { FunKitFragment() }
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)

        binding.viewPager.adapter = object : FragmentStateAdapter(this) {
            override fun getItemCount() = tabs.size
            override fun createFragment(position: Int) = tabs[position].second.invoke()
        }

        TabLayoutMediator(binding.tabLayout, binding.viewPager) { tab, pos ->
            tab.text = tabs[pos].first
        }.attach()

        binding.urlBar.setOnEditorActionListener { _, _, _ ->
            (binding.viewPager.adapter as? FragmentStateAdapter)
            // Forward URL to browser fragment via shared ViewModel in real impl
            binding.viewPager.currentItem = 0
            false
        }
        binding.btnGo.setOnClickListener { binding.viewPager.currentItem = 0 }
    }
}
