package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.mikrotik.RouterOsApiClient
import com.example.core.mikrotik.RouterOsCommandResult
import com.example.core.mikrotik.RouterOsSection
import com.example.core.modem.ModemMultiVendorEngine
import com.example.core.modem.ModemProbeResponse
import com.example.core.modem.WanConfigRequest
import com.example.core.modem.WanMode
import com.example.core.network.CidrCalculator
import com.example.core.network.NetworkDiagnosticsEngine
import com.example.core.network.PrinterProbeResult
import com.example.core.network.RtspProbeResult
import com.example.core.network.ServiceProbeItem
import com.example.core.network.SupportProbesEngine
import com.example.core.olt.OltGponEngine
import com.example.core.olt.OltSessionResult
import com.example.core.olt.OltVendor
import com.example.core.ops.NotificationHelper
import com.example.data.db.CustomerEntity
import com.example.data.db.ManagedDeviceEntity
import com.example.data.db.OltOdpEntity
import com.example.data.db.OnuRecordEntity
import com.example.data.repository.ToolkitRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InfraUiState(
    // Computer Support
    val computerLoading: Boolean = false,
    val computerServices: List<ServiceProbeItem> = emptyList(),
    val arpEntries: Map<String, String> = emptyMap(),
    val ouiLookupResult: String = "",
    val wolMessage: String? = null,
    val computerError: String? = null,
    // CCTV & NVR
    val cctvLoading: Boolean = false,
    val rtspResult: RtspProbeResult? = null,
    val onvifDevices: List<String> = emptyList(),
    val cctvError: String? = null,
    // Printer
    val printerLoading: Boolean = false,
    val printerResult: PrinterProbeResult? = null,
    val printerError: String? = null,
    // MikroTik
    val mikrotikLoading: Boolean = false,
    val mikrotikResult: RouterOsCommandResult? = null,
    val mikrotikSection: RouterOsSection = RouterOsSection.RESOURCE,
    val mikrotikStatusMessage: String? = null,
    // Modem & WAN
    val modemLoading: Boolean = false,
    val modemProbe: ModemProbeResponse? = null,
    val modemActionLog: String? = null,
    val wanActionLog: String? = null,
    // OLT & ONU
    val oltLoading: Boolean = false,
    val oltSession: OltSessionResult? = null,
    val oltActionMessage: String? = null,
    // Customer Monitor
    val customerProbeLoading: Boolean = false,
    val customerMessage: String? = null
)

