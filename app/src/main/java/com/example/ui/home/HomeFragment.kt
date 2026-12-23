package com.example.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.IpCheckerApp
import com.example.MainActivity
import com.example.R
import com.example.data.model.IpInfo
import com.example.data.model.NetworkToolType
import com.example.data.model.SecurityLevel
import com.example.data.model.UiState
import com.example.databinding.FragmentHomeBinding
import com.example.ui.tools.ToolDetailActivity
import com.example.util.CountryFlagHelper
import com.example.viewmodel.IpViewModel
import com.google.android.gms.ads.AdView
import kotlinx.coroutines.launch

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val viewModel: IpViewModel by activityViewModels()
    private var currentIpText: String = ""
    private var bannerAdView: AdView? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.btnHomeSettings.setOnClickListener {
            (activity as? MainActivity)?.selectTab(R.id.nav_settings)
        }

        binding.swipeRefreshHome.setColorSchemeColors(
            ContextCompat.getColor(requireContext(), R.color.accent_cyan)
        )
        binding.swipeRefreshHome.setProgressBackgroundColorSchemeColor(
            ContextCompat.getColor(requireContext(), R.color.bg_surface)
        )
        binding.swipeRefreshHome.setOnRefreshListener {
            viewModel.refreshIp(saveToHistory = true)
        }

        binding.btnRefreshIp.setOnClickListener {
            viewModel.refreshIp(saveToHistory = true)
        }

        binding.btnCopyIp.setOnClickListener {
            if (currentIpText.isNotBlank()) {
                val cb = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("Public IP", currentIpText))
                Toast.makeText(requireContext(), R.string.ip_copied, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), R.string.ip_loading, Toast.LENGTH_SHORT).show()
            }
        }

        binding.cardSecurityStatus.setOnClickListener {
            startActivity(ToolDetailActivity.createIntent(requireContext(), NetworkToolType.VPN_CHECK))
        }

        binding.quickIpLookup.setOnClickListener {
            startActivity(ToolDetailActivity.createIntent(requireContext(), NetworkToolType.IP_LOOKUP))
        }
        binding.quickDnsTest.setOnClickListener {
            startActivity(ToolDetailActivity.createIntent(requireContext(), NetworkToolType.DNS_LOOKUP))
        }
        binding.quickWebrtcTest.setOnClickListener {
            startActivity(ToolDetailActivity.createIntent(requireContext(), NetworkToolType.WEBRTC_TEST))
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.ipState.collect { state -> renderState(state) }
            }
        }

        setupHomeBannerAd()
    }

    private fun setupHomeBannerAd() {
        val app = requireActivity().application as IpCheckerApp
        app.adManager.initialize {
            val currentBinding = _binding ?: return@initialize
            val hostActivity = activity ?: return@initialize
            if (!isAdded || hostActivity.isFinishing || hostActivity.isDestroyed) return@initialize
            currentBinding.homeAdBannerContainer.post {
                val safeBinding = _binding ?: return@post
                val safeActivity = activity ?: return@post
                if (!isAdded || safeActivity.isFinishing || safeActivity.isDestroyed) return@post
                bannerAdView?.destroy()
                bannerAdView = app.adManager.loadHomeAdaptiveBanner(
                    activity = safeActivity,
                    container = safeBinding.homeAdBannerContainer
                ) { loaded, _ ->
                    val b = _binding ?: return@loadHomeAdaptiveBanner
                    if (!isAdded) return@loadHomeAdaptiveBanner
                    val visibility = if (loaded) View.VISIBLE else View.GONE
                    b.homeBannerDivider.visibility = visibility
                    b.homeAdBannerContainer.visibility = visibility
                }
            }
        }
    }

    private fun renderState(state: UiState<IpInfo>) {
        when (state) {
            is UiState.Idle, is UiState.Loading -> {
                binding.progressIp.visibility = View.VISIBLE
                binding.tvIpError.visibility = View.GONE
                if (currentIpText.isBlank()) {
                    binding.tvPublicIp.setText(R.string.ip_loading)
                    binding.tvSecurityStatus.setText(R.string.security_status_checking)
                }
            }
            is UiState.Success -> {
                val info = state.data
                currentIpText = info.ip
                binding.swipeRefreshHome.isRefreshing = false
                binding.progressIp.visibility = View.GONE
                binding.tvIpError.visibility = View.GONE

                binding.tvPublicIp.text = info.ip
                binding.tvIpVersionBadge.text = info.ipType

                if (!info.ipv6Address.isNullOrBlank() && info.ipv6Address != info.ip) {
                    binding.tvIpv6Secondary.text = getString(R.string.ipv6_label_prefix, info.ipv6Address)
                    binding.tvIpv6Secondary.visibility = View.VISIBLE
                } else {
                    binding.tvIpv6Secondary.visibility = View.GONE
                }

                binding.tvCountryFlag.text = CountryFlagHelper.toFlagEmoji(info.countryCode)
                binding.tvCountryName.text = info.country
                binding.tvCityName.text = info.city
                binding.tvIspName.text = getString(R.string.isp_prefix, info.isp)

                binding.tvInfoIpType.text = getString(R.string.value_with_colon, info.ipType)
                binding.tvInfoDns.text = getString(
                    R.string.value_with_colon,
                    info.dnsServers.joinToString(", ").ifBlank { getString(R.string.ip_unknown) }
                )
                binding.tvInfoConnection.text = getString(R.string.value_with_colon, info.connectionType)
                binding.tvInfoAsn.text = getString(R.string.value_with_colon, info.asn)

                val (bgRes, colorRes, trailingIconRes) = when (info.security.level) {
                    SecurityLevel.SAFE -> Triple(R.drawable.bg_security_safe, R.color.status_success, R.drawable.ic_check_circle)
                    SecurityLevel.WARNING -> Triple(R.drawable.bg_security_warn, R.color.status_warning, R.drawable.ic_info)
                    SecurityLevel.DANGER -> Triple(R.drawable.bg_security_danger, R.color.status_error, R.drawable.ic_info)
                    else -> Triple(R.drawable.bg_card_rounded, R.color.text_secondary, R.drawable.ic_info)
                }
                val color = ContextCompat.getColor(requireContext(), colorRes)
                binding.cardSecurityStatus.setBackgroundResource(bgRes)
                binding.tvSecurityStatus.text = info.security.title
                binding.tvSecurityStatus.setTextColor(color)
                binding.ivSecurityShield.setColorFilter(color)
                binding.ivSecurityTrailing.setImageResource(trailingIconRes)
                binding.ivSecurityTrailing.setColorFilter(color)
            }
            is UiState.Error -> {
                binding.swipeRefreshHome.isRefreshing = false
                binding.progressIp.visibility = View.GONE
                binding.tvIpError.visibility = View.VISIBLE
                binding.tvIpError.text = state.message
                if (currentIpText.isBlank()) {
                    binding.tvPublicIp.setText(R.string.ip_unknown)
                    binding.tvSecurityStatus.setText(R.string.security_status_unknown)
                }
            }
        }
    }

    override fun onPause() {
        bannerAdView?.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        bannerAdView?.resume()
    }

    override fun onDestroyView() {
        bannerAdView?.destroy()
        bannerAdView = null
        super.onDestroyView()
        _binding = null
    }
}
