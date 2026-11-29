package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ManagedDeviceEntity::class,
        IpSubnetEntity::class,
        IpAllocationEntity::class,
        OltOdpEntity::class,
        OnuRecordEntity::class,
        CustomerEntity::class,
        DiagnosticResultEntity::class,
        AuditLogEntity::class,
        ConfigSnapshotEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class ToolkitDatabase : RoomDatabase() {
    abstract fun managedDeviceDao(): ManagedDeviceDao
    abstract fun ipamDao(): IpamDao
    abstract fun oltOnuDao(): OltOnuDao
    abstract fun customerDao(): CustomerDao
    abstract fun diagnosticResultDao(): DiagnosticResultDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun configSnapshotDao(): ConfigSnapshotDao

    companion object {
        @Volatile
        private var INSTANCE: ToolkitDatabase? = null

        fun getInstance(context: Context): ToolkitDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    ToolkitDatabase::class.java,
                    "it_net_toolkit.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