class InfraViewModel(
    private val repository: ToolkitRepository,
    private val supportEngine: SupportProbesEngine = SupportProbesEngine(),
    private val diagEngine: NetworkDiagnosticsEngine = NetworkDiagnosticsEngine(),
    private val routerOsClient: RouterOsApiClient = RouterOsApiClient()
) : ViewModel() {

    private val _uiState = MutableStateFlow(InfraUiState())
    val uiState: StateFlow<InfraUiState> = _uiState.asStateFlow()

    val savedDevices: StateFlow<List<ManagedDeviceEntity>> = repository.devices
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val odps: StateFlow<List<OltOdpEntity>> = repository.odps
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val onus: StateFlow<List<OnuRecordEntity>> = repository.onus
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customers: StateFlow<List<CustomerEntity>> = repository.customers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun decryptPassword(device: ManagedDeviceEntity): String = repository.decryptDevicePassword(device)

    fun saveDeviceProfile(
        name: String,
        category: String,
        vendor: String,
        model: String,
        host: String,
        port: Int,
        protocol: String,
        username: String,
        password: String
    ) {
        viewModelScope.launch {
            repository.saveDeviceWithEncryptedPassword(
                name = name,
                category = category,
                vendor = vendor,
                model = model,
                host = host,
                port = port,
                protocol = protocol,
                username = username,
                plainPassword = password
            )
        }
    }

    fun deleteDevice(device: ManagedDeviceEntity) {
        viewModelScope.launch { repository.deleteDevice(device.id, "${device.name} (${device.host})") }
    }

    // --- Module 9: Computer Support ---
    fun runComputerDiagnostics(host: String, macForOui: String) {
        if (!CidrCalculator.isValidHost(host)) {
            _uiState.update { it.copy(computerError = "Enter a valid computer IP or hostname.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(computerLoading = true, computerError = null, wolMessage = null) }
            val start = System.currentTimeMillis()
            runCatching {
                val services = supportEngine.probeComputerServices(host)
                val arp = diagEngine.readArpTable()
                val mac = macForOui.ifBlank { arp[host.trim()] ?: "" }
                val oui = if (mac.isNotBlank()) "$mac -> ${supportEngine.resolveOuiVendor(mac)}" else "No MAC provided or ARP entry restricted"
                Triple(services, arp, oui)
            }.onSuccess { (services, arp, oui) ->
                _uiState.update {
                    it.copy(
                        computerLoading = false,
                        computerServices = services,
                        arpEntries = arp,
                        ouiLookupResult = oui
                    )
                }
                val openList = services.filter { it.reachable }.joinToString { "${it.label}:${it.port}" }
                repository.recordDiagnostic(
                    module = "COMPUTER_SUPPORT",
                    target = host.trim(),
                    summary = if (openList.isEmpty()) "No standard workstation ports reachable" else "Reachable: $openList",
                    rawOutput = services.joinToString("\n") { "${it.label} (${it.port}): ${if (it.reachable) "OPEN ${it.latencyMs}ms ${it.banner}" else "CLOSED"}" },
                    isSuccess = services.any { it.reachable },
                    durationMs = System.currentTimeMillis() - start
                )
            }.onFailure { err ->
                _uiState.update { it.copy(computerLoading = false, computerError = err.message) }
            }
        }
    }

    fun sendWakeOnLan(mac: String, broadcastIp: String) {
        viewModelScope.launch {
            runCatching {
                supportEngine.sendWakeOnLan(mac, broadcastIp)
            }.onSuccess { msg ->
                _uiState.update { it.copy(wolMessage = msg, computerError = null) }
                repository.logAudit("COMPUTER_SUPPORT", "WAKE_ON_LAN", mac, "CONFIRMED_CHANGE", msg)
            }.onFailure { err ->
                _uiState.update { it.copy(computerError = err.message) }
            }
        }
    }

    // --- Module 10: CCTV & NVR ---
    fun probeRtspAndPorts(host: String, rtspPortStr: String, streamPath: String) {
        val port = rtspPortStr.toIntOrNull() ?: 554
        if (!CidrCalculator.isValidHost(host) || port !in 1..65535) {
            _uiState.update { it.copy(cctvError = "Invalid NVR/Camera host or port.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(cctvLoading = true, cctvError = null) }
            val start = System.currentTimeMillis()
            val res = supportEngine.probeRtspCamera(host, port, streamPath)
            _uiState.update { it.copy(cctvLoading = false, rtspResult = res) }
            repository.recordDiagnostic(
                module = "CCTV_RTSP",
                target = "${res.host}:${res.port}",
                summary = res.statusLine,
                rawOutput = res.rawHeaders.joinToString("\n").ifBlank { res.statusLine },
                isSuccess = res.reachable,
                durationMs = System.currentTimeMillis() - start
            )
        }
    }

    fun runOnvifDiscovery() {
        viewModelScope.launch {
            _uiState.update { it.copy(cctvLoading = true, cctvError = null) }
            val list = supportEngine.discoverOnvifDevices()
            _uiState.update { it.copy(cctvLoading = false, onvifDevices = list) }
            repository.logAudit("CCTV_ONVIF", "WS_DISCOVERY", "239.255.255.250:3702", "INFO", "Discovered ${list.size} ONVIF endpoint(s).")
        }
    }

    // --- Module 11: Printer Support ---
    fun probePrinter(host: String, protocol: String, queue: String, sendTestPage: Boolean) {
        if (!CidrCalculator.isValidHost(host)) {
            _uiState.update { it.copy(printerError = "Invalid printer IP or hostname.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(printerLoading = true, printerError = null) }
            val start = System.currentTimeMillis()
            val result = when (protocol) {
                "RAW_9100" -> supportEngine.probePrinterRaw9100(host, sendTestPage)
                "IPP_631" -> supportEngine.probePrinterIpp631(host)
                else -> supportEngine.probePrinterLpr515(host, queue)
            }
            _uiState.update { it.copy(printerLoading = false, printerResult = result) }
            repository.recordDiagnostic(
                module = "PRINTER_SUPPORT",
                target = "${result.host}:${result.port}",
                summary = result.summary,
                rawOutput = result.rawDetails,
                isSuccess = result.reachable,
                durationMs = System.currentTimeMillis() - start
            )
            if (sendTestPage && result.reachable) {
                repository.logAudit("PRINTER_SUPPORT", "SEND_TEST_PAGE", host, "CONFIRMED_CHANGE", result.summary)
            }
        }
    }

    // --- Module 13: MikroTik RouterOS API ---
    fun queryMikrotik(
        host: String,
        portStr: String,
        useSsl: Boolean,
        username: String,
        password: String,
        section: RouterOsSection,
        extraArgs: List<String> = emptyList()
    ) {
        val port = portStr.toIntOrNull() ?: if (useSsl) 8729 else 8728
        if (host.isBlank() || username.isBlank() || port !in 1..65535) {
            _uiState.update { it.copy(mikrotikStatusMessage = "Host, valid port (8728/8729), and username are required.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(mikrotikLoading = true, mikrotikSection = section, mikrotikStatusMessage = null) }
            val words = buildList {
                add(section.command)
                if (section == RouterOsSection.TRAFFIC && extraArgs.isEmpty()) {
                    add("=interface=ether1")
                    add("=once=")
                } else if (section == RouterOsSection.BACKUP && extraArgs.isEmpty()) {
                    add("=name=toolkit_backup_${System.currentTimeMillis() / 1000}")
                } else {
                    addAll(extraArgs)
                }
            }
            val result = routerOsClient.executeCommand(
                host = host,
                port = port,
                useSsl = useSsl,
                username = username,
                password = password,
                words = words
            )
            _uiState.update {
                it.copy(
                    mikrotikLoading = false,
                    mikrotikResult = result,
                    mikrotikStatusMessage = if (result.success) {
                        "${section.label} (${result.routerVersionHint}): ${result.sentences.count { s -> s.type == "!re" }} record(s)."
                    } else {
                        result.errorMessage ?: "RouterOS command failed"
                    }
                )
            }
            repository.logAudit(
                module = "MIKROTIK_API",
                action = section.name,
                target = "$host:$port",
                status = if (result.success) "SUCCESS" else "ERROR",
                details = result.errorMessage ?: "Returned ${result.sentences.size} RouterOS sentences"
            )
        }
    }

    fun applyMikrotikWanConfig(
        host: String,
        portStr: String,
        useSsl: Boolean,
        username: String,
        password: String,
        iface: String,
        wanConfig: WanConfigRequest
    ) {
        val port = portStr.toIntOrNull() ?: if (useSsl) 8729 else 8728
        viewModelScope.launch {
            _uiState.update { it.copy(mikrotikLoading = true, wanActionLog = null) }
            // Capture pre-change snapshot first!
            val preExport = routerOsClient.executeCommand(
                host = host, port = port, useSsl = useSsl, username = username, password = password,
                words = listOf("/ip/address/print")
            )
            if (preExport.success) {
                repository.saveConfigSnapshot(
                    deviceLabel = "MikroTik $host",
                    host = host,
                    protocol = "RouterOS API :$port",
                    payload = preExport.sentences.joinToString("\n") { it.attributes.toString() }
                )
            }

            val cmdWords = when (wanConfig.mode) {
                WanMode.DHCP -> listOf("/ip/dhcp-client/add", "=interface=$iface", "=disabled=no", "=use-peer-dns=yes")
                WanMode.PPPOE -> listOf(
                    "/interface/pppoe-client/add",
                    "=name=pppoe-out-toolkit",
                    "=interface=$iface",
                    "=user=${wanConfig.pppoeUsername}",
                    "=password=${wanConfig.pppoePassword}",
                    "=disabled=no"
                )
                WanMode.STATIC -> listOf(
                    "/ip/address/add",
                    "=address=${wanConfig.staticIp}/24",
                    "=interface=$iface"
                )
            }
            val res = routerOsClient.executeCommand(
                host = host, port = port, useSsl = useSsl, username = username, password = password, words = cmdWords
            )
            val msg = if (res.success) {
                "Applied ${wanConfig.mode.label} on $iface via RouterOS API (Pre-change snapshot saved)."
            } else {
                "RouterOS rejected change: ${res.errorMessage}"
            }
            _uiState.update { it.copy(mikrotikLoading = false, wanActionLog = msg) }
            repository.logAudit("WAN_CONFIG", "MIKROTIK_APPLY_${wanConfig.mode.name}", "$host/$iface", if (res.success) "CONFIRMED_CHANGE" else "ERROR", msg)
        }
    }

    // --- Modules 14 & 15: Modem Multi-Vendor & WAN Config ---
    fun probeModem(vendorId: String, host: String, portStr: String, useHttps: Boolean, user: String, pass: String) {
        val port = portStr.toIntOrNull() ?: if (useHttps) 443 else 80
        viewModelScope.launch {
            _uiState.update { it.copy(modemLoading = true, modemActionLog = null) }
            val probe = ModemMultiVendorEngine.probeGateway(vendorId, host, port, useHttps, user, pass)
            _uiState.update {
                it.copy(
                    modemLoading = false,
                    modemProbe = probe,
                    modemActionLog = probe.authStatus
                )
            }
            repository.logAudit("MODEM_MGMT", "PROBE_$vendorId", "$host:$port", if (probe.reachable) "SUCCESS" else "WARNING", probe.authStatus)
        }
    }

    fun executeModemConfirmedAction(
        vendorId: String,
        host: String,
        portStr: String,
        useHttps: Boolean,
        user: String,
        pass: String,
        actionLabel: String,
        wanConfig: WanConfigRequest? = null
    ) {
        if (user.isBlank() || pass.isBlank()) {
            _uiState.update { it.copy(modemActionLog = "Authentication required: cannot bypass modem login.", wanActionLog = "Authentication required: username & password must be provided.") }
            return
        }
        val port = portStr.toIntOrNull() ?: if (useHttps) 443 else 80
        viewModelScope.launch {
            _uiState.update { it.copy(modemLoading = true) }
            // Save pre-change probe snapshot
            val preProbe = ModemMultiVendorEngine.probeGateway(vendorId, host, port, useHttps, user, pass)
            if (preProbe.reachable) {
                repository.saveConfigSnapshot("Modem $vendorId", host, if (useHttps) "HTTPS:$port" else "HTTP:$port", preProbe.rawSnippet)
            }
            val (ok, msg) = ModemMultiVendorEngine.attemptModemLoginAndAction(vendorId, host, port, useHttps, user, pass, actionLabel, wanConfig)
            _uiState.update {
                it.copy(
                    modemLoading = false,
                    modemActionLog = msg,
                    wanActionLog = if (wanConfig != null) msg else it.wanActionLog
                )
            }
            repository.logAudit("MODEM_MGMT", "CONFIRMED_$actionLabel", "$vendorId@$host:$port", if (ok) "CONFIRMED_CHANGE" else "WARNING", msg)
        }
    }

    // --- Modules 16 & 17: OLT & GPON / ONU Monitoring ---
    fun queryOltLive(
        context: Context,
        vendor: OltVendor,
        host: String,
        portStr: String,
        username: String,
        password: String,
        ponInterface: String
    ) {
        val port = portStr.toIntOrNull() ?: vendor.defaultPort
        viewModelScope.launch {
            _uiState.update { it.copy(oltLoading = true, oltActionMessage = null) }
            val cmds = OltGponEngine.buildQueryCommands(vendor, ponInterface)
            val session = OltGponEngine.executeTelnetSession(vendor, host, port, username, password, cmds)
            if (session.connected && session.parsedOnus.isNotEmpty()) {
                session.parsedOnus.forEach { parsed ->
                    repository.saveOnu(
                        OnuRecordEntity(
                            odpCode = "LIVE-${ponInterface.ifBlank { "PON" }}",
                            oltHost = host.trim(),
                            ponInterface = parsed.ponInterface,
                            onuIndex = parsed.onuIndex,
                            serialNumber = parsed.serialNumber,
                            vendor = vendor.name,
                            vlanId = 100,
                            rxPowerDbm = parsed.rxPowerDbm,
                            txPowerDbm = parsed.txPowerDbm,
                            status = parsed.status,
                            sourceMode = "LIVE_OLT"
                        )
                    )
                    if (parsed.status == "LOS" || (parsed.rxPowerDbm != null && parsed.rxPowerDbm < -28.0)) {
                        NotificationHelper.sendNotification(
                            context,
                            2000 + parsed.onuIndex,
                            "GPON Optical Alert: ${parsed.serialNumber}",
                            "Status=${parsed.status}, RX=${parsed.rxPowerDbm ?: "N/A"} dBm on $host",
                            isCriticalAlert = true
                        )
                    }
                }
            }
            _uiState.update {
                it.copy(
                    oltLoading = false,
                    oltSession = session,
                    oltActionMessage = if (session.connected) {
                        "Telnet session finished. Parsed ${session.parsedOnus.size} ONU record(s)."
                    } else session.errorMessage
                )
            }
            repository.logAudit("OLT_GPON", "LIVE_QUERY_${vendor.name}", "$host:$port", if (session.connected) "SUCCESS" else "ERROR", session.errorMessage ?: "Parsed ${session.parsedOnus.size} ONUs")
        }
    }

    fun registerOnuOnOlt(
        vendor: OltVendor,
        host: String,
        portStr: String,
        username: String,
        password: String,
        ponInterface: String,
        onuIndex: Int,
        serialNumber: String,
        vlanId: Int,
        odpCode: String,
        customerName: String
    ) {
        val port = portStr.toIntOrNull() ?: vendor.defaultPort
        viewModelScope.launch {
            _uiState.update { it.copy(oltLoading = true) }
            val cmds = OltGponEngine.buildRegistrationCommands(vendor, ponInterface, onuIndex, serialNumber, vlanId, customerName)
            val session = OltGponEngine.executeTelnetSession(vendor, host, port, username, password, cmds)
            if (session.connected) {
                repository.saveOnu(
                    OnuRecordEntity(
                        odpCode = odpCode.ifBlank { "ODP-UNASSIGNED" },
                        oltHost = host.trim(),
                        ponInterface = ponInterface,
                        onuIndex = onuIndex,
                        serialNumber = serialNumber.trim().uppercase(),
                        vendor = vendor.name,
                        vlanId = vlanId,
                        status = "UNKNOWN",
                        sourceMode = "LIVE_OLT"
                    )
                )
            }
            _uiState.update {
                it.copy(
                    oltLoading = false,
                    oltSession = session,
                    oltActionMessage = if (session.connected) {
                        "Registration CLI executed on $host. Verify ONU optical state."
                    } else session.errorMessage
                )
            }
            repository.logAudit("OLT_GPON", "CONFIRMED_ONU_REG", serialNumber, if (session.connected) "CONFIRMED_CHANGE" else "ERROR", cmds.joinToString("; "))
        }
    }

    fun addOdpMapping(code: String, oltHost: String, pon: String, ratio: String, location: String) {
        if (code.isBlank()) return
        viewModelScope.launch {
            val cap = ratio.substringAfter(":", "8").toIntOrNull() ?: 8
            repository.saveOdp(
                OltOdpEntity(
                    odpCode = code.trim().uppercase(),
                    oltHost = oltHost.trim(),
                    ponInterface = pon.trim(),
                    splitterRatio = ratio,
                    capacity = cap,
                    location = location.trim()
                )
            )
        }
    }

    fun addFieldOnuRecord(
        context: Context,
        odpCode: String,
        oltHost: String,
        pon: String,
        sn: String,
        vlan: Int,
        rxDbm: Double?,
        status: String
    ) {
        if (sn.isBlank()) return
        viewModelScope.launch {
            repository.saveOnu(
                OnuRecordEntity(
                    odpCode = odpCode.ifBlank { "ODP-01" },
                    oltHost = oltHost.trim(),
                    ponInterface = pon.trim(),
                    onuIndex = 1,
                    serialNumber = sn.trim().uppercase(),
                    vendor = "FIELD",
                    vlanId = vlan,
                    rxPowerDbm = rxDbm,
                    status = status,
                    sourceMode = "FIELD_RECORDED"
                )
            )
            if (status == "LOS" || (rxDbm != null && rxDbm < -28.0)) {
                NotificationHelper.sendNotification(
                    context,
                    sn.hashCode(),
                    "ONU Optical Alert ($sn)",
                    "ODP $odpCode reported $status (RX=${rxDbm ?: "N/A"} dBm)",
                    isCriticalAlert = true
                )
            }
        }
    }

    fun deleteOdp(odp: OltOdpEntity) {
        viewModelScope.launch { repository.deleteOdp(odp.id, odp.odpCode) }
    }

    fun deleteOnu(onu: OnuRecordEntity) {
        viewModelScope.launch { repository.deleteOnu(onu.id, onu.serialNumber) }
    }

    // --- Module 18: Customer Monitoring ---
    fun addCustomer(
        code: String,
        name: String,
        siteType: String,
        plan: String,
        pppoeUser: String,
        ip: String,
        onuSn: String,
        odpCode: String
    ) {
        if (code.isBlank() || name.isBlank()) return
        viewModelScope.launch {
            repository.saveCustomer(
                CustomerEntity(
                    customerCode = code.trim().uppercase(),
                    name = name.trim(),
                    siteType = siteType,
                    servicePlan = plan.trim(),
                    pppoeUsername = pppoeUser.trim(),
                    assignedIp = ip.trim(),
                    onuSerial = onuSn.trim().uppercase(),
                    odpCode = odpCode.trim().uppercase(),
                    status = "UNKNOWN"
                )
            )
        }
    }

    fun deleteCustomer(customer: CustomerEntity) {
        viewModelScope.launch { repository.deleteCustomer(customer.id, customer.customerCode) }
    }

    fun probeAllCustomers(context: Context) {
        val list = customers.value
        if (list.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(customerProbeLoading = true, customerMessage = null) }
            var onlineCount = 0
            var offlineCount = 0
            list.forEach { cust ->
                if (CidrCalculator.isValidHost(cust.assignedIp)) {
                    val ping = runCatching { diagEngine.ping(cust.assignedIp, 2, 1200, 80) }.getOrNull()
                    if (ping != null && ping.received > 0) {
                        onlineCount++
                        repository.updateCustomerStatus(cust.id, "ONLINE", ping.avgMs?.toInt())
                    } else {
                        offlineCount++
                        repository.updateCustomerStatus(cust.id, "OFFLINE", null)
                    }
                }
            }
            val msg = "Probed ${list.size} customer endpoint(s): $onlineCount ONLINE, $offlineCount OFFLINE."
            _uiState.update { it.copy(customerProbeLoading = false, customerMessage = msg) }
            repository.logAudit("CUSTOMER_MONITOR", "BATCH_PROBE", "${list.size} customers", "INFO", msg)
            if (offlineCount > 0) {
                NotificationHelper.sendNotification(context, 3001, "Customer Outage Alert", msg, isCriticalAlert = true)
            }
        }
    }
}
