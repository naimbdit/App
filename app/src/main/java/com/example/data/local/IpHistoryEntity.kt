package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "ip_history")
data class IpHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ip: String,
    val ipType: String,
    val country: String,
    val countryCode: String,
    val region: String,
    val city: String,
    val isp: String,
    val org: String,
    val asn: String,
    val timezone: String,
    val connectionType: String,
    val dnsServers: String,
    val vpnDetected: Boolean,
    val proxyDetected: Boolean,
    val checkedAtMillis: Long = System.currentTimeMillis()
)
