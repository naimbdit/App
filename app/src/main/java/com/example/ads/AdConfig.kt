package com.example.ads

import com.example.BuildConfig

/**
 * Single source of truth for all Google AdMob configuration IDs.
 *
 * - Development / Debug builds automatically use Google's official TEST Ad Unit IDs
 *   so repeated testing never generates invalid traffic on live ad units.
 * - Release / Production builds automatically switch to the actual production AdMob IDs.
 *
 * You can also override [useProductionAdsOverride] for controlled QA testing if needed.
 */
object AdConfig {

    // Actual Production AdMob Configuration
    const val PRODUCTION_APP_ID = "ca-app-pub-9052868384229533~1514020817"
    const val PRODUCTION_HOME_BANNER_AD_UNIT_ID = "ca-app-pub-9052868384229533/8706115128"
    const val PRODUCTION_NATIVE_AD_UNIT_ID = "ca-app-pub-9052868384229533/6079951789"
    const val PRODUCTION_REWARDED_AD_UNIT_ID = "ca-app-pub-9052868384229533/5046071710"

    // Official Google AdMob Test Ad Unit IDs (safe for development & emulator testing)
    const val TEST_BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"
    const val TEST_NATIVE_AD_UNIT_ID = "ca-app-pub-3940256099942544/2247696110"
    const val TEST_REWARDED_AD_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"

    // Rewarded Ad Mapping Configuration
    const val EXPECTED_REWARD_ITEM_TYPE = "Reward"
    const val EXPECTED_REWARD_AMOUNT = 1
    const val APP_POINTS_PER_REWARD = 1

    /**
     * Leave null to automatically use Test IDs in debug builds and Production IDs in release builds.
     */
    @Volatile
    var useProductionAdsOverride: Boolean? = null

    val isProductionMode: Boolean
        get() = useProductionAdsOverride ?: !BuildConfig.DEBUG

    val homeBannerAdUnitId: String
        get() = if (isProductionMode) PRODUCTION_HOME_BANNER_AD_UNIT_ID else TEST_BANNER_AD_UNIT_ID

    val nativeAdUnitId: String
        get() = if (isProductionMode) PRODUCTION_NATIVE_AD_UNIT_ID else TEST_NATIVE_AD_UNIT_ID

    val rewardedAdUnitId: String
        get() = if (isProductionMode) PRODUCTION_REWARDED_AD_UNIT_ID else TEST_REWARDED_AD_UNIT_ID
}
