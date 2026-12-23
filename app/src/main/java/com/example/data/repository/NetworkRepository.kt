package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.DiagnosticReport
import com.example.data.model.RowColorType
import com.example.data.model.SecurityLevel
import com.example.data.model.ToolRow
import com.example.data.remote.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.roundToInt

class NetworkRepository(
    private val context: Context,
    private val ipRepository: IpRepository
) {
    suspend fun runDnsLookup(domainInput: String): Result<DiagnosticReport> =
        withContext(Dispatchers.IO) {
            runCancellable {
                val domain = domainInput.trim()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .substringBefore("/")
                    .ifBlank { "google.com" }

                val recordTypes = listOf("A", "AAAA", "MX", "NS", "TXT")
                val rows = mutableListOf<ToolRow>()
                rows.add(ToolRow("Domain", domain, RowColorType.ACCENT))

                var anySucceeded = false
                var lastError: Throwable? = null
                for (type in recordTypes) {
                    if (!coroutineContext.isActive) throw CancellationException()
                    val result = runCancellable {
                        NetworkClient.dohApi.resolve(name = domain, type = type)
                    }
                    result.onSuccess { response ->
                        anySucceeded = true
                        val answers = response.answer.orEmpty()
                        if (answers.isNotEmpty()) {
                            answers.take(5).forEach { ans ->
                                rows.add(
                                    ToolRow(
                                        label = "$type (TTL ${ans.ttl ?: 0}s)",
                                        value = ans.data.orEmpty().take(120),
                                        valueColorType = if (type == "A" || type == "AAAA") {
                                            RowColorType.SUCCESS
                                        } else {
                                            RowColorType.NORMAL
                                        }
                                    )
                                )
                            }
                        }
                    }.onFailure { err ->
                        lastError = err
                    }
                }

                if (!anySucceeded && lastError != null) {
                    throw lastError
                }

                val hasRecords = rows.size > 1
                DiagnosticReport(
                    headline = if (hasRecords) "DNS Records Found" else "No Records Returned",
                    summary = "Queried via DNS-over-HTTPS (dns.google) for $domain.",
                    level = if (hasRecords) SecurityLevel.SAFE else SecurityLevel.WARNING,
                    rows = rows
                )
            }
        }

    suspend fun runPingTest(hostInput: String): Result<DiagnosticReport> =
        withContext(Dispatchers.IO) {
            runCancellable {
                val host = hostInput.trim()
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .substringBefore("/")
                    .ifBlank { "1.1.1.1" }

                val resolved = InetAddress.getByName(host)
                val targetIp = resolved.hostAddress ?: host
                val probes = 5
                val ports = listOf(443, 80, 53)
                val latencies = mutableListOf<Long>()
                var failures = 0
                val rows = mutableListOf<ToolRow>()
                rows.add(ToolRow("Host", host, RowColorType.ACCENT))
                rows.add(ToolRow("Resolved IP", targetIp, RowColorType.NORMAL))

                for (i in 1..probes) {
                    if (!coroutineContext.isActive) throw CancellationException()
                    var succeededMs: Long? = null
                    for (port in ports) {
                        if (!coroutineContext.isActive) throw CancellationException()
                        val start = System.nanoTime()
                        val connected = runCatching {
                            Socket().use { socket ->
                                socket.connect(InetSocketAddress(resolved, port), 3000)
                                true
                            }
                        }.getOrDefault(false)
                        if (connected) {
                            succeededMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                            break
                        }
                    }
                    if (succeededMs != null) {
                        latencies.add(succeededMs)
                        val color = when {
                            succeededMs < 80 -> RowColorType.SUCCESS
                            succeededMs < 180 -> RowColorType.WARNING
                            else -> RowColorType.ERROR
                        }
                        rows.add(ToolRow("Probe #$i", "$succeededMs ms", color))
                    } else {
                        failures++
                        rows.add(ToolRow("Probe #$i", "Timeout", RowColorType.ERROR))
                    }
                }

                val packetLoss = ((failures.toDouble() / probes) * 100.0).roundToInt()
                if (latencies.isNotEmpty()) {
                    val minMs = latencies.min()
                    val maxMs = latencies.max()
                    val avgMs = latencies.average().roundToInt()
                    val jitterMs = if (latencies.size > 1) {
                        latencies.zipWithNext { a, b -> abs(a - b) }.average().roundToInt()
                    } else 0
                    rows.add(ToolRow("Min / Avg / Max", "$minMs / $avgMs / $maxMs ms", RowColorType.ACCENT))
                    rows.add(ToolRow("Jitter", "$jitterMs ms", RowColorType.NORMAL))
                    rows.add(ToolRow("Packet Loss", "$packetLoss%", if (packetLoss == 0) RowColorType.SUCCESS else RowColorType.WARNING))

                    DiagnosticReport(
                        headline = "$avgMs ms avg latency",
                        summary = "Measured via TCP handshake probes to $host ($targetIp).",
                        level = when {
                            packetLoss > 40 -> SecurityLevel.DANGER
                            avgMs > 180 || packetLoss > 0 -> SecurityLevel.WARNING
                            else -> SecurityLevel.SAFE
                        },
                        rows = rows,
                        disclaimer = "Note: Uses TCP connect latency probes (ports 443/80/53) because raw ICMP ping is restricted on unprivileged Android devices."
                    )
                } else {
                    DiagnosticReport(
                        headline = "Host Unreachable",
                        summary = "All $probes TCP probes timed out for $host.",
                        level = SecurityLevel.DANGER,
                        rows = rows
                    )
                }
            }
        }

    suspend fun runSpeedTest(
        onProgress: (phase: String, percent: Int, currentMbps: Double) -> Unit
    ): Result<DiagnosticReport> = withContext(Dispatchers.IO) {
        runCancellable {
            // 1. Latency check
            withContext(Dispatchers.Main) { onProgress("Measuring latency…", 10, 0.0) }
            val pingStart = System.nanoTime()
            val pingReq = Request.Builder()
                .url("https://speed.cloudflare.com/__down?bytes=1024")
                .build()
            val pingCall = NetworkClient.speedTestClient.newCall(pingReq)
            val pingHandle = currentCoroutineContext()[kotlinx.coroutines.Job]
                ?.invokeOnCompletion { if (it != null) pingCall.cancel() }
            try {
                pingCall.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Latency endpoint returned HTTP ${response.code}")
                    }
                    response.body?.bytes()
                }
            } finally {
                pingHandle?.dispose()
            }
            val latencyMs = ((System.nanoTime() - pingStart) / 1_000_000L).coerceAtLeast(1L)

            // 2. Download test (5 MB payload from Cloudflare speed endpoint)
            withContext(Dispatchers.Main) { onProgress("Testing download speed…", 20, 0.0) }
            val targetBytes = 5_000_000L
            val downReq = Request.Builder()
                .url("https://speed.cloudflare.com/__down?bytes=$targetBytes")
                .build()

            var downloadedBytes = 0L
            val downStart = System.nanoTime()
            var downloadMbps = 0.0

            val downCall = NetworkClient.speedTestClient.newCall(downReq)
            val downHandle = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
                ?.invokeOnCompletion { if (it != null) downCall.cancel() }
            try {
                downCall.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("Download server returned HTTP ${response.code}")
                    }
                    val stream = response.body?.byteStream() ?: throw IOException("Empty speed test response")
                    val buffer = ByteArray(16 * 1024)
                    var lastUiUpdate = 0L
                    while (coroutineContext.isActive) {
                        val read = stream.read(buffer)
                        if (read == -1) break
                        downloadedBytes += read
                        val now = System.nanoTime()
                        val elapsedSec = ((now - downStart) / 1_000_000_000.0).coerceAtLeast(0.001)
                        downloadMbps = (downloadedBytes * 8.0) / (elapsedSec * 1_000_000.0)
                        if (now - lastUiUpdate > 120_000_000L) {
                            lastUiUpdate = now
                            val progress = 20 + ((downloadedBytes.toDouble() / targetBytes) * 50.0).toInt().coerceIn(0, 50)
                            withContext(Dispatchers.Main) {
                                onProgress("Testing download speed…", progress, downloadMbps)
                            }
                        }
                    }
                }
            } finally {
                downHandle?.dispose()
            }
            if (!coroutineContext.isActive) throw CancellationException()
            if (downloadedBytes <= 0L) {
                throw IOException("No speed test data received from server.")
            }
            val downElapsedSec = ((System.nanoTime() - downStart) / 1_000_000_000.0).coerceAtLeast(0.001)
            downloadMbps = (downloadedBytes * 8.0) / (downElapsedSec * 1_000_000.0)

            // 3. Upload test (1 MB payload to Cloudflare speed endpoint)
            withContext(Dispatchers.Main) { onProgress("Testing upload speed…", 75, downloadMbps) }
            val uploadSize = 1_000_000
            val uploadPayload = ByteArray(uploadSize) { 0x41 }
            val upReq = Request.Builder()
                .url("https://speed.cloudflare.com/__up")
                .post(uploadPayload.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            val upStart = System.nanoTime()
            val upCall = NetworkClient.speedTestClient.newCall(upReq)
            val upHandle = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]
                ?.invokeOnCompletion { if (it != null) upCall.cancel() }
            val uploadOk = try {
                runCatching {
                    upCall.execute().use { it.isSuccessful }
                }.getOrDefault(false)
            } finally {
                upHandle?.dispose()
            }
            val upElapsedSec = ((System.nanoTime() - upStart) / 1_000_000_000.0).coerceAtLeast(0.001)
            val uploadMbps = if (uploadOk) (uploadSize * 8.0) / (upElapsedSec * 1_000_000.0) else 0.0

            withContext(Dispatchers.Main) { onProgress("Complete", 100, downloadMbps) }

            val downStr = String.format(Locale.US, "%.2f Mbps", downloadMbps)
            val upStr = if (uploadOk) String.format(Locale.US, "%.2f Mbps", uploadMbps) else "Unavailable"
            val rows = listOf(
                ToolRow("Download", downStr, RowColorType.ACCENT),
                ToolRow("Upload", upStr, if (uploadOk) RowColorType.SUCCESS else RowColorType.WARNING),
                ToolRow("Latency (TTFB)", "$latencyMs ms", if (latencyMs < 100) RowColorType.SUCCESS else RowColorType.WARNING),
                ToolRow("Downloaded", String.format(Locale.US, "%.2f MB", downloadedBytes / 1_000_000.0), RowColorType.NORMAL),
                ToolRow("Connection", ipRepository.readConnectionType(), RowColorType.NORMAL),
                ToolRow("Endpoint", "speed.cloudflare.com", RowColorType.NORMAL)
            )
            DiagnosticReport(
                headline = downStr,
                summary = "Download, upload, and latency measured over HTTPS.",
                level = if (downloadMbps >= 10.0) SecurityLevel.SAFE else SecurityLevel.WARNING,
                rows = rows
            )
        }
    }

    suspend fun runVpnCheck(): Result<DiagnosticReport> = withContext(Dispatchers.IO) {
        runCancellable {
            val apiResp = runCancellable { NetworkClient.ipWhoApi.getMyIp() }.getOrNull()
            val security = ipRepository.evaluateSecurity(apiResp)
            val tunnels = ipRepository.findTunnelInterfaces()
            val hasTransport = ipRepository.hasActiveVpnTransport()

            val rows = mutableListOf(
                ToolRow("Public IP", apiResp?.ip ?: "Unavailable (offline/API error)", RowColorType.ACCENT),
                ToolRow("VPN Transport", if (hasTransport) "Active" else "Not Detected", if (hasTransport) RowColorType.WARNING else RowColorType.SUCCESS),
                ToolRow("Tunnel Interfaces", if (tunnels.isNotEmpty()) tunnels.joinToString(", ") else "None", if (tunnels.isNotEmpty()) RowColorType.WARNING else RowColorType.SUCCESS),
                ToolRow("ISP", apiResp?.connection?.isp ?: "Unknown", RowColorType.NORMAL),
                ToolRow("Organization", apiResp?.connection?.org ?: "Unknown", RowColorType.NORMAL),
                ToolRow("ASN", apiResp?.connection?.asn?.let { "AS$it" } ?: "Unknown", RowColorType.NORMAL),
                ToolRow("Country", apiResp?.country ?: "Unknown", RowColorType.NORMAL)
            )
            security.vpnReasons.forEachIndexed { idx, reason ->
                rows.add(ToolRow("Signal #${idx + 1}", reason, RowColorType.WARNING))
            }

            val (headline, summary, level) = when {
                security.vpnDetected -> Triple(
                    "VPN Signals Detected",
                    "One or more network signals indicate a VPN or tunnel may be active.",
                    SecurityLevel.WARNING
                )
                apiResp == null -> Triple(
                    "Check Incomplete",
                    "Local VPN transport checks found no tunnel, but the IP intelligence API could not be reached.",
                    SecurityLevel.UNKNOWN
                )
                else -> Triple(
                    "No VPN Detected",
                    "No active Android VPN transport, tunnel interface, or known VPN ASN was found.",
                    SecurityLevel.SAFE
                )
            }

            DiagnosticReport(
                headline = headline,
                summary = summary,
                level = level,
                rows = rows,
                disclaimer = context.getString(R.string.disclaimer_vpn)
            )
        }
    }

    suspend fun runProxyCheck(): Result<DiagnosticReport> = withContext(Dispatchers.IO) {
        runCancellable {
            val apiResp = runCancellable { NetworkClient.ipWhoApi.getMyIp() }.getOrNull()
            val localProxy = ipRepository.detectLocalProxy()
            val security = ipRepository.evaluateSecurity(apiResp)

            val rows = mutableListOf(
                ToolRow("Public IP", apiResp?.ip ?: "Unavailable (offline/API error)", RowColorType.ACCENT),
                ToolRow("Device HTTP Proxy", localProxy ?: "None Configured", if (localProxy != null) RowColorType.WARNING else RowColorType.SUCCESS),
                ToolRow("Hosting / Cloud Flag", if (apiResp?.security?.hosting == true) "Yes" else if (apiResp == null) "Unknown" else "Not Flagged", if (apiResp?.security?.hosting == true) RowColorType.WARNING else RowColorType.NORMAL),
                ToolRow("ISP", apiResp?.connection?.isp ?: "Unknown", RowColorType.NORMAL),
                ToolRow("Organization", apiResp?.connection?.org ?: "Unknown", RowColorType.NORMAL),
                ToolRow("ASN", apiResp?.connection?.asn?.let { "AS$it" } ?: "Unknown", RowColorType.NORMAL)
            )
            security.proxyReasons.forEachIndexed { idx, reason ->
                rows.add(ToolRow("Signal #${idx + 1}", reason, RowColorType.WARNING))
            }

            val (headline, summary, level) = when {
                security.proxyDetected -> Triple(
                    "Proxy Signals Detected",
                    "Local proxy settings or hosting-network characteristics were detected.",
                    SecurityLevel.WARNING
                )
                apiResp == null -> Triple(
                    "Check Incomplete",
                    "No local HTTP proxy is configured, but the IP intelligence API could not be reached.",
                    SecurityLevel.UNKNOWN
                )
                else -> Triple(
                    "No Proxy Detected",
                    "No system HTTP proxy or known datacenter/proxy flag was detected.",
                    SecurityLevel.SAFE
                )
            }

            DiagnosticReport(
                headline = headline,
                summary = summary,
                level = level,
                rows = rows,
                disclaimer = context.getString(R.string.disclaimer_proxy)
            )
        }
    }

    suspend fun runDnsLeakTest(): Result<DiagnosticReport> = withContext(Dispatchers.IO) {
        runCancellable {
            val myIpResp = NetworkClient.ipWhoApi.getMyIp()
            val myCountry = myIpResp.countryCode.orEmpty()
            val dnsServers = ipRepository.readSystemDnsServers()
            val vpnActive = ipRepository.hasActiveVpnTransport()

            val rows = mutableListOf<ToolRow>()
            rows.add(ToolRow("Your Public IP", myIpResp.ip ?: "Unknown", RowColorType.ACCENT))
            rows.add(ToolRow("Your Country", myIpResp.country ?: "Unknown", RowColorType.NORMAL))
            rows.add(ToolRow("VPN Active", if (vpnActive) "Yes" else "No", if (vpnActive) RowColorType.WARNING else RowColorType.NORMAL))

            var mismatchCount = 0
            if (dnsServers.isEmpty()) {
                rows.add(ToolRow("System DNS", "None reported by OS", RowColorType.WARNING))
            } else {
                dnsServers.take(4).forEachIndexed { idx, dnsIp ->
                    val isPrivate = isPrivateIp(dnsIp)
                    if (isPrivate) {
                        rows.add(ToolRow("DNS #${idx + 1}", "$dnsIp (Local/Gateway)", RowColorType.NORMAL))
                    } else {
                        val dnsInfo = runCatching { NetworkClient.ipWhoApi.lookupIp(dnsIp) }.getOrNull()
                        val dnsCountry = dnsInfo?.countryCode.orEmpty()
                        val dnsLabel = listOfNotNull(
                            dnsIp,
                            dnsInfo?.connection?.isp?.takeIf { it.isNotBlank() },
                            dnsInfo?.country?.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        val differsFromIpCountry = dnsCountry.isNotBlank() && myCountry.isNotBlank() && dnsCountry != myCountry
                        if (differsFromIpCountry && vpnActive) mismatchCount++
                        rows.add(
                            ToolRow(
                                "DNS #${idx + 1}",
                                dnsLabel,
                                if (differsFromIpCountry) RowColorType.WARNING else RowColorType.SUCCESS
                            )
                        )
                    }
                }
            }

            // Cross-check DNS-over-HTTPS resolution
            val dohResult = runCatching {
                NetworkClient.dohApi.resolve("cloudflare.com", "A").answer?.firstOrNull()?.data
            }.getOrNull()
            rows.add(ToolRow("DoH Check (dns.google)", dohResult ?: "Failed", if (dohResult != null) RowColorType.SUCCESS else RowColorType.ERROR))

            val (headline, level, summary) = when {
                mismatchCount > 0 -> Triple(
                    "Possible DNS Mismatch",
                    SecurityLevel.WARNING,
                    "A configured DNS server is in a different country than your VPN exit IP."
                )
                dnsServers.isNotEmpty() -> Triple(
                    "DNS Resolvers Checked",
                    SecurityLevel.SAFE,
                    "Inspected ${dnsServers.size} active DNS server(s) and verified DNS-over-HTTPS connectivity."
                )
                else -> Triple(
                    "Limited Visibility",
                    SecurityLevel.WARNING,
                    "Android did not expose system DNS servers for the active network."
                )
            }

            DiagnosticReport(
                headline = headline,
                summary = summary,
                level = level,
                rows = rows,
                disclaimer = context.getString(R.string.disclaimer_dns_leak)
            )
        }
    }

    suspend fun runWebRtcTest(): Result<DiagnosticReport> = withContext(Dispatchers.IO) {
        runCancellable {
            val httpIp = runCancellable { NetworkClient.ipv4Api.getIp().ip }.getOrNull()
                ?: runCancellable { NetworkClient.ipWhoApi.getMyIp().ip }.getOrNull()

            val localIps = getLocalInterfaceAddresses()
            val stunServers = listOf("stun.l.google.com" to 19302, "stun1.l.google.com" to 19302)
            val discoveredStunIps = mutableListOf<Pair<String, String>>()

            for ((host, port) in stunServers) {
                if (!coroutineContext.isActive) throw CancellationException()
                val mapped = performStunBindingRequest(host, port)
                if (mapped != null) {
                    discoveredStunIps.add(host to mapped)
                }
            }

            val rows = mutableListOf<ToolRow>()
            rows.add(ToolRow("HTTP Public IP", httpIp ?: "Unknown", RowColorType.ACCENT))

            val leakedIp = discoveredStunIps.firstOrNull { (_, mapped) ->
                val ipOnly = extractIpFromStunEndpoint(mapped)
                !httpIp.isNullOrBlank() && ipOnly != httpIp
            }?.second

            if (discoveredStunIps.isEmpty()) {
                rows.add(ToolRow("UDP STUN", "Blocked or Timed Out", RowColorType.NORMAL))
            } else {
                discoveredStunIps.forEach { (server, mapped) ->
                    val ipOnly = extractIpFromStunEndpoint(mapped)
                    val matches = httpIp.isNullOrBlank() || ipOnly == httpIp
                    rows.add(
                        ToolRow(
                            "STUN ($server)",
                            mapped,
                            if (matches) RowColorType.SUCCESS else RowColorType.WARNING
                        )
                    )
                }
            }

            if (localIps.isNotEmpty()) {
                rows.add(ToolRow("Local Interface IPs", localIps.joinToString(", "), RowColorType.NORMAL))
            }

            val (headline, summary, level) = when {
                leakedIp != null -> Triple(
                    "IP Mismatch Detected",
                    "STUN reflected a different public IP ($leakedIp) than your HTTP IP ($httpIp).",
                    SecurityLevel.WARNING
                )
                discoveredStunIps.isNotEmpty() -> Triple(
                    "No Public IP Leak",
                    "STUN reflected IP matches your current public HTTP IP address.",
                    SecurityLevel.SAFE
                )
                else -> Triple(
                    "UDP STUN Unavailable",
                    "Outbound UDP STUN probes received no reply (UDP may be firewalled).",
                    SecurityLevel.SAFE
                )
            }

            DiagnosticReport(
                headline = headline,
                summary = summary,
                level = level,
                rows = rows,
                disclaimer = context.getString(R.string.disclaimer_webrtc)
            )
        }
    }

    suspend fun runIpv4Test(): Result<DiagnosticReport> = withContext(Dispatchers.IO) {
        runCancellable {
            val start = System.nanoTime()
            val ip = NetworkClient.ipv4Api.getIp().ip
            val latencyMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)

            if (ip.isNullOrBlank()) {
                DiagnosticReport(
                    headline = "IPv4 Unavailable",
                    summary = "Could not reach api4.ipify.org over IPv4.",
                    level = SecurityLevel.DANGER,
                    rows = listOf(ToolRow("Status", "Not Supported / Blocked", RowColorType.ERROR))
                )
            } else {
                DiagnosticReport(
                    headline = "IPv4 Supported",
                    summary = "Your network successfully reached an IPv4-only endpoint.",
                    level = SecurityLevel.SAFE,
                    rows = listOf(
                        ToolRow("Status", "Connected", RowColorType.SUCCESS),
                        ToolRow("Public IPv4", ip, RowColorType.ACCENT),
                        ToolRow("Response Time", "$latencyMs ms", RowColorType.NORMAL),
                        ToolRow("Endpoint", "api4.ipify.org", RowColorType.NORMAL)
                    )
                )
            }
        }
    }

    suspend fun runIpv6Test(): Result<DiagnosticReport> = withContext(Dispatchers.IO) {
        runCancellable {
            val start = System.nanoTime()
            val result = runCancellable { NetworkClient.ipv6Api.getIp().ip }
            val latencyMs = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
            val ip = result.getOrNull()

            if (ip.isNullOrBlank() || !ip.contains(":")) {
                DiagnosticReport(
                    headline = "IPv6 Unavailable",
                    summary = "Your current ISP, router, or emulator does not provide outbound IPv6 connectivity.",
                    level = SecurityLevel.WARNING,
                    rows = listOf(
                        ToolRow("Status", "Not Supported", RowColorType.WARNING),
                        ToolRow("Endpoint", "api6.ipify.org", RowColorType.NORMAL),
                        ToolRow("Reason", result.exceptionOrNull()?.localizedMessage ?: "No IPv6 route", RowColorType.NORMAL)
                    )
                )
            } else {
                DiagnosticReport(
                    headline = "IPv6 Supported",
                    summary = "Your network successfully reached an IPv6-only endpoint.",
                    level = SecurityLevel.SAFE,
                    rows = listOf(
                        ToolRow("Status", "Connected", RowColorType.SUCCESS),
                        ToolRow("Public IPv6", ip, RowColorType.ACCENT),
                        ToolRow("Response Time", "$latencyMs ms", RowColorType.NORMAL),
                        ToolRow("Endpoint", "api6.ipify.org", RowColorType.NORMAL)
                    )
                )
            }
        }
    }

    private fun performStunBindingRequest(host: String, port: Int): String? {
        return runCatching {
            val serverAddress = InetAddress.getByName(host)
            val transactionId = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val magicCookie = 0x2112A442

            val request = ByteBuffer.allocate(20).apply {
                putShort(0x0001) // Binding Request
                putShort(0x0000) // Message length = 0
                putInt(magicCookie)
                put(transactionId)
            }.array()

            DatagramSocket().use { socket ->
                socket.soTimeout = 3000
                socket.send(DatagramPacket(request, request.size, serverAddress, port))
                val buf = ByteArray(512)
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                parseStunMappedAddress(packet.data, packet.length, magicCookie, transactionId)
            }
        }.getOrNull()
    }

    private fun parseStunMappedAddress(
        data: ByteArray,
        length: Int,
        magicCookie: Int,
        expectedTransactionId: ByteArray
    ): String? {
        if (length < 20) return null
        val bb = ByteBuffer.wrap(data, 0, length)
        val msgType = bb.short.toInt() and 0xFFFF
        val msgLen = bb.short.toInt() and 0xFFFF
        if (msgType != 0x0101) return null // Binding Success Response
        if (bb.int != magicCookie) return null
        val respTxn = ByteArray(12)
        bb.get(respTxn)
        if (!respTxn.contentEquals(expectedTransactionId)) return null
        bb.position(20)

        val end = (20 + msgLen).coerceAtMost(length)
        while (bb.position() + 4 <= end) {
            val attrType = bb.short.toInt() and 0xFFFF
            val attrLen = bb.short.toInt() and 0xFFFF
            val attrStart = bb.position()
            if (attrStart + attrLen > end) break

            if ((attrType == 0x0020 || attrType == 0x0001) && attrLen >= 8) {
                val isXor = attrType == 0x0020
                bb.get() // reserved
                val family = bb.get().toInt() and 0xFF
                var port = bb.short.toInt() and 0xFFFF
                if (isXor) {
                    port = port xor (magicCookie ushr 16)
                }
                if (family == 0x01) { // IPv4
                    val rawIp = bb.int
                    val ipInt = if (isXor) rawIp xor magicCookie else rawIp
                    val b1 = (ipInt ushr 24) and 0xFF
                    val b2 = (ipInt ushr 16) and 0xFF
                    val b3 = (ipInt ushr 8) and 0xFF
                    val b4 = ipInt and 0xFF
                    return "$b1.$b2.$b3.$b4:$port"
                } else if (family == 0x02 && attrLen >= 20) { // IPv6
                    val addrBytes = ByteArray(16)
                    bb.get(addrBytes)
                    if (isXor) {
                        val mask = ByteBuffer.allocate(16).putInt(magicCookie).put(data, 8, 12).array()
                        for (i in 0 until 16) {
                            addrBytes[i] = (addrBytes[i].toInt() xor mask[i].toInt()).toByte()
                        }
                    }
                    val addr = InetAddress.getByAddress(addrBytes)
                    return "[${addr.hostAddress}]:$port"
                }
            }
            val paddedLen = (attrLen + 3) and 3.inv()
            bb.position((attrStart + paddedLen).coerceAtMost(end))
        }
        return null
    }

    private fun getLocalInterfaceAddresses(): List<String> {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.toList()
                .orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filter { it is Inet4Address || (it is Inet6Address && !it.isLinkLocalAddress) }
                .mapNotNull { it.hostAddress?.substringBefore("%") }
                .distinct()
                .take(4)
        }.getOrDefault(emptyList())
    }

    internal companion object {
        fun extractIpFromStunEndpoint(mapped: String): String {
            return if (mapped.startsWith("[")) {
                mapped.substringAfter("[").substringBefore("]")
            } else {
                mapped.substringBefore(":")
            }
        }

        fun isPrivateIp(ip: String): Boolean {
            val normalized = ip.trim().lowercase(Locale.US)
            if (normalized.startsWith("10.") ||
                normalized.startsWith("192.168.") ||
                normalized.startsWith("127.") ||
                normalized.startsWith("169.254.") ||
                normalized.startsWith("fe80:") ||
                normalized.startsWith("fc") && normalized.contains(":") ||
                normalized.startsWith("fd") && normalized.contains(":") ||
                normalized == "::1"
            ) {
                return true
            }
            val octets = normalized.split(".")
            if (octets.size == 4) {
                val o1 = octets[0].toIntOrNull()
                val o2 = octets[1].toIntOrNull()
                if (o1 == 172 && o2 != null && o2 in 16..31) return true
                if (o1 == 100 && o2 != null && o2 in 64..127) return true
            }
            return false
        }
    }

    private suspend fun <T> runCancellable(block: suspend () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
