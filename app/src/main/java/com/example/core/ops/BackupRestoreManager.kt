package com.example.core.ops

import com.example.data.db.CustomerEntity
import com.example.data.db.IpAllocationEntity
import com.example.data.db.IpSubnetEntity
import com.example.data.db.ManagedDeviceEntity
import com.example.data.db.OltOdpEntity
import com.example.data.db.OnuRecordEntity
import com.example.data.db.ToolkitDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RestoreSummary(
    val devicesRestored: Int,
    val subnetsRestored: Int,
    val allocationsRestored: Int,
    val odpsRestored: Int,
    val onusRestored: Int,
    val customersRestored: Int
)

class BackupRestoreManager(private val db: ToolkitDatabase) {

    suspend fun exportToJson(): String {
        val root = JSONObject()
        root.put("schemaVersion", 1)
        root.put("app", "IT Net Toolkit")
        root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date()))
        root.put("securityNote", "Passwords encrypted with device-bound Android Keystore are omitted from portable JSON backups.")

        val devicesArr = JSONArray()
        db.managedDeviceDao().getAllOnce().forEach { d ->
            devicesArr.put(JSONObject().apply {
                put("name", d.name)
                put("category", d.category)
                put("vendor", d.vendor)
                put("model", d.model)
                put("host", d.host)
                put("port", d.port)
                put("protocol", d.protocol)
                put("username", d.username)
                put("notes", d.notes)
            })
        }
        root.put("managedDevices", devicesArr)

        val subnetsArr = JSONArray()
        val subnetIdToCidr = mutableMapOf<Long, String>()
        db.ipamDao().getSubnetsOnce().forEach { s ->
            subnetIdToCidr[s.id] = s.cidr
            subnetsArr.put(JSONObject().apply {
                put("cidr", s.cidr)
                put("label", s.label)
                put("vlanId", s.vlanId ?: JSONObject.NULL)
                put("gateway", s.gateway)
                put("location", s.location)
                put("notes", s.notes)
            })
        }
        root.put("ipSubnets", subnetsArr)

        val allocsArr = JSONArray()
        db.ipamDao().getAllocationsOnce().forEach { a ->
            allocsArr.put(JSONObject().apply {
                put("subnetCidr", subnetIdToCidr[a.subnetId] ?: "")
                put("ipAddress", a.ipAddress)
                put("hostname", a.hostname)
                put("macAddress", a.macAddress)
                put("assignedTo", a.assignedTo)
                put("status", a.status)
            })
        }
        root.put("ipAllocations", allocsArr)

        val odpsArr = JSONArray()
        db.oltOnuDao().getOdpsOnce().forEach { o ->
            odpsArr.put(JSONObject().apply {
                put("odpCode", o.odpCode)
                put("oltHost", o.oltHost)
                put("ponInterface", o.ponInterface)
                put("splitterRatio", o.splitterRatio)
                put("capacity", o.capacity)
                put("location", o.location)
                put("notes", o.notes)
            })
        }
        root.put("oltOdps", odpsArr)

        val onusArr = JSONArray()
        db.oltOnuDao().getOnusOnce().forEach { onu ->
            onusArr.put(JSONObject().apply {
                put("odpCode", onu.odpCode)
                put("oltHost", onu.oltHost)
                put("ponInterface", onu.ponInterface)
                put("onuIndex", onu.onuIndex)
                put("serialNumber", onu.serialNumber)
                put("vendor", onu.vendor)
                put("vlanId", onu.vlanId)
                put("rxPowerDbm", onu.rxPowerDbm ?: JSONObject.NULL)
                put("txPowerDbm", onu.txPowerDbm ?: JSONObject.NULL)
                put("status", onu.status)
                put("sourceMode", onu.sourceMode)
            })
        }
        root.put("onuRecords", onusArr)

        val customersArr = JSONArray()
        db.customerDao().getAllOnce().forEach { c ->
            customersArr.put(JSONObject().apply {
                put("customerCode", c.customerCode)
                put("name", c.name)
                put("siteType", c.siteType)
                put("servicePlan", c.servicePlan)
                put("pppoeUsername", c.pppoeUsername)
                put("assignedIp", c.assignedIp)
                put("onuSerial", c.onuSerial)
                put("odpCode", c.odpCode)
                put("status", c.status)
            })
        }
        root.put("customers", customersArr)

        return root.toString(2)
    }

    suspend fun importFromJson(jsonText: String, replaceExisting: Boolean = false): RestoreSummary {
        val root = JSONObject(jsonText)
        require(root.optInt("schemaVersion", 0) >= 1) {
            "Invalid backup file: missing or unsupported schemaVersion."
        }

        if (replaceExisting) {
            db.managedDeviceDao().clearAll()
            db.ipamDao().clearSubnets()
            db.oltOnuDao().clearOnus()
            db.oltOnuDao().clearOdps()
            db.customerDao().clearAll()
        }

        var devCount = 0
        val devicesArr = root.optJSONArray("managedDevices") ?: JSONArray()
        for (i in 0 until devicesArr.length()) {
            val o = devicesArr.getJSONObject(i)
            db.managedDeviceDao().insert(
                ManagedDeviceEntity(
                    name = o.getString("name"),
                    category = o.getString("category"),
                    vendor = o.optString("vendor", "Generic"),
                    model = o.optString("model", ""),
                    host = o.getString("host"),
                    port = o.optInt("port", 80),
                    protocol = o.optString("protocol", "HTTP"),
                    username = o.optString("username", ""),
                    encryptedPassword = "",
                    passwordIv = "",
                    notes = o.optString("notes", "")
                )
            )
            devCount++
        }

        val cidrToId = mutableMapOf<String, Long>()
        var subnetCount = 0
        val subnetsArr = root.optJSONArray("ipSubnets") ?: JSONArray()
        for (i in 0 until subnetsArr.length()) {
            val o = subnetsArr.getJSONObject(i)
            val cidr = o.getString("cidr")
            val id = db.ipamDao().insertSubnet(
                IpSubnetEntity(
                    cidr = cidr,
                    label = o.optString("label", cidr),
                    vlanId = if (o.isNull("vlanId")) null else o.optInt("vlanId"),
                    gateway = o.optString("gateway", ""),
                    location = o.optString("location", ""),
                    notes = o.optString("notes", "")
                )
            )
            cidrToId[cidr] = id
            subnetCount++
        }

        var allocCount = 0
        val allocsArr = root.optJSONArray("ipAllocations") ?: JSONArray()
        for (i in 0 until allocsArr.length()) {
            val o = allocsArr.getJSONObject(i)
            val subnetId = cidrToId[o.optString("subnetCidr")] ?: continue
            db.ipamDao().insertAllocation(
                IpAllocationEntity(
                    subnetId = subnetId,
                    ipAddress = o.getString("ipAddress"),
                    hostname = o.optString("hostname", ""),
                    macAddress = o.optString("macAddress", ""),
                    assignedTo = o.optString("assignedTo", ""),
                    status = o.optString("status", "RESERVED")
                )
            )
            allocCount++
        }

        var odpCount = 0
        val odpsArr = root.optJSONArray("oltOdps") ?: JSONArray()
        for (i in 0 until odpsArr.length()) {
            val o = odpsArr.getJSONObject(i)
            db.oltOnuDao().insertOdp(
                OltOdpEntity(
                    odpCode = o.getString("odpCode"),
                    oltHost = o.optString("oltHost", ""),
                    ponInterface = o.optString("ponInterface", ""),
                    splitterRatio = o.optString("splitterRatio", "1:8"),
                    capacity = o.optInt("capacity", 8),
                    location = o.optString("location", ""),
                    notes = o.optString("notes", "")
                )
            )
            odpCount++
        }

        var onuCount = 0
        val onusArr = root.optJSONArray("onuRecords") ?: JSONArray()
        for (i in 0 until onusArr.length()) {
            val o = onusArr.getJSONObject(i)
            db.oltOnuDao().insertOnu(
                OnuRecordEntity(
                    odpCode = o.optString("odpCode", ""),
                    oltHost = o.optString("oltHost", ""),
                    ponInterface = o.optString("ponInterface", ""),
                    onuIndex = o.optInt("onuIndex", 1),
                    serialNumber = o.getString("serialNumber"),
                    vendor = o.optString("vendor", "Generic"),
                    vlanId = o.optInt("vlanId", 100),
                    rxPowerDbm = if (o.isNull("rxPowerDbm")) null else o.optDouble("rxPowerDbm"),
                    txPowerDbm = if (o.isNull("txPowerDbm")) null else o.optDouble("txPowerDbm"),
                    status = o.optString("status", "UNKNOWN"),
                    sourceMode = o.optString("sourceMode", "FIELD_RECORDED")
                )
            )
            onuCount++
        }

        var custCount = 0
        val custArr = root.optJSONArray("customers") ?: JSONArray()
        for (i in 0 until custArr.length()) {
            val o = custArr.getJSONObject(i)
            db.customerDao().insert(
                CustomerEntity(
                    customerCode = o.getString("customerCode"),
                    name = o.getString("name"),
                    siteType = o.optString("siteType", "ISP"),
                    servicePlan = o.optString("servicePlan", ""),
                    pppoeUsername = o.optString("pppoeUsername", ""),
                    assignedIp = o.optString("assignedIp", ""),
                    onuSerial = o.optString("onuSerial", ""),
                    odpCode = o.optString("odpCode", ""),
                    status = o.optString("status", "UNKNOWN")
                )
            )
            custCount++
        }

        return RestoreSummary(
            devicesRestored = devCount,
            subnetsRestored = subnetCount,
            allocationsRestored = allocCount,
            odpsRestored = odpCount,
            onusRestored = onuCount,
            customersRestored = custCount
        )
    }
}
