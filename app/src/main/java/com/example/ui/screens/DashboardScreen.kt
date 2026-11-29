package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cable
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.NetworkPing
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.MonoMetricRow
import com.example.ui.components.NocCard
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusTone
import com.example.ui.navigation.ToolkitRoutes
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NocAmber400
import com.example.ui.theme.NocEmerald400
import com.example.ui.theme.NocNavy950
import com.example.ui.theme.NocRed400
import com.example.ui.viewmodel.NetworkToolsViewModel
import com.example.ui.viewmodel.OpsViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
    opsViewModel: OpsViewModel,
    networkViewModel: NetworkToolsViewModel,
    onNavigate: (String) -> Unit
) {
    val context = LocalContext.current
    val opsState by opsViewModel.uiState.collectAsStateWithLifecycle()
    val netState by networkViewModel.uiState.collectAsStateWithLifecycle()
    val devices by opsViewModel.devices.collectAsStateWithLifecycle()
    val onus by opsViewModel.onus.collectAsStateWithLifecycle()
    val customers by opsViewModel.customers.collectAsStateWithLifecycle()
    val audits by opsViewModel.auditLogs.collectAsStateWithLifecycle()

    val locGranted = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED

    LaunchedEffect(Unit) {
        networkViewModel.refreshWifiDiagnostics(context, locGranted)
        opsViewModel.refreshNotificationStatus(context)
    }

    val losCount = onus.count { it.status == "LOS" || (it.rxPowerDbm != null && it.rxPowerDbm < -28.0) }
    val offlineCust = customers.count { it.status == "OFFLINE" || it.status == "LOS" }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            title = "IT Net Toolkit",
            subtitle = "NOC & Field Infrastructure Console (22 Modules)",
            actions = {
                IconButton(
                    onClick = { opsViewModel.toggleDarkTheme() },
                    modifier = Modifier.testTag("toggle_theme_button")
                ) {
                    Icon(
                        imageVector = if (opsState.darkThemeEnabled) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                        contentDescription = "Toggle theme"
                    )
                }
            }
        )

        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                // Hero NOC Banner
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large
                ) {
                    Box(modifier = Modifier.fillMaxWidth().height(164.dp)) {
                        Image(
                            painter = painterResource(id = R.drawable.img_noc_hero),
                            contentDescription = "NOC fiber and router operations illustration",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(0.dp)
                                .let { m ->
                                    m
                                }
                        ) {
                            Surface(
                                color = Color.Transparent,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(MaterialTheme.shapes.large)
                                        .let { mod -> mod }
                                )
                            }
                        }
                        // Dark gradient overlay for legibility
                        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(NocNavy950.copy(alpha = 0.92f), NocNavy950.copy(alpha = 0.45f))
                                )
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                StatusChip(
                                    text = if (opsState.keystoreReady) "KEYSTORE AES-256" else "KEYSTORE",
                                    tone = if (opsState.keystoreReady) StatusTone.SUCCESS else StatusTone.WARNING
                                )
                                StatusChip(text = "SQLITE READY", tone = StatusTone.INFO)
                            }
                            Column {
                                Text(
                                    text = "Field Operations Console",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White
                                )
                                Text(
                                    text = "Corporate • Hotel • CCTV • ISP • MikroTik • GPON",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }
                }

                // Live Local Network & Radio Telemetry
                val wifi = netState.wifiSnapshot
                NocCard(
                    title = "Active Interface Telemetry",
                    subtitle = if (wifi?.isWifiConnected == true) "Connected via Wi-Fi" else "Inspecting active interface",
                    icon = Icons.Filled.Wifi,
                    badgeText = if (wifi?.isWifiConnected == true) "UP" else "CHECK",
                    badgeTone = if (wifi?.isWifiConnected == true) StatusTone.SUCCESS else StatusTone.WARNING
                ) {
                    MonoMetricRow("Local IPv4", wifi?.localIpv4 ?: "Detecting...")
                    MonoMetricRow("Default Gateway", wifi?.gatewayIpv4 ?: "Unavailable")
                    MonoMetricRow("SSID / Band", "${wifi?.ssid ?: "-"} (${wifi?.bandLabel ?: "-"})")
                    MonoMetricRow("RSSI / Link Speed", "${wifi?.rssiDbm?.let { "$it dBm" } ?: "N/A"} / ${wifi?.linkSpeedMbps?.let { "$it Mbps" } ?: "N/A"}")
                    MonoMetricRow("DNS Servers", wifi?.dnsServers?.joinToString(", ")?.ifBlank { "None" } ?: "None")
                }

                // Inventory & Alert Counters
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DashboardStatTile(
                        title = "Saved Devices",
                        value = devices.size.toString(),
                        subtitle = "Keystore Vault",
                        icon = Icons.Filled.Storage,
                        tone = StatusTone.INFO,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(ToolkitRoutes.MOD_MIKROTIK) }
                    )
                    DashboardStatTile(
                        title = "ONU Alerts",
                        value = losCount.toString(),
                        subtitle = "${onus.size} total ONUs",
                        icon = Icons.Filled.Cable,
                        tone = if (losCount > 0) StatusTone.ERROR else StatusTone.SUCCESS,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(ToolkitRoutes.MOD_ONU) }
                    )
                    DashboardStatTile(
                        title = "Offline Cust.",
                        value = offlineCust.toString(),
                        subtitle = "${customers.size} monitored",
                        icon = Icons.Filled.Security,
                        tone = if (offlineCust > 0) StatusTone.WARNING else StatusTone.SUCCESS,
                        modifier = Modifier.weight(1f),
                        onClick = { onNavigate(ToolkitRoutes.MOD_CUSTOMERS) }
                    )
                }

                // Quick Launch Grid
                Text(
                    text = "Quick Launch Field Modules",
                    style = MaterialTheme.typography.titleMedium
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionCard("Ping & Probe", "ICMP / TCP", Icons.Filled.NetworkPing, Modifier.weight(1f).testTag("quick_ping")) {
                        onNavigate(ToolkitRoutes.MOD_PING)
                    }
                    QuickActionCard("MikroTik API", "v6 / v7 :8728", Icons.Filled.Router, Modifier.weight(1f).testTag("quick_mikrotik")) {
                        onNavigate(ToolkitRoutes.MOD_MIKROTIK)
                    }
                    QuickActionCard("QC Matrix", "22 Modules", Icons.Filled.FactCheck, Modifier.weight(1f).testTag("quick_compat")) {
                        onNavigate(ToolkitRoutes.MOD_COMPATIBILITY)
                    }
                }

                // Recent Audit Activity
                NocCard(
                    title = "Recent Audit Trail",
                    subtitle = "Latest SQLite operational events",
                    badgeText = "${audits.size} LOGS",
                    badgeTone = StatusTone.NEUTRAL
                ) {
                    if (audits.isEmpty()) {
                        Text(
                            text = "No actions logged yet. Run a diagnostic probe or save a device to begin auditing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                        audits.take(6).forEach { log ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${log.module} • ${log.action}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${log.target}: ${log.details}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = fmt.format(Date(log.timestamp)),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    color = when (log.status) {
                                        "ERROR" -> NocRed400
                                        "WARNING" -> NocAmber400
                                        else -> NocEmerald400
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

@Composable
private fun DashboardStatTile(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    tone: StatusTone,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold
            )
            Text(title, style = MaterialTheme.typography.labelLarge)
            StatusChip(text = subtitle, tone = tone)
        }
    }
}

@Composable
private fun QuickActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
