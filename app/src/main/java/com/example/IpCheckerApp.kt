package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import com.example.ads.AdManager
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.repository.IpRepository
import com.example.data.repository.NetworkRepository
import com.example.rewards.RewardManager

class IpCheckerApp : Application() {

    lateinit var preferencesManager: PreferencesManager
        private set
    lateinit var database: AppDatabase
        private set
    lateinit var ipRepository: IpRepository
        private set
    lateinit var networkRepository: NetworkRepository
        private set
    lateinit var adManager: AdManager
        private set
    lateinit var rewardManager: RewardManager
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesManager = PreferencesManager(this)
        database = AppDatabase.getInstance(this)
        ipRepository = IpRepository(this, database.ipHistoryDao())
        networkRepository = NetworkRepository(this, ipRepository)
        adManager = AdManager(this)
        rewardManager = RewardManager(database.rewardDao())

        // Apply saved theme (defaults to Dark Mode matching reference design)
        AppCompatDelegate.setDefaultNightMode(
            if (preferencesManager.isDarkMode) {
                AppCompatDelegate.MODE_NIGHT_YES
            } else {
                AppCompatDelegate.MODE_NIGHT_NO
            }
        )

        createNotificationChannel()
        adManager.initialize()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_NETWORK_ALERTS,
                "Network Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts when your public IP address or network security status changes."
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_NETWORK_ALERTS = "network_alerts"
    }
}
