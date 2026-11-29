package com.example.core.mikrotik

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class RouterOsSection(val label: String, val command: String) {
    RESOURCE("System Resource", "/system/resource/print"),
    INTERFACES("Interfaces", "/interface/print"),
    TRAFFIC("Traffic RX/TX", "/interface/monitor-traffic"),
    DHCP_LEASES("DHCP Leases", "/ip/dhcp-server/lease/print"),
    PPPOE_ACTIVE("PPPoE Active", "/ppp/active/print"),
    SIMPLE_QUEUE("Simple Queue", "/queue/simple/print"),
    QUEUE_TREE("Queue Tree", "/queue/tree/print"),
    FIREWALL("Firewall Filter", "/ip/firewall/filter/print"),
    NAT("Firewall NAT", "/ip/firewall/nat/print"),
    ROUTING("IP Routes", "/ip/route/print"),
    LOGS("System Logs", "/log/print"),
    BACKUP("Save Backup", "/system/backup/save")
}

data class RouterOsSentence(
    val type: String, // !re, !done, !trap, !fatal
    val attributes: Map<String, String>
)

data class RouterOsCommandResult(
    val success: Boolean,
    val routerVersionHint: String,
    val sentences: List<RouterOsSentence>,
    val errorMessage: String? = null
)

class RouterOsApiClient {

    companion object {
        fun encodeWordLength(length: Int): ByteArray {
            return when {
                length < 0x80 -> byteArrayOf(length.toByte())
                length < 0x4000 -> {
                    val v = length or 0x8000
                    byteArrayOf(((v ushr 8) and 0xFF).toByte(), (v and 0xFF).toByte())
                }
                length < 0x200000 -> {
                    val v = length or 0xC00000
                    byteArrayOf(
                        ((v ushr 16) and 0xFF).toByte(),
                        ((v ushr 8) and 0xFF).toByte(),
                        (v and 0xFF).toByte()
                    )
                }
                length < 0x10000000 -> {
                    val v = length or 0xE0000000.toInt()
                    byteArrayOf(
                        ((v ushr 24) and 0xFF).toByte(),
                        ((v ushr 16) and 0xFF).toByte(),
                        ((v ushr 8) and 0xFF).toByte(),
                        (v and 0xFF).toByte()
                    )
                }
                else -> byteArrayOf(
                    0xF0.toByte(),
                    ((length ushr 24) and 0xFF).toByte(),
                    ((length ushr 16) and 0xFF).toByte(),
                    ((length ushr 8) and 0xFF).toByte(),
                    (length and 0xFF).toByte()
                )
            }
        }

        fun encodeWord(word: String): ByteArray {
            val payload = word.toByteArray(Charsets.UTF_8)
            val lenBytes = encodeWordLength(payload.size)
            return lenBytes + payload
        }

        fun readWordLength(input: InputStream): Int {
            val b0 = input.read()
            if (b0 < 0) throw EOFException("Stream closed while reading RouterOS word length")
            return when {
                (b0 and 0x80) == 0 -> b0
                (b0 and 0xC0) == 0x80 -> {
                    val b1 = input.read()
                    if (b1 < 0) throw EOFException("Unexpected EOF")
                    ((b0 and 0x3F) shl 8) or b1
                }
                (b0 and 0xE0) == 0xC0 -> {
                    val b1 = input.read(); val b2 = input.read()
                    if (b1 < 0 || b2 < 0) throw EOFException("Unexpected EOF")
                    ((b0 and 0x1F) shl 16) or (b1 shl 8) or b2
                }
                (b0 and 0xF0) == 0xE0 -> {
                    val b1 = input.read(); val b2 = input.read(); val b3 = input.read()
                    if (b1 < 0 || b2 < 0 || b3 < 0) throw EOFException("Unexpected EOF")
                    ((b0 and 0x0F) shl 24) or (b1 shl 16) or (b2 shl 8) or b3
                }
                else -> {
                    val b1 = input.read(); val b2 = input.read(); val b3 = input.read(); val b4 = input.read()
                    if (b1 < 0 || b2 < 0 || b3 < 0 || b4 < 0) throw EOFException("Unexpected EOF")
                    (b1 shl 24) or (b2 shl 16) or (b3 shl 8) or b4
                }
            }
        }

        fun computeLegacyChallengeResponse(password: String, challengeHex: String): String {
            val challengeBytes = challengeHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            val md5 = MessageDigest.getInstance("MD5")
            md5.update(0.toByte())
            md5.update(password.toByteArray(Charsets.ISO_8859_1))
            md5.update(challengeBytes)
            return "00" + md5.digest().joinToString("") { "%02x".format(it) }
        }
    }

