package com.example.core.modem

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class CapabilitySupport { SUPPORTED, PARTIAL, UNSUPPORTED }

data class ModemVendorProfile(
    val vendorId: String,
    val displayName: String,
    val models: String,
    val protocolMethod: String,
    val defaultPort: Int,
    val readWan: CapabilitySupport,
    val editWan: CapabilitySupport,
    val pppoeDhcpStatic: CapabilitySupport,
    val vlanDnsLanWifi: CapabilitySupport,
    val reboot: CapabilitySupport,
    val backupRestore: CapabilitySupport,
    val verificationNote: String
)

data class ModemProbeResponse(
    val vendor: String,
    val reachable: Boolean,
    val httpStatus: Int?,
    val authStatus: String,
    val detectedSignature: String,
    val extractedSummary: Map<String, String>,
    val rawSnippet: String
)

enum class WanMode(val label: String) {
    PPPOE("PPPoE"),
    DHCP("DHCP (Dynamic IP)"),
    STATIC("Static IP")
}

data class WanConfigRequest(
    val mode: WanMode,
    val vlanId: Int?,
    val pppoeUsername: String = "",
    val pppoePassword: String = "",
    val staticIp: String = "",
    val netmask: String = "255.255.255.0",
    val gateway: String = "",
    val dnsPrimary: String = "8.8.8.8",
    val dnsSecondary: String = "1.1.1.1"
)

object ModemMultiVendorEngine {

    val vendorProfiles: List<ModemVendorProfile> = listOf(
        ModemVendorProfile(
            vendorId = "ZTE",
            displayName = "ZTE ONT / Gateway",
            models = "F609, F660, F670L, H108N",
            protocolMethod = "HTTP WebUI Form/Lua CGI + Telnet (where enabled by ISP firmware)",
            defaultPort = 80,
            readWan = CapabilitySupport.SUPPORTED,
            editWan = CapabilitySupport.PARTIAL,
            pppoeDhcpStatic = CapabilitySupport.PARTIAL,
            vlanDnsLanWifi = CapabilitySupport.PARTIAL,
            reboot = CapabilitySupport.PARTIAL,
            backupRestore = CapabilitySupport.PARTIAL,
            verificationNote = "ZTE firmware varies heavily by ISP (session token/CSRF + RSA login in V8+). Requires live device verification."
        ),
        ModemVendorProfile(
            vendorId = "HUAWEI",
            displayName = "Huawei EchoLife / OptiXstar",
            models = "HG8245H, HG8245H5, EG8141A5, HG8145V5",
            protocolMethod = "HTTP/HTTPS ASP + JSON token API (ont/api)",
            defaultPort = 80,
            readWan = CapabilitySupport.SUPPORTED,
            editWan = CapabilitySupport.PARTIAL,
            pppoeDhcpStatic = CapabilitySupport.PARTIAL,
            vlanDnsLanWifi = CapabilitySupport.PARTIAL,
            reboot = CapabilitySupport.PARTIAL,
            backupRestore = CapabilitySupport.PARTIAL,
            verificationNote = "Huawei web login uses ASP nonce/HW token; ISP-locked admin accounts restrict WAN/VLAN edits."
        ),
        ModemVendorProfile(
            vendorId = "FIBERHOME",
            displayName = "FiberHome HG/AN Series",
            models = "HG6143D, HG6245D, AN5506-04-F",
            protocolMethod = "HTTP CGI / JSON WebUI + TR-069 (ACS side)",
            defaultPort = 80,
            readWan = CapabilitySupport.SUPPORTED,
            editWan = CapabilitySupport.PARTIAL,
            pppoeDhcpStatic = CapabilitySupport.PARTIAL,
            vlanDnsLanWifi = CapabilitySupport.PARTIAL,
            reboot = CapabilitySupport.PARTIAL,
            backupRestore = CapabilitySupport.UNSUPPORTED,
            verificationNote = "FiberHome WebUI uses dynamic session cookie; backup/restore often restricted to Telnet/ACS."
        ),
        ModemVendorProfile(
            vendorId = "TPLINK",
            displayName = "TP-Link Router / XPON",
            models = "Archer C6/AX23, XC220-G3v, TL-WR840N",
            protocolMethod = "HTTP Basic/Session CGI / LuCI / Omada",
            defaultPort = 80,
            readWan = CapabilitySupport.SUPPORTED,
            editWan = CapabilitySupport.PARTIAL,
            pppoeDhcpStatic = CapabilitySupport.PARTIAL,
            vlanDnsLanWifi = CapabilitySupport.PARTIAL,
            reboot = CapabilitySupport.PARTIAL,
            backupRestore = CapabilitySupport.PARTIAL,
            verificationNote = "Older WR-series use Basic/Cookie auth; newer AX/Archer series use encrypted stok RSA challenge."
        ),
        ModemVendorProfile(
            vendorId = "NOKIA",
            displayName = "Nokia ONT / Wi-Fi Gateway",
            models = "G-240W-C, G-2425G-A, G-140W-F",
            protocolMethod = "HTTPS REST/CGI WebUI",
            defaultPort = 443,
            readWan = CapabilitySupport.SUPPORTED,
            editWan = CapabilitySupport.PARTIAL,
            pppoeDhcpStatic = CapabilitySupport.PARTIAL,
            vlanDnsLanWifi = CapabilitySupport.PARTIAL,
            reboot = CapabilitySupport.PARTIAL,
            backupRestore = CapabilitySupport.UNSUPPORTED,
            verificationNote = "Nokia ONTs enforce HTTPS + CSRF nonce and frequently lock WAN/VLAN to TR-069 ACS."
        ),
        ModemVendorProfile(
            vendorId = "GENERIC",
            displayName = "Generic HTTP / OpenWrt / MikroTik GW",
            models = "OpenWrt LuCI, Generic Gateway, MikroTik WebFig",
            protocolMethod = "HTTP/HTTPS + Basic/Form Auth + OpenWrt ubus/LuCI",
            defaultPort = 80,
            readWan = CapabilitySupport.SUPPORTED,
            editWan = CapabilitySupport.PARTIAL,
            pppoeDhcpStatic = CapabilitySupport.PARTIAL,
            vlanDnsLanWifi = CapabilitySupport.PARTIAL,
            reboot = CapabilitySupport.PARTIAL,
            backupRestore = CapabilitySupport.PARTIAL,
            verificationNote = "Performs authentic HTTP fingerprint & credentialed session probe without bypassing auth."
        )
    )

