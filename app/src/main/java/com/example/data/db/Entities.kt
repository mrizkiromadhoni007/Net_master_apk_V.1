package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "managed_devices")
data class ManagedDeviceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String, // MIKROTIK, MODEM, OLT, CCTV_NVR, PRINTER, COMPUTER
    val vendor: String,
    val model: String,
    val host: String,
    val port: Int,
    val protocol: String,
    val username: String,
    val encryptedPassword: String,
    val passwordIv: String,
    val notes: String = "",
    val lastStatus: String = "UNVERIFIED",
    val lastCheckedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "ip_subnets")
data class IpSubnetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cidr: String,
    val label: String,
    val vlanId: Int? = null,
    val gateway: String = "",
    val location: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "ip_allocations",
    foreignKeys = [
        ForeignKey(
            entity = IpSubnetEntity::class,
            parentColumns = ["id"],
            childColumns = ["subnetId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("subnetId")]
)
data class IpAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subnetId: Long,
    val ipAddress: String,
    val hostname: String,
    val macAddress: String = "",
    val assignedTo: String = "",
    val status: String = "RESERVED", // RESERVED, ACTIVE, STATIC, GATEWAY
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "olt_odps")
data class OltOdpEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val odpCode: String,
    val oltHost: String,
    val ponInterface: String,
    val splitterRatio: String = "1:8",
    val capacity: Int = 8,
    val location: String = "",
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "onu_records")
data class OnuRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val odpCode: String,
    val oltHost: String,
    val ponInterface: String,
    val onuIndex: Int,
    val serialNumber: String,
    val vendor: String,
    val vlanId: Int,
    val rxPowerDbm: Double? = null,
    val txPowerDbm: Double? = null,
    val status: String = "UNKNOWN", // ONLINE, OFFLINE, LOS, UNKNOWN
    val sourceMode: String = "FIELD_RECORDED", // LIVE_OLT or FIELD_RECORDED
    val lastPolledAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "customers")
data class CustomerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val customerCode: String,
    val name: String,
    val siteType: String, // CORPORATE, HOTEL, ISP, RTRW_NET, PUBLIC
    val servicePlan: String,
    val pppoeUsername: String = "",
    val assignedIp: String = "",
    val onuSerial: String = "",
    val odpCode: String = "",
    val status: String = "UNKNOWN", // ONLINE, OFFLINE, LOS, SUSPENDED, UNKNOWN
    val lastLatencyMs: Int? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "diagnostic_results")
data class DiagnosticResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val module: String,
    val target: String,
    val summary: String,
    val rawOutput: String,
    val isSuccess: Boolean,
    val durationMs: Long,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val module: String,
    val action: String,
    val target: String,
    val status: String, // INFO, SUCCESS, WARNING, ERROR, CONFIRMED_CHANGE
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "config_snapshots")
data class ConfigSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceLabel: String,
    val host: String,
    val protocol: String,
    val snapshotPayload: String,
    val createdAt: Long = System.currentTimeMillis()
)
