package com.example.ads

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.ViewGroup
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.rewarded.RewardItem
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import java.util.UUID

/**
 * Centralized Google AdMob manager for IP Checker.
 *
 * Manages:
 * - One-time asynchronous MobileAds SDK initialization.
 * - Home Adaptive Banner loading & failure callbacks (Home screen only).
 * - Tools Native Advanced ad loading, caching, failure throttling, and disposal.
 * - Rewarded Video ad preloading, display, strict completion callbacks, and retry throttling.
 *
 * All Ad Unit IDs come exclusively from [AdConfig] (Test IDs in debug, Production IDs in release).
 */
class AdManager(private val appContext: Context) {

    companion object {
        private const val MIN_RETRY_INTERVAL_MS = 15_000L
    }

    @Volatile
    private var initialized = false

    @Volatile
    private var initializing = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingInitCallbacks = mutableListOf<() -> Unit>()

    private var rewardedAd: RewardedAd? = null
    private var isRewardedLoading = false
    private var lastRewardedFailureElapsed = 0L

    private var isNativeLoading = false
    private var lastNativeFailureElapsed = 0L
    private var currentNativeAd: NativeAd? = null
    private val pendingNativeCallbacks = mutableListOf<Pair<(NativeAd) -> Unit, (String?) -> Unit>>()

    fun initialize(onComplete: (() -> Unit)? = null) {
        if (initialized) {
            if (onComplete != null) mainHandler.post(onComplete)
            return
        }
        if (onComplete != null) {
            synchronized(pendingInitCallbacks) {
                pendingInitCallbacks.add(onComplete)
            }
        }
        if (initializing) return
        initializing = true

        Thread {
            runCatching {
                MobileAds.initialize(appContext) {
                    initialized = true
                    initializing = false
                    mainHandler.post {
                        val callbacks = synchronized(pendingInitCallbacks) {
                            pendingInitCallbacks.toList().also { pendingInitCallbacks.clear() }
                        }
                        callbacks.forEach { it.invoke() }
                        preloadRewardedAd()
                    }
                }
            }.onFailure {
                initializing = false
                mainHandler.post {
                    synchronized(pendingInitCallbacks) {
                        pendingInitCallbacks.clear()
                    }
                }
            }
        }.start()
    }

    fun isRewardedAdReady(): Boolean = rewardedAd != null

