package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.ResponsivePageContainer
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusTone
import com.example.ui.navigation.HubGroup
import com.example.ui.navigation.ModuleNavItem
import com.example.ui.navigation.ToolkitModules
import com.example.ui.navigation.ToolkitRoutes

@Composable
fun ModuleHubScreen(
    group: HubGroup,
    title: String,
    subtitle: String,
    onNavigate: (String) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val items = remember(group, search) {
        ToolkitModules.all
            .filter { it.group == group && it.route != ToolkitRoutes.DASHBOARD }
            .filter {
                search.isBlank() ||
                    it.title.contains(search, ignoreCase = true) ||
                    it.subtitle.contains(search, ignoreCase = true)
            }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(title = title, subtitle = subtitle)
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            ResponsivePageContainer {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Filter modules") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("hub_search_input")
                )

                items.forEach { mod ->
                    ModuleHubCard(mod = mod, onClick = { onNavigate(mod.route) })
                }

                if (group == HubGroup.OPS) {
                    ModuleHubCard(
                        mod = ModuleNavItem(
                            number = 0,
                            title = "Feature Compatibility & QC Docs",
                            subtitle = "Status matrix, DB schema, API docs & known limitations",
                            route = ToolkitRoutes.MOD_COMPATIBILITY,
                            group = HubGroup.OPS,
                            icon = Icons.Filled.FactCheck
                        ),
                        onClick = { onNavigate(ToolkitRoutes.MOD_COMPATIBILITY) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleHubCard(
    mod: ModuleNavItem,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("module_card_${mod.route}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = mod.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (mod.number > 0) {
                            StatusChip(text = "M${mod.number}", tone = StatusTone.INFO)
                        }
                        Text(mod.title, style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = mod.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Open ${mod.title}"
            )
        }
    }
}
