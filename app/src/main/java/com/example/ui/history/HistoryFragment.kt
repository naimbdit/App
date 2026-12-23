package com.example.ui.history

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.R
import com.example.databinding.FragmentHistoryBinding
import com.example.ui.adapters.IpHistoryAdapter
import com.example.viewmodel.IpViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch

class HistoryFragment : Fragment() {

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!
    private val viewModel: IpViewModel by activityViewModels()
    private val adapter = IpHistoryAdapter { entry ->
        startActivity(HistoryDetailActivity.createIntent(requireContext(), entry.id))
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.rvIpHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvIpHistory.adapter = adapter

        val confirmClear = {
            if (viewModel.historyList.value.isNotEmpty()) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.clear_history_dialog_title)
                    .setMessage(R.string.clear_history_dialog_msg)
                    .setPositiveButton(R.string.action_clear) { _, _ ->
                        viewModel.clearHistory()
                        Toast.makeText(requireContext(), R.string.history_cleared, Toast.LENGTH_SHORT).show()
                    }
                    .setNegativeButton(R.string.action_cancel, null)
                    .show()
            } else {
                Toast.makeText(requireContext(), R.string.history_empty_title, Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnHeaderClearHistory.setOnClickListener { confirmClear() }
        binding.btnClearHistoryBottom.setOnClickListener { confirmClear() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.historyList.collect { items ->
                    adapter.submitList(items)
                    val isEmpty = items.isEmpty()
                    binding.layoutHistoryEmpty.visibility = if (isEmpty) View.VISIBLE else View.GONE
                    binding.rvIpHistory.visibility = if (isEmpty) View.GONE else View.VISIBLE
                    binding.btnClearHistoryBottom.alpha = if (isEmpty) 0.55f else 1f
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
