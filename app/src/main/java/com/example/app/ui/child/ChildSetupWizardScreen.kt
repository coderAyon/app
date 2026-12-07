package com.example.app.ui.child

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.app.domain.model.ChildPermissionType
import com.example.app.domain.model.PermissionCheckItem
import com.example.app.service.admin.DeviceAdminHelper
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.PermissionStatusBadge
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@Composable
fun ChildSetupWizardScreen(
    uiState: ChildUiState,
    onRefreshPermissions: () -> Unit,
    onCompleteSetup: () -> Unit,
    showBackToProtection: Boolean = false,
    onBackToProtection: (() -> Boolean)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                onRefreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val activityLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        onRefreshPermissions()
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshPermissions()
    }

    val vpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            onRefreshPermissions()
        } else {
            onRefreshPermissions()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(MidnightSlate, MidnightDeep)))
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "5-Minute Child Setup Wizard",
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = "Complete these one-time permissions so Parent Mode can protect this device with zero touch afterward.",
                style = MaterialTheme.typography.bodyMedium
            )

            GuardianCard(borderColor = ElectricIndigo.copy(alpha = 0.5f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Setup Progress",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "${uiState.grantedCount} / ${uiState.permissions.size} Granted",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = if (uiState.allMandatoryGranted) EmeraldSafe else IndigoSoft
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                val progress = if (uiState.permissions.isEmpty()) 0f
                else uiState.grantedCount.toFloat() / uiState.permissions.size.toFloat()
                LinearProgressIndicator(
                    progress = { progress },
                    color = if (uiState.allMandatoryGranted) EmeraldSafe else ElectricIndigo,
                    trackColor = SlateBorder.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                )
            }

            // Android 13-16 Restricted Settings helper card
            GuardianCard(
                borderColor = AmberWarn.copy(alpha = 0.55f),
                containerColor = AmberBg.copy(alpha = 0.35f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = AmberWarn
                    )
                    Text(
                        text = "Android 13–16 Restricted Settings Guide",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "If Accessibility Service appears greyed out: tap below to open App Info -> tap the top-right 3-dot menu (⋮) -> select \"Allow restricted settings\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { openAppInfoSettings(context) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Open App Info (Allow Restricted Settings)",
                        color = AmberWarn,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            uiState.permissions.forEach { item ->
                PermissionWizardRow(
                    item = item,
                    onClick = {
                        when (item.type) {
                            ChildPermissionType.DEVICE_ADMIN -> {
                                runCatching {
                                    activityLauncher.launch(DeviceAdminHelper.createActivationIntent(context))
                                }.onFailure { openAppInfoSettings(context) }
                            }
                            ChildPermissionType.ACCESSIBILITY -> {
                                runCatching {
                                    activityLauncher.launch(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }.onFailure { openAppInfoSettings(context) }
                            }
                            ChildPermissionType.USAGE_ACCESS -> {
                                runCatching {
                                    activityLauncher.launch(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                                }.onFailure { openAppInfoSettings(context) }
                            }
                            ChildPermissionType.OVERLAY -> {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                runCatching { activityLauncher.launch(intent) }.onFailure {
                                    runCatching {
                                        activityLauncher.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                                    }.onFailure { openAppInfoSettings(context) }
                                }
                            }
                            ChildPermissionType.VPN -> {
                                val prepareIntent = runCatching { VpnService.prepare(context) }.getOrNull()
                                if (prepareIntent != null) {
                                    runCatching { vpnLauncher.launch(prepareIntent) }
                                        .onFailure { openAppInfoSettings(context) }
                                } else {
                                    onRefreshPermissions()
                                }
                            }
                            ChildPermissionType.BATTERY_OPTIMIZATION -> {
                                launchBatteryOptimizationIntent(context) { intent ->
                                    runCatching { activityLauncher.launch(intent) }
                                        .onFailure { openAppInfoSettings(context) }
                                }
                            }
                            ChildPermissionType.NOTIFICATIONS -> {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    runCatching {
                                        notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }.onFailure { openAppInfoSettings(context) }
                                }
                            }
                        }
                    }
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    if (showBackToProtection && onBackToProtection != null) {
                        onBackToProtection()
                    } else {
                        onCompleteSetup()
                    }
                },
                enabled = uiState.allMandatoryGranted,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldSafe,
                    disabledContainerColor = SlateCard
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (uiState.allMandatoryGranted) {
                        if (showBackToProtection) "Return to Active Protection"
                        else "Complete Setup & Activate Protection"
                    } else {
                        "Grant All 6 Core Permissions to Keep Protected"
                    },
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PermissionWizardRow(
    item: PermissionCheckItem,
    onClick: () -> Unit
) {
    val icon = when (item.type) {
        ChildPermissionType.DEVICE_ADMIN -> Icons.Rounded.AdminPanelSettings
        ChildPermissionType.ACCESSIBILITY -> Icons.Rounded.AccessibilityNew
        ChildPermissionType.USAGE_ACCESS -> Icons.Rounded.QueryStats
        ChildPermissionType.OVERLAY -> Icons.Rounded.Layers
        ChildPermissionType.VPN -> Icons.Rounded.VpnLock
        ChildPermissionType.BATTERY_OPTIMIZATION -> Icons.Rounded.BatteryChargingFull
        ChildPermissionType.NOTIFICATIONS -> Icons.Rounded.NotificationsActive
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = SlateCard,
        border = BorderStroke(
            1.dp,
            if (item.isGranted) EmeraldSafe.copy(alpha = 0.45f) else SlateBorder
        )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        (if (item.isGranted) EmeraldSafe else ElectricIndigo).copy(alpha = 0.18f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (item.isGranted) EmeraldSafe else IndigoSoft,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${item.stepNumber}. ${item.title}",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            PermissionStatusBadge(isGranted = item.isGranted)
        }
    }
}

private fun openAppInfoSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null)
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}

@SuppressLint("BatteryLife")
private fun launchBatteryOptimizationIntent(
    context: Context,
    launch: (Intent) -> Unit
) {
    val direct = Intent(
        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        Uri.parse("package:${context.packageName}")
    )
    runCatching { launch(direct) }.onFailure {
        runCatching { launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            .onFailure { openAppInfoSettings(context) }
    }
}
