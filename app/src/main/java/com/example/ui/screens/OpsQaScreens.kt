package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.ops.FeatureCompatibilityRegistry
import com.example.core.ops.QcState
import com.example.core.ops.ReportFormat
import com.example.ui.components.BannerAlert
import com.example.ui.components.ConfigConfirmationDialog
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.MonoMetricRow
import com.example.ui.components.NocCard
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusTone
import com.example.ui.components.TerminalOutputBox
import com.example.ui.viewmodel.OpsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportGeneratorScreen(
    viewModel: OpsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var siteName by remember { mutableStateOf("Corporate NOC Site A") }
    var engineerName by remember { mutableStateOf("Field Network Engineer") }
    var format by remember { mutableStateOf(ReportFormat.MARKDOWN) }
    var incDiag by remember { mutableStateOf(true) }
    var incInv by remember { mutableStateOf(true) }
    var incAudit by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Report Generator", "M19 • Export MD, CSV & HTML", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Engineering Report Options", icon = Icons.Filled.FactCheck) {
                    OutlinedTextField(value = siteName, onValueChange = { siteName = it }, label = { Text("Site / Client Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = engineerName, onValueChange = { engineerName = it }, label = { Text("Technician / Engineer") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    FlowRow(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReportFormat.entries.forEach { f ->
                            FilterChip(selected = format == f, onClick = { format = f }, label = { Text(f.label) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = incDiag, onCheckedChange = { incDiag = it })
                        Text("Diagnostics", style = MaterialTheme.typography.bodySmall)
                        Checkbox(checked = incInv, onCheckedChange = { incInv = it })
                        Text("OLT/ONU/Customers", style = MaterialTheme.typography.bodySmall)
                        Checkbox(checked = incAudit, onCheckedChange = { incAudit = it })
                        Text("Audit", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.generateReport(context, siteName, engineerName, format, incDiag, incInv, incAudit) },
                            modifier = Modifier.weight(1f).testTag("report_generate_button")
                        ) { Text("Generate Report") }
                        if (state.lastShareUri != null) {
                            OutlinedButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = state.lastReportFormat.mimeType
                                        putExtra(Intent.EXTRA_STREAM, state.lastShareUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share Field Report"))
                                },
                                modifier = Modifier.weight(0.7f)
                            ) {
                                androidx.compose.material3.Icon(Icons.Filled.Share, contentDescription = null)
                                Text(" Share")
                            }
                        }
                    }
                }

                state.opsMessage?.let { BannerAlert(it, StatusTone.SUCCESS) }
                state.opsError?.let { BannerAlert(it, StatusTone.ERROR) }

                if (state.reportPreview.isNotBlank()) {
                    NocCard(title = "Report Preview") {
                        TerminalOutputBox(state.reportPreview.lines().take(120))
                    }
                }
            }
        }
    }
}

@Composable
fun BackupRestoreScreen(
    viewModel: OpsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingJsonImport by remember { mutableStateOf<String?>(null) }
    var replaceMode by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.prepareBackupJson { json ->
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText()
            if (!content.isNullOrBlank()) {
                pendingJsonImport = content
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Backup & Restore", "M20 • SQLite JSON Export/Import (SAF)", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                BannerAlert(
                    "Android Keystore-encrypted passwords are bound to this hardware keystore and omitted from portable JSON backups.",
                    StatusTone.INFO
                )

                NocCard(title = "SQLite Database Backup & Restore", icon = Icons.Filled.Backup) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = replaceMode, onCheckedChange = { replaceMode = it })
                        Text("Replace existing SQLite tables on restore", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { exportLauncher.launch("it_net_toolkit_backup.json") },
                            modifier = Modifier.weight(1f).testTag("backup_export_button")
                        ) { Text("Export JSON") }
                        OutlinedButton(
                            onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                            modifier = Modifier.weight(1f).testTag("backup_import_button")
                        ) { Text("Restore JSON") }
                    }
                    OutlinedButton(
                        onClick = { viewModel.prepareBackupJson() },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) { Text("Preview Backup JSON") }
                }

                state.opsMessage?.let { BannerAlert(it, StatusTone.SUCCESS) }
                state.opsError?.let { BannerAlert(it, StatusTone.ERROR) }

                if (state.backupJsonPreview.isNotBlank()) {
                    TerminalOutputBox(state.backupJsonPreview.lines().take(80))
                }
            }
        }
    }

    pendingJsonImport?.let { json ->
        ConfigConfirmationDialog(
            visible = true,
            title = "Confirm SQLite Database Restore",
            targetSummary = if (replaceMode) "REPLACE all current devices, subnets, ODPs, ONUs, and customers from backup JSON." else "MERGE backup JSON entries into existing SQLite database.",
            rollbackNote = "Consider exporting a current JSON backup before replacing tables.",
            onConfirm = {
                pendingJsonImport = null
                viewModel.restoreFromJson(json, replaceMode)
            },
            onDismiss = { pendingJsonImport = null }
        )
    }
}

