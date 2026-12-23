package com.example.viewmodel

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.IpCheckerApp
import com.example.data.local.IpHistoryEntity
import com.example.data.local.RewardTransactionEntity
import com.example.data.model.IpInfo
import com.example.data.model.UiState
import com.example.rewards.RewardOutcome
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class IpViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as IpCheckerApp
    private val ipRepo = app.ipRepository
    private val rewardManager = app.rewardManager
    private val prefs = app.preferencesManager

    private val _ipState = MutableStateFlow<UiState<IpInfo>>(UiState.Idle)
    val ipState: StateFlow<UiState<IpInfo>> = _ipState.asStateFlow()

    val historyList: StateFlow<List<IpHistoryEntity>> = ipRepo.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalPoints: StateFlow<Int> = rewardManager.totalPointsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val rewardTransactions: StateFlow<List<RewardTransactionEntity>> = rewardManager.transactionsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _rewardEvents = MutableSharedFlow<RewardOutcome>(extraBufferCapacity = 4)
    val rewardEvents: SharedFlow<RewardOutcome> = _rewardEvents.asSharedFlow()

    private var lastFetchElapsedMs = 0L

    init {
        refreshIp(saveToHistory = true)
    }

    fun refreshIp(saveToHistory: Boolean = true, isAutoRefresh: Boolean = false) {
        if (_ipState.value is UiState.Loading) return
        val now = SystemClock.elapsedRealtime()
        if (isAutoRefresh && lastFetchElapsedMs > 0L && (now - lastFetchElapsedMs) < AUTO_REFRESH_MIN_INTERVAL_MS) {
            return
        }
        viewModelScope.launch {
            _ipState.value = UiState.Loading
            ipRepo.fetchCurrentIpInfo(saveToHistory = saveToHistory)
                .onSuccess { info ->
                    lastFetchElapsedMs = SystemClock.elapsedRealtime()
                    prefs.lastKnownPublicIp = info.ip
                    _ipState.value = UiState.Success(info)
                }
                .onFailure { err ->
                    _ipState.value = UiState.Error(
                        err.localizedMessage ?: "Unable to reach IP lookup service."
                    )
                }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            ipRepo.clearHistory()
        }
    }

    fun deleteHistoryItem(id: Long) {
        viewModelScope.launch {
            ipRepo.deleteHistoryItem(id)
        }
    }

    /**
     * Persists verified video ad rewards inside viewModelScope so credits survive
     * configuration changes or fragment view recreation during fullscreen video ads.
     * Mapping: 1 confirmed AdMob "Reward" -> exactly 1 App Point.
     */
    fun creditVideoAdReward(
        sessionToken: String,
        rewardType: String,
        rewardAmount: Int
    ) {
        viewModelScope.launch {
            val outcome = rewardManager.creditVideoAdReward(
                sessionToken = sessionToken,
                rewardType = rewardType,
                adMobRewardAmount = rewardAmount
            )
            _rewardEvents.tryEmit(outcome)
        }
    }

    companion object {
        private const val AUTO_REFRESH_MIN_INTERVAL_MS = 30_000L
    }
}
