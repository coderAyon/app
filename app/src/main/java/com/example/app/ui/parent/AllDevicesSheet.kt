package com.example.app.ui.parent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.ui.components.PrimaryButton
import com.example.app.domain.model.ChildDeviceCatalogEntry
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.PhoneMiniatureThumbnail
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllDevicesSheet(
    devices: List<ChildDeviceDashboardState>,
    selectedChildId: String,
    onSelectChild: (String) -> Unit,
    onEditDevice: (String) -> Unit,
    onAddDevice: () -> Unit = {},
    unlinkedDevices: List<ChildDeviceCatalogEntry> = emptyList(),
    onRelink: (ChildDeviceCatalogEntry) -> Unit = {},
    onRemoveUnlinked: (String) -> Unit = {},
    onDismiss: () -> Unit
) {
    val rows = remember(devices) { devices.chunked(2) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Devices",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = if (devices.isNotEmpty()) {
                            "${devices.size} linked device${if (devices.size == 1) "" else "s"}"
                        } else {
                            "No linked devices yet"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = IndigoTintBg,
                    border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            onDismiss()
                            onAddDevice()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = ElectricIndigo,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Add Device",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = ElectricIndigo
                        )
                    }
                }
            }

            if (devices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MidnightSlate,
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Smartphone,
                            contentDescription = null,
                            tint = IndigoSoft,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = "No connected child phones",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "Tap below to generate a QR code or 6-digit invite link.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            if (devices.isNotEmpty() || unlinkedDevices.isNotEmpty()) {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    items(
                        items = rows,
                        key = { row -> row.joinToString("|") { it.policy.childDeviceId } }
                    ) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            pair.forEach { device ->
                                DeviceGridTile(
                                    device = device,
                                    isSelected = device.policy.childDeviceId == selectedChildId,
                                    onSelect = {
                                        // The connecting screen starts at once, behind the sheet as it slides away.
                                        onSelectChild(device.policy.childDeviceId)
                                        scope.launch {
                                            sheetState.hide()
                                            onDismiss()
                                        }
                                    },
                                    onEdit = {
                                        onDismiss()
                                        onEditDevice(device.policy.childDeviceId)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    if (unlinkedDevices.isNotEmpty()) {
                        item(key = "unlinked-title") {
                            Column(modifier = Modifier.padding(top = 6.dp)) {
                                Text(
                                    text = "Unlinked phones",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Re-link asks that phone to connect again with its saved rules.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                        items(items = unlinkedDevices, key = { "unlinked-${it.childDeviceId}" }) { entry ->
                            CatalogDeviceCard(
                                entry = entry,
                                onRelink = { onRelink(entry) },
                                onRemove = { onRemoveUnlinked(entry.childDeviceId) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            PrimaryButton(
                onClick = {
                    onDismiss()
                    onAddDevice()
                },
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCode2,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Add More Device",
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun DeviceGridTile(
    device: ChildDeviceDashboardState,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val profile = device.policy.resolvePhoneProfile()
    val isOnline = device.presence.online
    val borderColor = if (isSelected) ElectricIndigo else SlateBorder
    val borderWidth = if (isSelected) 1.6.dp else 1.dp

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MidnightSlate,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onSelect)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (isOnline) EmeraldSafe else TextMuted)
                    )
                    Text(
                        text = if (isOnline) "Online" else "Offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isOnline) EmeraldText else TextSecondary,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit ${profile.displayTitle}",
                        tint = IndigoSoft,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            PhoneMiniatureThumbnail(
                profile = profile,
                photoBase64 = device.policy.devicePhotoBase64,
                isOnline = isOnline,
                showOnlineDot = true,
                width = 68.dp,
                height = 80.dp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = profile.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = when {
                    isSelected -> "Active"
                    device.presence.batteryLevel in 0..100 -> "${device.presence.batteryLevel}%"
                    isOnline -> "Connected"
                    else -> "Tap to select"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) ElectricIndigo else TextSecondary,
                maxLines = 1
            )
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
        shape = RoundedCornerShape(18.dp),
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
            PrimaryButton(
                onClick = onRelink,
                shape = RoundedCornerShape(13.dp),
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
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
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
