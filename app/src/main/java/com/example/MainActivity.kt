package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.ops.NotificationHelper
import com.example.ui.navigation.HubGroup
import com.example.ui.navigation.ToolkitRoutes
import com.example.ui.screens.AuditLogScreen
import com.example.ui.screens.BackupRestoreScreen
import com.example.ui.screens.CctvSupportScreen
import com.example.ui.screens.CompatibilityDocsScreen
import com.example.ui.screens.ComputerSupportScreen
import com.example.ui.screens.CustomerMonitoringScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DnsToolsScreen
import com.example.ui.screens.IpManagementScreen
import com.example.ui.screens.MikrotikApiScreen
import com.example.ui.screens.ModemManagementScreen
import com.example.ui.screens.ModuleHubScreen
import com.example.ui.screens.NotificationSystemScreen
import com.example.ui.screens.OltGponScreen
import com.example.ui.screens.OnuMonitoringScreen
import com.example.ui.screens.PingDiagnosticsScreen
import com.example.ui.screens.PortScannerScreen
import com.example.ui.screens.PrinterSupportScreen
import com.example.ui.screens.ReportGeneratorScreen
import com.example.ui.screens.SpeedTestScreen
import com.example.ui.screens.SubnetScannerScreen
import com.example.ui.screens.TracerouteScreen
import com.example.ui.screens.WanConfigurationScreen
import com.example.ui.screens.WifiDiagnosticsScreen
import com.example.ui.theme.ToolkitTheme
import com.example.ui.viewmodel.InfraViewModel
import com.example.ui.viewmodel.NetworkToolsViewModel
import com.example.ui.viewmodel.OpsViewModel
import com.example.ui.viewmodel.ToolkitAppContainer

private data class TopLevelTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        NotificationHelper.ensureChannels(this)
        val container = ToolkitAppContainer(applicationContext)

        setContent {
            ToolkitRootApp(container)
        }
    }
}

@Composable
fun ToolkitRootApp(container: ToolkitAppContainer) {
    val factory = remember(container) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(NetworkToolsViewModel::class.java) ->
                        NetworkToolsViewModel(container.repository) as T
                    modelClass.isAssignableFrom(InfraViewModel::class.java) ->
                        InfraViewModel(container.repository) as T
                    modelClass.isAssignableFrom(OpsViewModel::class.java) ->
                        OpsViewModel(
                            container.repository,
                            container.cryptoManager,
                            container.backupRestoreManager,
                            container.reportGenerator
                        ) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
                }
            }
        }
    }

    val netVm: NetworkToolsViewModel = viewModel(factory = factory)
    val infraVm: InfraViewModel = viewModel(factory = factory)
    val opsVm: OpsViewModel = viewModel(factory = factory)
    val opsState by opsVm.uiState.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val topTabs = remember {
        listOf(
            TopLevelTab(ToolkitRoutes.DASHBOARD, "Dashboard", Icons.Filled.Dashboard, "tab_dashboard"),
            TopLevelTab(ToolkitRoutes.HUB_NET, "Net Tools", Icons.Filled.Build, "tab_net_tools"),
            TopLevelTab(ToolkitRoutes.HUB_INFRA, "Infra", Icons.Filled.Router, "tab_infra"),
            TopLevelTab(ToolkitRoutes.HUB_OPS, "Ops & QA", Icons.Filled.FactCheck, "tab_ops")
        )
    }

    val showTopLevelNav = currentDest?.route in topTabs.map { it.route }

    val navigateToTopTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    ToolkitTheme(darkTheme = opsState.darkThemeEnabled) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                bottomBar = {
                    if (!useRail && showTopLevelNav) {
                        NavigationBar {
                            topTabs.forEach { tab ->
                                val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTopTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail && showTopLevelNav) {
                        NavigationRail(modifier = Modifier.fillMaxHeight()) {
                            topTabs.forEach { tab ->
                                val selected = currentDest?.hierarchy?.any { it.route == tab.route } == true
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTopTab(tab.route) },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = { Text(tab.label) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        NavHost(
                            navController = navController,
                            startDestination = ToolkitRoutes.DASHBOARD
                        ) {
                            composable(ToolkitRoutes.DASHBOARD) {
                                DashboardScreen(opsVm, netVm) { route -> navController.navigate(route) }
                            }
                            composable(ToolkitRoutes.HUB_NET) {
                                ModuleHubScreen(
                                    group = HubGroup.NET,
                                    title = "Network Tools",
                                    subtitle = "Ping, IPAM, Subnet, Ports, DNS, Trace, Speed & Wi-Fi"
                                ) { route -> navController.navigate(route) }
                            }
                            composable(ToolkitRoutes.HUB_INFRA) {
                                ModuleHubScreen(
                                    group = HubGroup.INFRA,
                                    title = "Infra & Field Support",
                                    subtitle = "PC, CCTV, Printer, MikroTik, Modem, WAN, OLT, ONU & Customers"
                                ) { route -> navController.navigate(route) }
                            }
                            composable(ToolkitRoutes.HUB_OPS) {
                                ModuleHubScreen(
                                    group = HubGroup.OPS,
                                    title = "Operations & QA",
                                    subtitle = "Reports, Backup/Restore, Audit, Alerts & Compatibility"
                                ) { route -> navController.navigate(route) }
                            }

                            composable(ToolkitRoutes.MOD_PING) {
                                PingDiagnosticsScreen(netVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_IPAM) {
                                IpManagementScreen(netVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_SUBNET_SCAN) {
                                SubnetScannerScreen(netVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_PORT_SCAN) {
                                PortScannerScreen(netVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_DNS) {
                                DnsToolsScreen(netVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_TRACEROUTE) {
                                TracerouteScreen(netVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_SPEED_TEST) {
                                SpeedTestScreen(netVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_WIFI) {
                                WifiDiagnosticsScreen(netVm) { navController.popBackStack() }
                            }

                            composable(ToolkitRoutes.MOD_COMPUTER) {
                                ComputerSupportScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_CCTV) {
                                CctvSupportScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_PRINTER) {
                                PrinterSupportScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_MIKROTIK) {
                                MikrotikApiScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_MODEM) {
                                ModemManagementScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_WAN) {
                                WanConfigurationScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_OLT) {
                                OltGponScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_ONU) {
                                OnuMonitoringScreen(infraVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_CUSTOMERS) {
                                CustomerMonitoringScreen(infraVm) { navController.popBackStack() }
                            }

                            composable(ToolkitRoutes.MOD_REPORTS) {
                                ReportGeneratorScreen(opsVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_BACKUP) {
                                BackupRestoreScreen(opsVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_AUDIT) {
                                AuditLogScreen(opsVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_NOTIFICATIONS) {
                                NotificationSystemScreen(opsVm) { navController.popBackStack() }
                            }
                            composable(ToolkitRoutes.MOD_COMPATIBILITY) {
                                CompatibilityDocsScreen { navController.popBackStack() }
                            }
                        }
                    }
                }
            }
        }
    }
}
