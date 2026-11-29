package com.example.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.roundToInt

data class PingReport(
    val target: String,
    val resolvedIp: String,
    val method: String,
    val sent: Int,
    val received: Int,
    val lossPercent: Double,
    val minMs: Double?,
    val avgMs: Double?,
    val maxMs: Double?,
    val lines: List<String>
)

data class TracerouteHop(
    val hopNumber: Int,
    val hopIp: String?,
    val hostname: String?,
    val rttMs: Double?,
    val rawLine: String
)

data class PortScanResult(
    val port: Int,
    val isOpen: Boolean,
    val serviceName: String,
    val latencyMs: Long
)

data class DiscoveredHost(
    val ipAddress: String,
    val hostname: String,
    val latencyMs: Long,
    val openHintPorts: List<Int>,
    val macAddress: String?
)

data class SubnetScanUpdate(
    val scannedCount: Int,
    val totalCount: Int,
    val discoveredHosts: List<DiscoveredHost>,
    val completed: Boolean
)

data class DnsRecordItem(
    val type: String,
    val name: String,
    val ttl: Int,
    val data: String,
    val source: String
)

data class SpeedTestReport(
    val endpoint: String,
    val latencyMs: Long,
    val downloadMbps: Double,
    val uploadMbps: Double?,
    val bytesDownloaded: Long,
    val durationMs: Long,
    val notes: String
)

class NetworkDiagnosticsEngine {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun ping(
        target: String,
        packetCount: Int,
        timeoutMs: Int,
        tcpFallbackPort: Int = 80
    ): PingReport = withContext(Dispatchers.IO) {
        require(CidrCalculator.isValidHost(target)) { "Invalid host or IPv4 address" }
        require(packetCount in 1..100) { "Packet count must be 1..100" }
        require(timeoutMs in 100..10000) { "Timeout must be 100..10000 ms" }

        val cleanTarget = target.trim()
        val resolvedIp = runCatching { InetAddress.getByName(cleanTarget).hostAddress ?: cleanTarget }
            .getOrDefault(cleanTarget)

        val timeoutSec = ceil(timeoutMs / 1000.0).toInt().coerceAtLeast(1)
        val lines = mutableListOf<String>()
        val rtts = mutableListOf<Double>()

        val icmpAttempt = runCatching {
            val process = ProcessBuilder(
                "/system/bin/ping",
                "-c", packetCount.toString(),
                "-W", timeoutSec.toString(),
                resolvedIp
            ).redirectErrorStream(true).start()

            val output = process.inputStream.bufferedReader().readLines()
            val exitCode = process.waitFor()
            Pair(exitCode, output)
        }

        if (icmpAttempt.isSuccess) {
            val (exitCode, output) = icmpAttempt.getOrThrow()
            if (output.isNotEmpty() && !output.any { it.contains("Operation not permitted", ignoreCase = true) }) {
                output.forEach { line ->
                    lines.add(line)
                    val match = Regex("time=([0-9.]+)\\s*ms").find(line)
                    match?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.let { rtts.add(it) }
                }
                val statsMatch = Regex("(\\d+)\\s+packets transmitted,\\s+(\\d+)\\s+(?:packets )?received").find(output.joinToString("\n"))
                val sent = statsMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: packetCount
                val recv = statsMatch?.groupValues?.getOrNull(2)?.toIntOrNull() ?: rtts.size
                val loss = if (sent > 0) ((sent - recv) * 100.0 / sent) else 100.0
                if (exitCode == 0 || recv > 0 || output.any { it.contains("packet loss", ignoreCase = true) }) {
                    return@withContext PingReport(
                        target = cleanTarget,
                        resolvedIp = resolvedIp,
                        method = "ICMP (/system/bin/ping)",
                        sent = sent,
                        received = recv,
                        lossPercent = loss,
                        minMs = rtts.minOrNull(),
                        avgMs = if (rtts.isNotEmpty()) rtts.average() else null,
                        maxMs = rtts.maxOrNull(),
                        lines = lines
                    )
                }
            }
        }

        // Transparent TCP Reachability fallback when ICMP is restricted
        lines.clear()
        lines.add("ICMP restricted or unavailable; running TCP reachability probe on port $tcpFallbackPort.")
        var recv = 0
        for (seq in 1..packetCount) {
            val startNs = System.nanoTime()
            val ok = runCatching {
                Socket().use { sock ->
                    sock.connect(InetSocketAddress(resolvedIp, tcpFallbackPort), timeoutMs)
                }
                true
            }.getOrDefault(false)
            val ms = (System.nanoTime() - startNs) / 1_000_000.0
            if (ok) {
                recv++
                rtts.add(ms)
                lines.add("TCP seq=$seq -> $resolvedIp:$tcpFallbackPort connected time=${"%.2f".format(ms)} ms")
            } else {
                lines.add("TCP seq=$seq -> $resolvedIp:$tcpFallbackPort timeout/refused (${timeoutMs} ms)")
            }
        }
        PingReport(
            target = cleanTarget,
            resolvedIp = resolvedIp,
            method = "TCP Probe Fallback (:$tcpFallbackPort)",
            sent = packetCount,
            received = recv,
            lossPercent = ((packetCount - recv) * 100.0 / packetCount),
            minMs = rtts.minOrNull(),
            avgMs = if (rtts.isNotEmpty()) rtts.average() else null,
            maxMs = rtts.maxOrNull(),
            lines = lines
        )
    }

