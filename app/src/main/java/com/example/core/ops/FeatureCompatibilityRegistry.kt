package com.example.core.ops

enum class QcState(val label: String) {
    TESTED("Tested"),
    IMPLEMENTED("Implemented"),
    PARTIAL("Partially Supported"),
    NOT_SUPPORTED("Not Supported")
}

data class ModuleCompatibilityEntry(
    val number: Int,
    val moduleName: String,
    val status: QcState,
    val protocolDetails: String,
    val limitations: String
)

object FeatureCompatibilityRegistry {

    val entries: List<ModuleCompatibilityEntry> = listOf(
        ModuleCompatibilityEntry(1, "Dashboard", QcState.TESTED, "Live ConnectivityManager + Room SQLite telemetry", "Requires active network/Wi-Fi for live radio metrics."),
        ModuleCompatibilityEntry(2, "Network Diagnostics (Ping)", QcState.TESTED, "/system/bin/ping (1-100 pkts, 100-10000ms) + TCP fallback", "Some Android SELinux kernels restrict raw ICMP; TCP probe fallback is transparently labeled."),
        ModuleCompatibilityEntry(3, "IP Management (CIDR & IPAM)", QcState.TESTED, "IPv4 CIDR /1-/32 math + SQLite subnet/IP inventory", "IPv4 focused; IPv6 subnet planning not included."),
        ModuleCompatibilityEntry(4, "Network Scanner", QcState.TESTED, "Subnet /24-/16 with concurrency semaphore & rate limit", "Scanning /16 (65,534 hosts) takes several minutes depending on LAN timeout; MAC resolution restricted on Android 11+ /proc/net/arp."),
        ModuleCompatibilityEntry(5, "TCP Port Scanner", QcState.TESTED, "TCP connect scan ports 1-65535 + service signatures", "UDP port scanning is not reliably detectable without raw ICMP unreachable sockets on unrooted Android."),
        ModuleCompatibilityEntry(6, "DNS Tools", QcState.TESTED, "Raw UDP/53 packet query + DoH (dns.google) + System DNS", "Supports A, AAAA, MX, TXT, NS, CNAME, PTR."),
        ModuleCompatibilityEntry(7, "Traceroute", QcState.TESTED, "TTL 1..30 ICMP hop probe + reverse DNS", "Depends on intermediate routers returning ICMP Time Exceeded."),
        ModuleCompatibilityEntry(8, "Speed Test", QcState.TESTED, "HTTP/HTTPS latency + streaming DL/UL throughput", "Requires internet or local HTTP benchmark server; no native iPerf3 binary."),
        ModuleCompatibilityEntry(9, "Computer Support", QcState.TESTED, "SSH/SMB/RDP/VNC/WinRM port matrix, OUI lookup, UDP WoL", "Local ARP table (/proc/net/arp) is restricted by SELinux on Android 11+."),
        ModuleCompatibilityEntry(10, "CCTV & NVR Support", QcState.TESTED, "RTSP OPTIONS/554 probe + ONVIF WS-Discovery UDP/3702", "Live H.264/H.265 video decoding requires external player/RTSP decoder."),
        ModuleCompatibilityEntry(11, "Printer Support", QcState.TESTED, "RAW 9100 (PJL + Test Page), IPP 631, LPR 515", "Confirm dialog required before sending RAW test page."),
        ModuleCompatibilityEntry(12, "Wi-Fi Diagnostics", QcState.TESTED, "WifiManager + LinkProperties + Nearby AP scan", "Android 8+ requires Fine Location permission for SSID/BSSID/ScanResults."),
        ModuleCompatibilityEntry(13, "MikroTik RouterOS API", QcState.IMPLEMENTED, "Binary API 8728 & API-SSL 8729 (v6 MD5 + v6.43+/v7 auth)", "Protocol encoder/decoder unit-tested; live execution requires reachable RouterOS device."),
        ModuleCompatibilityEntry(14, "Modem Multi-brand Mgmt", QcState.PARTIAL, "ZTE, Huawei, FiberHome, TP-Link, Nokia, Generic HTTP/HTTPS", "ISP-locked firmware & CSRF/RSA login flows vary by model; requires live device verification."),
        ModuleCompatibilityEntry(15, "WAN Configuration", QcState.PARTIAL, "PPPoE, DHCP, Static IP, VLAN, DNS via MikroTik/Modem adapters", "Confirmed apply + pre-change snapshot; modem write success depends on ISP firmware unlock."),
        ModuleCompatibilityEntry(16, "OLT & GPON Management", QcState.PARTIAL, "ZTE/Huawei/FiberHome Telnet CLI + ODP/ONU SQLite mapping", "SSH/SNMPv3 OLT transport is not bundled; Telnet CLI requires reachable OLT management VLAN."),
        ModuleCompatibilityEntry(17, "ONU Monitoring", QcState.IMPLEMENTED, "Live OLT parser + SQLite field log + LOS/dBm thresholds", "Distinguishes LIVE_OLT vs FIELD_RECORDED telemetry."),
        ModuleCompatibilityEntry(18, "Customer Monitoring", QcState.TESTED, "Corporate/Hotel/ISP/RT-RW Net status + real TCP/Ping probe", "Batch probe updates real status & latency into SQLite."),
        ModuleCompatibilityEntry(19, "Report Generator", QcState.TESTED, "Markdown, CSV, HTML export + FileProvider ShareSheet", "Exports real diagnostics, inventory, and audit logs."),
        ModuleCompatibilityEntry(20, "Backup & Restore", QcState.TESTED, "SQLite JSON export/import via SAF (zero storage perms)", "Device-bound Keystore passwords are excluded from portable JSON for security."),
        ModuleCompatibilityEntry(21, "Audit Log", QcState.TESTED, "Immutable-style SQLite trail of diagnostics & config changes", "Logs every configuration confirmation, backup, and probe."),
        ModuleCompatibilityEntry(22, "Notification System", QcState.TESTED, "Android NotificationChannel + API 33+ runtime permission", "Fires real alerts on LOS, optical warnings, and scan completion.")
    )

    val knownLimitations: List<String> = listOf(
        "Android 11+ SELinux blocks reading /proc/net/arp from unprivileged apps; MAC discovery falls back to OUI/manual entry when OS restricts ARP.",
        "Raw ICMP sockets require root on some Android builds; Ping & Traceroute automatically detect ICMP restrictions and label TCP fallback when used.",
        "Modem WebUI CSRF/RSA login tokens vary widely across ISP-customized ZTE, Huawei, FiberHome, and Nokia firmwares; live hardware testing is mandatory before production writes.",
        "OLT live query uses standard Telnet CLI (TCP/23) on management VLAN; SSH/SNMPv3 MIB polling is marked Partially Supported.",
        "Java vs Kotlin note: UI & Android architecture follow Google AI Studio's Kotlin + Jetpack Compose standard while implementing clean modular protocol engines."
    )
}
