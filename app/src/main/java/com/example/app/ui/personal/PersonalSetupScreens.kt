package com.example.app.ui.personal

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnLock
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.app.R
import com.example.app.ui.child.PrayerReminderSetup
import com.example.app.ui.components.SlideActionBar
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@Composable
internal fun UseModePicker(onPersonal: () -> Unit, onRemote: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().background(SlateCard).safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(156.dp)
                        .background(Brush.radialGradient(listOf(IndigoTintBg, Color.Transparent)), CircleShape)
                        .border(BorderStroke(1.dp, IndigoTintBg), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(133.dp).border(BorderStroke(1.dp, IndigoTintBg), CircleShape))
                    Surface(
                        modifier = Modifier.size(104.dp),
                        shape = RoundedCornerShape(30.dp),
                        shadowElevation = 6.dp
                    ) {
                        Box {
                            Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize())
                            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
                        }
                    }
                }
                Text("ShieldGuard", color = TextPrimary, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                Text("Choose how to use ShieldGuard.", color = TextSecondary, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
            ModeOption(
                title = "For personal use",
                description = "Track Reels and set limits on this phone.",
                icon = Icons.Rounded.PhoneAndroid,
                highlighted = true,
                onClick = onPersonal
            )
            ModeOption(
                title = "For remote control",
                description = "Connect parent and child devices to manage limits.",
                icon = Icons.Rounded.AdminPanelSettings,
                highlighted = false,
                onClick = onRemote
            )
        }
    }
}

@Composable
private fun ModeOption(
    title: String,
    description: String,
    icon: ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = if (highlighted) IndigoTintBg else SlateCard,
        border = BorderStroke(1.dp, if (highlighted) IndigoSoft.copy(alpha = 0.23f) else SlateBorder)
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            SetupIcon(icon, if (highlighted) Color.White else IndigoSoft, if (highlighted) IndigoSoft else IndigoTintBg)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = IndigoSoft, modifier = Modifier.size(22.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PersonalProtectionScreen(
    accessibilityReady: Boolean,
    usageReady: Boolean,
    overlayReady: Boolean,
    vpnReady: Boolean,
    adminReady: Boolean,
    prayerReminders: Boolean,
    onAccessibility: () -> Unit,
    onAppInfo: () -> Unit,
    onUsageAccess: () -> Unit,
    onOverlay: () -> Unit,
    onVpn: () -> Unit,
    onAdmin: () -> Unit,
    onDismiss: () -> Unit,
    onActivate: (() -> Unit)? = null,
    activating: Boolean = false
) {
    var showRestrictedHelp by rememberSaveable { mutableStateOf(false) }
    val restrictedHelpAvailable = !accessibilityReady && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val permissions = listOf(accessibilityReady, usageReady, overlayReady, adminReady)
    val ready = permissions.count { it }
    val required = permissions.size
    val permissionList: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SetupIcon(Icons.Rounded.Shield, IndigoSoft, IndigoTintBg)
                    Column(Modifier.weight(1f)) {
                        Text("Protection permissions", style = MaterialTheme.typography.titleLarge, color = TextPrimary, fontWeight = FontWeight.Bold)
                        Text("$ready of $required required permissions enabled", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    if (onActivate == null) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, "Close permissions", tint = TextSecondary)
                        }
                    }
                }
                LinearProgressIndicator(
                    progress = { ready.toFloat() / required },
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp).fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = if (ready == required) EmeraldText else ElectricIndigo,
                    trackColor = SlateBorder
                )
            }
            item {
                PermissionOption(
                    "Accessibility", "Counts Reels and shows the floating counter.", Icons.Rounded.AccessibilityNew,
                    accessibilityReady
                ) {
                    if (restrictedHelpAvailable) showRestrictedHelp = true
                    onAccessibility()
                }
            }
            if (restrictedHelpAvailable) {
                item {
                    RestrictedAccessibilityHelp(showRestrictedHelp, { showRestrictedHelp = !showRestrictedHelp }, onAppInfo)
                }
            }
            item {
                PermissionOption("Usage access", "Measures time spent in each app.", Icons.Rounded.QueryStats, usageReady, onUsageAccess)
            }
            item {
                PermissionOption("Display over other apps", "Shows the blocking screen when a limit is reached.", Icons.Rounded.Layers, overlayReady, onOverlay)
            }
            item {
                PermissionOption("Device admin", "Protects against direct uninstall and allows phone lock.", Icons.Rounded.AdminPanelSettings, adminReady, onAdmin)
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = SlateBorder)
                Text("Recommended for Safe Search & Web", style = MaterialTheme.typography.titleSmall, color = TextSecondary)
            }
            item {
                PermissionOption("DNS Shield VPN", "Enforces Safe Search & blocks adult websites/images.", Icons.Rounded.VpnLock, vpnReady, onVpn)
            }
            if (prayerReminders) item { PrayerReminderSetup() }
        }
    }
    if (onActivate == null) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = 520.dp,
            containerColor = MidnightSlate
        ) {
            permissionList(Modifier)
        }
    } else {
        Box(
            Modifier.fillMaxSize().background(MidnightSlate).safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(Modifier.widthIn(max = 520.dp).fillMaxSize()) {
                IconButton(onClick = onDismiss, enabled = !activating, modifier = Modifier.padding(start = 10.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to use mode", tint = TextPrimary)
                }
                permissionList(Modifier.weight(1f))
                HorizontalDivider(color = SlateBorder)
                key(ready) {
                    SlideActionBar(
                        canSlide = ready == required && !activating,
                        isCompleted = activating,
                        readyText = "Slide to Activate Protection",
                        lockedText = "Allow ${required - ready} Remaining Permission(s)",
                        completedText = "Activating…",
                        onCompleted = onActivate,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionOption(
    title: String,
    description: String,
    icon: ImageVector,
    granted: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = SlateCard,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SetupIcon(icon, IndigoSoft, IndigoTintBg)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            if (granted) {
                Icon(Icons.Rounded.CheckCircle, "Enabled", tint = EmeraldText, modifier = Modifier.size(21.dp))
            } else {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, "Open settings", tint = IndigoSoft, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun RestrictedAccessibilityHelp(expanded: Boolean, onToggle: () -> Unit, onAppInfo: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AmberBg,
        border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.18f))
    ) {
        Column {
            Surface(onClick = onToggle, color = Color.Transparent, modifier = Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Info, null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                    Text("Accessibility switch disabled?", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = TextSecondary)
                }
            }
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp)) {
                    val serviceName = stringResource(R.string.accessibility_service_label)
                    Text(
                        "In ShieldGuard’s App info, open the three-dot menu and choose Allow restricted settings. Then return to Accessibility and turn on $serviceName.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    TextButton(onClick = onAppInfo) { Text("Open App Info", color = IndigoSoft) }
                }
            }
        }
    }
}

@Composable
private fun SetupIcon(icon: ImageVector, tint: Color, background: Color) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(background), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(23.dp))
    }
}