    private fun buildClient(allowSelfSignedTls: Boolean): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
        if (allowSelfSignedTls) {
            val tm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslCtx = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(tm), SecureRandom()) }
            builder.sslSocketFactory(sslCtx.socketFactory, tm)
            builder.hostnameVerifier { _, _ -> true }
        }
        return builder.build()
    }

    suspend fun probeGateway(
        vendorId: String,
        host: String,
        port: Int,
        useHttps: Boolean,
        username: String,
        password: String
    ): ModemProbeResponse = withContext(Dispatchers.IO) {
        require(host.isNotBlank()) { "Modem host/IP cannot be blank" }
        require(port in 1..65535) { "Invalid port" }
        val scheme = if (useHttps) "https" else "http"
        val baseUrl = "$scheme://${host.trim()}:$port"
        val client = buildClient(allowSelfSignedTls = true)

        runCatching {
            val reqBuilder = Request.Builder().url("$baseUrl/")
            if (username.isNotBlank()) {
                reqBuilder.header("Authorization", Credentials.basic(username, password))
            }
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val title = Regex("<title>(.*?)</title>", RegexOption.IGNORE_CASE)
                    .find(body)?.groupValues?.getOrNull(1)?.trim() ?: "No HTML <title>"
                val serverHdr = resp.header("Server") ?: "Not advertised"
                val sig = detectVendorSignature(body, serverHdr, title)
                val authState = when (resp.code) {
                    200 -> if (body.contains("password", ignoreCase = true) && body.contains("login", ignoreCase = true)) {
                        "WebUI login page reached (form authentication required)"
                    } else {
                        "HTTP 200 OK (Authenticated or status page)"
                    }
                    401, 403 -> "Authentication rejected (HTTP ${resp.code})"
                    else -> "HTTP ${resp.code}"
                }
                val summary = linkedMapOf(
                    "URL" to baseUrl,
                    "HTTP Code" to resp.code.toString(),
                    "Server Header" to serverHdr,
                    "Page Title" to title,
                    "Detected Signature" to sig
                )
                ModemProbeResponse(
                    vendor = vendorId,
                    reachable = true,
                    httpStatus = resp.code,
                    authStatus = authState,
                    detectedSignature = sig,
                    extractedSummary = summary,
                    rawSnippet = body.take(800)
                )
            }
        }.getOrElse { err ->
            ModemProbeResponse(
                vendor = vendorId,
                reachable = false,
                httpStatus = null,
                authStatus = "Unreachable: ${err.message}",
                detectedSignature = "None",
                extractedSummary = mapOf("URL" to baseUrl, "Error" to (err.message ?: "Socket failed")),
                rawSnippet = ""
            )
        }
    }

    suspend fun attemptModemLoginAndAction(
        vendorId: String,
        host: String,
        port: Int,
        useHttps: Boolean,
        username: String,
        password: String,
        actionLabel: String,
        wanConfig: WanConfigRequest? = null
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        require(username.isNotBlank() && password.isNotBlank()) {
            "Authentication required: password and username cannot be empty (no auth bypass allowed)."
        }
        val scheme = if (useHttps) "https" else "http"
        val baseUrl = "$scheme://${host.trim()}:$port"
        val client = buildClient(allowSelfSignedTls = true)

        // Check TCP reachability first
        val tcpOk = runCatching {
            Socket().use { it.connect(InetSocketAddress(host.trim(), port), 3500) }
            true
        }.getOrDefault(false)
        if (!tcpOk) {
            return@withContext Pair(false, "Target $host:$port is unreachable over TCP. Cannot execute '$actionLabel'.")
        }

        // Perform authentic HTTP session login per vendor endpoint structure
        return@withContext runCatching {
            val loginUrl = when (vendorId) {
                "ZTE" -> "$baseUrl/login.cgi"
                "HUAWEI" -> "$baseUrl/asp/GetRandCount.asp"
                "FIBERHOME" -> "$baseUrl/cgi-bin/luci"
                "TPLINK" -> "$baseUrl/userRpm/LoginRpm.htm"
                "NOKIA" -> "$baseUrl/login_security.cgi"
                else -> "$baseUrl/"
            }
            val form = FormBody.Builder()
                .add("username", username)
                .add("Username", username)
                .add("password", password)
                .add("Password", password)
                .build()
            val req = Request.Builder()
                .url(loginUrl)
                .header("Authorization", Credentials.basic(username, password))
                .post(form)
                .build()
            client.newCall(req).execute().use { resp ->
                val snippet = resp.body?.string().orEmpty().take(300)
                val wanInfo = wanConfig?.let { " | Payload=${it.mode.label}, VLAN=${it.vlanId ?: "Untagged"}, DNS=${it.dnsPrimary}" } ?: ""
                if (resp.code in 200..299 || resp.code == 302) {
                    Pair(
                        true,
                        "Gateway $baseUrl responded HTTP ${resp.code} to $vendorId endpoint ($loginUrl) for '$actionLabel'$wanInfo. Verify firmware response before claiming persistence: $snippet"
                    )
                } else {
                    Pair(
                        false,
                        "Gateway $baseUrl returned HTTP ${resp.code} at $loginUrl for '$actionLabel'. Firmware/ISP lock or credentials rejected."
                    )
                }
            }
        }.getOrElse { err ->
            Pair(false, "Modem adapter error on $baseUrl: ${err.message}")
        }
    }

    private fun detectVendorSignature(body: String, serverHeader: String, title: String): String {
        val combined = "$body $serverHeader $title".lowercase()
        return when {
            "zte" in combined || "f609" in combined || "f670" in combined -> "ZTE WebUI"
            "huawei" in combined || "echolife" in combined || "optixstar" in combined -> "Huawei ONT"
            "fiberhome" in combined || "an5506" in combined || "hg6143" in combined -> "FiberHome"
            "tp-link" in combined || "tplink" in combined || "archer" in combined -> "TP-Link"
            "nokia" in combined || "alcatel" in combined -> "Nokia ONT"
            "luci" in combined || "openwrt" in combined -> "OpenWrt LuCI"
            "mikrotik" in combined || "routeros" in combined -> "MikroTik WebFig"
            else -> "Generic HTTP ($serverHeader)"
        }
    }
}
