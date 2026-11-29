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
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.Button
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.olt.OltGponEngine
import com.example.core.olt.OltVendor
import com.example.ui.components.BannerAlert
import com.example.ui.components.ConfigConfirmationDialog
import com.example.ui.components.LoadingBar
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.NocCard
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusTone
import com.example.ui.components.TerminalOutputBox
import com.example.ui.viewmodel.InfraViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OltGponScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val odps by viewModel.odps.collectAsStateWithLifecycle()

    var vendor by remember { mutableStateOf(OltVendor.ZTE) }
    var host by remember { mutableStateOf("10.10.0.2") }
    var port by remember { mutableStateOf("23") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var ponInterface by remember { mutableStateOf("1/1/1") }

    // ONU Registration fields
    var onuIndex by remember { mutableStateOf("1") }
    var serialNumber by remember { mutableStateOf("") }
    var vlanId by remember { mutableStateOf("100") }
    var odpCode by remember { mutableStateOf("ODP-01") }
    var customerName by remember { mutableStateOf("") }
    var confirmReg by remember { mutableStateOf(false) }

    // ODP Inventory fields
    var newOdpCode by remember { mutableStateOf("") }
    var newOdpRatio by remember { mutableStateOf("1:8") }
    var newOdpLoc by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("OLT & GPON Mgmt", "M16 • Telnet CLI, ONU Reg & ODP Mapping", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "OLT Chassis Session (Telnet CLI)", icon = Icons.Filled.Cable) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OltVendor.entries.forEach { v ->
                            FilterChip(selected = vendor == v, onClick = { vendor = v }, label = { Text(v.name) })
                        }
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = host, onValueChange = { host = it }, label = { Text("OLT IP") }, singleLine = true, modifier = Modifier.weight(1f).testTag("olt_host_input"))
                        OutlinedTextField(value = port, onValueChange = { port = it }, label = { Text("Port") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.4f))
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("CLI Username") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text("CLI Password") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = ponInterface,
                        onValueChange = { ponInterface = it },
                        label = { Text("PON Interface (e.g. 1/1/1)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Button(
                        onClick = { viewModel.queryOltLive(context, vendor, host, port, username, password, ponInterface) },
                        enabled = !state.oltLoading,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("olt_query_button")
                    ) {
                        Text("Query Live PON & Optical RX")
                    }
                }

                LoadingBar(state.oltLoading, "Running OLT Telnet session on $host:$port...")
                state.oltActionMessage?.let {
                    BannerAlert(it, if (state.oltSession?.connected == true) StatusTone.SUCCESS else StatusTone.WARNING)
                }

                state.oltSession?.let { sess ->
                    if (sess.rawTranscript.isNotBlank()) {
                        NocCard(title = "OLT CLI Transcript") {
                            TerminalOutputBox(sess.rawTranscript.lines().take(50))
                        }
                    }
                }

                // ONU Registration on OLT
                NocCard(title = "ONU Registration & VLAN Provisioning") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = onuIndex, onValueChange = { onuIndex = it }, label = { Text("ONU ID") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.5f))
                        OutlinedTextField(value = serialNumber, onValueChange = { serialNumber = it }, label = { Text("Serial Number (e.g. ZTEG...)") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = vlanId, onValueChange = { vlanId = it }, label = { Text("Service VLAN") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.6f))
                        OutlinedTextField(value = odpCode, onValueChange = { odpCode = it }, label = { Text("ODP Code") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(
                        value = customerName, onValueChange = { customerName = it },
                        label = { Text("Customer / Line Description") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Button(
                        onClick = { confirmReg = true },
                        enabled = !state.oltLoading && serialNumber.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("olt_register_button")
                    ) {
                        Text("Review & Register ONU")
                    }
                }

                // ODP Mapping (SQLite)
                NocCard(title = "ODP Distribution Mapping (${odps.size})") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = newOdpCode, onValueChange = { newOdpCode = it }, label = { Text("ODP Code (ODP-A01)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = newOdpRatio, onValueChange = { newOdpRatio = it }, label = { Text("Splitter (1:8 / 1:16)") }, singleLine = true, modifier = Modifier.weight(0.7f))
                    }
                    OutlinedTextField(
                        value = newOdpLoc, onValueChange = { newOdpLoc = it },
                        label = { Text("Pole / Street / Floor Location") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    OutlinedButton(
                        onClick = {
                            viewModel.addOdpMapping(newOdpCode, host, ponInterface, newOdpRatio, newOdpLoc)
                            newOdpCode = ""; newOdpLoc = ""
                        },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) { Text("Save ODP Mapping") }

                    odps.forEach { o ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${o.odpCode} (${o.splitterRatio})", style = MaterialTheme.typography.titleSmall)
                                Text("PON ${o.ponInterface} @ ${o.oltHost} • ${o.location}", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { viewModel.deleteOdp(o) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Delete ODP")
                            }
                        }
                    }
                }
            }
        }
    }

    ConfigConfirmationDialog(
        visible = confirmReg,
        title = "Confirm ONU Registration on OLT",
        targetSummary = "Register SN '$serialNumber' as ONU #$onuIndex on PON $ponInterface ($host) with VLAN $vlanId (ODP $odpCode).",
        rollbackNote = "Commands will be audited to SQLite. Verify OLT PON slot availability before applying.",
        onConfirm = {
            confirmReg = false
            viewModel.registerOnuOnOlt(
                vendor = vendor,
                host = host,
                portStr = port,
                username = username,
                password = password,
                ponInterface = ponInterface,
                onuIndex = onuIndex.toIntOrNull() ?: 1,
                serialNumber = serialNumber,
                vlanId = vlanId.toIntOrNull() ?: 100,
                odpCode = odpCode,
                customerName = customerName
            )
        },
        onDismiss = { confirmReg = false }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnuMonitoringScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val onus by viewModel.onus.collectAsStateWithLifecycle()

    var sn by remember { mutableStateOf("") }
    var odp by remember { mutableStateOf("ODP-01") }
    var pon by remember { mutableStateOf("1/1/1") }
    var vlan by remember { mutableStateOf("100") }
    var rxDbm by remember { mutableStateOf("-19.5") }
    var status by remember { mutableStateOf("ONLINE") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("ONU Monitoring", "M17 • Optical RX/TX, LOS & Source Tracking", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Record / Log Field Optical Measurement", icon = Icons.Filled.Analytics) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = sn, onValueChange = { sn = it }, label = { Text("ONU Serial Number") }, singleLine = true, modifier = Modifier.weight(1f).testTag("onu_sn_input"))
                        OutlinedTextField(value = odp, onValueChange = { odp = it }, label = { Text("ODP Code") }, singleLine = true, modifier = Modifier.weight(0.7f))
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = pon, onValueChange = { pon = it }, label = { Text("PON Port") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = vlan, onValueChange = { vlan = it }, label = { Text("VLAN") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(0.6f))
                        OutlinedTextField(value = rxDbm, onValueChange = { rxDbm = it }, label = { Text("RX dBm") }, singleLine = true, modifier = Modifier.weight(0.7f))
                    }
                    FlowRow(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("ONLINE", "OFFLINE", "LOS").forEach { st ->
                            FilterChip(selected = status == st, onClick = { status = st }, label = { Text(st) })
                        }
                    }
                    Button(
                        onClick = {
                            viewModel.addFieldOnuRecord(context, odp, "manual-field", pon, sn, vlan.toIntOrNull() ?: 100, rxDbm.toDoubleOrNull(), status)
                            sn = ""
                        },
                        enabled = sn.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("onu_save_button")
                    ) { Text("Save Field ONU Telemetry") }
                }

                NocCard(
                    title = "Monitored ONUs (${onus.size})",
                    subtitle = "Shows LIVE_OLT vs FIELD_RECORDED origin"
                ) {
                    if (onus.isEmpty()) {
                        Text("No ONUs recorded or polled from OLT yet.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        onus.forEach { onu ->
                            val tone = when (onu.status) {
                                "ONLINE" -> if ((onu.rxPowerDbm ?: -20.0) < -27.0) StatusTone.WARNING else StatusTone.SUCCESS
                                "LOS" -> StatusTone.ERROR
                                "OFFLINE" -> StatusTone.WARNING
                                else -> StatusTone.NEUTRAL
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${onu.serialNumber} • ${onu.odpCode}", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "PON ${onu.ponInterface} | VLAN ${onu.vlanId} | RX=${onu.rxPowerDbm ?: "N/A"} dBm (${OltGponEngine.classifyOpticalSignal(onu.rxPowerDbm)})",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text("Origin: ${onu.sourceMode}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                StatusChip(onu.status, tone)
                                IconButton(onClick = { viewModel.deleteOnu(onu) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete ONU")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomerMonitoringScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val customers by viewModel.customers.collectAsStateWithLifecycle()

    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var siteType by remember { mutableStateOf("ISP") }
    var plan by remember { mutableStateOf("50 Mbps") }
    var pppoe by remember { mutableStateOf("") }
    var ip by remember { mutableStateOf("") }
    var onuSn by remember { mutableStateOf("") }
    var odp by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Customer Monitoring", "M18 • Corporate, Hotel, ISP & RT/RW Net", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Register Customer / Endpoint", icon = Icons.Filled.People) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Customer ID") }, singleLine = true, modifier = Modifier.weight(0.6f).testTag("cust_code_input"))
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name / Hotel Room / Dept") }, singleLine = true, modifier = Modifier.weight(1f).testTag("cust_name_input"))
                    }
                    FlowRow(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("CORPORATE", "HOTEL", "ISP", "RTRW_NET", "PUBLIC").forEach { t ->
                            FilterChip(selected = siteType == t, onClick = { siteType = t }, label = { Text(t) })
                        }
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("CPE / Assigned IPv4") }, singleLine = true, modifier = Modifier.weight(1f).testTag("cust_ip_input"))
                        OutlinedTextField(value = plan, onValueChange = { plan = it }, label = { Text("Package / Bandwidth") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = pppoe, onValueChange = { pppoe = it }, label = { Text("PPPoE User") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = onuSn, onValueChange = { onuSn = it }, label = { Text("ONU SN") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = odp, onValueChange = { odp = it }, label = { Text("ODP") }, singleLine = true, modifier = Modifier.weight(0.7f))
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                viewModel.addCustomer(code, name, siteType, plan, pppoe, ip, onuSn, odp)
                                code = ""; name = ""; pppoe = ""; ip = ""; onuSn = ""; odp = ""
                            },
                            enabled = code.isNotBlank() && name.isNotBlank(),
                            modifier = Modifier.weight(1f).testTag("cust_save_button")
                        ) { Text("Add Customer") }
                        OutlinedButton(
                            onClick = { viewModel.probeAllCustomers(context) },
                            enabled = !state.customerProbeLoading && customers.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("cust_probe_all_button")
                        ) { Text("Probe All IPs") }
                    }
                }

                LoadingBar(state.customerProbeLoading, "Probing customer IPv4 endpoints...")
                state.customerMessage?.let { BannerAlert(it, StatusTone.INFO) }

                NocCard(title = "Monitored Customers (${customers.size})") {
                    if (customers.isEmpty()) {
                        Text("No customer endpoints registered in SQLite.", style = MaterialTheme.typography.bodySmall)
                    } else {
                        customers.forEach { c ->
                            val tone = when (c.status) {
                                "ONLINE" -> StatusTone.SUCCESS
                                "OFFLINE", "LOS" -> StatusTone.ERROR
                                else -> StatusTone.NEUTRAL
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${c.customerCode} • ${c.name} (${c.siteType})", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "IP: ${c.assignedIp.ifBlank { "-" }} | PPPoE: ${c.pppoeUsername.ifBlank { "-" }} | ODP: ${c.odpCode.ifBlank { "-" }} | ${c.lastLatencyMs?.let { "${it}ms" } ?: ""}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                StatusChip(c.status, tone)
                                IconButton(onClick = { viewModel.deleteCustomer(c) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete customer")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
