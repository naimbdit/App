package com.example

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ads.AdConfig
import com.example.data.local.AppDatabase
import com.example.data.local.IpHistoryEntity
import com.example.data.local.PreferencesManager
import com.example.data.remote.IpWhoResponse
import com.example.data.repository.NetworkRepository
import com.example.rewards.RewardManager
import com.example.rewards.RewardOutcome
import com.example.util.CountryFlagHelper
import com.example.util.DateTimeHelper
import com.squareup.moshi.JsonEncodingException
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IpCheckerAuditTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: PreferencesManager
    private lateinit var rewardManager: RewardManager

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = PreferencesManager(context)
        context.getSharedPreferences("ip_checker_prefs", Context.MODE_PRIVATE)
            .edit().clear().commit()
        rewardManager = RewardManager(db.rewardDao())
    }

    @After
    fun tearDown() {
        AdConfig.useProductionAdsOverride = null
        db.close()
    }

    @Test
    fun `country flag helper converts valid codes and falls back safely`() {
        assertEquals("\uD83C\uDDFA\uD83C\uDDF8", CountryFlagHelper.toFlagEmoji("US"))
        assertEquals("\uD83C\uDDE7\uD83C\uDDE9", CountryFlagHelper.toFlagEmoji("bd"))
        assertEquals("\uD83C\uDF10", CountryFlagHelper.toFlagEmoji(""))
        assertEquals("\uD83C\uDF10", CountryFlagHelper.toFlagEmoji("123"))
        assertEquals("\uD83C\uDF10", CountryFlagHelper.toFlagEmoji(null))
    }

    @Test
    fun `date time helper formats today and yesterday`() {
        val now = System.currentTimeMillis()
        assertTrue(DateTimeHelper.formatRelativeDateTime(now).startsWith("Today,"))
        assertTrue(DateTimeHelper.formatTwoLineDateTime(now).startsWith("Today\n"))

        val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        assertTrue(DateTimeHelper.formatRelativeDateTime(yesterday).startsWith("Yesterday,"))
    }

    @Test
    fun `moshi parses complete partial and rejects invalid ipwho json`() {
        val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
        val adapter = moshi.adapter(IpWhoResponse::class.java)

        val full = adapter.fromJson(
            """{"ip":"8.8.8.8","success":true,"type":"IPv4","country":"United States","country_code":"US","city":"Mountain View","connection":{"asn":15169,"isp":"Google LLC","org":"Google LLC"}}"""
        )
        assertNotNull(full)
        assertEquals("8.8.8.8", full?.ip)
        assertEquals("US", full?.countryCode)
        assertEquals(15169L, full?.connection?.asn)

        // Missing optional fields handled cleanly without crash
        val partial = adapter.fromJson("""{"ip":"1.1.1.1","success":true}""")
        assertNotNull(partial)
        assertEquals("1.1.1.1", partial?.ip)
        assertEquals(null, partial?.city)
        assertEquals(null, partial?.security)

        // Invalid JSON throws properly instead of returning fake IP
        var threw = false
        try {
            adapter.fromJson("{not valid json")
        } catch (_: JsonEncodingException) {
            threw = true
        }
        assertTrue("Expected JsonEncodingException for malformed JSON", threw)
    }

    @Test
    fun `room ip history supports insert read delete and clear`() = runBlocking {
        val dao = db.ipHistoryDao()
        assertTrue(dao.getAllHistory().first().isEmpty())

        val id1 = dao.insert(
            IpHistoryEntity(
                ip = "203.0.113.10",
                ipType = "IPv4",
                country = "Testland",
                countryCode = "US",
                region = "CA",
                city = "Test City",
                isp = "Test ISP",
                org = "Test Org",
                asn = "AS64500",
                timezone = "UTC",
                connectionType = "Wi-Fi",
                dnsServers = "1.1.1.1",
                vpnDetected = false,
                proxyDetected = false
            )
        )
        val id2 = dao.insert(
            IpHistoryEntity(
                ip = "198.51.100.20",
                ipType = "IPv4",
                country = "Testland",
                countryCode = "GB",
                region = "LDN",
                city = "London",
                isp = "Example ISP",
                org = "Example Org",
                asn = "AS64501",
                timezone = "Europe/London",
                connectionType = "Mobile Network",
                dnsServers = "8.8.8.8",
                vpnDetected = true,
                proxyDetected = false
            )
        )

        assertEquals(2, dao.getAllHistory().first().size)
        assertEquals("203.0.113.10", dao.getById(id1)?.ip)
        dao.deleteById(id2)
        assertEquals(1, dao.getAllHistory().first().size)
        dao.clearAll()
        assertTrue(dao.getAllHistory().first().isEmpty())
    }

    @Test
    fun `reward manager credits exactly 1 point per reward deduplicates and has no daily ad cap`() = runBlocking {
        AdConfig.useProductionAdsOverride = true

        // First video ad reward (1 Reward -> 1 Point) succeeds
        val r1 = rewardManager.creditVideoAdReward(
            sessionToken = "tok_1",
            rewardType = "Reward",
            adMobRewardAmount = 1
        )
        assertTrue(r1 is RewardOutcome.Credited)
        assertEquals(1, (r1 as RewardOutcome.Credited).pointsAdded)
        assertEquals(1, db.rewardDao().getTotalPoints().first())

        // Duplicate sessionToken must be ignored
        val dup = rewardManager.creditVideoAdReward(
            sessionToken = "tok_1",
            rewardType = "Reward",
            adMobRewardAmount = 1
        )
        assertTrue(dup is RewardOutcome.DuplicateIgnored)
        assertEquals(1, db.rewardDao().getTotalPoints().first())

        // Multiple distinct video ads allowed (no arbitrary daily cap)
        for (i in 2..6) {
            val res = rewardManager.creditVideoAdReward(
                sessionToken = "tok_$i",
                rewardType = "Reward",
                adMobRewardAmount = 1
            )
            assertTrue(res is RewardOutcome.Credited)
            assertEquals(1, (res as RewardOutcome.Credited).pointsAdded)
        }
        assertEquals(6, db.rewardDao().getTotalPoints().first())

        // Invalid/zero reward rejected
        val invalid = rewardManager.creditVideoAdReward(
            sessionToken = "",
            rewardType = "Reward",
            adMobRewardAmount = 0
        )
        assertTrue(invalid is RewardOutcome.VerificationFailed)
        assertEquals(6, db.rewardDao().getTotalPoints().first())

        // Mismatched reward item or amount rejected in production mode
        val wrongType = rewardManager.creditVideoAdReward(
            sessionToken = "tok_wrong_type",
            rewardType = "coins",
            adMobRewardAmount = 1
        )
        assertTrue(wrongType is RewardOutcome.VerificationFailed)
        val wrongAmount = rewardManager.creditVideoAdReward(
            sessionToken = "tok_wrong_amt",
            rewardType = "Reward",
            adMobRewardAmount = 10
        )
        assertTrue(wrongAmount is RewardOutcome.VerificationFailed)
        assertEquals(6, db.rewardDao().getTotalPoints().first())

        // In debug/test mode, Google test reward (coins/10) is accepted and still credits exactly 1 Point
        AdConfig.useProductionAdsOverride = false
        val testReward = rewardManager.creditVideoAdReward(
            sessionToken = "tok_test_ad",
            rewardType = "coins",
            adMobRewardAmount = 10
        )
        assertTrue(testReward is RewardOutcome.Credited)
        assertEquals(1, (testReward as RewardOutcome.Credited).pointsAdded)
        assertEquals(7, db.rewardDao().getTotalPoints().first())

        // Simulated restart with new RewardManager sharing same DB preserves balance
        val restarted = RewardManager(db.rewardDao())
        assertEquals(7, restarted.totalPointsFlow.first())
    }

    @Test
    fun `ad config holds exact production ids and toggles test vs production mode`() {
        assertEquals("ca-app-pub-9052868384229533~1514020817", AdConfig.PRODUCTION_APP_ID)
        assertEquals("ca-app-pub-9052868384229533/8706115128", AdConfig.PRODUCTION_HOME_BANNER_AD_UNIT_ID)
        assertEquals("ca-app-pub-9052868384229533/5046071710", AdConfig.PRODUCTION_REWARDED_AD_UNIT_ID)
        assertEquals("ca-app-pub-9052868384229533/6079951789", AdConfig.PRODUCTION_NATIVE_AD_UNIT_ID)

        AdConfig.useProductionAdsOverride = false
        assertEquals(AdConfig.TEST_BANNER_AD_UNIT_ID, AdConfig.homeBannerAdUnitId)
        assertEquals(AdConfig.TEST_NATIVE_AD_UNIT_ID, AdConfig.nativeAdUnitId)
        assertEquals(AdConfig.TEST_REWARDED_AD_UNIT_ID, AdConfig.rewardedAdUnitId)

        AdConfig.useProductionAdsOverride = true
        assertEquals("ca-app-pub-9052868384229533/8706115128", AdConfig.homeBannerAdUnitId)
        assertEquals("ca-app-pub-9052868384229533/6079951789", AdConfig.nativeAdUnitId)
        assertEquals("ca-app-pub-9052868384229533/5046071710", AdConfig.rewardedAdUnitId)
    }

    @Test
    fun `preferences default dark mode is enabled`() {
        assertTrue(prefs.isDarkMode)
        prefs.isDarkMode = false
        assertFalse(prefs.isDarkMode)
    }

    @Test
    fun `stun endpoint parser handles ipv4 and bracketed ipv6 addresses`() {
        assertEquals("203.0.113.5", NetworkRepository.extractIpFromStunEndpoint("203.0.113.5:54321"))
        assertEquals("2001:db8::1", NetworkRepository.extractIpFromStunEndpoint("[2001:db8::1]:54321"))
    }

    @Test
    fun `private ip helper detects rfc1918 cgnat loopback and ipv6 local addresses`() {
        assertTrue(NetworkRepository.isPrivateIp("10.0.0.1"))
        assertTrue(NetworkRepository.isPrivateIp("172.16.5.4"))
        assertTrue(NetworkRepository.isPrivateIp("172.31.255.254"))
        assertFalse(NetworkRepository.isPrivateIp("172.32.0.1"))
        assertTrue(NetworkRepository.isPrivateIp("192.168.1.1"))
        assertTrue(NetworkRepository.isPrivateIp("100.64.0.1"))
        assertFalse(NetworkRepository.isPrivateIp("100.128.0.1"))
        assertTrue(NetworkRepository.isPrivateIp("FE80::1"))
        assertTrue(NetworkRepository.isPrivateIp("fd12:3456:789a::1"))
        assertTrue(NetworkRepository.isPrivateIp("::1"))
        assertFalse(NetworkRepository.isPrivateIp("8.8.8.8"))
    }

    @Test
    fun `all main xml layouts inflate cleanly with app theme`() {
        val themed = ContextThemeWrapper(context, R.style.Theme_IpChecker)
        val inflater = LayoutInflater.from(themed)
        val layouts = listOf(
            R.layout.activity_main,
            R.layout.fragment_home,
            R.layout.fragment_tools,
            R.layout.fragment_rewards,
            R.layout.fragment_history,
            R.layout.fragment_settings,
            R.layout.activity_about,
            R.layout.activity_tool_detail,
            R.layout.activity_privacy_policy,
            R.layout.activity_history_detail,
            R.layout.item_network_tool,
            R.layout.item_ip_history,
            R.layout.item_reward_transaction,
            R.layout.item_tool_row,
            R.layout.layout_native_ad
        )
        layouts.forEach { layoutId ->
            val inflated = inflater.inflate(layoutId, null, false)
            assertNotNull("Failed to inflate layout $layoutId", inflated)
        }
    }
}
