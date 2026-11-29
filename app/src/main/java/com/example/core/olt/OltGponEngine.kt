package com.example.core.olt

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket

enum class OltVendor(val displayName: String, val defaultPort: Int, val protocol: String) {
    ZTE("ZTE ZXA10 (C300 / C320)", 23, "Telnet CLI"),
    HUAWEI("Huawei SmartAX (MA5608T / MA5800)", 23, "Telnet CLI"),
    FIBERHOME("FiberHome (AN5516 / AN6000)", 23, "Telnet CLI"),
    GENERIC("Generic GPON / EPON OLT", 23, "Telnet CLI")
}

data class ParsedOnuTelemetry(
    val ponInterface: String,
    val onuIndex: Int,
    val serialNumber: String,
    val status: String, // ONLINE, OFFLINE, LOS
    val rxPowerDbm: Double?,
    val txPowerDbm: Double?
)

data class OltSessionResult(
    val connected: Boolean,
    val vendor: OltVendor,
    val rawTranscript: String,
    val parsedOnus: List<ParsedOnuTelemetry>,
    val errorMessage: String? = null
)

object OltGponEngine {

    fun buildQueryCommands(vendor: OltVendor, ponInterface: String): List<String> {
        val cleanPon = ponInterface.trim().ifBlank { "1/1/1" }
        return when (vendor) {
            OltVendor.ZTE -> listOf(
                "terminal length 0",
                "show gpon onu state gpon-olt_$cleanPon",
                "show pon power onu-rx gpon-olt_$cleanPon"
            )
            OltVendor.HUAWEI -> listOf(
                "enable",
                "scroll",
                "display ont info 0 ${cleanPon.replace("/", " ")} all",
                "display ont optical-info ${cleanPon.replace("/", " ")} all"
            )
            OltVendor.FIBERHOME -> listOf(
                "enable",
                "cd service",
                "show onu auth-info $cleanPon",
                "show optic_module"
            )
            OltVendor.GENERIC -> listOf(
                "show onu status",
                "show gpon onu optical-power"
            )
        }
    }

    fun buildRegistrationCommands(
        vendor: OltVendor,
        ponInterface: String,
        onuIndex: Int,
        serialNumber: String,
        vlanId: Int,
        customerName: String
    ): List<String> {
        val cleanPon = ponInterface.trim().ifBlank { "1/1/1" }
        val cleanSn = serialNumber.trim().uppercase()
        val safeDesc = customerName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(32)
        return when (vendor) {
            OltVendor.ZTE -> listOf(
                "configure terminal",
                "interface gpon-olt_$cleanPon",
                "onu $onuIndex type ZTE-F609 sn $cleanSn",
                "exit",
                "interface gpon-onu_$cleanPon:$onuIndex",
                "name $safeDesc",
                "service-port 1 vport 1 user-vlan $vlanId vlan $vlanId",
                "exit"
            )
            OltVendor.HUAWEI -> listOf(
                "enable",
                "config",
                "interface gpon ${cleanPon.substringBeforeLast('/')}",
                "ont add ${cleanPon.substringAfterLast('/')} $onuIndex sn-auth $cleanSn omci desc \"$safeDesc\"",
                "quit",
                "service-port vlan $vlanId gpon $cleanPon ont $onuIndex gemport 1 multi-service user-vlan $vlanId"
            )
            OltVendor.FIBERHOME -> listOf(
                "enable",
                "cd onu",
                "set whitelist phy_addr address $cleanSn password null action add slotno 1 ponno 1 onuno $onuIndex",
                "cd service",
                "set onu_vlan slot 1 pon 1 onu $onuIndex mode tag vlan $vlanId"
            )
            OltVendor.GENERIC -> listOf(
                "configure",
                "onu register pon $cleanPon id $onuIndex sn $cleanSn vlan $vlanId desc $safeDesc"
            )
        }
    }