    fun preloadRewardedAd(
        force: Boolean = false,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        if (!initialized) {
            initialize { preloadRewardedAd(force, onResult) }
            return
        }
        if (rewardedAd != null) {
            onResult?.invoke(true)
            return
        }
        if (isRewardedLoading) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (!force && lastRewardedFailureElapsed > 0L && (now - lastRewardedFailureElapsed) < MIN_RETRY_INTERVAL_MS) {
            onResult?.invoke(false)
            return
        }
        isRewardedLoading = true
        val adRequest = AdRequest.Builder().build()
        RewardedAd.load(
            appContext,
            AdConfig.rewardedAdUnitId,
            adRequest,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    isRewardedLoading = false
                    lastRewardedFailureElapsed = 0L
                    rewardedAd = ad
                    onResult?.invoke(true)
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isRewardedLoading = false
                    rewardedAd = null
                    lastRewardedFailureElapsed = SystemClock.elapsedRealtime()
                    onResult?.invoke(false)
                }
            }
        )
    }

    /**
     * Shows a preloaded Rewarded Video Ad.
     * Points MUST ONLY be credited inside [onRewardEarned] after AdMob confirms completion.
     * Automatically preloads the next ad after the current ad closes.
     */
    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: (rewardItem: RewardItem, sessionToken: String) -> Unit,
        onDismissedAfterReward: () -> Unit,
        onDismissedWithoutReward: () -> Unit,
        onUnavailable: (reason: String?) -> Unit
    ) {
        val ad = rewardedAd
        if (ad == null) {
            preloadRewardedAd(force = true)
            onUnavailable(null)
            return
        }

        val sessionToken = "rv_${UUID.randomUUID()}"
        var rewardEarned = false

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                preloadRewardedAd(force = true)
                if (rewardEarned) {
                    onDismissedAfterReward()
                } else {
                    onDismissedWithoutReward()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                rewardedAd = null
                preloadRewardedAd()
                onUnavailable(adError.message)
            }
        }

        ad.show(activity) { rewardItem ->
            rewardEarned = true
            onRewardEarned(rewardItem, sessionToken)
        }
    }

    /**
     * Creates and loads an anchored adaptive banner AdView for the Home Dashboard placement ONLY.
     */
    fun loadHomeAdaptiveBanner(
        activity: Activity,
        container: ViewGroup,
        onStateChanged: (loaded: Boolean, errorMessage: String?) -> Unit
    ): AdView {
        container.removeAllViews()
        val adView = AdView(activity)
        adView.adUnitId = AdConfig.homeBannerAdUnitId
        adView.setAdSize(calculateAdaptiveBannerSize(activity, container))
        adView.adListener = object : AdListener() {
            override fun onAdLoaded() {
                onStateChanged(true, null)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                onStateChanged(false, error.message)
            }
        }
        container.addView(adView)
        adView.loadAd(AdRequest.Builder().build())
        return adView
    }

    private fun calculateAdaptiveBannerSize(activity: Activity, container: ViewGroup): AdSize {
        val metrics: DisplayMetrics = activity.resources.displayMetrics
        val density = metrics.density
        val widthPx = if (container.width > 0) {
            container.width.toFloat()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = activity.windowManager.currentWindowMetrics.bounds
            bounds.width().toFloat()
        } else {
            metrics.widthPixels.toFloat()
        }
        val adWidthDp = (widthPx / density).toInt().coerceAtLeast(320)
        return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, adWidthDp)
    }

    /**
     * Loads a Native Advanced Ad for the Tools screen with duplicate-request and failure throttling.
     */
    fun loadNativeAd(
        onLoaded: (NativeAd) -> Unit,
        onFailed: (errorMessage: String?) -> Unit
    ) {
        if (!initialized) {
            initialize { loadNativeAd(onLoaded, onFailed) }
            return
        }
        currentNativeAd?.let { cached ->
            onLoaded(cached)
            return
        }
        if (isNativeLoading) {
            pendingNativeCallbacks.add(onLoaded to onFailed)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (lastNativeFailureElapsed > 0L && (now - lastNativeFailureElapsed) < MIN_RETRY_INTERVAL_MS) {
            onFailed(null)
            return
        }

        isNativeLoading = true
        pendingNativeCallbacks.add(onLoaded to onFailed)
        val adLoader = AdLoader.Builder(appContext, AdConfig.nativeAdUnitId)
            .forNativeAd { nativeAd ->
                isNativeLoading = false
                currentNativeAd?.destroy()
                currentNativeAd = nativeAd
                lastNativeFailureElapsed = 0L
                val listeners = pendingNativeCallbacks.toList()
                pendingNativeCallbacks.clear()
                listeners.forEach { (successCb, _) -> successCb(nativeAd) }
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(loadAdError: LoadAdError) {
                    isNativeLoading = false
                    lastNativeFailureElapsed = SystemClock.elapsedRealtime()
                    val listeners = pendingNativeCallbacks.toList()
                    pendingNativeCallbacks.clear()
                    listeners.forEach { (_, failCb) -> failCb(loadAdError.message) }
                }
            })
            .withNativeAdOptions(
                NativeAdOptions.Builder()
                    .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                    .build()
            )
            .build()

        adLoader.loadAd(AdRequest.Builder().build())
    }

    fun destroyNativeAd() {
        currentNativeAd?.destroy()
        currentNativeAd = null
        isNativeLoading = false
        pendingNativeCallbacks.clear()
    }

    fun release() {
        rewardedAd = null
        destroyNativeAd()
    }
}
