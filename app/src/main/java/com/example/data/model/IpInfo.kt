package com.example.data.model

import androidx.annotation.DrawableRes
import com.example.R

sealed class UiState<out T> {
    data object Idle : UiState<Nothing>()
    data object Loading : UiState<Nothing>()
    data class Success<T>(val data: T) : UiState<T>()
    data class Error(val message: String) : UiState<Nothing>()
}

enum class SecurityLevel {
    CHECKING,
    SAFE,
    WARNING,
    DANGER,
    UNKNOWN
}

data class SecuritySummary(
    val level: SecurityLevel = SecurityLevel.UNKNOWN,
    val title: String = "",
    val vpnDetected: Boolean = false,
    val proxyDetected: Boolean = false,
    val vpnReasons: List<String> = emptyList(),
    val proxyReasons: List<String> = emptyList()
)

data class IpInfo(
    val ip: String,
    val ipType: String,
    val ipv6Address: String?,
    val country: String,
    val countryCode: String,
    val region: String,
    val city: String,
    val continent: String,
    val isp: String,
    val org: String,
    val asn: String,
    val domain: String,
    val timezone: String,
    val latitude: Double?,
    val longitude: Double?,
    val dnsServers: List<String>,
    val connectionType: String,
    val security: SecuritySummary,
    val checkedAtMillis: Long = System.currentTimeMillis()
)

data class ToolRow(
    val label: String,
    val value: String,
    val valueColorType: RowColorType = RowColorType.NORMAL
)

enum class RowColorType {
    NORMAL,
    ACCENT,
    SUCCESS,
    WARNING,
    ERROR
}

data class DiagnosticReport(
    val headline: String,
    val summary: String,
    val level: SecurityLevel,
    val rows: List<ToolRow>,
    val disclaimer: String? = null
)

enum class NetworkToolType(
    val id: String,
    val titleRes: Int,
    val subtitleRes: Int,
    @DrawableRes val iconRes: Int,
    val requiresInput: Boolean = false,
    val inputHintRes: Int = 0
) {
    IP_LOOKUP("ip_lookup", R.string.tool_ip_lookup_title, R.string.tool_ip_lookup_sub, R.drawable.ic_search_ip, true, R.string.hint_ip_or_domain),
    DNS_LOOKUP("dns_lookup", R.string.tool_dns_lookup_title, R.string.tool_dns_lookup_sub, R.drawable.ic_dns, true, R.string.hint_domain),
    PING_TEST("ping_test", R.string.tool_ping_test_title, R.string.tool_ping_test_sub, R.drawable.ic_ping, true, R.string.hint_ping_host),
    SPEED_TEST("speed_test", R.string.tool_speed_test_title, R.string.tool_speed_test_sub, R.drawable.ic_speed),
    VPN_CHECK("vpn_check", R.string.tool_vpn_check_title, R.string.tool_vpn_check_sub, R.drawable.ic_shield_check),
    PROXY_CHECK("proxy_check", R.string.tool_proxy_check_title, R.string.tool_proxy_check_sub, R.drawable.ic_proxy),
    DNS_LEAK("dns_leak", R.string.tool_dns_leak_title, R.string.tool_dns_leak_sub, R.drawable.ic_drop_leak),
    WEBRTC_TEST("webrtc_test", R.string.tool_webrtc_test_title, R.string.tool_webrtc_test_sub, R.drawable.ic_webrtc),
    IPV4_TEST("ipv4_test", R.string.tool_ipv4_test_title, R.string.tool_ipv4_test_sub, R.drawable.ic_globe),
    IPV6_TEST("ipv6_test", R.string.tool_ipv6_test_title, R.string.tool_ipv6_test_sub, R.drawable.ic_globe);

    companion object {
        fun fromId(id: String?): NetworkToolType =
            entries.firstOrNull { it.id == id } ?: IP_LOOKUP
    }
}
