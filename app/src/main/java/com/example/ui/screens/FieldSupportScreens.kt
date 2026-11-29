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
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.BannerAlert
import com.example.ui.components.ConfigConfirmationDialog
import com.example.ui.components.LoadingBar
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.MonoMetricRow
import com.example.ui.components.NocCard
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusTone
import com.example.ui.components.TerminalOutputBox
import com.example.ui.viewmodel.InfraViewModel

@Composable
fun ComputerSupportScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var host by remember { mutableStateOf("192.168.1.10") }
    var macAddress by remember { mutableStateOf("") }
    var broadcastIp by remember { mutableStateOf("255.255.255.255") }
    var confirmWol by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Computer Support", "M9 • Workstation Services, OUI & WoL", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Workstation / Server Probe", icon = Icons.Filled.Computer) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Target Hostname / IPv4") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("comp_host_input")
                    )
                    OutlinedTextField(
                        value = macAddress,
                        onValueChange = { macAddress = it },
                        label = { Text("MAC Address (OUI Lookup & WoL)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("comp_mac_input")
                    )
                    OutlinedTextField(
                        value = broadcastIp,
                        onValueChange = { broadcastIp = it },
                        label = { Text("WoL Broadcast IP") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.runComputerDiagnostics(host, macAddress) },
                            enabled = !state.computerLoading,
                            modifier = Modifier.weight(1f).testTag("comp_probe_button")
                        ) {
                            Text("Probe Services")
                        }
                        OutlinedButton(
                            onClick = { confirmWol = true },
                            modifier = Modifier.weight(1f).testTag("comp_wol_button")
                        ) {
                            Text("Send WoL")
                        }
                    }
                }

                LoadingBar(state.computerLoading, "Probing SSH/SMB/RDP/VNC/WinRM on $host...")
                state.computerError?.let { BannerAlert(it, StatusTone.ERROR) }
                state.wolMessage?.let { BannerAlert(it, StatusTone.SUCCESS) }

                if (state.ouiLookupResult.isNotBlank()) {
                    NocCard(title = "MAC OUI Vendor Identification") {
                        Text(state.ouiLookupResult, style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (state.computerServices.isNotEmpty()) {
                    NocCard(title = "Remote Management Ports") {
                        state.computerServices.forEach { s ->
                            MonoMetricRow(
                                label = "${s.label} (${s.port}/tcp)",
                                value = if (s.reachable) "OPEN (${s.latencyMs}ms)" else "CLOSED"
                            )
                        }
                    }
                }

                if (state.arpEntries.isNotEmpty()) {
                    NocCard(title = "Local ARP Neighbor Table (${state.arpEntries.size})") {
                        TerminalOutputBox(state.arpEntries.entries.map { "${it.key} -> ${it.value}" })
                    }
                }
            }
        }
    }

    ConfigConfirmationDialog(
        visible = confirmWol,
        title = "Send Wake-on-LAN Magic Packet?",
        targetSummary = "Broadcast 102-byte UDP/9 Magic Packet to MAC '$macAddress' via $broadcastIp.",
        rollbackNote = "Wake-on-LAN powers on sleeping/off NICs; verify MAC before broadcasting.",
        onConfirm = {
            confirmWol = false
            viewModel.sendWakeOnLan(macAddress, broadcastIp)
        },
        onDismiss = { confirmWol = false }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CctvSupportScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var host by remember { mutableStateOf("192.168.1.64") }
    var rtspPort by remember { mutableStateOf("554") }
    var streamPath by remember { mutableStateOf("/Streaming/Channels/101") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("CCTV & NVR Support", "M10 • RTSP 554 & ONVIF Discovery", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "RTSP & NVR Stream Probe", icon = Icons.Filled.Videocam) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Camera / NVR IPv4") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("cctv_host_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = rtspPort,
                            onValueChange = { rtspPort = it },
                            label = { Text("RTSP Port (554)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.4f)
                        )
                        OutlinedTextField(
                            value = streamPath,
                            onValueChange = { streamPath = it },
                            label = { Text("Stream Path") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FlowRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(selected = false, onClick = { streamPath = "/Streaming/Channels/101" }, label = { Text("Hikvision") })
                        FilterChip(selected = false, onClick = { streamPath = "/cam/realmonitor?channel=1&subtype=0" }, label = { Text("Dahua") })
                        FilterChip(selected = false, onClick = { streamPath = "/live/ch00_0" }, label = { Text("Generic") })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.probeRtspAndPorts(host, rtspPort, streamPath) },
                            enabled = !state.cctvLoading,
                            modifier = Modifier.weight(1f).testTag("cctv_rtsp_button")
                        ) {
                            Text("Probe RTSP")
                        }
                        OutlinedButton(
                            onClick = { viewModel.runOnvifDiscovery() },
                            enabled = !state.cctvLoading,
                            modifier = Modifier.weight(1f).testTag("cctv_onvif_button")
                        ) {
                            Text("ONVIF Scan")
                        }
                    }
                }

                LoadingBar(state.cctvLoading, "Running RTSP / ONVIF WS-Discovery probe...")
                state.cctvError?.let { BannerAlert(it, StatusTone.ERROR) }

                state.rtspResult?.let { res ->
                    NocCard(
                        title = "RTSP Handshake (${res.host}:${res.port})",
                        badgeText = if (res.reachable) "REACHABLE" else "FAILED",
                        badgeTone = if (res.reachable) StatusTone.SUCCESS else StatusTone.ERROR
                    ) {
                        MonoMetricRow("Status Line", res.statusLine)
                        MonoMetricRow("RTSP Methods", res.supportedMethods)
                        MonoMetricRow("Server Header", res.serverHeader)
                    }
                    if (res.rawHeaders.isNotEmpty()) {
                        TerminalOutputBox(res.rawHeaders)
                    }
                }

                if (state.onvifDevices.isNotEmpty()) {
                    NocCard(title = "ONVIF Discovered Transmitters (${state.onvifDevices.size})") {
                        TerminalOutputBox(state.onvifDevices)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PrinterSupportScreen(
    viewModel: InfraViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var host by remember { mutableStateOf("192.168.1.50") }
    var protocol by remember { mutableStateOf("RAW_9100") }
    var queue by remember { mutableStateOf("lp") }
    var confirmTestPage by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Printer Support", "M11 • RAW 9100, IPP 631 & LPR 515", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Network Printer Diagnostics", icon = Icons.Filled.Print) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Printer IPv4 / Hostname") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("printer_host_input")
                    )
                    FlowRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(selected = protocol == "RAW_9100", onClick = { protocol = "RAW_9100" }, label = { Text("RAW (9100)") })
                        FilterChip(selected = protocol == "IPP_631", onClick = { protocol = "IPP_631" }, label = { Text("IPP (631)") })
                        FilterChip(selected = protocol == "LPR_515", onClick = { protocol = "LPR_515" }, label = { Text("LPR (515)") })
                    }
                    if (protocol == "LPR_515") {
                        OutlinedTextField(
                            value = queue,
                            onValueChange = { queue = it },
                            label = { Text("LPR Queue Name (e.g. lp, raw)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.probePrinter(host, protocol, queue, sendTestPage = false) },
                            enabled = !state.printerLoading,
                            modifier = Modifier.weight(1f).testTag("printer_probe_button")
                        ) {
                            Text("Query Status")
                        }
                        if (protocol == "RAW_9100") {
                            OutlinedButton(
                                onClick = { confirmTestPage = true },
                                enabled = !state.printerLoading,
                                modifier = Modifier.weight(1f).testTag("printer_testpage_button")
                            ) {
                                Text("Print Test Page")
                            }
                        }
                    }
                }

                LoadingBar(state.printerLoading, "Communicating with printer $host...")
                state.printerError?.let { BannerAlert(it, StatusTone.ERROR) }

                state.printerResult?.let { res ->
                    NocCard(
                        title = "${res.protocol} Result",
                        subtitle = res.summary,
                        badgeText = if (res.reachable) "ONLINE" else "UNREACHABLE",
                        badgeTone = if (res.reachable) StatusTone.SUCCESS else StatusTone.ERROR
                    ) {
                        TerminalOutputBox(res.rawDetails.lines())
                    }
                }
            }
        }
    }

    ConfigConfirmationDialog(
        visible = confirmTestPage,
        title = "Send RAW Test Print?",
        targetSummary = "Transmit plain-text ESC/P test page directly to TCP port 9100 on $host.",
        rollbackNote = "This consumes paper on the physical printer. Confirm target IP before sending.",
        onConfirm = {
            confirmTestPage = false
            viewModel.probePrinter(host, "RAW_9100", queue, sendTestPage = true)
        },
        onDismiss = { confirmTestPage = false }
    )
}
