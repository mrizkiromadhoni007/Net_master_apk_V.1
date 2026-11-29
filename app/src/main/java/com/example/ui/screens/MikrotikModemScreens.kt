package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.mikrotik.RouterOsSection
import com.example.core.modem.CapabilitySupport
import com.example.core.modem.ModemMultiVendorEngine
import com.example.core.modem.WanConfigRequest
import com.example.core.modem.WanMode
import com.example.ui.components.BannerAlert
import com.example.ui.components.ConfigConfirmationDialog
import com.example.ui.components.LoadingBar
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.MonoMetricRow
import com.example.ui.components.NocCard
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusTone
import com.example.ui.components.TerminalOutputBox
import com.example.ui.viewmodel.InfraViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MikrotikApiScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val devices by viewModel.savedDevices.collectAsStateWithLifecycle()
    val mikrotiks = devices.filter { it.category == "MIKROTIK" }

    var profileName by remember { mutableStateOf("Core MikroTik") }
    var host by remember { mutableStateOf("192.168.88.1") }
    var port by remember { mutableStateOf("8728") }
    var useSsl by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("admin") }
    var password by remember { mutableStateOf("") }
    var selectedSection by remember { mutableStateOf(RouterOsSection.RESOURCE) }
    var confirmBackup by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("MikroTik RouterOS API", "M13 • v6 & v7 (8728 / SSL 8729)", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                if (mikrotiks.isNotEmpty()) {
                    NocCard(title = "Saved Keystore Vault Routers (${mikrotiks.size})") {
                        mikrotiks.forEach { dev ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.name, style = MaterialTheme.typography.titleSmall)
                                    Text("${dev.host}:${dev.port} (${dev.protocol}) • user=${dev.username}", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(onClick = {
                                    profileName = dev.name
                                    host = dev.host
                                    port = dev.port.toString()
                                    useSsl = dev.protocol == "API_SSL"
                                    username = dev.username
                                    password = viewModel.decryptPassword(dev)
                                }) { Text("Load") }
                                IconButton(onClick = { viewModel.deleteDevice(dev) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete router profile")
                                }
                            }
                        }
                    }
                }

                NocCard(title = "RouterOS API Connection", icon = Icons.Filled.Router) {
                    OutlinedTextField(
                        value = profileName,
                        onValueChange = { profileName = it },
                        label = { Text("Router Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = { Text("Router IP / Host") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("mikrotik_host_input")
                        )
                        OutlinedTextField(
                            value = port,
                            onValueChange = { port = it },
                            label = { Text("Port") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.45f)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Checkbox(
                            checked = useSsl,
                            onCheckedChange = {
                                useSsl = it
                                port = if (it) "8729" else "8728"
                            }
                        )
                        Text("Use API-SSL (TLS port 8729)", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = { Text("Username") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("mikrotik_user_input")
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password (Keystore Encrypted)") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("mikrotik_pass_input")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.saveDeviceProfile(
                                    name = profileName,
                                    category = "MIKROTIK",
                                    vendor = "MikroTik",
                                    model = "RouterOS v6/v7",
                                    host = host,
                                    port = port.toIntOrNull() ?: 8728,
                                    protocol = if (useSsl) "API_SSL" else "API",
                                    username = username,
                                    password = password
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("mikrotik_save_button")
                        ) {
                            Text("Save to Vault")
                        }
                        Button(
                            onClick = {
                                if (selectedSection == RouterOsSection.BACKUP) {
                                    confirmBackup = true
                                } else {
                                    viewModel.queryMikrotik(host, port, useSsl, username, password, selectedSection)
                                }
                            },
                            enabled = !state.mikrotikLoading,
                            modifier = Modifier.weight(1f).testTag("mikrotik_run_button")
                        ) {
                            Text("Execute Query")
                        }
                    }
                }

                NocCard(title = "RouterOS Modules") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RouterOsSection.entries.forEach { sec ->
                            FilterChip(
                                selected = selectedSection == sec,
                                onClick = { selectedSection = sec },
                                label = { Text(sec.label) }
                            )
                        }
                    }
                }

                LoadingBar(state.mikrotikLoading, "Connecting to RouterOS API $host:$port...")
                state.mikrotikStatusMessage?.let { msg ->
                    val ok = state.mikrotikResult?.success == true
                    BannerAlert(msg, if (ok) StatusTone.SUCCESS else StatusTone.WARNING)
                }

                state.mikrotikResult?.let { res ->
                    if (res.sentences.isNotEmpty()) {
                        TerminalOutputBox(
                            lines = res.sentences.filter { it.type == "!re" }.take(60).mapIndexed { i, s ->
                                "#${i + 1} " + s.attributes.entries.joinToString(" | ") { "${it.key}=${it.value}" }
                            }.ifEmpty {
                                res.sentences.map { "${it.type} ${it.attributes}" }
                            }
                        )
                    }
                }
            }
        }
    }

    ConfigConfirmationDialog(
        visible = confirmBackup,
        title = "Trigger RouterOS System Backup?",
        targetSummary = "Run /system/backup/save on $host:$port.",
        rollbackNote = "Creates a .backup file on router flash storage without altering running config.",
        onConfirm = {
            confirmBackup = false
            viewModel.queryMikrotik(host, port, useSsl, username, password, RouterOsSection.BACKUP)
        },
        onDismiss = { confirmBackup = false }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ModemManagementScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedVendor by remember { mutableStateOf("ZTE") }
    var host by remember { mutableStateOf("192.168.1.1") }
    var port by remember { mutableStateOf("80") }
    var useHttps by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pendingAction by remember { mutableStateOf<String?>(null) }

    val profile = ModemMultiVendorEngine.vendorProfiles.first { it.vendorId == selectedVendor }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Modem Multi-Vendor", "M14 • ZTE, Huawei, FiberHome, TP-Link, Nokia", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Select Modem / ONT Vendor", icon = Icons.Filled.SettingsEthernet) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ModemMultiVendorEngine.vendorProfiles.forEach { p ->
                            FilterChip(
                                selected = selectedVendor == p.vendorId,
                                onClick = {
                                    selectedVendor = p.vendorId
                                    port = p.defaultPort.toString()
                                    useHttps = p.defaultPort == 443
                                },
                                label = { Text(p.vendorId) }
                            )
                        }
                    }
                    Text(
                        text = "${profile.displayName} (${profile.models})",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Text(
                        text = profile.verificationNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                // Vendor Capability Matrix
                NocCard(title = "Protocol Capability (${profile.vendorId})") {
                    MonoMetricRow("Transport", profile.protocolMethod)
                    CapabilityRow("Read WAN", profile.readWan)
                    CapabilityRow("Edit WAN / PPPoE / DHCP / Static", profile.editWan)
                    CapabilityRow("VLAN / DNS / LAN / Wi-Fi", profile.vlanDnsLanWifi)
                    CapabilityRow("Reboot", profile.reboot)
                    CapabilityRow("Backup / Restore", profile.backupRestore)
                }

                NocCard(title = "Gateway Authentication & Probe") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = host, onValueChange = { host = it },
                            label = { Text("Modem IP") }, singleLine = true, modifier = Modifier.weight(1f).testTag("modem_host_input")
                        )
                        OutlinedTextField(
                            value = port, onValueChange = { port = it },
                            label = { Text("Port") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.4f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Checkbox(checked = useHttps, onCheckedChange = { useHttps = it; port = if (it) "443" else "80" })
                        Text("Use HTTPS", style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = username, onValueChange = { username = it },
                            label = { Text("Admin Username") }, singleLine = true, modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = password, onValueChange = { password = it },
                            label = { Text("Admin Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.probeModem(selectedVendor, host, port, useHttps, username, password) },
                            enabled = !state.modemLoading,
                            modifier = Modifier.weight(1f).testTag("modem_probe_button")
                        ) { Text("Probe & Read") }
                        OutlinedButton(
                            onClick = { pendingAction = "REBOOT" },
                            enabled = !state.modemLoading,
                            modifier = Modifier.weight(1f)
                        ) { Text("Reboot Modem") }
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { pendingAction = "READ_BACKUP" },
                            enabled = !state.modemLoading,
                            modifier = Modifier.weight(1f)
                        ) { Text("Backup Snapshot") }
                        OutlinedButton(
                            onClick = { pendingAction = "VERIFY_SESSION" },
                            enabled = !state.modemLoading,
                            modifier = Modifier.weight(1f)
                        ) { Text("Auth Session Test") }
                    }
                }

                LoadingBar(state.modemLoading, "Connecting to $selectedVendor gateway $host:$port...")
                state.modemActionLog?.let { BannerAlert(it, StatusTone.INFO) }

                state.modemProbe?.let { probe ->
                    NocCard(
                        title = "Gateway Probe Output",
                        badgeText = probe.detectedSignature,
                        badgeTone = if (probe.reachable) StatusTone.SUCCESS else StatusTone.ERROR
                    ) {
                        probe.extractedSummary.forEach { (k, v) -> MonoMetricRow(k, v) }
                        if (probe.rawSnippet.isNotBlank()) {
                            TerminalOutputBox(listOf(probe.rawSnippet))
                        }
                    }
                }
            }
        }
    }

    pendingAction?.let { act ->
        ConfigConfirmationDialog(
            visible = true,
            title = "Confirm Modem Action: $act",
            targetSummary = "Execute '$act' on $selectedVendor ($host:$port) using authenticated session (no auth bypass).",
            rollbackNote = "Pre-change HTML/gateway snapshot will be captured to SQLite before execution.",
            onConfirm = {
                pendingAction = null
                viewModel.executeModemConfirmedAction(selectedVendor, host, port, useHttps, username, password, act)
            },
            onDismiss = { pendingAction = null }
        )
    }
}

