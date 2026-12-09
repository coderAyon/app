package com.example.app.ui.parent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.ui.components.DevicePreviewCard
import com.example.app.ui.theme.ElectricIndigo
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
    onDismiss: () -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val filtered = remember(devices, searchQuery) {
        filterPairedDevices(devices, searchQuery)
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
                text = "Paired Child Devices (${devices.size})",
                style = MaterialTheme.typography.headlineMedium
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

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No device matches \"${searchQuery.trim()}\"",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TextButton(onClick = { searchQuery = "" }) {
                        Text("Show All Devices")
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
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
