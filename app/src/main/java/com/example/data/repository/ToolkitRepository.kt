package com.example.data.repository

import com.example.core.security.CryptoManager
import com.example.data.db.AuditLogEntity
import com.example.data.db.ConfigSnapshotEntity
import com.example.data.db.CustomerEntity
import com.example.data.db.DiagnosticResultEntity
import com.example.data.db.IpAllocationEntity
import com.example.data.db.IpSubnetEntity
import com.example.data.db.ManagedDeviceEntity
import com.example.data.db.OltOdpEntity
import com.example.data.db.OnuRecordEntity
import com.example.data.db.ToolkitDatabase
import kotlinx.coroutines.flow.Flow

class ToolkitRepository(
    private val db: ToolkitDatabase,
    private val cryptoManager: CryptoManager
) {
    val devices: Flow<List<ManagedDeviceEntity>> = db.managedDeviceDao().observeAll()
    val subnets: Flow<List<IpSubnetEntity>> = db.ipamDao().observeSubnets()
    val odps: Flow<List<OltOdpEntity>> = db.oltOnuDao().observeOdps()
    val onus: Flow<List<OnuRecordEntity>> = db.oltOnuDao().observeOnus()
    val customers: Flow<List<CustomerEntity>> = db.customerDao().observeAll()
    val recentDiagnostics: Flow<List<DiagnosticResultEntity>> = db.diagnosticResultDao().observeRecent()
    val auditLogs: Flow<List<AuditLogEntity>> = db.auditLogDao().observeAll()
    val configSnapshots: Flow<List<ConfigSnapshotEntity>> = db.configSnapshotDao().observeAll()

    fun observeAllocations(subnetId: Long): Flow<List<IpAllocationEntity>> =
        db.ipamDao().observeAllocations(subnetId)

    suspend fun saveDeviceWithEncryptedPassword(
        id: Long = 0,
        name: String,
        category: String,
        vendor: String,
        model: String,
        host: String,
        port: Int,
        protocol: String,
        username: String,
        plainPassword: String,
        notes: String = ""
    ): Long {
        val payload = cryptoManager.encrypt(plainPassword)
        val entity = ManagedDeviceEntity(
            id = id,
            name = name.trim(),
            category = category,
            vendor = vendor.trim(),
            model = model.trim(),
            host = host.trim(),
            port = port,
            protocol = protocol,
            username = username.trim(),
            encryptedPassword = payload.cipherTextBase64,
            passwordIv = payload.ivBase64,
            notes = notes.trim()
        )
        val rowId = db.managedDeviceDao().insert(entity)
        logAudit(
            module = "DEVICE_VAULT",
            action = "SAVE_DEVICE",
            target = "${entity.host}:${entity.port}",
            status = "SUCCESS",
            details = "Saved ${entity.category} (${entity.vendor}) with Keystore-encrypted credential."
        )
        return rowId
    }

    fun decryptDevicePassword(device: ManagedDeviceEntity): String {
        return runCatching {
            cryptoManager.decrypt(device.encryptedPassword, device.passwordIv)
        }.getOrDefault("")
    }

    suspend fun deleteDevice(id: Long, label: String) {
        db.managedDeviceDao().deleteById(id)
        logAudit("DEVICE_VAULT", "DELETE_DEVICE", label, "INFO", "Removed device profile from vault.")
    }

    suspend fun saveSubnet(subnet: IpSubnetEntity): Long {
        val id = db.ipamDao().insertSubnet(subnet)
        logAudit("IP_MANAGEMENT", "ADD_SUBNET", subnet.cidr, "SUCCESS", "Label: ${subnet.label}")
        return id
    }

    suspend fun deleteSubnet(id: Long, cidr: String) {
        db.ipamDao().deleteSubnet(id)
        logAudit("IP_MANAGEMENT", "DELETE_SUBNET", cidr, "INFO", "Deleted subnet and allocations.")
    }

    suspend fun saveAllocation(allocation: IpAllocationEntity): Long {
        val id = db.ipamDao().insertAllocation(allocation)
        logAudit("IP_MANAGEMENT", "SAVE_IP_ALLOCATION", allocation.ipAddress, "SUCCESS", "${allocation.hostname} (${allocation.status})")
        return id
    }

    suspend fun deleteAllocation(id: Long, ip: String) {
        db.ipamDao().deleteAllocation(id)
        logAudit("IP_MANAGEMENT", "DELETE_IP_ALLOCATION", ip, "INFO", "Removed IP allocation.")
    }

    suspend fun saveOdp(odp: OltOdpEntity): Long {
        val id = db.oltOnuDao().insertOdp(odp)
        logAudit("OLT_GPON", "SAVE_ODP", odp.odpCode, "SUCCESS", "${odp.ponInterface} (${odp.splitterRatio})")
        return id
    }

    suspend fun deleteOdp(id: Long, code: String) {
        db.oltOnuDao().deleteOdp(id)
        logAudit("OLT_GPON", "DELETE_ODP", code, "INFO", "Removed ODP mapping.")
    }

    suspend fun saveOnu(onu: OnuRecordEntity): Long {
        val id = db.oltOnuDao().insertOnu(onu)
        logAudit("ONU_MONITOR", "SAVE_ONU", onu.serialNumber, "INFO", "ODP=${onu.odpCode} Status=${onu.status} RX=${onu.rxPowerDbm ?: "N/A"}dBm [${onu.sourceMode}]")
        return id
    }

    suspend fun deleteOnu(id: Long, sn: String) {
        db.oltOnuDao().deleteOnu(id)
        logAudit("ONU_MONITOR", "DELETE_ONU", sn, "INFO", "Removed ONU record.")
    }

    suspend fun saveCustomer(customer: CustomerEntity): Long {
        val id = db.customerDao().insert(customer)
        logAudit("CUSTOMER_MONITOR", "SAVE_CUSTOMER", customer.customerCode, "SUCCESS", "${customer.name} (${customer.siteType})")
        return id
    }

    suspend fun updateCustomerStatus(id: Long, status: String, latencyMs: Int?) {
        db.customerDao().updateLiveStatus(id, status, latencyMs, System.currentTimeMillis())
    }

    suspend fun deleteCustomer(id: Long, code: String) {
        db.customerDao().deleteById(id)
        logAudit("CUSTOMER_MONITOR", "DELETE_CUSTOMER", code, "INFO", "Removed customer mapping.")
    }

    suspend fun recordDiagnostic(
        module: String,
        target: String,
        summary: String,
        rawOutput: String,
        isSuccess: Boolean,
        durationMs: Long
    ) {
        db.diagnosticResultDao().insert(
            DiagnosticResultEntity(
                module = module,
                target = target,
                summary = summary,
                rawOutput = rawOutput.take(8000),
                isSuccess = isSuccess,
                durationMs = durationMs
            )
        )
        logAudit(
            module = module,
            action = "RUN_DIAGNOSTIC",
            target = target,
            status = if (isSuccess) "SUCCESS" else "WARNING",
            details = summary
        )
    }

    suspend fun saveConfigSnapshot(deviceLabel: String, host: String, protocol: String, payload: String) {
        db.configSnapshotDao().insert(
            ConfigSnapshotEntity(
                deviceLabel = deviceLabel,
                host = host,
                protocol = protocol,
                snapshotPayload = payload
            )
        )
        logAudit("ROLLBACK_SNAPSHOT", "SNAPSHOT_SAVED", host, "SUCCESS", "Pre-change backup captured for $deviceLabel ($protocol).")
    }

    suspend fun logAudit(
        module: String,
        action: String,
        target: String,
        status: String,
        details: String
    ) {
        db.auditLogDao().insert(
            AuditLogEntity(
                module = module,
                action = action,
                target = target,
                status = status,
                details = details
            )
        )
    }

    suspend fun clearAuditLogs() {
        db.auditLogDao().clearAll()
    }
}