    suspend fun executeTelnetSession(
        vendor: OltVendor,
        host: String,
        port: Int = 23,
        username: String,
        password: String,
        commands: List<String>,
        timeoutMs: Int = 5000
    ): OltSessionResult = withContext(Dispatchers.IO) {
        require(host.isNotBlank()) { "OLT Host/IP cannot be blank" }
        require(port in 1..65535) { "Invalid OLT Telnet port" }
        require(username.isNotBlank()) { "OLT username required" }

        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host.trim(), port), timeoutMs)
                socket.soTimeout = 2000
                val input = socket.getInputStream()
                val out = socket.getOutputStream()
                val transcript = StringBuilder()

                // Read initial banner & handle Telnet IAC negotiation
                transcript.append(readAvailableTelnet(input, out, 1500))
                out.write("$username\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
                transcript.append(readAvailableTelnet(input, out, 1000))
                out.write("$password\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()
                transcript.append(readAvailableTelnet(input, out, 1500))

                commands.forEach { cmd ->
                    out.write("$cmd\r\n".toByteArray(Charsets.US_ASCII))
                    out.flush()
                    transcript.append("\n> $cmd\n")
                    transcript.append(readAvailableTelnet(input, out, 1200))
                }
                out.write("quit\r\n".toByteArray(Charsets.US_ASCII))
                out.flush()

                val rawText = transcript.toString()
                val parsed = parseOnuOutput(rawText, host.trim())
                OltSessionResult(
                    connected = true,
                    vendor = vendor,
                    rawTranscript = rawText,
                    parsedOnus = parsed
                )
            }
        }.getOrElse { err ->
            OltSessionResult(
                connected = false,
                vendor = vendor,
                rawTranscript = "",
                parsedOnus = emptyList(),
                errorMessage = "Telnet connection to ${host.trim()}:$port failed: ${err.message}"
            )
        }
    }

    private fun readAvailableTelnet(
        input: java.io.InputStream,
        out: java.io.OutputStream,
        waitMs: Long
    ): String {
        val baos = ByteArrayOutputStream()
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline) {
            while (input.available() > 0) {
                val b = input.read()
                if (b < 0) break
                if (b == 255) { // Telnet IAC
                    val cmd = input.read()
                    val opt = input.read()
                    if (cmd == 253 || cmd == 254) { // DO/DONT -> reply WONT
                        out.write(byteArrayOf(255.toByte(), 252.toByte(), opt.toByte()))
                    } else if (cmd == 251 || cmd == 252) { // WILL/WONT -> reply DONT
                        out.write(byteArrayOf(255.toByte(), 254.toByte(), opt.toByte()))
                    }
                    out.flush()
                } else {
                    baos.write(b)
                }
            }
            Thread.sleep(80)
        }
        return baos.toString(Charsets.UTF_8.name())
    }

    fun parseOnuOutput(rawOutput: String, defaultPon: String): List<ParsedOnuTelemetry> {
        val list = mutableListOf<ParsedOnuTelemetry>()
        val snRegex = Regex("(ZTEG[0-9A-F]{8}|HWTC[0-9A-F]{8}|FHTT[0-9A-F]{8}|ALCL[0-9A-F]{8}|[A-Z]{4}[0-9A-F]{8})")
        val dbmRegex = Regex("(-\\d{1,2}\\.\\d{1,2})\\s*(?:dBm)?", RegexOption.IGNORE_CASE)
        var idx = 1
        rawOutput.lineSequence().forEach { line ->
            val snMatch = snRegex.find(line.uppercase())
            if (snMatch != null) {
                val sn = snMatch.groupValues[1]
                val rxDbm = dbmRegex.find(line)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
                val status = when {
                    line.contains("LOS", ignoreCase = true) -> "LOS"
                    line.contains("offline", ignoreCase = true) || line.contains("down", ignoreCase = true) -> "OFFLINE"
                    line.contains("working", ignoreCase = true) || line.contains("online", ignoreCase = true) || line.contains("up", ignoreCase = true) -> "ONLINE"
                    else -> "UNKNOWN"
                }
                list.add(
                    ParsedOnuTelemetry(
                        ponInterface = defaultPon,
                        onuIndex = idx++,
                        serialNumber = sn,
                        status = status,
                        rxPowerDbm = rxDbm,
                        txPowerDbm = null
                    )
                )
            }
        }
        return list
    }

    fun classifyOpticalSignal(rxDbm: Double?): String = when {
        rxDbm == null -> "Unmeasured"
        rxDbm > -8.0 -> "Overload / Too High (> -8 dBm)"
        rxDbm >= -24.0 -> "Optimal (-8 to -24 dBm)"
        rxDbm >= -27.0 -> "Marginal (-24 to -27 dBm)"
        rxDbm >= -30.0 -> "Critical Attenuation (-27 to -30 dBm)"
        else -> "LOS Risk (< -30 dBm)"
    }
}