    suspend fun executeCommand(
        host: String,
        port: Int = 8728,
        useSsl: Boolean = false,
        allowSelfSignedTls: Boolean = true,
        username: String,
        password: String,
        words: List<String>,
        timeoutMs: Int = 6000
    ): RouterOsCommandResult = withContext(Dispatchers.IO) {
        require(host.isNotBlank()) { "Router host/IP cannot be blank" }
        require(port in 1..65535) { "Invalid RouterOS API port" }
        require(username.isNotBlank()) { "Username cannot be blank" }

        runCatching {
            openSocket(host.trim(), port, useSsl, allowSelfSignedTls, timeoutMs).use { socket ->
                socket.soTimeout = timeoutMs
                val out = socket.getOutputStream()
                val input = socket.getInputStream()

                val authResult = authenticate(input, out, username, password)
                if (!authResult.first) {
                    return@withContext RouterOsCommandResult(
                        success = false,
                        routerVersionHint = authResult.second,
                        sentences = emptyList(),
                        errorMessage = authResult.third ?: "RouterOS authentication failed"
                    )
                }

                writeSentence(out, words)
                val sentences = readCommandResponse(input)
                val trap = sentences.firstOrNull { it.type == "!trap" || it.type == "!fatal" }
                RouterOsCommandResult(
                    success = trap == null,
                    routerVersionHint = authResult.second,
                    sentences = sentences,
                    errorMessage = trap?.attributes?.get("message")
                )
            }
        }.getOrElse { err ->
            RouterOsCommandResult(
                success = false,
                routerVersionHint = "Unreachable",
                sentences = emptyList(),
                errorMessage = err.message ?: "RouterOS socket error"
            )
        }
    }

    private fun openSocket(
        host: String,
        port: Int,
        useSsl: Boolean,
        allowSelfSignedTls: Boolean,
        timeoutMs: Int
    ): Socket {
        if (!useSsl) {
            return Socket().apply {
                connect(InetSocketAddress(host, port), timeoutMs)
            }
        }
        val factory = if (allowSelfSignedTls) {
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            SSLContext.getInstance("TLS").apply { init(null, trustAll, SecureRandom()) }.socketFactory
        } else {
            javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory
        }
        return factory.createSocket().apply {
            connect(InetSocketAddress(host, port), timeoutMs)
        }
    }

    private fun authenticate(
        input: InputStream,
        out: OutputStream,
        username: String,
        password: String
    ): Triple<Boolean, String, String?> {
        // Attempt modern RouterOS v6.43+ / v7 single-step login first
        writeSentence(out, listOf("/login", "=name=$username", "=password=$password"))
        val firstResp = readCommandResponse(input)
        val trap = firstResp.firstOrNull { it.type == "!trap" || it.type == "!fatal" }
        if (trap != null) {
            return Triple(false, "RouterOS v6/v7", trap.attributes["message"] ?: "Invalid credentials")
        }
        val doneAttr = firstResp.firstOrNull { it.type == "!done" }?.attributes ?: emptyMap()
        val challenge = doneAttr["ret"]
        if (challenge.isNullOrBlank()) {
            return Triple(true, "RouterOS v6.43+ / v7 (Modern Auth)", null)
        }
        // Fallback to RouterOS pre-6.43 challenge-response MD5 login
        val responseHash = computeLegacyChallengeResponse(password, challenge)
        writeSentence(out, listOf("/login", "=name=$username", "=response=$responseHash"))
        val secondResp = readCommandResponse(input)
        val trap2 = secondResp.firstOrNull { it.type == "!trap" || it.type == "!fatal" }
        if (trap2 != null) {
            return Triple(false, "RouterOS v6 (<6.43 MD5 Auth)", trap2.attributes["message"] ?: "MD5 auth failed")
        }
        return Triple(true, "RouterOS v6 (<6.43 MD5 Challenge)", null)
    }

    private fun writeSentence(out: OutputStream, words: List<String>) {
        val baos = ByteArrayOutputStream()
        words.forEach { baos.write(encodeWord(it)) }
        baos.write(0) // terminating empty word
        out.write(baos.toByteArray())
        out.flush()
    }

    private fun readSentence(input: InputStream): RouterOsSentence? {
        val words = mutableListOf<String>()
        while (true) {
            val len = readWordLength(input)
            if (len == 0) break
            val buf = ByteArray(len)
            var offset = 0
            while (offset < len) {
                val r = input.read(buf, offset, len - offset)
                if (r < 0) throw EOFException("Unexpected EOF reading RouterOS word")
                offset += r
            }
            words.add(String(buf, Charsets.UTF_8))
        }
        if (words.isEmpty()) return null
        val type = words.first()
        val attrs = linkedMapOf<String, String>()
        words.drop(1).forEach { w ->
            if (w.startsWith("=")) {
                val eqIdx = w.indexOf('=', startIndex = 1)
                if (eqIdx > 1) {
                    attrs[w.substring(1, eqIdx)] = w.substring(eqIdx + 1)
                } else {
                    attrs[w.substring(1)] = ""
                }
            } else {
                attrs[w] = ""
            }
        }
        return RouterOsSentence(type, attrs)
    }

    private fun readCommandResponse(input: InputStream): List<RouterOsSentence> {
        val list = mutableListOf<RouterOsSentence>()
        var safety = 0
        while (safety++ < 500) {
            val sentence = readSentence(input) ?: continue
            list.add(sentence)
            if (sentence.type == "!done" || sentence.type == "!fatal") break
        }
        return list
    }
}
