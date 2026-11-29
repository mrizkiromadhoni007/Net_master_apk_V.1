package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.ops.BackupRestoreManager
import com.example.core.ops.ReportFormat
import com.example.core.ops.ReportGenerator
import com.example.core.security.CryptoManager
import com.example.core.security.EncryptedPayload
import com.example.data.db.CustomerEntity
import com.example.data.db.IpSubnetEntity
import com.example.data.db.OltOdpEntity
import com.example.data.db.OnuRecordEntity
import com.example.data.db.ToolkitDatabase
import com.example.data.repository.ToolkitRepository
import com.example.ui.viewmodel.ToolkitAppContainer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: ToolkitDatabase
    private lateinit var repository: ToolkitRepository

    private val testCrypto = object : CryptoManager {
        override fun encrypt(plainText: String): EncryptedPayload =
            EncryptedPayload("enc:$plainText", "test-iv")
        override fun decrypt(cipherTextBase64: String, ivBase64: String): String =
            cipherTextBase64.removePrefix("enc:")
        override fun isHardwareKeystoreAvailable(): Boolean = true
    }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ToolkitDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = ToolkitRepository(db, testCrypto)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `app name matches IT Net Toolkit`() {
        assertEquals("IT Net Toolkit", context.getString(R.string.app_name))
    }

    @Test
    fun `sqlite backup restore and report generation roundtrip`() = runBlocking {
        repository.saveDeviceWithEncryptedPassword(
            name = "Core Router",
            category = "MIKROTIK",
            vendor = "MikroTik",
            model = "CCR2004",
            host = "192.168.88.1",
            port = 8728,
            protocol = "API",
            username = "admin",
            plainPassword = "secret-password"
        )
        repository.saveSubnet(IpSubnetEntity(cidr = "10.10.0.0/24", label = "Mgmt VLAN", vlanId = 10))
        repository.saveOdp(OltOdpEntity(odpCode = "ODP-01", oltHost = "10.0.0.2", ponInterface = "1/1/1"))
        repository.saveOnu(OnuRecordEntity(odpCode = "ODP-01", oltHost = "10.0.0.2", ponInterface = "1/1/1", onuIndex = 1, serialNumber = "ZTEG12345678", vendor = "ZTE", vlanId = 100, rxPowerDbm = -20.5, status = "ONLINE", sourceMode = "LIVE_OLT"))
        repository.saveCustomer(CustomerEntity(customerCode = "CUST-01", name = "Hotel Lobby", siteType = "HOTEL", servicePlan = "100M", assignedIp = "10.10.0.50"))

        val backupMgr = BackupRestoreManager(db)
        val json = backupMgr.exportToJson()
        assertTrue(json.contains("Core Router"))
        assertTrue(!json.contains("secret-password"))

        val restoreSummary = backupMgr.importFromJson(json, replaceExisting = true)
        assertEquals(1, restoreSummary.devicesRestored)
        assertEquals(1, restoreSummary.subnetsRestored)
        assertEquals(1, restoreSummary.odpsRestored)
        assertEquals(1, restoreSummary.onusRestored)
        assertEquals(1, restoreSummary.customersRestored)

        val reportGen = ReportGenerator(db)
        val md = reportGen.generateReportContent("Hotel Alpha", "Engineer 1", ReportFormat.MARKDOWN, true, true, true)
        assertTrue(md.contains("ZTEG12345678"))
        assertTrue(md.contains("Hotel Lobby"))

        val csv = reportGen.generateReportContent("Hotel Alpha", "Engineer 1", ReportFormat.CSV, true, true, true)
        assertTrue(csv.contains("CUST-01"))
    }

    @Test
    fun `compose navigation across tabs reaches compatibility matrix`() {
        val container = ToolkitAppContainer(context)
        composeRule.setContent {
            ToolkitRootApp(container)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Field Operations Console").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_ops").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Operations & QA").assertIsDisplayed()
    }
}