    fun traceroute(
        target: String,
        maxHops: Int = 30,
        timeoutMs: Int = 2000
    ): Flow<TracerouteHop> = flow {
        require(CidrCalculator.isValidHost(target)) { "Invalid host or IPv4 address" }
        require(maxHops in 1..30) { "Max hops must be between 1 and 30" }
        require(timeoutMs in 100..10000) { "Timeout must be 100..10000 ms" }

        val resolvedIp = InetAddress.getByName(target.trim()).hostAddress ?: target.trim()
        val timeoutSec = ceil(timeoutMs / 1000.0).toInt().coerceAtLeast(1)

        for (ttl in 1..maxHops) {
            val start = System.nanoTime()
            val out = runCatching {
                val proc = ProcessBuilder(
                    "/system/bin/ping",
                    "-c", "1",
                    "-t", ttl.toString(),
                    "-W", timeoutSec.toString(),
                    resolvedIp
                ).redirectErrorStream(true).start()
                proc.inputStream.bufferedReader().readText()
            }.getOrDefault("")
            val elapsedMs = (System.nanoTime() - start) / 1_000_000.0

            val fromRegex = Regex("From\\s+([0-9.]+)", RegexOption.IGNORE_CASE)
            val replyRegex = Regex("bytes from\\s+([0-9.]+).*time=([0-9.]+)\\s*ms", RegexOption.IGNORE_CASE)

            val replyMatch = replyRegex.find(out)
            val fromMatch = fromRegex.find(out)

            if (replyMatch != null) {
                val hopIp = replyMatch.groupValues[1]
                val rtt = replyMatch.groupValues[2].toDoubleOrNull() ?: elapsedMs
                val hostName = runCatching { InetAddress.getByName(hopIp).canonicalHostName }.getOrNull()
                emit(TracerouteHop(ttl, hopIp, hostName, rtt, "Hop $ttl: $hopIp (${"%.1f".format(rtt)} ms)"))
                if (hopIp == resolvedIp) break
            } else if (fromMatch != null) {
                val hopIp = fromMatch.groupValues[1]
                val hostName = runCatching { InetAddress.getByName(hopIp).canonicalHostName }.getOrNull()
                emit(TracerouteHop(ttl, hopIp, hostName, elapsedMs, "Hop $ttl: $hopIp (${"%.1f".format(elapsedMs)} ms)"))
                if (hopIp == resolvedIp) break
            } else {
                emit(TracerouteHop(ttl, null, null, null, "Hop $ttl: * * * Request timed out"))
            }
        }
    }.flowOn(Dispatchers.IO)