@Composable
fun AuditLogScreen(
    viewModel: OpsViewModel,
    onBack: () -> Unit
) {
    val logs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val snapshots by viewModel.configSnapshots.collectAsStateWithLifecycle()
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Audit Log & Rollback", "M21 • Action Trail & Pre-Change Snapshots", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(
                    title = "Pre-Change Config Snapshots (${snapshots.size})",
                    subtitle = "Captured automatically before WAN/Modem/MikroTik mutations"
                ) {
                    if (snapshots.isEmpty()) {
                        Text("No configuration snapshots recorded yet.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        snapshots.take(10).forEach { snap ->
                            MonoMetricRow("${snap.deviceLabel} (${snap.protocol})", fmt.format(Date(snap.createdAt)))
                        }
                    }
                }

                NocCard(
                    title = "Audit Trail (${logs.size})",
                    icon = Icons.Filled.History,
                    badgeText = "SQLITE",
                    badgeTone = StatusTone.INFO
                ) {
                    OutlinedButton(
                        onClick = { viewModel.clearAuditLogs() },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) { Text("Clear Audit Logs") }
                    TerminalOutputBox(
                        lines = logs.map { l ->
                            "[${fmt.format(Date(l.timestamp))}] ${l.module}/${l.action} | ${l.target} | ${l.status} -> ${l.details}"
                        },
                        emptyHint = "No audit events recorded."
                    )
                }
            }
        }
    }
}

@Composable
fun NotificationSystemScreen(
    viewModel: OpsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshNotificationStatus(context)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshNotificationStatus(context)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Notification System", "M22 • LOS, Attenuation & Scan Alerts", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(
                    title = "Android Notification Channels",
                    icon = Icons.Filled.NotificationsActive,
                    badgeText = if (state.notificationPermissionGranted) "ENABLED" else "PERMISSION NEEDED",
                    badgeTone = if (state.notificationPermissionGranted) StatusTone.SUCCESS else StatusTone.WARNING
                ) {
                    MonoMetricRow("Channel 1", "it_toolkit_alerts (HIGH — ONU LOS / Customer Down)")
                    MonoMetricRow("Channel 2", "it_toolkit_diagnostics (DEFAULT — Subnet Scan Complete)")

                    if (!state.notificationPermissionGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        Button(
                            onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("notif_grant_button")
                        ) { Text("Request Notification Permission (Android 13+)") }
                    }

                    Row(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.sendTestNotification(context, critical = true) },
                            modifier = Modifier.weight(1f).testTag("notif_test_critical")
                        ) { Text("Test LOS Alert") }
                        OutlinedButton(
                            onClick = { viewModel.sendTestNotification(context, critical = false) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Test Info Alert") }
                    }
                }

                state.opsMessage?.let { BannerAlert(it, StatusTone.INFO) }
            }
        }
    }
}

@Composable
fun CompatibilityDocsScreen(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Compatibility & QC Docs", "22-Module Status, Schema & Limitations", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Feature Compatibility Matrix (22 Modules)") {
                    FeatureCompatibilityRegistry.entries.forEach { e ->
                        val tone = when (e.status) {
                            QcState.TESTED -> StatusTone.SUCCESS
                            QcState.IMPLEMENTED -> StatusTone.INFO
                            QcState.PARTIAL -> StatusTone.WARNING
                            QcState.NOT_SUPPORTED -> StatusTone.ERROR
                        }
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("M${e.number}. ${e.moduleName}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                StatusChip(e.status.label, tone)
                            }
                            Text(e.protocolDetails, style = MaterialTheme.typography.bodySmall)
                            Text("Note: ${e.limitations}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                NocCard(title = "Known Limitations & Hardware Notes") {
                    FeatureCompatibilityRegistry.knownLimitations.forEachIndexed { idx, lim ->
                        Text("${idx + 1}. $lim", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }

                NocCard(title = "SQLite Database Schema (Room v1)") {
                    TerminalOutputBox(
                        listOf(
                            "1. managed_devices (id, name, category, vendor, model, host, port, protocol, username, encryptedPassword, passwordIv)",
                            "2. ip_subnets (id, cidr, label, vlanId, gateway, location)",
                            "3. ip_allocations (id, subnetId FK->ip_subnets, ipAddress, hostname, macAddress, assignedTo, status)",
                            "4. olt_odps (id, odpCode, oltHost, ponInterface, splitterRatio, capacity, location)",
                            "5. onu_records (id, odpCode, oltHost, ponInterface, onuIndex, serialNumber, vlanId, rxPowerDbm, txPowerDbm, status, sourceMode)",
                            "6. customers (id, customerCode, name, siteType, servicePlan, pppoeUsername, assignedIp, onuSerial, odpCode, status, lastLatencyMs)",
                            "7. diagnostic_results (id, module, target, summary, rawOutput, isSuccess, durationMs, timestamp)",
                            "8. audit_logs (id, module, action, target, status, details, timestamp)",
                            "9. config_snapshots (id, deviceLabel, host, protocol, snapshotPayload, createdAt)"
                        )
                    )
                }
            }
        }
    }
}
