package com.example.ui.rewards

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
import com.example.IpCheckerApp
import com.example.R
import com.example.databinding.FragmentRewardsBinding
import com.example.rewards.RewardOutcome
import com.example.ui.adapters.RewardTransactionAdapter
import com.example.viewmodel.IpViewModel
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.launch
import java.util.Locale

class RewardsFragment : Fragment() {

    private var _binding: FragmentRewardsBinding? = null
    private val binding get() = _binding!!
    private val viewModel: IpViewModel by activityViewModels()
    private val adapter = RewardTransactionAdapter()
    private var showAllTransactions = false
    private var isShowingAd = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentRewardsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.rvRewardHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvRewardHistory.adapter = adapter

        val app = requireActivity().application as IpCheckerApp
        app.adManager.preloadRewardedAd()

        binding.btnWatchVideoAd.setOnClickListener {
            onWatchVideoAdClicked(app)
        }

        binding.btnViewAllRewards.setOnClickListener {
            showAllTransactions = !showAllTransactions
            binding.btnViewAllRewards.text = if (showAllTransactions) {
                getString(R.string.show_less)
            } else {
                getString(R.string.view_all)
            }
            val fullList = viewModel.rewardTransactions.value
            adapter.submitList(if (showAllTransactions) fullList else fullList.take(5))
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.totalPoints.collect { points ->
                        binding.tvPointsBalance.text = String.format(Locale.getDefault(), "%d", points)
                    }
                }
                launch {
                    viewModel.rewardTransactions.collect { list ->
                        if (list.isEmpty()) {
                            binding.layoutRewardsEmpty.visibility = View.VISIBLE
                            binding.rvRewardHistory.visibility = View.GONE
                            binding.btnViewAllRewards.visibility = View.GONE
                        } else {
                            binding.layoutRewardsEmpty.visibility = View.GONE
                            binding.rvRewardHistory.visibility = View.VISIBLE
                            binding.btnViewAllRewards.visibility =
                                if (list.size > 5) View.VISIBLE else View.GONE
                            adapter.submitList(if (showAllTransactions) list else list.take(5))
                        }
                    }
                }
                launch {
                    viewModel.rewardEvents.collect { outcome ->
                        handleRewardOutcome(outcome)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (requireActivity().application as IpCheckerApp).adManager.preloadRewardedAd()
    }

    private fun handleRewardOutcome(outcome: RewardOutcome) {
        if (!isAdded) return
        when (outcome) {
            is RewardOutcome.Credited -> {
                showSuccessDialog(
                    getString(R.string.reward_earned_title),
                    resources.getQuantityString(
                        R.plurals.reward_points_added,
                        outcome.pointsAdded,
                        outcome.pointsAdded
                    )
                )
            }
            is RewardOutcome.VerificationFailed -> {
                Toast.makeText(requireContext(), outcome.reason, Toast.LENGTH_LONG).show()
            }
            is RewardOutcome.DuplicateIgnored -> {
                // Duplicate reward callbacks are intentionally ignored.
            }
        }
    }

    private fun onWatchVideoAdClicked(app: IpCheckerApp) {
        if (isShowingAd) return
        val hostActivity = activity ?: return
        if (!app.adManager.isRewardedAdReady()) {
            setAdLoading(true)
            app.adManager.preloadRewardedAd(force = true) { ready ->
                if (!isAdded) return@preloadRewardedAd
                setAdLoading(false)
                if (ready) {
                    presentRewardedAd(app, hostActivity)
                } else {
                    Toast.makeText(
                        requireContext(),
                        R.string.reward_ad_unavailable,
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            return
        }
        presentRewardedAd(app, hostActivity)
    }

    private fun presentRewardedAd(app: IpCheckerApp, hostActivity: android.app.Activity) {
        isShowingAd = true
        setAdLoading(true)
        app.adManager.showRewardedAd(
            activity = hostActivity,
            onRewardEarned = { rewardItem, sessionToken ->
                // Persist inside viewModelScope so credits survive view recreation/rotation.
                viewModel.creditVideoAdReward(
                    sessionToken = sessionToken,
                    rewardType = rewardItem.type,
                    rewardAmount = rewardItem.amount
                )
            },
            onDismissedAfterReward = {
                isShowingAd = false
                setAdLoading(false)
            },
            onDismissedWithoutReward = {
                isShowingAd = false
                setAdLoading(false)
                if (isAdded) {
                    Toast.makeText(requireContext(), R.string.reward_ad_cancelled, Toast.LENGTH_SHORT).show()
                }
            },
            onUnavailable = {
                isShowingAd = false
                setAdLoading(false)
                if (isAdded) {
                    Toast.makeText(requireContext(), R.string.reward_ad_unavailable, Toast.LENGTH_LONG).show()
                }
            }
        )
    }

    private fun setAdLoading(loading: Boolean) {
        _binding?.let {
            it.btnWatchVideoAd.isEnabled = !loading
            it.progressWatchAd.visibility = if (loading) View.VISIBLE else View.GONE
            it.ivWatchPlay.visibility = if (loading) View.GONE else View.VISIBLE
        }
    }

    private fun showSuccessDialog(title: String, message: String) {
        if (!isAdded) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.action_ok, null)
            .show()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
