package com.gross.aidreamcommunicator.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.gross.aidreamcommunicator.databinding.FragmentArchiveBinding

class ArchiveFragment : Fragment() {
    private var _binding: FragmentArchiveBinding? = null
    private val binding get() = _binding!!
    override fun onCreateView(inflater: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        _binding = FragmentArchiveBinding.inflate(inflater, c, false)
        binding.recycler.layoutManager = LinearLayoutManager(requireContext())
        // Observe AppDatabase.archiveDao().observeAll() via ViewModel
        return binding.root
    }
    override fun onDestroyView() { super.onDestroyView(); _binding = null }
}
