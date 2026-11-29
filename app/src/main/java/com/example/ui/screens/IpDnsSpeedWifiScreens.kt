package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Wifi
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.BannerAlert
import com.example.ui.components.LoadingBar
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.MonoMetricRow
import com.example.ui.components.NocCard
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusTone
import com.example.ui.components.TerminalOutputBox
import com.example.ui.viewmodel.NetworkToolsViewModel

@Composable
fun IpManagementScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val savedSubnets by viewModel.savedSubnets.collectAsStateWithLifecycle()

    var cidrInput by remember { mutableStateOf("192.168.10.0/24") }
    var splitPrefix by remember { mutableStateOf("") }
    var subnetLabel by remember { mutableStateOf("Office LAN VLAN 10") }
    var vlanInput by remember { mutableStateOf("10") }
    var locationInput by remember { mutableStateOf("Server Rack A") }

    var selectedSubnetId by remember { mutableStateOf<Long?>(null) }
    var allocIp by remember { mutableStateOf("") }
    var allocHost by remember { mutableStateOf("") }
    var allocMac by remember { mutableStateOf("") }
    var allocOwner by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.calculateCidr(cidrInput, null)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("IP Management", "M3 • CIDR /1-/32 & SQLite IPAM", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "CIDR Calculator (/1 to /32)", icon = Icons.Filled.Calculate) {
                    OutlinedTextField(
                        value = cidrInput,
                        onValueChange = { cidrInput = it },
                        label = { Text("IPv4/CIDR (e.g. 10.20.0.0/22)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("cidr_input")
                    )
                    OutlinedTextField(
                        value = splitPrefix,
                        onValueChange = { splitPrefix = it },
                        label = { Text("Optional Split Prefix (e.g. 26)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { viewModel.calculateCidr(cidrInput, splitPrefix) },
                            modifier = Modifier.weight(1f).testTag("cidr_calc_button")
                        ) {
                            Text("Calculate")
                        }
                        OutlinedButton(
                            onClick = {
                                viewModel.saveSubnet(
                                    cidr = cidrInput,
                                    label = subnetLabel,
                                    vlanStr = vlanInput,
                                    gateway = state.cidrInfo?.firstUsableHost ?: "",
                                    location = locationInput
                                )
                            },
                            modifier = Modifier.weight(1f).testTag("cidr_save_subnet_button")
                        ) {
                            Text("Save to IPAM")
                        }
                    }
                }

                state.cidrError?.let { BannerAlert(it, StatusTone.ERROR) }

                state.cidrInfo?.let { info ->
                    NocCard(
                        title = "Subnet Breakdown (${info.cidrNotation})",
                        subtitle = info.addressScope,
                        badgeText = info.ipClass,
                        badgeTone = StatusTone.INFO
                    ) {
                        MonoMetricRow("Network Address", info.networkAddress)
                        MonoMetricRow("Broadcast Address", info.broadcastAddress)
                        MonoMetricRow("Subnet Mask", info.netmask)
                        MonoMetricRow("Wildcard Mask", info.wildcardMask)
                        MonoMetricRow("Usable Host Range", "${info.firstUsableHost} - ${info.lastUsableHost}")
                        MonoMetricRow("Usable / Total IPs", "${info.usableHosts} / ${info.totalAddresses}")
                        MonoMetricRow("Binary Netmask", info.binaryNetmask)
                    }
                }

                if (state.splitSubnets.isNotEmpty()) {
                    NocCard(title = "Subnet Splits (${state.splitSubnets.size} Blocks)") {
                        TerminalOutputBox(
                            lines = state.splitSubnets.mapIndexed { idx, s ->
                                "#${idx + 1} ${s.cidrNotation} | Range: ${s.firstUsableHost}..${s.lastUsableHost} (${s.usableHosts} hosts)"
                            }
                        )
                    }
                }

                // IPAM Saved Subnets
                NocCard(title = "Saved IPAM Subnets (${savedSubnets.size})") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = subnetLabel,
                            onValueChange = { subnetLabel = it },
                            label = { Text("Subnet Label") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = vlanInput,
                            onValueChange = { vlanInput = it },
                            label = { Text("VLAN") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.5f)
                        )
                    }
                    OutlinedTextField(
                        value = locationInput,
                        onValueChange = { locationInput = it },
                        label = { Text("Site / Rack Location") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    if (savedSubnets.isEmpty()) {
                        Text(
                            "No subnets stored in SQLite IPAM yet.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    } else {
                        savedSubnets.forEach { sub ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${sub.label} (${sub.cidr})", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "GW: ${sub.gateway} | VLAN: ${sub.vlanId ?: "-"} | ${sub.location}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                OutlinedButton(onClick = { selectedSubnetId = sub.id }) {
                                    Text(if (selectedSubnetId == sub.id) "Selected" else "Manage IPs")
                                }
                                IconButton(onClick = { viewModel.deleteSubnet(sub) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete subnet")
                                }
                            }
                        }
                    }
                }

                selectedSubnetId?.let { subId ->
                    val allocations by viewModel.observeAllocations(subId).collectAsStateWithLifecycle(emptyList())
                    NocCard(title = "IP Allocations (Subnet #$subId)") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = allocIp, onValueChange = { allocIp = it },
                                label = { Text("IPv4") }, singleLine = true, modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = allocHost, onValueChange = { allocHost = it },
                                label = { Text("Hostname") }, singleLine = true, modifier = Modifier.weight(1f)
                            )
                        }
                        Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = allocMac, onValueChange = { allocMac = it },
                                label = { Text("MAC (Optional)") }, singleLine = true, modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = allocOwner, onValueChange = { allocOwner = it },
                                label = { Text("Assigned To") }, singleLine = true, modifier = Modifier.weight(1f)
                            )
                        }
                        Button(
                            onClick = {
                                viewModel.saveIpAllocation(subId, allocIp, allocHost, allocMac, allocOwner, "STATIC")
                                allocIp = ""; allocHost = ""; allocMac = ""; allocOwner = ""
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                        ) { Text("Assign Static IP") }

                        allocations.forEach { a ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("${a.ipAddress} -> ${a.hostname} (${a.assignedTo.ifBlank { a.status }})", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                IconButton(onClick = { viewModel.deleteIpAllocation(a) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete allocation")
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
fun DnsToolsScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var domain by remember { mutableStateOf("google.com") }
    var recordType by remember { mutableStateOf("A") }
    var dnsServer by remember { mutableStateOf("8.8.8.8") }
    val types = listOf("A", "AAAA", "MX", "TXT", "NS", "CNAME", "PTR")

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("DNS Tools", "M6 • Raw UDP/53 + DoH Query", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "DNS Lookup", icon = Icons.Filled.Dns) {
                    OutlinedTextField(
                        value = domain,
                        onValueChange = { domain = it },
                        label = { Text("Domain or IPv4 (for PTR)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dns_domain_input")
                    )
                    OutlinedTextField(
                        value = dnsServer,
                        onValueChange = { dnsServer = it },
                        label = { Text("DNS Resolver IPv4 (e.g. 8.8.8.8 / 1.1.1.1 / Gateway)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    FlowRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        types.forEach { t ->
                            FilterChip(
                                selected = recordType == t,
                                onClick = { recordType = t },
                                label = { Text(t) }
                            )
                        }
                    }
                    Button(
                        onClick = { viewModel.runDnsLookup(domain, recordType, dnsServer) },
                        enabled = !state.dnsLoading,
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("dns_query_button")
                    ) {
                        Text(if (state.dnsLoading) "Resolving..." else "Run DNS Query")
                    }
                }

                LoadingBar(state.dnsLoading, "Querying $recordType for $domain...")
                state.dnsError?.let { BannerAlert(it, StatusTone.WARNING) }

                TerminalOutputBox(
                    lines = state.dnsResults.map { r ->
                        "${r.type} | ${r.name} | TTL=${r.ttl}s | ${r.data} [${r.source}]"
                    },
                    emptyHint = "DNS records returned from UDP/53 or DoH will appear here."
                )
            }
        }
    }
}

@Composable
fun SpeedTestScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var dlUrl by remember { mutableStateOf("https://speed.cloudflare.com/__down?bytes=5000000") }
    var ulUrl by remember { mutableStateOf("https://speed.cloudflare.com/__up") }
    var includeUpload by remember { mutableStateOf(true) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Speed Test", "M8 • HTTP Throughput & Latency", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                NocCard(title = "Throughput Benchmark Endpoint", icon = Icons.Filled.Speed) {
                    OutlinedTextField(
                        value = dlUrl,
                        onValueChange = { dlUrl = it },
                        label = { Text("Download Benchmark URL (5MB default or LAN HTTP)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("speed_dl_url_input")
                    )
                    OutlinedTextField(
                        value = ulUrl,
                        onValueChange = { ulUrl = it },
                        label = { Text("Upload Benchmark URL (1MB POST)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Checkbox(checked = includeUpload, onCheckedChange = { includeUpload = it })
                        Text("Measure Upload Throughput (1 MB POST)", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = { viewModel.runSpeedTest(dlUrl, ulUrl, includeUpload) },
                        enabled = !state.speedLoading,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("speed_start_button")
                    ) {
                        Text(if (state.speedLoading) "Measuring Throughput..." else "Start Speed Test")
                    }
                }

                LoadingBar(state.speedLoading, "Streaming HTTP test payload...")
                state.speedError?.let { BannerAlert(it, StatusTone.ERROR) }

                state.speedReport?.let { rep ->
                    NocCard(
                        title = "Measured Result",
                        subtitle = rep.notes,
                        badgeText = "${rep.latencyMs} ms",
                        badgeTone = StatusTone.SUCCESS
                    ) {
                        MonoMetricRow("Download Speed", "${rep.downloadMbps} Mbps")
                        MonoMetricRow("Upload Speed", rep.uploadMbps?.let { "$it Mbps" } ?: "N/A")
                        MonoMetricRow("Bytes Transferred", "${rep.bytesDownloaded / 1024} KB")
                        MonoMetricRow("Total Duration", "${rep.durationMs} ms")
                    }
                }
            }
        }
    }
}

@Composable
fun WifiDiagnosticsScreen(
    viewModel: NetworkToolsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var hasLocationPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasLocationPerm = granted
        viewModel.refreshWifiDiagnostics(context, granted)
    }

    LaunchedEffect(hasLocationPerm) {
        viewModel.refreshWifiDiagnostics(context, hasLocationPerm)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar("Wi-Fi Diagnostics", "M12 • Radio, Channel & AP Scan", onBack)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                if (!hasLocationPerm) {
                    BannerAlert(
                        "Android 8+ requires Fine Location permission to read live Wi-Fi SSID, BSSID, and nearby AP scan results.",
                        StatusTone.WARNING
                    )
                    Button(
                        onClick = { permLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION) },
                        modifier = Modifier.fillMaxWidth().testTag("wifi_grant_location_button")
                    ) {
                        Text("Grant Location Permission for Full Wi-Fi Scan")
                    }
                }

                val wifi = state.wifiSnapshot
                NocCard(
                    title = "Connected Radio & IP Stack",
                    icon = Icons.Filled.Wifi,
                    badgeText = if (wifi?.isWifiConnected == true) "WIFI UP" else "NO WIFI",
                    badgeTone = if (wifi?.isWifiConnected == true) StatusTone.SUCCESS else StatusTone.WARNING
                ) {
                    MonoMetricRow("SSID", wifi?.ssid ?: "-")
                    MonoMetricRow("BSSID", wifi?.bssid ?: "-")
                    MonoMetricRow("Signal (RSSI)", wifi?.rssiDbm?.let { "$it dBm" } ?: "N/A")
                    MonoMetricRow("Link Speed", wifi?.linkSpeedMbps?.let { "$it Mbps" } ?: "N/A")
                    MonoMetricRow("Band / Channel", "${wifi?.bandLabel ?: "-"} (Ch ${wifi?.channel ?: "-"})")
                    MonoMetricRow("Local IPv4", wifi?.localIpv4 ?: "-")
                    MonoMetricRow("Gateway", wifi?.gatewayIpv4 ?: "-")
                    MonoMetricRow("DNS Servers", wifi?.dnsServers?.joinToString(", ")?.ifBlank { "-" } ?: "-")
                    Button(
                        onClick = { viewModel.refreshWifiDiagnostics(context, hasLocationPerm) },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("wifi_refresh_button")
                    ) {
                        Text("Refresh Wi-Fi Telemetry")
                    }
                }

                NocCard(
                    title = "Nearby Access Points (${wifi?.nearbyNetworks?.size ?: 0})",
                    subtitle = "Sorted by signal strength (dBm)"
                ) {
                    val aps = wifi?.nearbyNetworks.orEmpty()
                    if (aps.isEmpty()) {
                        Text(
                            text = if (hasLocationPerm) "No scan results cached by Android yet. Ensure Wi-Fi & Location toggle are ON." else "Grant Fine Location permission to inspect nearby BSSIDs & channels.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        aps.forEach { ap ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ap.ssid, style = MaterialTheme.typography.titleSmall)
                                    Text("${ap.bssid} • Ch ${ap.channel} (${ap.frequencyMhz} MHz)", style = MaterialTheme.typography.labelSmall)
                                }
                                StatusChip(
                                    text = "${ap.rssiDbm} dBm",
                                    tone = when {
                                        ap.rssiDbm >= -65 -> StatusTone.SUCCESS
                                        ap.rssiDbm >= -78 -> StatusTone.WARNING
                                        else -> StatusTone.ERROR
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
