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
import com.gross.aidreamcommunicator.data.ArchivePage
import com.gross.aidreamcommunicator.data.DatabaseProvider
import com.gross.aidreamcommunicator.databinding.FragmentArchiveBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ArchiveFragment : Fragment() {
    private var _binding: FragmentArchiveBinding? = null
    private val binding get() = _binding!!
    /** Set by MainActivity: tapping a snapshot restores it in the browser. */
    var onItemClick: ((ArchivePage) -> Unit)? = null
    private val adapter = ArchiveAdapter { onItemClick?.invoke(it) }

    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _binding = FragmentArchiveBinding.inflate(inflater, c, false)
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        binding.recycler.adapter = adapter
        lifecycleScope.launch {
            DatabaseProvider.get(requireContext()).archiveDao().observeAll()
                .collectLatest { adapter.submitList(it) }
        }
        return binding.root
    }

    override fun onDestroyView() { super.onDestroyView(); _binding = null }

    private class ArchiveAdapter(
        private val onClick: (ArchivePage) -> Unit
    ) : ListAdapter<ArchivePage, ArchiveAdapter.VH>(DIFF) {
        companion object {
            val DIFF = object : DiffUtil.ItemCallback<ArchivePage>() {
                override fun areItemsTheSame(a: ArchivePage, b: ArchivePage) = a.id == b.id
                override fun areContentsTheSame(a: ArchivePage, b: ArchivePage) = a == b
            }
        }
        class VH(val title: TextView, val sub: TextView, v: View) : RecyclerView.ViewHolder(v)
        override fun onCreateViewHolder(p: ViewGroup, t: Int): VH {
            val v = LayoutInflater.from(p.context)
                .inflate(android.R.layout.simple_list_item_2, p, false)
            return VH(v.findViewById(android.R.id.text1), v.findViewById(android.R.id.text2), v)
        }
        override fun onBindViewHolder(h: VH, pos: Int) {
            val item = getItem(pos)
            h.title.text = item.title.ifEmpty { item.url }
            h.sub.text = "${item.capturedAt} · ${item.url}"
            h.itemView.setOnClickListener { onClick(item) }
        }
    }
}
