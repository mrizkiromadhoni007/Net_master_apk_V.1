package com.example.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID

data class ServiceProbeItem(
    val label: String,
    val port: Int,
    val reachable: Boolean,
    val latencyMs: Long,
    val banner: String = ""
)

data class RtspProbeResult(
    val host: String,
    val port: Int,
    val reachable: Boolean,
    val statusLine: String,
    val supportedMethods: String,
    val serverHeader: String,
    val rawHeaders: List<String>
)

data class PrinterProbeResult(
    val protocol: String,
    val host: String,
    val port: Int,
    val reachable: Boolean,
    val summary: String,
    val rawDetails: String
)

data class WifiSnapshot(
    val isWifiConnected: Boolean,
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int?,
    val linkSpeedMbps: Int?,
    val frequencyMhz: Int?,
    val bandLabel: String,
    val channel: Int?,
    val localIpv4: String,
    val gatewayIpv4: String,
    val dnsServers: List<String>,
    val permissionGranted: Boolean,
    val nearbyNetworks: List<NearbyApInfo>
)

data class NearbyApInfo(
    val ssid: String,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    val channel: Int,
    val security: String
)

class SupportProbesEngine {

    private val ouiMap = mapOf(
        "D4:CA:6D" to "MikroTik", "4C:5E:0C" to "MikroTik", "E4:8D:8C" to "MikroTik",
        "CC:2D:E0" to "MikroTik", "B8:69:F4" to "MikroTik", "DC:2C:6E" to "MikroTik",
        "00:1E:58" to "TP-Link", "50:C7:BF" to "TP-Link", "98:DA:C4" to "TP-Link",
        "EC:08:6B" to "TP-Link", "C0:25:E9" to "TP-Link",
        "78:44:76" to "Huawei", "00:E0:FC" to "Huawei", "48:46:FB" to "Huawei",
        "C8:51:95" to "ZTE", "F4:6D:04" to "ASUS", "2C:FD:A1" to "ASUS",
        "18:E8:29" to "Ubiquiti", "74:83:C2" to "Ubiquiti", "FC:EC:DA" to "Ubiquiti",
        "C0:56:E3" to "Hikvision", "44:19:B6" to "Hikvision", "BC:AD:28" to "Hikvision",
        "3C:EF:8C" to "Dahua", "A0:BD:1D" to "Dahua", "90:02:A9" to "Dahua",
        "00:1B:63" to "Apple", "3C:D9:2B" to "HP", "00:21:5A" to "HP",
        "00:26:AB" to "Epson", "00:1E:8F" to "Canon", "18:03:73" to "Dell"
    )

    fun resolveOuiVendor(mac: String): String {
        val clean = mac.trim().uppercase().replace("-", ":")
        if (clean.length < 8) return "Unknown OUI"
        return ouiMap[clean.substring(0, 8)] ?: "Vendor OUI (${clean.substring(0, 8)})"
    }