    suspend fun scanPorts(
        host: String,
        ports: List<Int>,
        timeoutMs: Int = 500,
        concurrency: Int = 32
    ): List<PortScanResult> = withContext(Dispatchers.IO) {
        require(CidrCalculator.isValidHost(host)) { "Invalid host or IPv4 address" }
        require(timeoutMs in 100..10000) { "Timeout must be 100..10000 ms" }
        val validPorts = ports.filter { it in 1..65535 }.distinct()
        require(validPorts.isNotEmpty()) { "No valid TCP ports in range 1..65535" }

        val resolvedIp = InetAddress.getByName(host.trim()).hostAddress ?: host.trim()
        val semaphore = Semaphore(concurrency.coerceIn(1, 64))

        coroutineScope {
            validPorts.map { port ->
                async {
                    semaphore.withPermit {
                        val start = System.nanoTime()
                        val isOpen = runCatching {
                            Socket().use { s ->
                                s.connect(InetSocketAddress(resolvedIp, port), timeoutMs)
                            }
                            true
                        }.getOrDefault(false)
                        val elapsed = (System.nanoTime() - start) / 1_000_000L
                        PortScanResult(
                            port = port,
                            isOpen = isOpen,
                            serviceName = knownPortName(port),
                            latencyMs = elapsed
                        )
                    }
                }
            }.awaitAll().sortedBy { it.port }
        }
    }

