package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.network.CidrCalculator
import com.example.core.network.CidrInfo
import com.example.core.network.DiscoveredHost
import com.example.core.network.DnsRecordItem
import com.example.core.network.NetworkDiagnosticsEngine
import com.example.core.network.PingReport
import com.example.core.network.PortScanResult
import com.example.core.network.SpeedTestReport
import com.example.core.network.SupportProbesEngine
import com.example.core.network.TracerouteHop
import com.example.core.network.WifiSnapshot
import com.example.core.ops.NotificationHelper
import com.example.data.db.IpAllocationEntity
import com.example.data.db.IpSubnetEntity
import com.example.data.repository.ToolkitRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class NetworkToolsUiState(
    // Ping
    val pingLoading: Boolean = false,
    val pingReport: PingReport? = null,
    val pingError: String? = null,
    // CIDR & IPAM
    val cidrInfo: CidrInfo? = null,
    val splitSubnets: List<CidrInfo> = emptyList(),
    val cidrError: String? = null,
    // Subnet Scan
    val scanRunning: Boolean = false,
    val scanProgress: Int = 0,
    val scanTotal: Int = 0,
    val discoveredHosts: List<DiscoveredHost> = emptyList(),
    val scanError: String? = null,
    // Port Scan
    val portScanLoading: Boolean = false,
    val portResults: List<PortScanResult> = emptyList(),
    val portError: String? = null,
    // DNS
    val dnsLoading: Boolean = false,
    val dnsResults: List<DnsRecordItem> = emptyList(),
    val dnsError: String? = null,
    // Traceroute
    val traceRunning: Boolean = false,
    val traceHops: List<TracerouteHop> = emptyList(),
    val traceError: String? = null,
    // Speed Test
    val speedLoading: Boolean = false,
    val speedReport: SpeedTestReport? = null,
    val speedError: String? = null,
    // Wi-Fi
    val wifiSnapshot: WifiSnapshot? = null
)

