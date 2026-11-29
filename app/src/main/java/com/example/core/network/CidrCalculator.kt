package com.example.core.network

import java.net.Inet4Address
import java.net.InetAddress

data class CidrInfo(
    val cidrNotation: String,
    val inputIp: String,
    val prefixLength: Int,
    val networkAddress: String,
    val broadcastAddress: String,
    val netmask: String,
    val wildcardMask: String,
    val firstUsableHost: String,
    val lastUsableHost: String,
    val totalAddresses: Long,
    val usableHosts: Long,
    val ipClass: String,
    val addressScope: String,
    val binaryIp: String,
    val binaryNetmask: String
)

object CidrCalculator {

    private val IPV4_REGEX = Regex(
        "^((25[0-5]|2[0-4]\\d|1\\d{2}|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d{2}|[1-9]?\\d)$"
    )
    private val MAC_REGEX = Regex("^([0-9A-Fa-f]{2}[:-]){5}([0-9A-Fa-f]{2})$")
    private val HOSTNAME_REGEX = Regex("^[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?(\\.[a-zA-Z0-9]([a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)*$")

    fun isValidIpv4(ip: String): Boolean = IPV4_REGEX.matches(ip.trim())

    fun isValidMac(mac: String): Boolean = MAC_REGEX.matches(mac.trim())

    fun isValidHost(target: String): Boolean {
        val t = target.trim()
        return t.isNotEmpty() && (isValidIpv4(t) || HOSTNAME_REGEX.matches(t))
    }

    fun ipToLong(ip: String): Long {
        require(isValidIpv4(ip)) { "Invalid IPv4 address: $ip" }
        val parts = ip.trim().split(".").map { it.toLong() }
        return (parts[0] shl 24) or (parts[1] shl 16) or (parts[2] shl 8) or parts[3]
    }

    fun longToIp(value: Long): String {
        val v = value and 0xFFFFFFFFL
        return "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"
    }

    fun toBinaryDotted(value: Long): String {
        val v = value and 0xFFFFFFFFL
        return (3 downTo 0).joinToString(".") { oct ->
            val b = (v ushr (oct * 8)) and 0xFF
            b.toString(2).padStart(8, '0')
        }
    }

    fun calculate(cidrInput: String): CidrInfo {
        val trimmed = cidrInput.trim()
        val parts = trimmed.split("/")
        require(parts.size == 2) { "Use CIDR format like 192.168.1.0/24" }
        val ipStr = parts[0].trim()
        require(isValidIpv4(ipStr)) { "Invalid IPv4 address: $ipStr" }
        val prefix = parts[1].trim().toIntOrNull()
            ?: throw IllegalArgumentException("Invalid prefix length: ${parts[1]}")
        require(prefix in 1..32) { "CIDR prefix must be between /1 and /32" }

        val ipLong = ipToLong(ipStr)
        val maskLong = if (prefix == 32) 0xFFFFFFFFL else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val wildcardLong = maskLong xor 0xFFFFFFFFL
        val networkLong = ipLong and maskLong
        val broadcastLong = networkLong or wildcardLong

        val totalAddresses = 1L shl (32 - prefix)
        val usableHosts = when (prefix) {
            32 -> 1L
            31 -> 2L // RFC 3021 point-to-point
            else -> (totalAddresses - 2L).coerceAtLeast(0L)
        }
        val firstUsable = when (prefix) {
            32, 31 -> networkLong
            else -> networkLong + 1L
        }
        val lastUsable = when (prefix) {
            32, 31 -> broadcastLong
            else -> broadcastLong - 1L
        }

        val firstOctet = (ipLong ushr 24) and 0xFF
        val ipClass = when {
            firstOctet < 128 -> "Class A"
            firstOctet < 192 -> "Class B"
            firstOctet < 224 -> "Class C"
            firstOctet < 240 -> "Class D (Multicast)"
            else -> "Class E (Experimental)"
        }

        val scope = classifyScope(ipLong)

        return CidrInfo(
            cidrNotation = "${longToIp(networkLong)}/$prefix",
            inputIp = ipStr,
            prefixLength = prefix,
            networkAddress = longToIp(networkLong),
            broadcastAddress = longToIp(broadcastLong),
            netmask = longToIp(maskLong),
            wildcardMask = longToIp(wildcardLong),
            firstUsableHost = longToIp(firstUsable),
            lastUsableHost = longToIp(lastUsable),
            totalAddresses = totalAddresses,
            usableHosts = usableHosts,
            ipClass = ipClass,
            addressScope = scope,
            binaryIp = toBinaryDotted(ipLong),
            binaryNetmask = toBinaryDotted(maskLong)
        )
    }

    fun enumerateSubnetHosts(cidrInput: String, maxHosts: Int = 65534): List<String> {
        val info = calculate(cidrInput)
        require(info.prefixLength in 16..32) {
            "Subnet enumeration restricted to /16 through /32 (received /${info.prefixLength})"
        }
        val start = ipToLong(info.firstUsableHost)
        val end = ipToLong(info.lastUsableHost)
        val count = ((end - start) + 1L).coerceAtMost(maxHosts.toLong()).toInt()
        return List(count) { idx -> longToIp(start + idx) }
    }

    fun splitSubnet(cidrInput: String, targetPrefix: Int): List<CidrInfo> {
        val base = calculate(cidrInput)
        require(targetPrefix in (base.prefixLength + 1)..32) {
            "Target prefix /$targetPrefix must be larger than /${base.prefixLength} and <= /32"
        }
        val diff = targetPrefix - base.prefixLength
        require(diff <= 8) { "Maximum split factor is 256 child subnets at once." }
        val count = 1 shl diff
        val step = 1L shl (32 - targetPrefix)
        val baseNet = ipToLong(base.networkAddress)
        return List(count) { idx ->
            calculate("${longToIp(baseNet + idx * step)}/$targetPrefix")
        }
    }

    private fun classifyScope(ip: Long): String {
        val o1 = (ip ushr 24) and 0xFF
        val o2 = (ip ushr 16) and 0xFF
        return when {
            o1 == 10L -> "Private (RFC 1918 - 10.0.0.0/8)"
            o1 == 172L && o2 in 16L..31L -> "Private (RFC 1918 - 172.16.0.0/12)"
            o1 == 192L && o2 == 168L -> "Private (RFC 1918 - 192.168.0.0/16)"
            o1 == 100L && o2 in 64L..127L -> "CGNAT / Shared (RFC 6598 - 100.64.0.0/10)"
            o1 == 127L -> "Loopback (127.0.0.0/8)"
            o1 == 169L && o2 == 254L -> "Link-Local APIPA (169.254.0.0/16)"
            o1 in 224L..239L -> "Multicast (224.0.0.0/4)"
            else -> "Public Routable IPv4"
        }
    }

    fun resolveLocalIpv4Info(): String? {
        return runCatching {
            java.net.NetworkInterface.getNetworkInterfaces()?.toList()
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()
    }
}