    fun scanSubnet(
        cidr: String,
        timeoutMs: Int = 350,
        concurrency: Int = 24,
        rateLimitDelayMs: Long = 10L
    ): Flow<SubnetScanUpdate> = flow {
        val info = CidrCalculator.calculate(cidr)
        require(info.prefixLength in 16..24) {
            "Subnet scan supports /24 to /16 (received /${info.prefixLength})"
        }
        require(timeoutMs in 100..10000) { "Timeout must be 100..10000 ms" }

        val hosts = CidrCalculator.enumerateSubnetHosts(cidr)
        val arpMap = readArpTable()
        val discovered = mutableListOf<DiscoveredHost>()
        val batchSize = concurrency.coerceIn(4, 48)
        var scanned = 0
        val probePorts = listOf(80, 443, 22, 8291, 554, 9100)

        for (batch in hosts.chunked(batchSize)) {
            val batchResults = coroutineScope {
                batch.map { ip ->
                    async(Dispatchers.IO) {
                        val start = System.nanoTime()
                        val reachable = runCatching {
                            InetAddress.getByName(ip).isReachable(timeoutMs)
                        }.getOrDefault(false)
                        val openPorts = mutableListOf<Int>()
                        if (!reachable) {
                            for (p in listOf(80, 443, 22, 8291)) {
                                val ok = runCatching {
                                    Socket().use { it.connect(InetSocketAddress(ip, p), timeoutMs) }
                                    true
                                }.getOrDefault(false)
                                if (ok) {
                                    openPorts.add(p)
                                    break
                                }
                            }
                        } else {
                            for (p in probePorts) {
                                val ok = runCatching {
                                    Socket().use { it.connect(InetSocketAddress(ip, p), 150) }
                                    true
                                }.getOrDefault(false)
                                if (ok) openPorts.add(p)
                            }
                        }
                        if (reachable || openPorts.isNotEmpty() || arpMap.containsKey(ip)) {
                            val elapsed = (System.nanoTime() - start) / 1_000_000L
                            val hostname = runCatching {
                                val h = InetAddress.getByName(ip).canonicalHostName
                                if (h == ip) "" else h
                            }.getOrDefault("")
                            DiscoveredHost(
                                ipAddress = ip,
                                hostname = hostname,
                                latencyMs = elapsed,
                                openHintPorts = openPorts,
                                macAddress = arpMap[ip]
                            )
                        } else {
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            discovered.addAll(batchResults)
            scanned += batch.size
            emit(
                SubnetScanUpdate(
                    scannedCount = scanned,
                    totalCount = hosts.size,
                    discoveredHosts = discovered.sortedBy { CidrCalculator.ipToLong(it.ipAddress) },
                    completed = scanned >= hosts.size
                )
            )
            if (rateLimitDelayMs > 0) delay(rateLimitDelayMs)
        }
    }.flowOn(Dispatchers.IO)

    suspend fun queryDns(
        domain: String,
        recordType: String = "A",
        dnsServer: String = "8.8.8.8",
        useDohFallback: Boolean = true
    ): List<DnsRecordItem> = withContext(Dispatchers.IO) {
        val cleanDomain = domain.trim()
        require(cleanDomain.isNotEmpty()) { "Domain or IP cannot be empty" }

        val results = mutableListOf<DnsRecordItem>()

        // 1. Direct UDP DNS Query to chosen resolver
        if (CidrCalculator.isValidIpv4(dnsServer) && recordType in listOf("A", "AAAA", "MX", "TXT", "NS", "CNAME", "PTR")) {
            val udpRecords = runCatching { queryDnsUdp(cleanDomain, recordType, dnsServer.trim()) }
                .getOrElse { emptyList() }
            results.addAll(udpRecords)
        }

        // 2. DoH fallback via dns.google when UDP fails or returns empty
        if (results.isEmpty() && useDohFallback) {
            val dohRecords = runCatching { queryDnsOverHttps(cleanDomain, recordType) }
                .getOrElse { emptyList() }
            results.addAll(dohRecords)
        }

        // 3. System resolver fallback for A / PTR
        if (results.isEmpty() && (recordType == "A" || recordType == "PTR")) {
            runCatching {
                if (recordType == "PTR" && CidrCalculator.isValidIpv4(cleanDomain)) {
                    val host = InetAddress.getByName(cleanDomain).canonicalHostName
                    results.add(DnsRecordItem("PTR", cleanDomain, 0, host, "System Resolver"))
                } else {
                    InetAddress.getAllByName(cleanDomain).forEach { addr ->
                        results.add(DnsRecordItem("A", cleanDomain, 0, addr.hostAddress ?: "", "System Resolver"))
                    }
                }
            }
        }
        results
    }

    private fun queryDnsUdp(domain: String, recordType: String, dnsServer: String): List<DnsRecordItem> {
        val qName = if (recordType == "PTR" && CidrCalculator.isValidIpv4(domain)) {
            domain.split(".").reversed().joinToString(".") + ".in-addr.arpa"
        } else domain

        val qType = when (recordType) {
            "A" -> 1
            "NS" -> 2
            "CNAME" -> 5
            "PTR" -> 12
            "MX" -> 15
            "TXT" -> 16
            "AAAA" -> 28
            else -> 1
        }

        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeShort(0x1337) // Transaction ID
        dos.writeShort(0x0100) // Standard query, recursion desired
        dos.writeShort(1) // QDCOUNT
        dos.writeShort(0) // ANCOUNT
        dos.writeShort(0) // NSCOUNT
        dos.writeShort(0) // ARCOUNT
        qName.split(".").filter { it.isNotEmpty() }.forEach { label ->
            val bytes = label.toByteArray(Charsets.UTF_8)
            dos.writeByte(bytes.size)
            dos.write(bytes)
        }
        dos.writeByte(0)
        dos.writeShort(qType)
        dos.writeShort(1) // IN class
        val queryBytes = baos.toByteArray()

        val respBytes = ByteArray(1024)
        DatagramSocket().use { socket ->
            socket.soTimeout = 3000
            val addr = InetAddress.getByName(dnsServer)
            socket.send(DatagramPacket(queryBytes, queryBytes.size, addr, 53))
            val packet = DatagramPacket(respBytes, respBytes.size)
            socket.receive(packet)
            return parseDnsResponse(respBytes, packet.length, recordType, "UDP://$dnsServer:53")
        }
    }

    private fun parseDnsResponse(buf: ByteArray, len: Int, expectedType: String, source: String): List<DnsRecordItem> {
        if (len < 12) return emptyList()
        val qdCount = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
        val anCount = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
        var offset = 12
        repeat(qdCount) {
            offset = skipDnsName(buf, offset) + 4
        }
        val items = mutableListOf<DnsRecordItem>()
        repeat(anCount) {
            if (offset >= len) return@repeat
            val (name, nextOff) = readDnsName(buf, offset)
            offset = nextOff
            if (offset + 10 > len) return@repeat
            val type = ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
            val ttl = ((buf[offset + 4].toInt() and 0xFF) shl 24) or
                ((buf[offset + 5].toInt() and 0xFF) shl 16) or
                ((buf[offset + 6].toInt() and 0xFF) shl 8) or
                (buf[offset + 7].toInt() and 0xFF)
            val rdLength = ((buf[offset + 8].toInt() and 0xFF) shl 8) or (buf[offset + 9].toInt() and 0xFF)
            offset += 10
            if (offset + rdLength > len) return@repeat
            val data = when (type) {
                1 -> if (rdLength == 4) "${buf[offset].toInt() and 0xFF}.${buf[offset + 1].toInt() and 0xFF}.${buf[offset + 2].toInt() and 0xFF}.${buf[offset + 3].toInt() and 0xFF}" else "binary"
                28 -> if (rdLength == 16) InetAddress.getByAddress(buf.copyOfRange(offset, offset + 16)).hostAddress ?: "" else "binary"
                2, 5, 12 -> readDnsName(buf, offset).first
                15 -> {
                    val pref = ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
                    "$pref ${readDnsName(buf, offset + 2).first}"
                }
                16 -> {
                    val txtLen = buf[offset].toInt() and 0xFF
                    String(buf, offset + 1, txtLen.coerceAtMost(rdLength - 1), Charsets.UTF_8)
                }
                else -> "TYPE-$type ($rdLength bytes)"
            }
            val typeLabel = when (type) {
                1 -> "A"; 2 -> "NS"; 5 -> "CNAME"; 12 -> "PTR"; 15 -> "MX"; 16 -> "TXT"; 28 -> "AAAA"; else -> expectedType
            }
            items.add(DnsRecordItem(typeLabel, name, ttl, data, source))
            offset += rdLength
        }
        return items
    }

    private fun skipDnsName(buf: ByteArray, start: Int): Int {
        var idx = start
        while (idx < buf.size) {
            val l = buf[idx].toInt() and 0xFF
            if (l == 0) return idx + 1
            if ((l and 0xC0) == 0xC0) return idx + 2
            idx += l + 1
        }
        return idx
    }

    private fun readDnsName(buf: ByteArray, start: Int): Pair<String, Int> {
        val sb = StringBuilder()
        var idx = start
        var jumped = false
        var endAfterJump = start
        var safety = 0
        while (idx < buf.size && safety++ < 64) {
            val l = buf[idx].toInt() and 0xFF
            if (l == 0) {
                if (!jumped) endAfterJump = idx + 1
                break
            }
            if ((l and 0xC0) == 0xC0) {
                if (!jumped) endAfterJump = idx + 2
                val ptr = ((l and 0x3F) shl 8) or (buf[idx + 1].toInt() and 0xFF)
                idx = ptr
                jumped = true
            } else {
                if (sb.isNotEmpty()) sb.append('.')
                val end = (idx + 1 + l).coerceAtMost(buf.size)
                sb.append(String(buf, idx + 1, end - (idx + 1), Charsets.UTF_8))
                idx += 1 + l
                if (!jumped) endAfterJump = idx
            }
        }
        return Pair(sb.toString(), endAfterJump)
    }

    private fun queryDnsOverHttps(domain: String, recordType: String): List<DnsRecordItem> {
        val qName = if (recordType == "PTR" && CidrCalculator.isValidIpv4(domain)) {
            domain.split(".").reversed().joinToString(".") + ".in-addr.arpa"
        } else domain
        val req = Request.Builder()
            .url("https://dns.google/resolve?name=$qName&type=$recordType")
            .header("Accept", "application/dns-json")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val json = JSONObject(resp.body?.string() ?: return emptyList())
            val arr = json.optJSONArray("Answer") ?: return emptyList()
            val out = mutableListOf<DnsRecordItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                out.add(
                    DnsRecordItem(
                        type = recordType,
                        name = obj.optString("name", qName),
                        ttl = obj.optInt("TTL", 0),
                        data = obj.optString("data", ""),
                        source = "DoH (dns.google)"
                    )
                )
            }
            return out
        }
    }

    suspend fun runSpeedTest(
        downloadUrl: String = "https://speed.cloudflare.com/__down?bytes=5000000",
        uploadUrl: String = "https://speed.cloudflare.com/__up",
        testUpload: Boolean = true
    ): SpeedTestReport = withContext(Dispatchers.IO) {
        val totalStart = System.nanoTime()
        val reqStart = System.nanoTime()
        val dlReq = Request.Builder().url(downloadUrl.trim()).build()
        var latencyMs = 0L
        var bytesReadTotal = 0L
        var dlMbps = 0.0

        httpClient.newCall(dlReq).execute().use { resp ->
            latencyMs = (System.nanoTime() - reqStart) / 1_000_000L
            if (!resp.isSuccessful) {
                throw IllegalStateException("Download endpoint returned HTTP ${resp.code}")
            }
            val body = resp.body ?: throw IllegalStateException("Empty response body")
            val dlStreamStart = System.nanoTime()
            val buffer = ByteArray(16 * 1024)
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    bytesReadTotal += read
                }
            }
            val dlSec = ((System.nanoTime() - dlStreamStart) / 1_000_000_000.0).coerceAtLeast(0.001)
            dlMbps = (bytesReadTotal * 8.0) / (dlSec * 1_000_000.0)
        }

        var ulMbps: Double? = null
        var ulNote = "Upload skipped"
        if (testUpload && uploadUrl.isNotBlank()) {
            val payloadSize = 1_000_000 // 1 MB
            val ulAttempt = runCatching {
                val ulBody = object : RequestBody() {
                    override fun contentType() = "application/octet-stream".toMediaType()
                    override fun contentLength() = payloadSize.toLong()
                    override fun writeTo(sink: BufferedSink) {
                        val chunk = ByteArray(16 * 1024)
                        var remaining = payloadSize
                        while (remaining > 0) {
                            val toWrite = remaining.coerceAtMost(chunk.size)
                            sink.write(chunk, 0, toWrite)
                            remaining -= toWrite
                        }
                    }
                }
                val ulReq = Request.Builder().url(uploadUrl.trim()).post(ulBody).build()
                val ulStart = System.nanoTime()
                httpClient.newCall(ulReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                }
                val ulSec = ((System.nanoTime() - ulStart) / 1_000_000_000.0).coerceAtLeast(0.001)
                (payloadSize * 8.0) / (ulSec * 1_000_000.0)
            }
            if (ulAttempt.isSuccess) {
                ulMbps = ulAttempt.getOrNull()
                ulNote = "DL + UL measured via HTTP stream"
            } else {
                ulNote = "Download OK; upload failed (${ulAttempt.exceptionOrNull()?.message})"
            }
        }

        val totalMs = (System.nanoTime() - totalStart) / 1_000_000L
        SpeedTestReport(
            endpoint = downloadUrl.trim(),
            latencyMs = latencyMs,
            downloadMbps = (dlMbps * 100.0).roundToInt() / 100.0,
            uploadMbps = ulMbps?.let { (it * 100.0).roundToInt() / 100.0 },
            bytesDownloaded = bytesReadTotal,
            durationMs = totalMs,
            notes = ulNote
        )
    }