@Composable
private fun CapabilityRow(label: String, support: CapabilitySupport) {
    val (txt, tone) = when (support) {
        CapabilitySupport.SUPPORTED -> "Supported" to StatusTone.SUCCESS
        CapabilitySupport.PARTIAL -> "Partial (Firmware-Dep.)" to StatusTone.WARNING
        CapabilitySupport.UNSUPPORTED -> "Not Supported" to StatusTone.ERROR
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        StatusChip(txt, tone)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WanConfigurationScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var targetType by remember { mutableStateOf("MIKROTIK") } // MIKROTIK or MODEM
    var vendorId by remember { mutableStateOf("ZTE") }
    var host by remember { mutableStateOf("192.168.88.1") }
    var port by remember { mutableStateOf("8728") }
    var iface by remember { mutableStateOf("ether1") }
    var adminUser by remember { mutableStateOf("admin") }
    var adminPass by remember { mutableStateOf("") }

    var wanMode by remember { mutableStateOf(WanMode.PPPOE) }
    var vlanId by remember { mutableStateOf("100") }
    var pppoeUser by remember { mutableStateOf("") }
    var pppoePass by remember { mutableStateOf("") }
    var staticIp by remember { mutableStateOf("10.10.10.2") }
    var gateway by remember { mutableStateOf("10.10.10.1") }
    var dns1 by remember { mutableStateOf("8.8.8.8") }
    var dns2 by remember { mutableStateOf("1.1.1.1") }
    var confirmApply by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("WAN Configuration", "M15 • PPPoE, DHCP, Static IP, VLAN & DNS", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Target Device & Transport", icon = Icons.Filled.Tune) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = targetType == "MIKROTIK",
                            onClick = { targetType = "MIKROTIK"; port = "8728" },
                            label = { Text("MikroTik RouterOS") }
                        )
                        FilterChip(
                            selected = targetType == "MODEM",
                            onClick = { targetType = "MODEM"; port = "80" },
                            label = { Text("Multi-Vendor Modem") }
                        )
                    }
                    if (targetType == "MODEM") {
                        FlowRow(modifier = Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ModemMultiVendorEngine.vendorProfiles.forEach { p ->
                                FilterChip(selected = vendorId == p.vendorId, onClick = { vendorId = p.vendorId }, label = { Text(p.vendorId) })
                            }
                        }
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("Target IP") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, singleLine = true, modifier = Modifier.weight(0.45f))
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = adminUser, onValueChange = { adminUser = it }, label = { Text("Admin User") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = adminPass, onValueChange = { adminPass = it }, label = { Text("Admin Pass") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }

                NocCard(title = "WAN Parameters") {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        WanMode.entries.forEach { m ->
                            FilterChip(selected = wanMode == m, onClick = { wanMode = m }, label = { Text(m.label) })
                        }
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = iface, onValueChange = { iface = it }, label = { Text("WAN Interface") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = vlanId, onValueChange = { vlanId = it }, label = { Text("VLAN ID (Optional)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.7f))
                    }
                    when (wanMode) {
                        WanMode.PPPOE -> {
                            Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = pppoeUser, onValueChange = { pppoeUser = it }, label = { Text("PPPoE Username") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = pppoePass, onValueChange = { pppoePass = it }, label = { Text("PPPoE Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                        WanMode.STATIC -> {
                            Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(value = staticIp, onValueChange = { staticIp = it }, label = { Text("Static IPv4") }, singleLine = true, modifier = Modifier.weight(1f))
                                OutlinedTextField(value = gateway, onValueChange = { gateway = it }, label = { Text("Gateway") }, singleLine = true, modifier = Modifier.weight(1f))
                            }
                        }
                        WanMode.DHCP -> {}
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = dns1, onValueChange = { dns1 = it }, label = { Text("Primary DNS") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = dns2, onValueChange = { dns2 = it }, label = { Text("Secondary DNS") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = { confirmApply = true },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("wan_apply_button")
                    ) {
                        Text("Review & Apply WAN Config")
                    }
                }

                state.wanActionLog?.let { BannerAlert(it, StatusTone.INFO) }
            }
        }
    }

    ConfigConfirmationDialog(
        visible = confirmApply,
        title = "Confirm WAN Configuration Change",
        targetSummary = "Apply ${wanMode.label} (VLAN ${vlanId.ifBlank { "Untagged" }}, DNS $dns1) to $targetType at $host:$port.",
        rollbackNote = "A pre-change configuration snapshot will be saved in SQLite before pushing commands.",
        onConfirm = {
            confirmApply = false
            val req = WanConfigRequest(
                mode = wanMode,
                vlanId = vlanId.toIntOrNull(),
                pppoeUsername = pppoeUser,
                pppoePassword = pppoePass,
                staticIp = staticIp,
                gateway = gateway,
                dnsPrimary = dns1,
                dnsSecondary = dns2
            )
            if (targetType == "MIKROTIK") {
                viewModel.applyMikrotikWanConfig(host, port, port == "8729", adminUser, adminPass, iface, req)
            } else {
                viewModel.executeModemConfirmedAction(vendorId, host, port, port == "443", adminUser, adminPass, "APPLY_WAN_${wanMode.name}", req)
            }
        },
        onDismiss = { confirmApply = false }
    )
}
