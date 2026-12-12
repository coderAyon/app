package com.example.app.ui.parent

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.DoomscrollLimit
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberTrack
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun ControlsTab(
    child: ChildDeviceDashboardState,
    onToggleDeviceLock: (Boolean) -> Unit,
    onToggleStudyMode: (Boolean, Set<String>?) -> Unit,
    onToggleCutAllSocialInternet: (Boolean) -> Unit,
    onToggleSafeBrowsing: (Boolean) -> Unit,
    onToggleDoomscrollGuard: (Boolean, Int?) -> Unit,
    onToggleRequirePinAfterBoot: (Boolean) -> Unit,
    onToggleBlockPowerMenu: (Boolean) -> Unit,
    isParentTamperGuardReady: Boolean = false,
    onOpenParentTamperGuard: () -> Unit = {},
    onOpenSchedules: () -> Unit,
    bottomContentPadding: Dp = 0.dp
) {
    val policy = child.policy
    var showStudyModeSheet by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var showStudyModePicker by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var showDoomscrollDialog by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    val safeBrowsingOn = policy.dnsFilterEnabled && policy.blockAdultDomains
    val enabledSchedules = policy.schedules.count { it.enabled }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .padding(bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Controls",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Manage device & app access",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ControlToggleTile(
                title = "Phone Lock",
                subtitle = if (policy.isDeviceLocked) "Locked" else "Off",
                icon = if (policy.isDeviceLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                checked = policy.isDeviceLocked,
                activeColor = CrimsonAlert,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = if (policy.isDeviceLocked) CrimsonAlert else ElectricIndigo,
                onCheckedChange = onToggleDeviceLock
            )

            ControlToggleTile(
                title = "Study Mode",
                subtitle = when {
                    policy.studyModeEnabled && policy.studyModeBlockedPackages.isNotEmpty() ->
                        "${policy.studyModeBlockedPackages.size} apps paused"
                    policy.studyModeEnabled ->
                        "Active"
                    policy.studyModeBlockedPackages.isNotEmpty() ->
                        "${policy.studyModeBlockedPackages.size} apps selected"
                    else ->
                        "Select apps"
                },
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                checked = policy.studyModeEnabled,
                activeColor = ElectricIndigo,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = ElectricIndigo,
                onRowClick = { showStudyModeSheet = true },
                onCheckedChange = { enable ->
                    if (enable) {
                        showStudyModeSheet = true
                    } else {
                        onToggleStudyMode(false, null)
                    }
                }
            )

            ControlToggleTile(
                title = "Cut Social Internet",
                subtitle = when {
                    !policy.cutAllSocialInternet -> "Off"
                    policy.dnsFilterEnabled -> "Blocked"
                    else -> "Paused"
                },
                icon = Icons.Rounded.PublicOff,
                checked = policy.cutAllSocialInternet,
                activeColor = ElectricIndigo,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = if (policy.cutAllSocialInternet) AmberWarn else ElectricIndigo,
                onCheckedChange = onToggleCutAllSocialInternet
            )

            ControlToggleTile(
                title = "Safe Browsing",
                subtitle = when {
                    !policy.dnsFilterEnabled -> "Off"
                    policy.blockSocialWeb -> "Safe + Social"
                    safeBrowsingOn -> "On"
                    else -> "Off"
                },
                icon = Icons.Rounded.Search,
                checked = safeBrowsingOn,
                activeColor = EmeraldSafe,
                iconContainerBg = EmeraldBg,
                iconTintOverride = EmeraldText,
                onCheckedChange = onToggleSafeBrowsing
            )

            ControlToggleTile(
                title = "Doomscroll Guard",
                subtitle = if (policy.doomscrollGuardEnabled) "Break after ${policy.doomscrollReelsThreshold} Reels" else "Off",
                icon = Icons.Rounded.Speed,
                checked = policy.doomscrollGuardEnabled,
                activeColor = ElectricIndigo,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = ElectricIndigo,
                onRowClick = { showDoomscrollDialog = true },
                onCheckedChange = { enabled ->
                    if (enabled) showDoomscrollDialog = true else onToggleDoomscrollGuard(false, null)
                }
            )

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SlateCard,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, SlateBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenSchedules)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(IndigoTintBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = ElectricIndigo,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Schedules",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = when {
                                policy.prayerReminders.enabledMask != 0 -> "Prayer reminders on"
                                enabledSchedules > 0 -> "$enabledSchedules active"
                                else -> "Bedtime, focus & prayer"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Text(
            text = "Security",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            modifier = Modifier.padding(top = 6.dp)
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ControlToggleTile(
                title = "Boot PIN Lock",
                subtitle = if (policy.requirePinAfterBoot) "On restart" else "Off",
                icon = Icons.Rounded.RestartAlt,
                checked = policy.requirePinAfterBoot,
                activeColor = ElectricIndigo,
                iconContainerBg = IndigoTintBg,
                iconTintOverride = ElectricIndigo,
                onCheckedChange = onToggleRequirePinAfterBoot
            )

            ControlToggleTile(
                title = "Power Menu Lock",
                subtitle = if (policy.blockPowerMenu) "PIN required" else "Off",
                icon = Icons.Rounded.PowerSettingsNew,
                checked = policy.blockPowerMenu,
                activeColor = AmberTrack,
                iconContainerBg = AmberBg,
                iconTintOverride = AmberWarn,
                onCheckedChange = onToggleBlockPowerMenu
            )

            val guardBadgeBg = if (isParentTamperGuardReady) EmeraldBg else AmberBg
            val guardTint = if (isParentTamperGuardReady) EmeraldText else AmberWarn
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SlateCard,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, SlateBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(onClick = onOpenParentTamperGuard)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(guardBadgeBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = guardTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Uninstall PIN Guard",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isParentTamperGuardReady) "Protected" else "Tap to setup",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = guardBadgeBg,
                        border = BorderStroke(1.dp, guardTint.copy(alpha = 0.3f))
                    ) {
                        Text(
                            text = if (isParentTamperGuardReady) "Active" else "Enable",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = guardTint,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }

    if (showDoomscrollDialog) {
        DoomscrollLimitDialog(
            initialLimit = policy.doomscrollReelsThreshold,
            isEnabled = policy.doomscrollGuardEnabled,
            onDismiss = { showDoomscrollDialog = false },
            onSave = { limit ->
                showDoomscrollDialog = false
                onToggleDoomscrollGuard(true, limit)
            },
            onTurnOff = {
                showDoomscrollDialog = false
                onToggleDoomscrollGuard(false, null)
            }
        )
    }

    if (showStudyModeSheet) {
        StudyModeOverviewSheet(
            isCurrentlyEnabled = policy.studyModeEnabled,
            selectedCount = policy.studyModeBlockedPackages.size,
            onDismiss = { showStudyModeSheet = false },
            onTurnOff = {
                showStudyModeSheet = false
                onToggleStudyMode(false, null)
            },
            onOpenPicker = {
                showStudyModeSheet = false
                showStudyModePicker = true
            }
        )
    }

    if (showStudyModePicker) {
        StudyModeAppPickerDialog(
            child = child,
            isCurrentlyEnabled = policy.studyModeEnabled,
            initialSelection = policy.studyModeBlockedPackages,
            onDismiss = { showStudyModePicker = false },
            onTurnOff = {
                showStudyModePicker = false
                onToggleStudyMode(false, null)
            },
            onConfirmSelection = { selected ->
                showStudyModePicker = false
                onToggleStudyMode(true, selected)
            }
        )
    }
}

@Composable
private fun DoomscrollLimitDialog(
    initialLimit: Int,
    isEnabled: Boolean,
    onDismiss: () -> Unit,
    onSave: (Int) -> Unit,
    onTurnOff: () -> Unit
) {
    val presets = listOf(20, 30, 50)
    var custom by rememberSaveable { mutableStateOf(initialLimit !in presets) }
    var input by rememberSaveable { mutableStateOf(initialLimit.toString()) }
    val limit = input.toIntOrNull()?.takeIf { it in DoomscrollLimit.range }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        icon = { Icon(Icons.Rounded.Speed, contentDescription = null, tint = ElectricIndigo) },
        title = { Text("Doomscroll Guard") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Start a 5-minute break after this many Reels in 10 minutes.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = !custom && limit == preset,
                            onClick = {
                                input = preset.toString()
                                custom = false
                            },
                            label = { Text(preset.toString()) }
                        )
                    }
                    FilterChip(selected = custom, onClick = { custom = true }, label = { Text("Custom") })
                }
                if (custom) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.filter(Char::isDigit).take(3) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Reels") },
                        supportingText = { Text("1–500 Reels") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = input.isNotEmpty() && limit == null
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { limit?.let(onSave) }, enabled = limit != null) {
                Text(if (isEnabled) "Save" else "Turn on")
            }
        },
        dismissButton = {
            Row {
                if (isEnabled) {
                    TextButton(onClick = onTurnOff) { Text("Turn off", color = CrimsonAlert) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun ControlToggleTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    activeColor: Color,
    iconContainerBg: Color,
    iconTintOverride: Color,
    onRowClick: (() -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    val tint by animateColorAsState(
        targetValue = if (checked) iconTintOverride else TextSecondary,
        animationSpec = tween(220),
        label = "controlTileTint"
    )
    val iconBoxBg by animateColorAsState(
        targetValue = if (checked) iconContainerBg else SlateCardElevated,
        animationSpec = tween(220),
        label = "controlTileBg"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, SlateBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onRowClick?.invoke() ?: onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBoxBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.scale(0.9f),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = activeColor,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = SlateBorder,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StudyModeOverviewSheet(
    isCurrentlyEnabled: Boolean,
    selectedCount: Int,
    onDismiss: () -> Unit,
    onTurnOff: () -> Unit,
    onOpenPicker: () -> Unit
) {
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
                .padding(horizontal = 22.dp)
                .padding(bottom = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Study Mode",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    scope.launch {
                        sheetState.hide()
                        onDismiss()
                    }
                }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            HorizontalDivider(color = SlateBorder)

            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(IndigoTintBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = ElectricIndigo,
                    modifier = Modifier.size(44.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Select apps to pause",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (isCurrentlyEnabled) {
                        "Study Mode is active ($selectedCount distracting apps paused)"
                    } else {
                        "Choose distracting apps to pause during Study Mode"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            Button(
                onClick = onOpenPicker,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Select Apps", fontWeight = FontWeight.Bold)
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.padding(start = 8.dp).size(18.dp)
                )
            }

            if (isCurrentlyEnabled) {
                OutlinedButton(
                    onClick = onTurnOff,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Turn Off Study Mode", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun StudyModeAppPickerDialog(
    child: ChildDeviceDashboardState,
    isCurrentlyEnabled: Boolean,
    initialSelection: Set<String>,
    onDismiss: () -> Unit,
    onTurnOff: () -> Unit,
    onConfirmSelection: (Set<String>) -> Unit
) {
    val candidates = remember(child.installedApps, child.installedGamePackages) {
        installedAppControlRows(child)
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedPackages by remember(child.policy.childDeviceId, initialSelection, candidates) {
        val seed = if (initialSelection.isNotEmpty()) {
            initialSelection.map { SocialAppCatalog.canonicalPackageFor(it) }.toSet()
        } else {
            candidates.filter { app ->
                SocialAppCatalog.isSocialPackage(app.packageName) || app.isGame ||
                    app.category == "Dating & Adult" || app.category == "Reels & Video"
            }.map { it.packageName }.toSet()
        }
        mutableStateOf(seed)
    }

    val filtered = remember(candidates, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) {
            candidates
        } else {
            candidates.filter {
                it.name.lowercase().contains(q) ||
                    it.category.lowercase().contains(q) ||
                    it.packageName.lowercase().contains(q)
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SlateCard,
        title = { Text("Study Mode App Lock", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Select apps to block during Study Mode on ${child.policy.deviceName}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search detected apps...") },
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            selectedPackages = candidates.filter {
                                SocialAppCatalog.isSocialPackage(it.packageName) ||
                                    it.isGame || it.category == "Reels & Video"
                            }.map { it.packageName }.toSet()
                        },
                        label = { Text("Distracting", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricIndigo,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = candidates.isNotEmpty() && selectedPackages.size == candidates.size,
                        onClick = {
                            selectedPackages = candidates.map { it.packageName }.toSet()
                        },
                        label = { Text("Select All", maxLines = 1) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricIndigo,
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = false,
                        onClick = { selectedPackages = emptySet() },
                        label = { Text("Clear", maxLines = 1) }
                    )
                }

                if (filtered.isEmpty()) {
                    Text(
                        text = if (candidates.isEmpty()) {
                            "No distracting apps synced from child device yet."
                        } else {
                            "No apps match \"$searchQuery\""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 270.dp)
                    ) {
                        items(items = filtered, key = { it.packageName }) { app ->
                            val isChecked = app.packageName in selectedPackages
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isChecked) IndigoTintBg else MidnightSlate,
                                border = BorderStroke(
                                    1.dp,
                                    if (isChecked) ElectricIndigo.copy(alpha = 0.55f) else SlateBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        selectedPackages = if (isChecked) {
                                            selectedPackages - app.packageName
                                        } else {
                                            selectedPackages + app.packageName
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedPackages = if (checked) {
                                                selectedPackages + app.packageName
                                            } else {
                                                selectedPackages - app.packageName
                                            }
                                        },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = ElectricIndigo,
                                            uncheckedColor = TextSecondary
                                        )
                                    )
                                    ManagedAppIcon(packageName = app.packageName, size = 32.dp, syncedIcon = child.installedAppIcons[app.packageName])
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val usage = child.socialAppUsageMs[app.packageName] ?: 0L
                                        val usageLabel = if (usage > 0L) {
                                            " • ${Formatters.formatDurationMs(usage)}"
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "${app.category}$usageLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedPackages.isNotEmpty(),
                onClick = { onConfirmSelection(selectedPackages) },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White)
            ) {
                Text(
                    text = if (isCurrentlyEnabled) {
                        "Save (${selectedPackages.size})"
                    } else {
                        "Enable (${selectedPackages.size})"
                    },
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (isCurrentlyEnabled) {
                    TextButton(onClick = onTurnOff) {
                        Text("Turn Off", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        }
    )
}
