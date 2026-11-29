package com.example.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.ui.graphics.vector.ImageVector

object ToolkitRoutes {
    const val DASHBOARD = "dashboard"
    const val HUB_NET = "hub_net"
    const val HUB_INFRA = "hub_infra"
    const val HUB_OPS = "hub_ops"

    const val MOD_PING = "mod_ping"
    const val MOD_IPAM = "mod_ipam"
    const val MOD_SUBNET_SCAN = "mod_subnet_scan"
    const val MOD_PORT_SCAN = "mod_port_scan"
    const val MOD_DNS = "mod_dns"
    const val MOD_TRACEROUTE = "mod_traceroute"
    const val MOD_SPEED_TEST = "mod_speed_test"
    const val MOD_COMPUTER = "mod_computer"
    const val MOD_CCTV = "mod_cctv"
    const val MOD_PRINTER = "mod_printer"
    const val MOD_WIFI = "mod_wifi"
    const val MOD_MIKROTIK = "mod_mikrotik"
    const val MOD_MODEM = "mod_modem"
    const val MOD_WAN = "mod_wan"
    const val MOD_OLT = "mod_olt"
    const val MOD_ONU = "mod_onu"
    const val MOD_CUSTOMERS = "mod_customers"
    const val MOD_REPORTS = "mod_reports"
    const val MOD_BACKUP = "mod_backup"
    const val MOD_AUDIT = "mod_audit"
    const val MOD_NOTIFICATIONS = "mod_notifications"
    const val MOD_COMPATIBILITY = "mod_compatibility"
}

enum class HubGroup { NET, INFRA, OPS }

data class ModuleNavItem(
    val number: Int,
    val title: String,
    val subtitle: String,
    val route: String,
    val group: HubGroup,
    val icon: ImageVector
)

object ToolkitModules {
    val all: List<ModuleNavItem> = listOf(
        ModuleNavItem(1, "Dashboard", "NOC live summary", ToolkitRoutes.DASHBOARD, HubGroup.OPS, Icons.Filled.Dashboard),
        ModuleNavItem(2, "Network Diagnostics", "Ping 1-100 pkts & TCP probe", ToolkitRoutes.MOD_PING, HubGroup.NET, Icons.Filled.NetworkPing),
        ModuleNavItem(3, "IP Management", "CIDR /1-/32 & SQLite IPAM", ToolkitRoutes.MOD_IPAM, HubGroup.NET, Icons.Filled.Calculate),
        ModuleNavItem(4, "Network Scanner", "Subnet /24-/16 rate-limited", ToolkitRoutes.MOD_SUBNET_SCAN, HubGroup.NET, Icons.Filled.Radar),
        ModuleNavItem(5, "TCP Port Scanner", "Ports 1-65535 & services", ToolkitRoutes.MOD_PORT_SCAN, HubGroup.NET, Icons.Filled.Security),
        ModuleNavItem(6, "DNS Tools", "UDP/53 & DoH A/MX/TXT/PTR", ToolkitRoutes.MOD_DNS, HubGroup.NET, Icons.Filled.Dns),
        ModuleNavItem(7, "Traceroute", "Max 30 hops + reverse DNS", ToolkitRoutes.MOD_TRACEROUTE, HubGroup.NET, Icons.Filled.Route),
        ModuleNavItem(8, "Speed Test", "HTTP latency, DL & UL Mbps", ToolkitRoutes.MOD_SPEED_TEST, HubGroup.NET, Icons.Filled.Speed),
        ModuleNavItem(12, "Wi-Fi Diagnostics", "Signal, channel, gateway & APs", ToolkitRoutes.MOD_WIFI, HubGroup.NET, Icons.Filled.Wifi),

        ModuleNavItem(9, "Computer Support", "RDP/SMB/SSH, OUI & Wake-on-LAN", ToolkitRoutes.MOD_COMPUTER, HubGroup.INFRA, Icons.Filled.Computer),
        ModuleNavItem(10, "CCTV & NVR Support", "RTSP 554 probe & ONVIF UDP", ToolkitRoutes.MOD_CCTV, HubGroup.INFRA, Icons.Filled.Videocam),
        ModuleNavItem(11, "Printer Support", "RAW 9100, IPP 631 & LPR 515", ToolkitRoutes.MOD_PRINTER, HubGroup.INFRA, Icons.Filled.Print),
        ModuleNavItem(13, "MikroTik RouterOS API", "v6/v7 API 8728 & SSL 8729", ToolkitRoutes.MOD_MIKROTIK, HubGroup.INFRA, Icons.Filled.Router),
        ModuleNavItem(14, "Modem Multi-brand", "ZTE, Huawei, FiberHome, TP-Link, Nokia", ToolkitRoutes.MOD_MODEM, HubGroup.INFRA, Icons.Filled.SettingsEthernet),
        ModuleNavItem(15, "WAN Configuration", "PPPoE, DHCP, Static IP & VLAN", ToolkitRoutes.MOD_WAN, HubGroup.INFRA, Icons.Filled.Tune),
        ModuleNavItem(16, "OLT & GPON Mgmt", "Telnet CLI, ODP & ONU reg", ToolkitRoutes.MOD_OLT, HubGroup.INFRA, Icons.Filled.Cable),
        ModuleNavItem(17, "ONU Monitoring", "Optical RX/TX dBm & LOS alert", ToolkitRoutes.MOD_ONU, HubGroup.INFRA, Icons.Filled.Analytics),
        ModuleNavItem(18, "Customer Monitoring", "Corp, Hotel, ISP & RT/RW Net", ToolkitRoutes.MOD_CUSTOMERS, HubGroup.INFRA, Icons.Filled.People),

        ModuleNavItem(19, "Report Generator", "Export Markdown, CSV & HTML", ToolkitRoutes.MOD_REPORTS, HubGroup.OPS, Icons.Filled.FactCheck),
        ModuleNavItem(20, "Backup & Restore", "SQLite JSON export/import", ToolkitRoutes.MOD_BACKUP, HubGroup.OPS, Icons.Filled.Backup),
        ModuleNavItem(21, "Audit Log & Rollback", "Change trail & config snapshots", ToolkitRoutes.MOD_AUDIT, HubGroup.OPS, Icons.Filled.History),
        ModuleNavItem(22, "Notification System", "LOS & outage alert channels", ToolkitRoutes.MOD_NOTIFICATIONS, HubGroup.OPS, Icons.Filled.NotificationsActive)
    )
}
