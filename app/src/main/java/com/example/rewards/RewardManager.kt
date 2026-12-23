package com.example.rewards

import com.example.ads.AdConfig
import com.example.data.local.RewardDao
import com.example.data.local.RewardTransactionEntity
import kotlinx.coroutines.flow.Flow

/**
 * Result of attempting to verify and credit a reward transaction.
 */
sealed class RewardOutcome {
    data class Credited(val pointsAdded: Int, val newBalance: Int) : RewardOutcome()
    data class DuplicateIgnored(val currentBalance: Int) : RewardOutcome()
    data class VerificationFailed(val reason: String) : RewardOutcome()
}

/**
 * Pluggable hook for AdMob Server-Side Verification (SSV).
 *
 * Production apps MUST configure a backend endpoint as the AdMob SSV callback URL,
 * verify Google's ECDSA signature against the AdMob public keyset, persist the authoritative
 * balance on the server, and return verification status to the client.
 */
interface RewardVerificationGateway {
    suspend fun verifyRewardedAdCompletion(
        sessionToken: String,
        rewardType: String,
        rewardAmount: Int
    ): VerificationResult
}

data class VerificationResult(
    val accepted: Boolean,
    val verifiedServerSide: Boolean,
    val reason: String? = null
)

/**
 * Default local verification gateway used when no backend SSV server URL is configured.
 * Enforces strict reward mapping (production: type="Reward", amount=1 -> exactly 1 App Point).
 */
class LocalDevelopmentVerificationGateway : RewardVerificationGateway {
    override suspend fun verifyRewardedAdCompletion(
        sessionToken: String,
        rewardType: String,
        rewardAmount: Int
    ): VerificationResult {
        if (sessionToken.isBlank() || rewardAmount <= 0) {
            return VerificationResult(
                accepted = false,
                verifiedServerSide = false,
                reason = "Invalid reward session or amount."
            )
        }
        if (AdConfig.isProductionMode) {
            val matchesType = rewardType.equals(AdConfig.EXPECTED_REWARD_ITEM_TYPE, ignoreCase = true)
            val matchesAmount = rewardAmount == AdConfig.EXPECTED_REWARD_AMOUNT
            if (!matchesType || !matchesAmount) {
                return VerificationResult(
                    accepted = false,
                    verifiedServerSide = false,
                    reason = "Unexpected reward item received from ad network."
                )
            }
        }
        return VerificationResult(accepted = true, verifiedServerSide = false)
    }
}

class RewardManager(
    private val rewardDao: RewardDao,
    private val verificationGateway: RewardVerificationGateway = LocalDevelopmentVerificationGateway()
) {
    val totalPointsFlow: Flow<Int> = rewardDao.getTotalPoints()
    val transactionsFlow: Flow<List<RewardTransactionEntity>> = rewardDao.getAllTransactions()

    /**
     * Verifies and credits a completed Rewarded Video ad session.
     * Mapping rule: 1 confirmed AdMob "Reward" -> exactly 1 App Point.
     * - No arbitrary daily watch cap.
     * - Unique transactionKey prevents duplicate credits even if callback fires twice.
     */
    suspend fun creditVideoAdReward(
        sessionToken: String,
        rewardType: String = AdConfig.EXPECTED_REWARD_ITEM_TYPE,
        adMobRewardAmount: Int = AdConfig.EXPECTED_REWARD_AMOUNT
    ): RewardOutcome {
        val verification = verificationGateway.verifyRewardedAdCompletion(
            sessionToken = sessionToken,
            rewardType = rewardType,
            rewardAmount = adMobRewardAmount
        )
        if (!verification.accepted) {
            return RewardOutcome.VerificationFailed(
                verification.reason ?: "Reward verification failed."
            )
        }

        val uniqueKey = "ad_$sessionToken"
        if (rewardDao.existsByKey(uniqueKey)) {
            return RewardOutcome.DuplicateIgnored(rewardDao.getTotalPointsOnce())
        }

        // Strict mapping: always credit exactly 1 Point per verified rewarded ad completion
        val appPointsToCredit = AdConfig.APP_POINTS_PER_REWARD
        val insertedId = rewardDao.insertTransactionIfUnique(
            RewardTransactionEntity(
                transactionKey = uniqueKey,
                type = TYPE_VIDEO_AD,
                title = "Points from Video Ad",
                pointsDelta = appPointsToCredit,
                verifiedServerSide = verification.verifiedServerSide
            )
        )
        val balance = rewardDao.getTotalPointsOnce()
        return if (insertedId == -1L) {
            RewardOutcome.DuplicateIgnored(balance)
        } else {
            RewardOutcome.Credited(appPointsToCredit, balance)
        }
    }

    companion object {
        const val DEFAULT_VIDEO_REWARD_POINTS = AdConfig.APP_POINTS_PER_REWARD
        const val TYPE_VIDEO_AD = "VIDEO_AD"
    }
}
