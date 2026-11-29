package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.BannerAlert
import com.example.ui.components.LoadingBar
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.MonoMetricRow
import com.example.ui.components.NocCard
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusTone
import com.example.ui.components.TerminalOutputBox
import com.example.ui.viewmodel.NetworkToolsViewModel

@Composable
fun PingDiagnosticsScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf("8.8.8.8") }
    var count by remember { mutableStateOf("4") }
    var timeout by remember { mutableStateOf("2000") }
    var fallbackPort by remember { mutableStateOf("80") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Network Diagnostics", "M2 • Ping (1-100 pkts, 100-10000 ms)", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Ping Parameters", icon = Icons.Filled.NetworkPing) {
                    OutlinedTextField(
                        value = target,
                        onValueChange = { target = it },
                        label = { Text("Host or IPv4 Address") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("ping_target_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = count,
                            onValueChange = { count = it },
                            label = { Text("Packets (1-100)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("ping_count_input")
                        )
                        OutlinedTextField(
                            value = timeout,
                            onValueChange = { timeout = it },
                            label = { Text("Timeout ms (100-10000)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("ping_timeout_input")
                        )
                    }
                    OutlinedTextField(
                        value = fallbackPort,
                        onValueChange = { fallbackPort = it },
                        label = { Text("TCP Probe Fallback Port (if ICMP blocked)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Button(
                        onClick = { viewModel.runPing(target, count, timeout, fallbackPort) },
                        enabled = !state.pingLoading,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("ping_run_button")
                    ) {
                        Text(if (state.pingLoading) "Running Ping..." else "Start Ping Probe")
                    }
                }

                LoadingBar(state.pingLoading, "Sending packets to $target...")
                state.pingError?.let { BannerAlert(it, StatusTone.ERROR) }

                state.pingReport?.let { rep ->
                    NocCard(
                        title = "Ping Summary (${rep.resolvedIp})",
                        subtitle = rep.method,
                        badgeText = "${rep.received}/${rep.sent} RX",
                        badgeTone = if (rep.received > 0) StatusTone.SUCCESS else StatusTone.ERROR
                    ) {
                        MonoMetricRow("Packet Loss", "${"%.1f".format(rep.lossPercent)}%")
                        MonoMetricRow("Min / Avg / Max RTT", "${rep.minMs?.let { "%.2f".format(it) } ?: "-"} / ${rep.avgMs?.let { "%.2f".format(it) } ?: "-"} / ${rep.maxMs?.let { "%.2f".format(it) } ?: "-"} ms")
                    }
                    TerminalOutputBox(rep.lines)
                }
            }
        }
    }
}

@Composable
fun SubnetScannerScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var cidr by remember { mutableStateOf("192.168.1.0/24") }
    var timeout by remember { mutableStateOf("350") }
    var concurrency by remember { mutableStateOf("24") }
    var rateDelay by remember { mutableStateOf("10") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Network Scanner", "M4 • IPv4 Subnet /24 to /16", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Subnet Scan Configuration", icon = Icons.Filled.Radar) {
                    OutlinedTextField(
                        value = cidr,
                        onValueChange = { cidr = it },
                        label = { Text("CIDR Subnet (/24 to /16)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("scan_cidr_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = timeout,
                            onValueChange = { timeout = it },
                            label = { Text("Timeout ms") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = concurrency,
                            onValueChange = { concurrency = it },
                            label = { Text("Concurrency (4-48)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = rateDelay,
                            onValueChange = { rateDelay = it },
                            label = { Text("Batch Delay ms") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.startSubnetScan(context, cidr, timeout, concurrency, rateDelay) },
                            enabled = !state.scanRunning,
                            modifier = Modifier.weight(1f).testTag("scan_start_button")
                        ) {
                            Text("Start Scan")
                        }
                        if (state.scanRunning) {
                            OutlinedButton(
                                onClick = { viewModel.stopSubnetScan() },
                                modifier = Modifier.weight(1f).testTag("scan_stop_button")
                            ) {
                                Text("Stop")
                            }
                        }
                    }
                }

                if (state.scanTotal > 0) {
                    NocCard(
                        title = "Scan Progress",
                        badgeText = "${state.scanProgress}/${state.scanTotal}",
                        badgeTone = if (state.scanRunning) StatusTone.INFO else StatusTone.SUCCESS
                    ) {
                        val frac = (state.scanProgress.toFloat() / state.scanTotal.coerceAtLeast(1)).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Responsive hosts found: ${state.discoveredHosts.size}",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }

                state.scanError?.let { BannerAlert(it, StatusTone.ERROR) }

                TerminalOutputBox(
                    lines = state.discoveredHosts.map { h ->
                        val ports = if (h.openHintPorts.isNotEmpty()) "ports=${h.openHintPorts.joinToString(",")}" else "icmp/arp"
                        "${h.ipAddress} | ${h.latencyMs}ms | ${h.hostname.ifBlank { "-" }} | $ports | mac=${h.macAddress ?: "-"}"
                    },
                    emptyHint = "No responsive hosts discovered yet."
                )
            }
        }
    }
}

@Composable
fun PortScannerScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var host by remember { mutableStateOf("192.168.1.1") }
    var portExpr by remember { mutableStateOf("22,23,53,80,443,515,554,631,3389,8000,8291,8728,8729,9100") }
    var timeout by remember { mutableStateOf("500") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("TCP Port Scanner", "M5 • Ports 1-65535 + Service ID", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Target & Port Range", icon = Icons.Filled.Security) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Target Host / IPv4") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("port_host_input")
                    )
                    OutlinedTextField(
                        value = portExpr,
                        onValueChange = { portExpr = it },
                        label = { Text("Ports or Ranges (e.g. 22,80,554,8728-8729)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("port_expr_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { portExpr = "22,23,53,80,443,515,554,631,3389,8000,8291,8728,8729,9100" },
                            label = { Text("IT Presets") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = { portExpr = "1-1024" },
                            label = { Text("1-1024") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = { portExpr = "554,8000,37777,80,443" },
                            label = { Text("CCTV") }
                        )
                    }
                    OutlinedTextField(
                        value = timeout,
                        onValueChange = { timeout = it },
                        label = { Text("Connect Timeout ms (100-10000)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Button(
                        onClick = { viewModel.runPortScan(host, portExpr, timeout) },
                        enabled = !state.portScanLoading,
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("port_scan_button")
                    ) {
                        Text(if (state.portScanLoading) "Scanning Ports..." else "Run TCP Port Scan")
                    }
                }

                LoadingBar(state.portScanLoading, "Probing TCP sockets on $host...")
                state.portError?.let { BannerAlert(it, StatusTone.ERROR) }

                if (state.portResults.isNotEmpty()) {
                    val openPorts = state.portResults.filter { it.isOpen }
                    NocCard(
                        title = "Scan Results",
                        badgeText = "${openPorts.size} OPEN / ${state.portResults.size}",
                        badgeTone = if (openPorts.isNotEmpty()) StatusTone.SUCCESS else StatusTone.NEUTRAL
                    ) {
                        if (openPorts.isEmpty()) {
                            Text("No open TCP ports detected in the scanned range.", style = MaterialTheme.typography.bodySmall)
                        } else {
                            openPorts.forEach { p ->
                                MonoMetricRow("${p.port}/tcp (${p.serviceName})", "OPEN (${p.latencyMs}ms)")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TracerouteScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var target by remember { mutableStateOf("8.8.8.8") }
    var maxHops by remember { mutableStateOf("30") }
    var timeout by remember { mutableStateOf("2000") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Traceroute", "M7 • Max 30 Hops Path Trace", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Route Trace Parameters", icon = Icons.Filled.Route) {
                    OutlinedTextField(
                        value = target,
                        onValueChange = { target = it },
                        label = { Text("Destination Host / IPv4") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("trace_target_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = maxHops,
                            onValueChange = { maxHops = it },
                            label = { Text("Max Hops (1-30)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = timeout,
                            onValueChange = { timeout = it },
                            label = { Text("Hop Timeout ms") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.startTraceroute(target, maxHops, timeout) },
                            enabled = !state.traceRunning,
                            modifier = Modifier.weight(1f).testTag("trace_start_button")
                        ) {
                            Text("Start Traceroute")
                        }
                        if (state.traceRunning) {
                            OutlinedButton(
                                onClick = { viewModel.stopTraceroute() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Stop")
                            }
                        }
                    }
                }

                LoadingBar(state.traceRunning, "Tracing hops to $target...")
                state.traceError?.let { BannerAlert(it, StatusTone.ERROR) }

                TerminalOutputBox(
                    lines = state.traceHops.map { h ->
                        val ptr = h.hostname?.takeIf { it != h.hopIp }?.let { " [$it]" } ?: ""
                        "${h.rawLine}$ptr"
                    },
                    emptyHint = "Trace output will stream hop-by-hop here."
                )
            }
        }
    }
}