    suspend fun probeComputerServices(host: String, timeoutMs: Int = 700): List<ServiceProbeItem> =
        withContext(Dispatchers.IO) {
            require(CidrCalculator.isValidHost(host)) { "Invalid host or IP" }
            val targets = listOf(
                "SSH" to 22,
                "HTTP" to 80,
                "SMB / File Share" to 445,
                "RDP (Windows)" to 3389,
                "VNC" to 5900,
                "WinRM" to 5985
            )
            targets.map { (label, port) ->
                val start = System.nanoTime()
                var banner = ""
                val ok = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(host.trim(), port), timeoutMs)
                        if (port == 22) {
                            s.soTimeout = 400
                            banner = BufferedReader(InputStreamReader(s.getInputStream())).readLine() ?: ""
                        }
                    }
                    true
                }.getOrDefault(false)
                val ms = (System.nanoTime() - start) / 1_000_000L
                ServiceProbeItem(label, port, ok, ms, banner)
            }
        }

    suspend fun sendWakeOnLan(macAddress: String, broadcastIp: String = "255.255.255.255", port: Int = 9): String =
        withContext(Dispatchers.IO) {
            require(CidrCalculator.isValidMac(macAddress)) { "Invalid MAC format (use AA:BB:CC:DD:EE:FF)" }
            require(CidrCalculator.isValidIpv4(broadcastIp)) { "Invalid broadcast IPv4 address" }
            val macBytes = macAddress.trim().split(":", "-").map { it.toInt(16).toByte() }.toByteArray()
            val packetBytes = ByteArray(6 + 16 * macBytes.size)
            for (i in 0 until 6) packetBytes[i] = 0xFF.toByte()
            for (i in 0 until 16) {
                System.arraycopy(macBytes, 0, packetBytes, 6 + i * macBytes.size, macBytes.size)
            }
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val addr = InetAddress.getByName(broadcastIp)
                socket.send(DatagramPacket(packetBytes, packetBytes.size, addr, port))
            }
            "Magic Packet (102 bytes) sent to $macAddress via $broadcastIp:$port"
        }

    suspend fun probeRtspCamera(
        host: String,
        port: Int = 554,
        streamPath: String = "/Streaming/Channels/101",
        timeoutMs: Int = 2500
    ): RtspProbeResult = withContext(Dispatchers.IO) {
        require(CidrCalculator.isValidHost(host)) { "Invalid NVR/Camera host" }
        require(port in 1..65535) { "Invalid RTSP port" }
        val cleanPath = if (streamPath.startsWith("/")) streamPath else "/$streamPath"
        val rtspUri = "rtsp://${host.trim()}:$port$cleanPath"

        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
                socket.soTimeout = timeoutMs
                val req = "OPTIONS $rtspUri RTSP/1.0\r\nCSeq: 1\r\nUser-Agent: ITNetToolkit/1.0\r\n\r\n"
                socket.getOutputStream().write(req.toByteArray(Charsets.US_ASCII))
                socket.getOutputStream().flush()

                val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
                val headers = mutableListOf<String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    headers.add(line)
                    if (headers.size > 24) break
                }
                val status = headers.firstOrNull() ?: "Connected (No RTSP banner)"
                val methods = headers.firstOrNull { it.startsWith("Public:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim() ?: "Not advertised"
                val server = headers.firstOrNull { it.startsWith("Server:", ignoreCase = true) }
                    ?.substringAfter(":")?.trim() ?: "Unknown RTSP Server"
                RtspProbeResult(host.trim(), port, true, status, methods, server, headers)
            }
        }.getOrElse { err ->
            RtspProbeResult(
                host = host.trim(),
                port = port,
                reachable = false,
                statusLine = "Connection failed: ${err.message}",
                supportedMethods = "-",
                serverHeader = "-",
                rawHeaders = emptyList()
            )
        }
    }

    suspend fun discoverOnvifDevices(timeoutMs: Int = 1800): List<String> = withContext(Dispatchers.IO) {
        val messageId = UUID.randomUUID().toString()
        val probeXml = """<?xml version="1.0" encoding="UTF-8"?>
<e:Envelope xmlns:e="http://www.w3.org/2003/05/soap-envelope"
 xmlns:w="http://schemas.xmlsoap.org/ws/2004/08/addressing"
 xmlns:d="http://schemas.xmlsoap.org/ws/2005/04/discovery"
 xmlns:dn="http://www.onvif.org/ver10/network/wsdl">
 <e:Header>
  <w:MessageID>uuid:$messageId</w:MessageID>
  <w:To e:mustUnderstand="true">urn:schemas-xmlsoap-org:ws:2005:04:discovery</w:To>
  <w:Action a:mustUnderstand="true" xmlns:a="http://schemas.xmlsoap.org/ws/2004/08/addressing">http://schemas.xmlsoap.org/ws/2005/04/discovery/Probe</w:Action>
 </e:Header>
 <e:Body><d:Probe><d:Types>dn:NetworkVideoTransmitter</d:Types></d:Probe></e:Body>
</e:Envelope>""".trimIndent()

        val found = mutableListOf<String>()
        runCatching {
            DatagramSocket().use { sock ->
                sock.soTimeout = timeoutMs
                sock.broadcast = true
                val bytes = probeXml.toByteArray(Charsets.UTF_8)
                val target = InetAddress.getByName("239.255.255.250")
                sock.send(DatagramPacket(bytes, bytes.size, target, 3702))
                val buf = ByteArray(8192)
                val endTime = System.currentTimeMillis() + timeoutMs
                while (System.currentTimeMillis() < endTime) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(pkt)
                        val body = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                        val xaddr = Regex("<[^>]*XAddrs>([^<]+)</[^>]*XAddrs>").find(body)?.groupValues?.getOrNull(1)
                        val ip = pkt.address.hostAddress ?: "unknown"
                        found.add("$ip -> ${xaddr ?: "ONVIF ProbeMatch received"}")
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        }
        found.distinct()
    }

    suspend fun probePrinterRaw9100(host: String, sendTestPage: Boolean = false): PrinterProbeResult =
        withContext(Dispatchers.IO) {
            require(CidrCalculator.isValidHost(host)) { "Invalid printer host/IP" }
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host.trim(), 9100), 2500)
                    socket.soTimeout = 1500
                    val out = socket.getOutputStream()
                    if (sendTestPage) {
                        val page = "\r\n=== IT NET TOOLKIT TEST PAGE ===\r\nPrinter IP: $host\r\nProtocol: RAW JetDirect TCP/9100\r\nStatus: OK\r\n\u000C"
                        out.write(page.toByteArray(Charsets.US_ASCII))
                        out.flush()
                        PrinterProbeResult(
                            protocol = "RAW (TCP/9100)",
                            host = host.trim(),
                            port = 9100,
                            reachable = true,
                            summary = "RAW TCP/9100 test print payload transmitted.",
                            rawDetails = page.trim()
                        )
                    } else {
                        val pjlQuery = "\u001B%-12345X@PJL INFO ID\r\n@PJL INFO STATUS\r\n\u001B%-12345X\r\n"
                        out.write(pjlQuery.toByteArray(Charsets.US_ASCII))
                        out.flush()
                        val buf = ByteArray(1024)
                        val read = runCatching { socket.getInputStream().read(buf) }.getOrDefault(-1)
                        val response = if (read > 0) String(buf, 0, read, Charsets.US_ASCII).trim()
                        else "Port 9100 open (Printer did not echo PJL INFO; standard for basic thermal/ESC-POS printers)"
                        PrinterProbeResult("RAW (TCP/9100)", host.trim(), 9100, true, "RAW 9100 Port Open", response)
                    }
                }
            }.getOrElse { err ->
                PrinterProbeResult("RAW (TCP/9100)", host.trim(), 9100, false, "RAW 9100 Unreachable", err.message ?: "Connection failed")
            }
        }

    suspend fun probePrinterIpp631(host: String): PrinterProbeResult = withContext(Dispatchers.IO) {
        require(CidrCalculator.isValidHost(host)) { "Invalid printer host/IP" }
        runCatching {
            val ippPayload = buildIppGetPrinterAttributes("ipp://${host.trim()}:631/ipp/print")
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host.trim(), 631), 2500)
                socket.soTimeout = 2500
                val httpReq = buildString {
                    append("POST /ipp/print HTTP/1.1\r\n")
                    append("Host: ${host.trim()}:631\r\n")
                    append("Content-Type: application/ipp\r\n")
                    append("Content-Length: ${ippPayload.size}\r\n")
                    append("Connection: close\r\n\r\n")
                }.toByteArray(Charsets.US_ASCII)
                socket.getOutputStream().write(httpReq)
                socket.getOutputStream().write(ippPayload)
                socket.getOutputStream().flush()
                val raw = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
                val firstLine = raw.lineSequence().firstOrNull().orEmpty()
                PrinterProbeResult(
                    protocol = "IPP (TCP/631)",
                    host = host.trim(),
                    port = 631,
                    reachable = true,
                    summary = "IPP/631 responded: $firstLine",
                    rawDetails = raw.take(800)
                )
            }
        }.getOrElse { err ->
            PrinterProbeResult("IPP (TCP/631)", host.trim(), 631, false, "IPP 631 Unreachable", err.message ?: "Connection failed")
        }
    }

    suspend fun probePrinterLpr515(host: String, queue: String = "lp"): PrinterProbeResult =
        withContext(Dispatchers.IO) {
            require(CidrCalculator.isValidHost(host)) { "Invalid printer host/IP" }
            runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host.trim(), 515), 2500)
                    socket.soTimeout = 2000
                    // RFC 1179 Send queue state (short) = 0x03 <queue>\n
                    val cmd = byteArrayOf(0x03) + "${queue.trim().ifBlank { "lp" }}\n".toByteArray(Charsets.US_ASCII)
                    socket.getOutputStream().write(cmd)
                    socket.getOutputStream().flush()
                    val buf = ByteArray(1024)
                    val read = runCatching { socket.getInputStream().read(buf) }.getOrDefault(-1)
                    val reply = if (read > 0) String(buf, 0, read, Charsets.US_ASCII).trim()
                    else "LPR port 515 accepted connection (no queue text returned)"
                    PrinterProbeResult("LPR (TCP/515)", host.trim(), 515, true, "LPR/515 Ready (queue=$queue)", reply)
                }
            }.getOrElse { err ->
                PrinterProbeResult("LPR (TCP/515)", host.trim(), 515, false, "LPR 515 Unreachable", err.message ?: "Connection failed")
            }
        }

    private fun buildIppGetPrinterAttributes(printerUri: String): ByteArray {
        val baos = ByteArrayOutputStream()
        baos.write(byteArrayOf(0x01, 0x01)) // IPP 1.1
        baos.write(byteArrayOf(0x00, 0x0B)) // Get-Printer-Attributes
        baos.write(byteArrayOf(0x00, 0x00, 0x00, 0x01)) // request-id = 1
        baos.write(0x01) // operation-attributes-tag
        writeIppAttr(baos, 0x47, "attributes-charset", "utf-8")
        writeIppAttr(baos, 0x48, "attributes-natural-language", "en")
        writeIppAttr(baos, 0x45, "printer-uri", printerUri)
        baos.write(0x03) // end-of-attributes-tag
        return baos.toByteArray()
    }

    private fun writeIppAttr(baos: ByteArrayOutputStream, tag: Int, name: String, value: String) {
        val nameB = name.toByteArray(Charsets.UTF_8)
        val valB = value.toByteArray(Charsets.UTF_8)
        baos.write(tag)
        baos.write((nameB.size shr 8) and 0xFF)
        baos.write(nameB.size and 0xFF)
        baos.write(nameB)
        baos.write((valB.size shr 8) and 0xFF)
        baos.write(valB.size and 0xFF)
        baos.write(valB)
    }

    @Suppress("DEPRECATION")
    fun readWifiDiagnostics(context: Context, locationPermissionGranted: Boolean): WifiSnapshot {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val linkProps = activeNetwork?.let { cm.getLinkProperties(it) }
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        val localIp = linkProps?.linkAddresses
            ?.firstOrNull { it.address is Inet4Address }
            ?.address?.hostAddress
            ?: CidrCalculator.resolveLocalIpv4Info()
            ?: "Unavailable"

        val gateway = linkProps?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
            ?.gateway?.hostAddress
            ?: intIpToString(wm.dhcpInfo?.gateway ?: 0)

        val dnsList = linkProps?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val info = runCatching { wm.connectionInfo }.getOrNull()
        val freq = info?.frequency?.takeIf { it > 0 }
        val channel = freq?.let { frequencyToChannel(it) }
        val band = when {
            freq == null -> "Unknown"
            freq in 2400..2500 -> "2.4 GHz"
            freq in 5000..5900 -> "5 GHz"
            freq > 5900 -> "6 GHz"
            else -> "$freq MHz"
        }

        val nearby = if (locationPermissionGranted) {
            runCatching {
                wm.scanResults.orEmpty().sortedByDescending { it.level }.take(25).map { sr ->
                    NearbyApInfo(
                        ssid = sr.SSID.ifBlank { "<Hidden SSID>" },
                        bssid = sr.BSSID.orEmpty(),
                        rssiDbm = sr.level,
                        frequencyMhz = sr.frequency,
                        channel = frequencyToChannel(sr.frequency),
                        security = sr.capabilities.orEmpty()
                    )
                }
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        val rawSsid = info?.ssid?.trim('"') ?: "<Unavailable>"
        val displaySsid = if (!locationPermissionGranted && rawSsid == "<unknown ssid>") {
            "<Location Permission Required>"
        } else rawSsid

        return WifiSnapshot(
            isWifiConnected = isWifi,
            ssid = displaySsid,
            bssid = info?.bssid ?: "02:00:00:00:00:00",
            rssiDbm = info?.rssi?.takeIf { it > -127 },
            linkSpeedMbps = info?.linkSpeed?.takeIf { it > 0 },
            frequencyMhz = freq,
            bandLabel = band,
            channel = channel,
            localIpv4 = localIp,
            gatewayIpv4 = gateway,
            dnsServers = dnsList,
            permissionGranted = locationPermissionGranted,
            nearbyNetworks = nearby
        )
    }

    private fun frequencyToChannel(freqMhz: Int): Int = when {
        freqMhz == 2484 -> 14
        freqMhz in 2412..2472 -> (freqMhz - 2407) / 5
        freqMhz in 5180..5885 -> (freqMhz - 5000) / 5
        freqMhz in 5955..7115 -> (freqMhz - 5950) / 5
        else -> 0
    }

    private fun intIpToString(ip: Int): String {
        if (ip == 0) return "Unavailable"
        return "${ip and 0xFF}.${(ip shr 8) and 0xFF}.${(ip shr 16) and 0xFF}.${(ip shr 24) and 0xFF}"
    }
}
