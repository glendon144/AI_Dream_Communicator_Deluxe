package com.gross.aidreamcommunicator.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.gross.aidreamcommunicator.data.DatabaseProvider
import com.gross.aidreamcommunicator.data.HistoryEntry
import com.gross.aidreamcommunicator.databinding.FragmentMemoryBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MemoryWeaveFragment : Fragment() {
    private var _binding: FragmentMemoryBinding? = null
    private val binding get() = _binding!!

    /** Set by MainActivity: tapping a page restores it live in the browser. */
    var onPageClick: ((String) -> Unit)? = null

    private val expanded = mutableSetOf<String>()
    private var entries: List<HistoryEntry> = emptyList()
    private lateinit var adapter: HistoryAdapter

    private fun refresh() {
        if (_binding != null) adapter.submitList(HistoryTree.build(entries, expanded))
    }

    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _binding = FragmentMemoryBinding.inflate(inflater, c, false)
        adapter = HistoryAdapter(
            onHeaderClick = { domain ->
                if (!expanded.remove(domain)) expanded.add(domain)
                refresh()
            },
            onPageClick = { onPageClick?.invoke(it.url) }
        )
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        lifecycleScope.launch {
            DatabaseProvider.get(requireContext()).historyDao().observeAll()
                .collectLatest {
                    entries = it
                    refresh()
                }
        }
        return binding.root
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    private class HistoryAdapter(
        private val onHeaderClick: (String) -> Unit,
        private val onPageClick: (HistoryEntry) -> Unit
    ) : ListAdapter<HistoryNode, RecyclerView.ViewHolder>(DIFF) {
        companion object {
            private const val TYPE_HEADER = 0
            private const val TYPE_PAGE = 1
            val DIFF = object : DiffUtil.ItemCallback<HistoryNode>() {
                override fun areItemsTheSame(a: HistoryNode, b: HistoryNode): Boolean = when {
                    a is HistoryNode.Header && b is HistoryNode.Header -> a.domain == b.domain
                    a is HistoryNode.Page && b is HistoryNode.Page -> a.entry.id == b.entry.id
                    else -> false
                }
                override fun areContentsTheSame(a: HistoryNode, b: HistoryNode): Boolean = a == b
            }
        }

        class HeaderVH(v: View) : RecyclerView.ViewHolder(v) {
            val text: TextView = v.findViewById(android.R.id.text1)
        }
        class PageVH(v: View) : RecyclerView.ViewHolder(v) {
            val title: TextView = v.findViewById(android.R.id.text1)
            val sub: TextView = v.findViewById(android.R.id.text2)
        }

        override fun getItemViewType(position: Int) = when (getItem(position)) {
            is HistoryNode.Header -> TYPE_HEADER
            is HistoryNode.Page -> TYPE_PAGE
        }

        override fun onCreateViewHolder(p: ViewGroup, type: Int): RecyclerView.ViewHolder {
            val inf = LayoutInflater.from(p.context)
            return if (type == TYPE_HEADER) {
                HeaderVH(inf.inflate(android.R.layout.simple_list_item_1, p, false))
            } else {
                val v = inf.inflate(android.R.layout.simple_list_item_2, p, false)
                v.setPadding(v.paddingLeft + 48, v.paddingTop, v.paddingRight, v.paddingBottom)
                PageVH(v)
            }
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, pos: Int) {
            when (val node = getItem(pos)) {
                is HistoryNode.Header -> {
                    (h as HeaderVH).text.text =
                        "${if (node.expanded) "▾" else "▸"} ${node.domain} (${node.count})"
                    h.itemView.setOnClickListener { onHeaderClick(node.domain) }
                }
                is HistoryNode.Page -> {
                    h as PageVH
                    h.title.text = node.entry.title.ifEmpty { node.entry.url }
                    h.sub.text = "${node.entry.visitedAt} · ${node.entry.url}"
                    h.itemView.setOnClickListener { onPageClick(node.entry) }
                }
            }
        }
    }
}
