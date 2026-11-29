package com.example.ui.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ops.BackupRestoreManager
import com.example.core.ops.NotificationHelper
import com.example.core.ops.ReportFormat
import com.example.core.ops.ReportGenerator
import com.example.core.security.CryptoManager
import com.example.data.db.AuditLogEntity
import com.example.data.db.ConfigSnapshotEntity
import com.example.data.db.CustomerEntity
import com.example.data.db.DiagnosticResultEntity
import com.example.data.db.ManagedDeviceEntity
import com.example.data.db.OnuRecordEntity
import com.example.data.repository.ToolkitRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OpsUiState(
    val darkThemeEnabled: Boolean = true,
    val keystoreReady: Boolean = false,
    val reportPreview: String = "",
    val lastShareUri: Uri? = null,
    val lastReportFormat: ReportFormat = ReportFormat.MARKDOWN,
    val backupJsonPreview: String = "",
    val opsMessage: String? = null,
    val opsError: String? = null,
    val notificationPermissionGranted: Boolean = false
)

class OpsViewModel(
    private val repository: ToolkitRepository,
    private val cryptoManager: CryptoManager,
    private val backupManager: BackupRestoreManager,
    private val reportGenerator: ReportGenerator
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        OpsUiState(keystoreReady = cryptoManager.isHardwareKeystoreAvailable())
    )
    val uiState: StateFlow<OpsUiState> = _uiState.asStateFlow()

    val devices: StateFlow<List<ManagedDeviceEntity>> = repository.devices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val onus: StateFlow<List<OnuRecordEntity>> = repository.onus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = repository.customers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentDiagnostics: StateFlow<List<DiagnosticResultEntity>> = repository.recentDiagnostics
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = repository.auditLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val configSnapshots: StateFlow<List<ConfigSnapshotEntity>> = repository.configSnapshots
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun toggleDarkTheme() {
        _uiState.update { it.copy(darkThemeEnabled = !it.darkThemeEnabled) }
    }

    fun refreshNotificationStatus(context: Context) {
        _uiState.update {
            it.copy(notificationPermissionGranted = NotificationHelper.hasNotificationPermission(context))
        }
    }

    fun sendTestNotification(context: Context, critical: Boolean) {
        val sent = NotificationHelper.sendNotification(
            context = context,
            notificationId = if (critical) 9001 else 9002,
            title = if (critical) "NOC Critical Alert Test" else "NOC Diagnostic Update",
            body = if (critical) "Simulated threshold check: Optical RX < -28.0 dBm notification channel verified." else "Notification channel verified for IT Net Toolkit.",
            isCriticalAlert = critical
        )
        viewModelScope.launch {
            repository.logAudit(
                module = "NOTIFICATIONS",
                action = "TEST_NOTIFICATION",
                target = if (critical) "CHANNEL_ALERTS" else "CHANNEL_DIAGNOSTICS",
                status = if (sent) "SUCCESS" else "WARNING",
                details = if (sent) "Notification dispatched." else "Notification permission denied or disabled in OS settings."
            )
        }
        _uiState.update {
            it.copy(
                opsMessage = if (sent) "Notification dispatched to Android system tray." else "Grant notification permission first.",
                notificationPermissionGranted = NotificationHelper.hasNotificationPermission(context)
            )
        }
    }

    fun generateReport(
        context: Context,
        siteName: String,
        engineerName: String,
        format: ReportFormat,
        includeDiagnostics: Boolean,
        includeInventory: Boolean,
        includeAudit: Boolean
    ) {
        viewModelScope.launch {
            runCatching {
                val content = reportGenerator.generateReportContent(
                    siteName, engineerName, format, includeDiagnostics, includeInventory, includeAudit
                )
                val uri = reportGenerator.writeTempReportFile(context, content, format)
                Pair(content, uri)
            }.onSuccess { (content, uri) ->
                _uiState.update {
                    it.copy(
                        reportPreview = content,
                        lastShareUri = uri,
                        lastReportFormat = format,
                        opsMessage = "Generated ${format.label} report (${content.length} chars).",
                        opsError = null
                    )
                }
                repository.logAudit("REPORT_GENERATOR", "GENERATE_${format.name}", siteName.ifBlank { "Site" }, "SUCCESS", "Exported ${content.length} bytes.")
            }.onFailure { err ->
                _uiState.update { it.copy(opsError = err.message) }
            }
        }
    }

    fun prepareBackupJson(onReady: (String) -> Unit = {}) {
        viewModelScope.launch {
            runCatching { backupManager.exportToJson() }
                .onSuccess { json ->
                    _uiState.update { it.copy(backupJsonPreview = json, opsMessage = "Backup JSON generated (${json.length} bytes).", opsError = null) }
                    repository.logAudit("BACKUP_RESTORE", "EXPORT_JSON", "SQLite", "SUCCESS", "Generated JSON snapshot (${json.length} bytes).")
                    onReady(json)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(opsError = err.message) }
                }
        }
    }

    fun restoreFromJson(jsonText: String, replaceExisting: Boolean) {
        viewModelScope.launch {
            runCatching { backupManager.importFromJson(jsonText, replaceExisting) }
                .onSuccess { sum ->
                    val msg = "Restored ${sum.devicesRestored} devices, ${sum.subnetsRestored} subnets, ${sum.odpsRestored} ODPs, ${sum.onusRestored} ONUs, ${sum.customersRestored} customers."
                    _uiState.update { it.copy(opsMessage = msg, opsError = null) }
                    repository.logAudit("BACKUP_RESTORE", "RESTORE_JSON", "SQLite", "CONFIRMED_CHANGE", msg)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(opsError = "Restore failed: ${err.message}") }
                    repository.logAudit("BACKUP_RESTORE", "RESTORE_ERROR", "SQLite", "ERROR", err.message ?: "Invalid JSON")
                }
        }
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            repository.clearAuditLogs()
            _uiState.update { it.copy(opsMessage = "Audit log cleared.") }
        }
    }
}