    fun readArpTable(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        runCatching {
            val file = java.io.File("/proc/net/arp")
            if (file.canRead()) {
                file.readLines().drop(1).forEach { line ->
                    val cols = line.trim().split(Regex("\\s+"))
                    if (cols.size >= 4 && cols[3] != "00:00:00:00:00:00") {
                        map[cols[0]] = cols[3].uppercase()
                    }
                }
            }
        }
        return map
    }

    fun knownPortName(port: Int): String = when (port) {
        21 -> "FTP"
        22 -> "SSH"
        23 -> "Telnet"
        25 -> "SMTP"
        53 -> "DNS"
        67, 68 -> "DHCP"
        80 -> "HTTP"
        110 -> "POP3"
        123 -> "NTP"
        143 -> "IMAP"
        161 -> "SNMP"
        443 -> "HTTPS"
        445 -> "SMB"
        515 -> "LPR/LPD Printer"
        554 -> "RTSP CCTV"
        631 -> "IPP Printer"
        1883 -> "MQTT"
        3306 -> "MySQL"
        3389 -> "RDP"
        5432 -> "PostgreSQL"
        5900 -> "VNC"
        5985 -> "WinRM"
        8000 -> "Hikvision SDK/HTTP"
        8080 -> "HTTP-Alt"
        8291 -> "MikroTik Winbox"
        8443 -> "HTTPS-Alt"
        8728 -> "MikroTik RouterOS API"
        8729 -> "MikroTik API-SSL"
        9100 -> "RAW JetDirect Printer"
        37777 -> "Dahua DVR/NVR"
        else -> "TCP/$port"
    }
}