class NetworkToolsViewModel(
    private val repository: ToolkitRepository,
    private val engine: NetworkDiagnosticsEngine = NetworkDiagnosticsEngine(),
    private val supportEngine: SupportProbesEngine = SupportProbesEngine()
) : ViewModel() {

    private val _uiState = MutableStateFlow(NetworkToolsUiState())
    val uiState: StateFlow<NetworkToolsUiState> = _uiState.asStateFlow()

    val savedSubnets: StateFlow<List<IpSubnetEntity>> = repository.subnets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun observeAllocations(subnetId: Long) = repository.observeAllocations(subnetId)

    private var scanJob: Job? = null
    private var traceJob: Job? = null

    fun runPing(target: String, countStr: String, timeoutStr: String, tcpFallbackPortStr: String) {
        val count = countStr.toIntOrNull()
        val timeout = timeoutStr.toIntOrNull()
        val tcpPort = tcpFallbackPortStr.toIntOrNull() ?: 80
        if (!CidrCalculator.isValidHost(target)) {
            _uiState.update { it.copy(pingError = "Invalid host or IPv4 address.") }
            return
        }
        if (count == null || count !in 1..100) {
            _uiState.update { it.copy(pingError = "Packet count must be between 1 and 100.") }
            return
        }
        if (timeout == null || timeout !in 100..10000) {
            _uiState.update { it.copy(pingError = "Timeout must be between 100 and 10000 ms.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(pingLoading = true, pingError = null) }
            val start = System.currentTimeMillis()
            runCatching {
                engine.ping(target, count, timeout, tcpPort.coerceIn(1, 65535))
            }.onSuccess { report ->
                _uiState.update { it.copy(pingLoading = false, pingReport = report) }
                repository.recordDiagnostic(
                    module = "PING",
                    target = report.target,
                    summary = "${report.received}/${report.sent} ok (${report.method}), loss ${"%.1f".format(report.lossPercent)}%",
                    rawOutput = report.lines.joinToString("\n"),
                    isSuccess = report.received > 0,
                    durationMs = System.currentTimeMillis() - start
                )
            }.onFailure { err ->
                _uiState.update { it.copy(pingLoading = false, pingError = err.message ?: "Ping failed") }
                repository.logAudit("PING", "ERROR", target, "ERROR", err.message ?: "Ping failed")
            }
        }
    }

    fun calculateCidr(cidrInput: String, splitPrefixStr: String?) {
        runCatching {
            val info = CidrCalculator.calculate(cidrInput)
            val splits = if (!splitPrefixStr.isNullOrBlank()) {
                val targetPrefix = splitPrefixStr.toIntOrNull()
                    ?: throw IllegalArgumentException("Invalid split prefix")
                CidrCalculator.splitSubnet(cidrInput, targetPrefix)
            } else emptyList()
            Pair(info, splits)
        }.onSuccess { (info, splits) ->
            _uiState.update { it.copy(cidrInfo = info, splitSubnets = splits, cidrError = null) }
        }.onFailure { err ->
            _uiState.update { it.copy(cidrError = err.message ?: "Invalid CIDR") }
        }
    }

    fun saveSubnet(cidr: String, label: String, vlanStr: String, gateway: String, location: String) {
        viewModelScope.launch {
            runCatching {
                val info = CidrCalculator.calculate(cidr)
                val vlan = vlanStr.trim().takeIf { it.isNotEmpty() }?.toIntOrNull()
                if (gateway.isNotBlank() && !CidrCalculator.isValidIpv4(gateway)) {
                    throw IllegalArgumentException("Invalid gateway IPv4")
                }
                repository.saveSubnet(
                    IpSubnetEntity(
                        cidr = info.cidrNotation,
                        label = label.ifBlank { info.cidrNotation },
                        vlanId = vlan,
                        gateway = gateway.trim().ifBlank { info.firstUsableHost },
                        location = location.trim()
                    )
                )
            }.onFailure { err ->
                _uiState.update { it.copy(cidrError = err.message) }
            }
        }
    }

    fun deleteSubnet(subnet: IpSubnetEntity) {
        viewModelScope.launch { repository.deleteSubnet(subnet.id, subnet.cidr) }
    }

    fun saveIpAllocation(subnetId: Long, ip: String, hostname: String, mac: String, assignedTo: String, status: String) {
        viewModelScope.launch {
            if (!CidrCalculator.isValidIpv4(ip)) {
                _uiState.update { it.copy(cidrError = "Invalid IPv4 address for allocation.") }
                return@launch
            }
            if (mac.isNotBlank() && !CidrCalculator.isValidMac(mac)) {
                _uiState.update { it.copy(cidrError = "Invalid MAC format (AA:BB:CC:DD:EE:FF).") }
                return@launch
            }
            repository.saveAllocation(
                IpAllocationEntity(
                    subnetId = subnetId,
                    ipAddress = ip.trim(),
                    hostname = hostname.trim().ifBlank { ip.trim() },
                    macAddress = mac.trim().uppercase(),
                    assignedTo = assignedTo.trim(),
                    status = status
                )
            )
        }
    }

    fun deleteIpAllocation(alloc: IpAllocationEntity) {
        viewModelScope.launch { repository.deleteAllocation(alloc.id, alloc.ipAddress) }
    }

    fun startSubnetScan(
        context: Context,
        cidr: String,
        timeoutStr: String,
        concurrencyStr: String,
        rateLimitStr: String
    ) {
        val timeout = timeoutStr.toIntOrNull()
        val concurrency = concurrencyStr.toIntOrNull() ?: 24
        val rateDelay = rateLimitStr.toLongOrNull() ?: 10L
        val info = runCatching { CidrCalculator.calculate(cidr) }.getOrNull()
        if (info == null || info.prefixLength !in 16..24) {
            _uiState.update { it.copy(scanError = "Enter a valid IPv4 CIDR between /24 and /16 (e.g. 192.168.1.0/24).") }
            return
        }
        if (timeout == null || timeout !in 100..10000) {
            _uiState.update { it.copy(scanError = "Timeout must be 100..10000 ms.") }
            return
        }
        scanJob?.cancel()
        val start = System.currentTimeMillis()
        scanJob = viewModelScope.launch {
            _uiState.update {
                it.copy(scanRunning = true, scanProgress = 0, scanTotal = info.usableHosts.toInt(), discoveredHosts = emptyList(), scanError = null)
            }
            runCatching {
                engine.scanSubnet(info.cidrNotation, timeout, concurrency, rateDelay).collect { upd ->
                    _uiState.update {
                        it.copy(
                            scanRunning = !upd.completed,
                            scanProgress = upd.scannedCount,
                            scanTotal = upd.totalCount,
                            discoveredHosts = upd.discoveredHosts
                        )
                    }
                    if (upd.completed) {
                        val summary = "Scanned ${upd.totalCount} hosts in ${info.cidrNotation}; ${upd.discoveredHosts.size} responsive."
                        repository.recordDiagnostic(
                            module = "SUBNET_SCAN",
                            target = info.cidrNotation,
                            summary = summary,
                            rawOutput = upd.discoveredHosts.joinToString("\n") {
                                "${it.ipAddress} (${it.hostname.ifBlank { "no-ptr" }}) ${it.latencyMs}ms ports=${it.openHintPorts} mac=${it.macAddress ?: "-"}"
                            },
                            isSuccess = true,
                            durationMs = System.currentTimeMillis() - start
                        )
                        NotificationHelper.sendNotification(context, 1004, "Subnet Scan Complete", summary, false)
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(scanRunning = false, scanError = err.message ?: "Scan error") }
            }
        }
    }

    fun stopSubnetScan() {
        scanJob?.cancel()
        _uiState.update { it.copy(scanRunning = false) }
    }

    fun runPortScan(host: String, portExpr: String, timeoutStr: String) {
        if (!CidrCalculator.isValidHost(host)) {
            _uiState.update { it.copy(portError = "Invalid host or IPv4 target.") }
            return
        }
        val timeout = timeoutStr.toIntOrNull()
        if (timeout == null || timeout !in 100..10000) {
            _uiState.update { it.copy(portError = "Timeout must be 100..10000 ms.") }
            return
        }
        val ports = parsePortExpression(portExpr)
        if (ports.isEmpty()) {
            _uiState.update { it.copy(portError = "Enter valid TCP ports (1..65535), e.g. 22,80,443,554,8728,9100 or 1-1024.") }
            return
        }
        if (ports.size > 4096) {
            _uiState.update { it.copy(portError = "Limit single scan batch to 4096 ports to prevent socket exhaustion.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(portScanLoading = true, portError = null, portResults = emptyList()) }
            val start = System.currentTimeMillis()
            runCatching {
                engine.scanPorts(host, ports, timeout)
            }.onSuccess { results ->
                val open = results.filter { it.isOpen }
                _uiState.update { it.copy(portScanLoading = false, portResults = results) }
                repository.recordDiagnostic(
                    module = "PORT_SCAN",
                    target = host.trim(),
                    summary = "Scanned ${results.size} TCP ports; ${open.size} open (${open.joinToString { it.port.toString() }})",
                    rawOutput = open.joinToString("\n") { "${it.port}/tcp OPEN (${it.serviceName}) ${it.latencyMs}ms" },
                    isSuccess = true,
                    durationMs = System.currentTimeMillis() - start
                )
            }.onFailure { err ->
                _uiState.update { it.copy(portScanLoading = false, portError = err.message ?: "Port scan failed") }
            }
        }
    }

    private fun parsePortExpression(expr: String): List<Int> {
        val out = linkedSetOf<Int>()
        expr.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            if (token.contains("-")) {
                val p = token.split("-")
                val a = p.getOrNull(0)?.trim()?.toIntOrNull()
                val b = p.getOrNull(1)?.trim()?.toIntOrNull()
                if (a != null && b != null && a in 1..65535 && b in a..65535) {
                    for (port in a..b) out.add(port)
                }
            } else {
                token.toIntOrNull()?.takeIf { it in 1..65535 }?.let { out.add(it) }
            }
        }
        return out.toList()
    }

    fun runDnsLookup(domain: String, recordType: String, dnsServer: String) {
        if (domain.trim().isEmpty()) {
            _uiState.update { it.copy(dnsError = "Enter a domain name or IPv4 address.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(dnsLoading = true, dnsError = null, dnsResults = emptyList()) }
            val start = System.currentTimeMillis()
            runCatching {
                engine.queryDns(domain, recordType, dnsServer)
            }.onSuccess { records ->
                _uiState.update {
                    it.copy(
                        dnsLoading = false,
                        dnsResults = records,
                        dnsError = if (records.isEmpty()) "No $recordType records found for $domain." else null
                    )
                }
                repository.recordDiagnostic(
                    module = "DNS_TOOLS",
                    target = "$domain ($recordType)",
                    summary = "Resolved ${records.size} $recordType record(s) via ${records.firstOrNull()?.source ?: dnsServer}",
                    rawOutput = records.joinToString("\n") { "${it.type} ${it.name} TTL=${it.ttl} -> ${it.data} [${it.source}]" },
                    isSuccess = records.isNotEmpty(),
                    durationMs = System.currentTimeMillis() - start
                )
            }.onFailure { err ->
                _uiState.update { it.copy(dnsLoading = false, dnsError = err.message ?: "DNS lookup failed") }
            }
        }
    }

    fun startTraceroute(target: String, maxHopsStr: String, timeoutStr: String) {
        if (!CidrCalculator.isValidHost(target)) {
            _uiState.update { it.copy(traceError = "Invalid host or IPv4 target.") }
            return
        }
        val hops = maxHopsStr.toIntOrNull()
        val timeout = timeoutStr.toIntOrNull()
        if (hops == null || hops !in 1..30) {
            _uiState.update { it.copy(traceError = "Max hops must be between 1 and 30.") }
            return
        }
        if (timeout == null || timeout !in 100..10000) {
            _uiState.update { it.copy(traceError = "Timeout must be 100..10000 ms.") }
            return
        }
        traceJob?.cancel()
        val start = System.currentTimeMillis()
        traceJob = viewModelScope.launch {
            _uiState.update { it.copy(traceRunning = true, traceHops = emptyList(), traceError = null) }
            val collected = mutableListOf<TracerouteHop>()
            runCatching {
                engine.traceroute(target, hops, timeout).collect { hop ->
                    collected.add(hop)
                    _uiState.update { it.copy(traceHops = collected.toList()) }
                }
            }.onSuccess {
                _uiState.update { it.copy(traceRunning = false) }
                repository.recordDiagnostic(
                    module = "TRACEROUTE",
                    target = target.trim(),
                    summary = "Completed ${collected.size} hop(s) to $target",
                    rawOutput = collected.joinToString("\n") { it.rawLine },
                    isSuccess = collected.any { it.hopIp != null },
                    durationMs = System.currentTimeMillis() - start
                )
            }.onFailure { err ->
                _uiState.update { it.copy(traceRunning = false, traceError = err.message ?: "Traceroute failed") }
            }
        }
    }

    fun stopTraceroute() {
        traceJob?.cancel()
        _uiState.update { it.copy(traceRunning = false) }
    }

    fun runSpeedTest(downloadUrl: String, uploadUrl: String, includeUpload: Boolean) {
        if (!downloadUrl.startsWith("http://") && !downloadUrl.startsWith("https://")) {
            _uiState.update { it.copy(speedError = "Download URL must start with http:// or https://") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(speedLoading = true, speedError = null, speedReport = null) }
            val start = System.currentTimeMillis()
            runCatching {
                engine.runSpeedTest(downloadUrl, uploadUrl, includeUpload)
            }.onSuccess { report ->
                _uiState.update { it.copy(speedLoading = false, speedReport = report) }
                repository.recordDiagnostic(
                    module = "SPEED_TEST",
                    target = report.endpoint,
                    summary = "Latency ${report.latencyMs}ms | DL ${report.downloadMbps} Mbps | UL ${report.uploadMbps?.toString() ?: "N/A"} Mbps",
                    rawOutput = "Endpoint: ${report.endpoint}\nBytes: ${report.bytesDownloaded}\nDuration: ${report.durationMs}ms\nNotes: ${report.notes}",
                    isSuccess = true,
                    durationMs = report.durationMs
                )
            }.onFailure { err ->
                _uiState.update { it.copy(speedLoading = false, speedError = err.message ?: "Speed test failed") }
            }
        }
    }

    fun refreshWifiDiagnostics(context: Context, locationGranted: Boolean) {
        val snap = supportEngine.readWifiDiagnostics(context, locationGranted)
        _uiState.update { it.copy(wifiSnapshot = snap) }
    }
}
