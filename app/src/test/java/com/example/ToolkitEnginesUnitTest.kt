package com.example

import com.example.core.mikrotik.RouterOsApiClient
import com.example.core.modem.ModemMultiVendorEngine
import com.example.core.network.CidrCalculator
import com.example.core.network.SupportProbesEngine
import com.example.core.olt.OltGponEngine
import com.example.core.olt.OltVendor
import com.example.core.ops.FeatureCompatibilityRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ToolkitEnginesUnitTest {

    @Test
    fun `cidr calculator handles prefix 1 through 32 accurately`() {
        val c24 = CidrCalculator.calculate("192.168.10.55/24")
        assertEquals("192.168.10.0", c24.networkAddress)
        assertEquals("192.168.10.255", c24.broadcastAddress)
        assertEquals("255.255.255.0", c24.netmask)
        assertEquals(254L, c24.usableHosts)

        val c32 = CidrCalculator.calculate("10.0.0.1/32")
        assertEquals(1L, c32.usableHosts)
        assertEquals("255.255.255.255", c32.netmask)

        val c31 = CidrCalculator.calculate("172.16.0.0/31")
        assertEquals(2L, c31.usableHosts)

        val c1 = CidrCalculator.calculate("128.0.0.0/1")
        assertEquals("128.0.0.0", c1.netmask)
        assertEquals("255.255.255.255", c1.broadcastAddress)

        val splits = CidrCalculator.splitSubnet("192.168.1.0/24", 26)
        assertEquals(4, splits.size)
        assertEquals("192.168.1.64/26", splits[1].cidrNotation)
    }

    @Test
    fun `cidr validation rejects invalid inputs`() {
        assertTrue(CidrCalculator.isValidIpv4("100.64.1.1"))
        assertFalse(CidrCalculator.isValidIpv4("999.1.1.1"))
        assertTrue(CidrCalculator.isValidMac("D4:CA:6D:11:22:33"))
        assertFalse(CidrCalculator.isValidMac("ZZ:ZZ:ZZ:11:22:33"))
    }

    @Test
    fun `routeros binary length encoding and legacy md5 challenge`() {
        val shortLen = RouterOsApiClient.encodeWordLength(12)
        assertEquals(1, shortLen.size)
        assertEquals(12, RouterOsApiClient.readWordLength(ByteArrayInputStream(shortLen)))

        val medLen = RouterOsApiClient.encodeWordLength(300)
        assertEquals(2, medLen.size)
        assertEquals(300, RouterOsApiClient.readWordLength(ByteArrayInputStream(medLen)))

        val largeLen = RouterOsApiClient.encodeWordLength(20000)
        assertEquals(3, largeLen.size)
        assertEquals(20000, RouterOsApiClient.readWordLength(ByteArrayInputStream(largeLen)))

        val hash = RouterOsApiClient.computeLegacyChallengeResponse("adminpass", "0123456789abcdef0123456789abcdef")
        assertTrue(hash.startsWith("00"))
        assertEquals(34, hash.length)
    }

    @Test
    fun `olt gpon optical parser and vendor command builder`() {
        val sample = """
            gpon-onu_1/1/1:1  ZTEG11223344  working   -19.45 dBm
            gpon-onu_1/1/1:2  ZTEG55667788  LOS       -34.10 dBm
        """.trimIndent()
        val parsed = OltGponEngine.parseOnuOutput(sample, "1/1/1")
        assertEquals(2, parsed.size)
        assertEquals("ONLINE", parsed[0].status)
        assertEquals(-19.45, parsed[0].rxPowerDbm!!, 0.01)
        assertEquals("LOS", parsed[1].status)
        assertTrue(OltGponEngine.classifyOpticalSignal(parsed[1].rxPowerDbm).contains("LOS Risk"))

        val zteCmds = OltGponEngine.buildRegistrationCommands(OltVendor.ZTE, "1/1/1", 5, "ZTEG11223344", 100, "Room 201")
        assertTrue(zteCmds.any { it.contains("ZTEG11223344") && it.contains("onu 5") })
    }

    @Test
    fun `modem engine never bypasses empty authentication`() {
        var threw = false
        try {
            runBlocking {
                ModemMultiVendorEngine.attemptModemLoginAndAction("ZTE", "192.168.1.1", 80, false, "", "", "REBOOT")
            }
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected auth check failure when credentials are empty", threw)
        assertEquals(6, ModemMultiVendorEngine.vendorProfiles.size)
    }

    @Test
    fun `support probes oui resolution and 22 module compatibility registry`() {
        val probes = SupportProbesEngine()
        assertEquals("MikroTik", probes.resolveOuiVendor("D4:CA:6D:00:11:22"))
        assertEquals("Hikvision", probes.resolveOuiVendor("C0:56:E3:AA:BB:CC"))
        assertEquals(22, FeatureCompatibilityRegistry.entries.size)
    }
}
