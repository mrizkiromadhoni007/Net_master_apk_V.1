package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ManagedDeviceDao {
    @Query("SELECT * FROM managed_devices ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<ManagedDeviceEntity>>

    @Query("SELECT * FROM managed_devices WHERE category = :category ORDER BY createdAt DESC")
    fun observeByCategory(category: String): Flow<List<ManagedDeviceEntity>>

    @Query("SELECT * FROM managed_devices")
    suspend fun getAllOnce(): List<ManagedDeviceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(device: ManagedDeviceEntity): Long

    @Update
    suspend fun update(device: ManagedDeviceEntity)

    @Query("DELETE FROM managed_devices WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM managed_devices")
    suspend fun clearAll()
}

@Dao
interface IpamDao {
    @Query("SELECT * FROM ip_subnets ORDER BY createdAt DESC")
    fun observeSubnets(): Flow<List<IpSubnetEntity>>

    @Query("SELECT * FROM ip_allocations WHERE subnetId = :subnetId ORDER BY ipAddress ASC")
    fun observeAllocations(subnetId: Long): Flow<List<IpAllocationEntity>>

    @Query("SELECT * FROM ip_subnets")
    suspend fun getSubnetsOnce(): List<IpSubnetEntity>

    @Query("SELECT * FROM ip_allocations")
    suspend fun getAllocationsOnce(): List<IpAllocationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSubnet(subnet: IpSubnetEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAllocation(allocation: IpAllocationEntity): Long

    @Query("DELETE FROM ip_subnets WHERE id = :id")
    suspend fun deleteSubnet(id: Long)

    @Query("DELETE FROM ip_allocations WHERE id = :id")
    suspend fun deleteAllocation(id: Long)

    @Query("DELETE FROM ip_subnets")
    suspend fun clearSubnets()
}

@Dao
interface OltOnuDao {
    @Query("SELECT * FROM olt_odps ORDER BY odpCode ASC")
    fun observeOdps(): Flow<List<OltOdpEntity>>

    @Query("SELECT * FROM onu_records ORDER BY lastPolledAt DESC")
    fun observeOnus(): Flow<List<OnuRecordEntity>>

    @Query("SELECT * FROM olt_odps")
    suspend fun getOdpsOnce(): List<OltOdpEntity>

    @Query("SELECT * FROM onu_records")
    suspend fun getOnusOnce(): List<OnuRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOdp(odp: OltOdpEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOnu(onu: OnuRecordEntity): Long

    @Query("DELETE FROM olt_odps WHERE id = :id")
    suspend fun deleteOdp(id: Long)

    @Query("DELETE FROM onu_records WHERE id = :id")
    suspend fun deleteOnu(id: Long)

    @Query("DELETE FROM olt_odps")
    suspend fun clearOdps()

    @Query("DELETE FROM onu_records")
    suspend fun clearOnus()
}

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers")
    suspend fun getAllOnce(): List<CustomerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(customer: CustomerEntity): Long

    @Query("UPDATE customers SET status = :status, lastLatencyMs = :latencyMs, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateLiveStatus(id: Long, status: String, latencyMs: Int?, updatedAt: Long)

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM customers")
    suspend fun clearAll()
}

@Dao
interface DiagnosticResultDao {
    @Query("SELECT * FROM diagnostic_results ORDER BY timestamp DESC LIMIT 150")
    fun observeRecent(): Flow<List<DiagnosticResultEntity>>

    @Query("SELECT * FROM diagnostic_results ORDER BY timestamp DESC LIMIT 200")
    suspend fun getRecentOnce(): List<DiagnosticResultEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(result: DiagnosticResultEntity): Long

    @Query("DELETE FROM diagnostic_results")
    suspend fun clearAll()
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 500")
    fun observeAll(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT 500")
    suspend fun getAllOnce(): List<AuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: AuditLogEntity): Long

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Dao
interface ConfigSnapshotDao {
    @Query("SELECT * FROM config_snapshots ORDER BY createdAt DESC LIMIT 100")
    fun observeAll(): Flow<List<ConfigSnapshotEntity>>

    @Query("SELECT * FROM config_snapshots ORDER BY createdAt DESC")
    suspend fun getAllOnce(): List<ConfigSnapshotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: ConfigSnapshotEntity): Long

    @Query("DELETE FROM config_snapshots WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM config_snapshots")
    suspend fun clearAll()
}
