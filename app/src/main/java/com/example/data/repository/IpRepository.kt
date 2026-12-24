package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.R
import com.example.data.local.IpHistoryDao
import com.example.data.local.IpHistoryEntity
import com.example.data.model.IpInfo
import com.example.data.model.SecurityLevel
import com.example.data.model.SecuritySummary
import com.example.data.remote.IpWhoResponse
import com.example.data.remote.NetworkClient
import com.squareup.moshi.JsonDataException
import com.squareup.moshi.JsonEncodingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.EOFException
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

class IpRepository(
    private val context: Context,
    private val ipHistoryDao: IpHistoryDao
) {
    val historyFlow: Flow<List<IpHistoryEntity>> = ipHistoryDao.getAllHistory()

    suspend fun getHistoryById(id: Long): IpHistoryEntity? = ipHistoryDao.getById(id)

    suspend fun clearHistory() = ipHistoryDao.clearAll()

    suspend fun deleteHistoryItem(id: Long) = ipHistoryDao.deleteById(id)

    suspend fun fetchCurrentIpInfo(saveToHistory: Boolean = true): Result<IpInfo> =
        withContext(Dispatchers.IO) {
            try {
                val info = coroutineScope {
                    val ipWhoDeferred = async { NetworkClient.ipWhoApi.getMyIp() }
                    val ipv4Deferred = async {
                        runCatching { NetworkClient.ipv4Api.getIp().ip }.getOrNull()
                    }
                    val ipv6Deferred = async {
                        runCatching { NetworkClient.ipv6Api.getIp().ip }.getOrNull()
                    }

                    val resp = ipWhoDeferred.await()
                    if (resp.success == false) {
                        throw IllegalStateException(
                            resp.message ?: context.getString(R.string.error_network_generic)
                        )
                    }
                    val ipv4 = ipv4Deferred.await()?.trim()?.takeIf { it.isNotBlank() && !it.contains(":") }
                    val ipv6 = ipv6Deferred.await()?.trim()?.takeIf { it.isNotBlank() && it.contains(":") }
                    val respIp = resp.ip?.trim()?.takeIf { it.isNotBlank() }
                    val primaryIp = ipv4
                        ?: respIp?.takeIf { !it.contains(":") }
                        ?: respIp
                        ?: ipv6
                        ?: throw IllegalStateException(
                            context.getString(R.string.error_network_generic)
                        )
                    val detectedIpv6 = ipv6
                        ?: respIp?.takeIf { it.contains(":") }

                    mapToIpInfo(
                        resp = resp,
                        overrideIp = primaryIp,
                        ipv6 = detectedIpv6
                    )
                }

                if (saveToHistory) {
                    val latest = ipHistoryDao.getLatest()
                    val shouldInsert = latest == null ||
                        latest.ip != info.ip ||
                        (info.checkedAtMillis - latest.checkedAtMillis) > 10 * 60 * 1000L
                    if (shouldInsert) {
                        ipHistoryDao.insert(
                            IpHistoryEntity(
                                ip = info.ip,
                                ipType = info.ipType,
                                country = info.country,
                                countryCode = info.countryCode,
                                region = info.region,
                                city = info.city,
                                isp = info.isp,
                                org = info.org,
                                asn = info.asn,
                                timezone = info.timezone,
                                connectionType = info.connectionType,
                                dnsServers = info.dnsServers.joinToString(", "),
                                vpnDetected = info.security.vpnDetected,
                                proxyDetected = info.security.proxyDetected,
                                checkedAtMillis = info.checkedAtMillis
                            )
                        )
                    }
                }
                Result.success(info)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(Exception(toReadableError(t), t))
            }
        }

    suspend fun lookupSpecificIp(query: String): Result<IpInfo> = withContext(Dispatchers.IO) {
        try {
            val sanitized = sanitizeHostOrIp(query)
            val resp = if (sanitized.isEmpty()) {
                NetworkClient.ipWhoApi.getMyIp()
            } else {
                val targetIp = if (isIpLiteral(sanitized)) {
                    sanitized
                } else {
                    // Resolve domain name to an IP before querying ipwho.is/{ip}
                    InetAddress.getByName(sanitized).hostAddress
                        ?: throw IllegalArgumentException("Could not resolve \"$sanitized\".")
                }
                NetworkClient.ipWhoApi.lookupIp(targetIp)
            }
            if (resp.success == false) {
                throw IllegalStateException(
                    resp.message ?: "Lookup failed for \"${sanitized.ifEmpty { "current IP" }}\"."
                )
            }
            val ip = resp.ip?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("No IP data returned by server.")
            Result.success(
                mapToIpInfo(
                    resp = resp,
                    overrideIp = ip,
                    ipv6 = if (ip.contains(":")) ip else null
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(Exception(toReadableError(t), t))
        }
    }

    private fun sanitizeHostOrIp(raw: String): String {
        return raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore("/")
            .substringBefore("?")
            .substringBefore("#")
            .trim()
    }

    private fun isIpLiteral(value: String): Boolean {
        val ipv4Pattern = Regex("^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$")
        if (ipv4Pattern.matches(value)) return true
        val ipv6Candidate = value.removePrefix("[").removeSuffix("]")
        val hasValidChars = ipv6Candidate.contains(":") &&
            ipv6Candidate.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
        if (!hasValidChars || ipv6Candidate.contains(":::")) return false
        return runCatching { InetAddress.getByName(ipv6Candidate) }.isSuccess
    }

    private fun toReadableError(t: Throwable): String {
        return when (t) {
            is UnknownHostException -> "No internet connection or host could not be resolved."
            is SocketTimeoutException -> "Request timed out. Please check your connection and retry."
            is HttpException -> "API server returned error HTTP ${t.code()}."
            is JsonDataException, is JsonEncodingException, is EOFException ->
                "Received an invalid response format from the IP service."
            else -> t.localizedMessage?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.error_network_generic)
        }
    }

    private fun mapToIpInfo(
        resp: IpWhoResponse,
        overrideIp: String,
        ipv6: String?
    ): IpInfo {
        val unknown = context.getString(R.string.ip_unknown)
        val dnsServers = readSystemDnsServers()
        val connectionType = readConnectionType()
        val ipType = if (overrideIp.contains(":")) "IPv6" else "IPv4"
        val security = evaluateSecurity(resp)

        return IpInfo(
            ip = overrideIp,
            ipType = ipType,
            ipv6Address = ipv6,
            country = resp.country?.takeIf { it.isNotBlank() } ?: unknown,
            countryCode = resp.countryCode?.takeIf { it.isNotBlank() }.orEmpty(),
            region = resp.region?.takeIf { it.isNotBlank() } ?: unknown,
            city = resp.city?.takeIf { it.isNotBlank() } ?: unknown,
            continent = resp.continent?.takeIf { it.isNotBlank() } ?: unknown,
            isp = resp.connection?.isp?.takeIf { it.isNotBlank() } ?: unknown,
            org = resp.connection?.org?.takeIf { it.isNotBlank() } ?: unknown,
            asn = resp.connection?.asn?.let { "AS$it" } ?: unknown,
            domain = resp.connection?.domain?.takeIf { it.isNotBlank() } ?: unknown,
            timezone = resp.timezone?.id?.takeIf { it.isNotBlank() } ?: unknown,
            latitude = resp.latitude,
            longitude = resp.longitude,
            dnsServers = dnsServers,
            connectionType = connectionType,
            security = security
        )
    }

    fun readSystemDnsServers(): List<String> {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return@runCatching emptyList()
            val linkProps = cm.getLinkProperties(network) ?: return@runCatching emptyList()
            linkProps.dnsServers.mapNotNull { it.hostAddress }.distinct()
        }.getOrDefault(emptyList())
    }

    fun readConnectionType(): String {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return@runCatching "Offline"
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching "Unknown"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN Tunnel"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Network"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH) -> "Bluetooth"
                else -> "Other Network"
            }
        }.getOrDefault("Unknown")
    }

    fun hasActiveVpnTransport(): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return@runCatching false
            val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }.getOrDefault(false)
    }

    fun findTunnelInterfaces(): List<String> {
        val prefixes = listOf("tun", "ppp", "pptp", "wg", "ipsec", "utun", "tap")
        return runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.toList()
                .orEmpty()
                .filter { it.isUp && prefixes.any { p -> it.name.lowercase(Locale.US).startsWith(p) } }
                .map { it.name }
        }.getOrDefault(emptyList())
    }

    fun detectLocalProxy(): String? {
        return runCatching {
            val sysHost = System.getProperty("https.proxyHost") ?: System.getProperty("http.proxyHost")
            val sysPort = System.getProperty("https.proxyPort") ?: System.getProperty("http.proxyPort")
            if (!sysHost.isNullOrBlank()) {
                return@runCatching if (!sysPort.isNullOrBlank()) "$sysHost:$sysPort" else sysHost
            }
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val defaultProxy = cm.defaultProxy
            if (defaultProxy != null && !defaultProxy.host.isNullOrBlank()) {
                return@runCatching "${defaultProxy.host}:${defaultProxy.port}"
            }
            null
        }.getOrNull()
    }

    fun evaluateSecurity(resp: IpWhoResponse?): SecuritySummary {
        val vpnReasons = mutableListOf<String>()
        val proxyReasons = mutableListOf<String>()

        if (hasActiveVpnTransport()) {
            vpnReasons.add("Active Android VPN network transport detected")
        }
        val tunnels = findTunnelInterfaces()
        if (tunnels.isNotEmpty()) {
            vpnReasons.add("Active tunnel interface(s): ${tunnels.joinToString(", ")}")
        }
        if (resp?.security?.vpn == true) {
            vpnReasons.add("Public IP intelligence flagged VPN usage")
        }
        if (resp?.security?.tor == true) {
            vpnReasons.add("Public IP intelligence flagged Tor exit node")
        }

        val localProxy = detectLocalProxy()
        if (localProxy != null) {
            proxyReasons.add("Device proxy configured: $localProxy")
        }
        if (resp?.security?.proxy == true) {
            proxyReasons.add("Public IP intelligence flagged proxy usage")
        }
        if (resp?.security?.hosting == true) {
            proxyReasons.add("IP belongs to a hosting/datacenter provider")
        }

        val orgCombined = listOfNotNull(
            resp?.connection?.isp,
            resp?.connection?.org,
            resp?.connection?.domain
        ).joinToString(" ").lowercase(Locale.US)

        val hostingKeywords = listOf(
            "digitalocean", "amazon", "aws", "linode", "vultr", "ovh",
            "hetzner", "nordvpn", "expressvpn", "protonvpn", "mullvad",
            "surfshark", "cyberghost", "datacamp", "m247", "clouvider"
        )
        val matchedKeyword = hostingKeywords.firstOrNull { orgCombined.contains(it) }
        if (matchedKeyword != null && resp?.security?.hosting != true && resp?.security?.vpn != true) {
            proxyReasons.add("ISP/Org matches common VPN or cloud keyword ($matchedKeyword)")
        }

        val vpnDetected = vpnReasons.isNotEmpty()
        val proxyDetected = proxyReasons.isNotEmpty()

        val (level, title) = when {
            vpnDetected && proxyDetected -> SecurityLevel.WARNING to context.getString(R.string.security_status_vpn_proxy)
            vpnDetected -> SecurityLevel.WARNING to context.getString(R.string.security_status_vpn)
            proxyDetected -> SecurityLevel.WARNING to context.getString(R.string.security_status_proxy)
            resp != null -> SecurityLevel.SAFE to context.getString(R.string.security_status_safe)
            else -> SecurityLevel.UNKNOWN to context.getString(R.string.security_status_unknown)
        }

        return SecuritySummary(
            level = level,
            title = title,
            vpnDetected = vpnDetected,
            proxyDetected = proxyDetected,
            vpnReasons = vpnReasons,
            proxyReasons = proxyReasons
        )
    }
}
