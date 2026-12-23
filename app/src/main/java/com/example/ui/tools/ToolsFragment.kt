package com.example.ui.tools

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import com.example.IpCheckerApp
import com.example.data.model.NetworkToolType
import com.example.databinding.FragmentToolsBinding
import com.example.ui.adapters.NetworkToolAdapter

class ToolsFragment : Fragment() {

    private var _binding: FragmentToolsBinding? = null
    private val binding get() = _binding!!
    private var toolsAdapter: NetworkToolAdapter? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentToolsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val adapter = NetworkToolAdapter(NetworkToolType.entries) { tool ->
            startActivity(ToolDetailActivity.createIntent(requireContext(), tool))
        }
        toolsAdapter = adapter

        val gridLayoutManager = GridLayoutManager(requireContext(), 2).apply {
            spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    return if (adapter.isNativeAdPosition(position)) 2 else 1
                }
            }
        }
        binding.rvNetworkTools.layoutManager = gridLayoutManager
        binding.rvNetworkTools.adapter = adapter

        loadNativeAd()
    }

    private fun loadNativeAd() {
        val app = requireActivity().application as IpCheckerApp
        app.adManager.loadNativeAd(
            onLoaded = { nativeAd ->
                if (_binding == null || !isAdded) return@loadNativeAd
                toolsAdapter?.setNativeAd(nativeAd)
            },
            onFailed = {
                if (_binding == null || !isAdded) return@loadNativeAd
                toolsAdapter?.setNativeAd(null)
            }
        )
    }

    override fun onDestroyView() {
        toolsAdapter?.setNativeAd(null)
        toolsAdapter?.destroyActiveNativeAdView()
        toolsAdapter = null
        super.onDestroyView()
        _binding = null
    }

    override fun onDestroy() {
        (activity?.application as? IpCheckerApp)?.adManager?.destroyNativeAd()
        super.onDestroy()
    }
}
