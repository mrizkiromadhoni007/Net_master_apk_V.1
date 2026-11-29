package com.example.ui.viewmodel

import android.content.Context
import com.example.core.ops.BackupRestoreManager
import com.example.core.ops.ReportGenerator
import com.example.core.security.CryptoManager
import com.example.core.security.KeystoreCryptoManager
import com.example.data.db.ToolkitDatabase
import com.example.data.repository.ToolkitRepository

class ToolkitAppContainer(context: Context) {
    val database: ToolkitDatabase = ToolkitDatabase.getInstance(context)
    val cryptoManager: CryptoManager = KeystoreCryptoManager()
    val repository: ToolkitRepository = ToolkitRepository(database, cryptoManager)
    val backupRestoreManager: BackupRestoreManager = BackupRestoreManager(database)
    val reportGenerator: ReportGenerator = ReportGenerator(database)
}
