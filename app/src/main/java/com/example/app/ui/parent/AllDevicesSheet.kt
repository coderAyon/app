package com.example.app.ui.parent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceCatalogEntry
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.ui.components.DevicePreviewCard
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.PhoneMiniatureThumbnail
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllDevicesSheet(
    devices: List<ChildDeviceDashboardState>,
    selectedChildId: String,
    onSelectChild: (String) -> Unit,
    onEditDevice: (String) -> Unit,
    onDismiss: () -> Unit,
    catalogDevices: List<ChildDeviceCatalogEntry> = emptyList(),
    onRelinkCatalogDevice: (ChildDeviceCatalogEntry) -> Unit = {},
    onRemoveCatalogDevice: (String) -> Unit = {}
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val filtered = remember(devices, searchQuery) {
        filterPairedDevices(devices, searchQuery)
    }
    val filteredCatalog = remember(catalogDevices, searchQuery) {
        filterCatalogDevices(catalogDevices, searchQuery)
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = if (devices.isNotEmpty()) {
                    "Child Devices (${devices.size})"
                } else {
                    "Saved Device Catalog (${catalogDevices.size})"
                },
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search name, model, or ID...") },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = TextSecondary)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MidnightSlate,
                    unfocusedContainerColor = MidnightSlate,
                    focusedBorderColor = ElectricIndigo,
                    unfocusedBorderColor = SlateBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (filtered.isEmpty() && filteredCatalog.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (searchQuery.isNotBlank()) {
                            "No device matches \"${searchQuery.trim()}\""
                        } else {
                            "No connected or saved devices yet"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    if (searchQuery.isNotBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        TextButton(onClick = { searchQuery = "" }) {
                            Text("Show All Devices")
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    if (filtered.isNotEmpty()) {
                        item(key = "active_devices_header") {
                            Text(
                                text = "Connected Now (${filtered.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = IndigoSoft
                            )
                        }
                        items(
                            items = filtered,
                            key = { it.policy.childDeviceId }
                        ) { device ->
                            DevicePreviewCard(
                                profile = device.policy.resolvePhoneProfile(),
                                devicePhotoBase64 = device.policy.devicePhotoBase64,
                                isOnline = device.presence.online,
                                batteryLevel = device.presence.batteryLevel,
                                isSelected = device.policy.childDeviceId == selectedChildId,
                                showSelectionHighlight = true,
                                protectionEnabled = device.policy.protectionEnabled,
                                childSetupComplete = device.policy.childSetupComplete,
                                onSelect = {
                                    onSelectChild(device.policy.childDeviceId)
                                    onDismiss()
                                },
                                onEditClick = {
                                    onDismiss()
                                    onEditDevice(device.policy.childDeviceId)
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    if (filteredCatalog.isNotEmpty()) {
                        item(key = "catalog_devices_header") {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Previously Linked Catalog (${filteredCatalog.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                        items(
                            items = filteredCatalog,
                            key = { "catalog_${it.childDeviceId}" }
                        ) { entry ->
                            CatalogDeviceCard(
                                entry = entry,
                                onRelink = {
                                    onDismiss()
                                    onRelinkCatalogDevice(entry)
                                },
                                onRemove = { onRemoveCatalogDevice(entry.childDeviceId) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CatalogDeviceCard(
    entry: ChildDeviceCatalogEntry,
    onRelink: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = entry.resolvePhoneProfile()
    val statusText = buildString {
        val reason = when (entry.unlinkedReason) {
            "child_uninstall" -> "Uninstalled on Child"
            "parent_uninstall" -> "Disconnected before uninstall"
            else -> "Unlinked"
        }
        append(reason)
        if (entry.unlinkedAt > 0L) {
            append(" • ${Formatters.formatLastSeen(entry.unlinkedAt)}")
        }
    }
    val modelLine = listOf(profile.productName, profile.shortShieldId)
        .filter { it.isNotBlank() }
        .joinToString(" • ")

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MidnightSlate,
        border = BorderStroke(1.dp, SlateBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PhoneMiniatureThumbnail(
                profile = profile,
                photoBase64 = entry.devicePhotoBase64,
                isOnline = false,
                showOnlineDot = false,
                width = 48.dp,
                height = 56.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = profile.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (modelLine.isNotBlank()) {
                    Text(
                        text = modelLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = IndigoSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Button(
                onClick = onRelink,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricIndigo,
                    contentColor = androidx.compose.ui.graphics.Color.White
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddLink,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Re-link",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove from catalog",
                    tint = CrimsonAlert,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

fun filterPairedDevices(
    devices: List<ChildDeviceDashboardState>,
    rawQuery: String
): List<ChildDeviceDashboardState> {
    val q = rawQuery.trim().lowercase()
    if (q.isBlank()) return devices
    return devices.filter { device ->
        val profile = device.policy.resolvePhoneProfile()
        profile.displayTitle.lowercase().contains(q) ||
            profile.productName.lowercase().contains(q) ||
            profile.modelName.lowercase().contains(q) ||
            profile.shortShieldId.lowercase().contains(q) ||
            device.policy.deviceManufacturer.lowercase().contains(q)
    }
}

fun filterCatalogDevices(
    devices: List<ChildDeviceCatalogEntry>,
    rawQuery: String
): List<ChildDeviceCatalogEntry> {
    val q = rawQuery.trim().lowercase()
    if (q.isBlank()) return devices
    return devices.filter { entry ->
        val profile = entry.resolvePhoneProfile()
        profile.displayTitle.lowercase().contains(q) ||
            profile.productName.lowercase().contains(q) ||
            profile.modelName.lowercase().contains(q) ||
            profile.shortShieldId.lowercase().contains(q) ||
            entry.deviceManufacturer.lowercase().contains(q)
    }
}
