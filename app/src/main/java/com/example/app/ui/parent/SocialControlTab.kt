package com.example.app.ui.parent

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.SocialAppCategory
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlin.math.roundToInt

private enum class AppFilterTab(val label: String) {
    ALL("All"),
    REELS_VIDEO("Reels"),
    SOCIAL("Social"),
    MESSAGING("Messaging"),
    BROWSERS_RISKY("Other")
}

internal data class ManagedAppRowModel(
    val packageName: String,
    val displayName: String,
    val accentHex: Long,
    val categoryLabel: String,
    val supportsReels: Boolean,
    val usageMs: Long,
    val totalNetworkBytes: Long,
    val isCatalogSocial: Boolean
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SocialControlTab(
    child: ChildDeviceDashboardState,
    onApplyReelsLimit: (Int) -> Unit,
    onSetAppReelsLimit: (String, Int?) -> Unit = { _, _ -> },
    onToggleAppLock: (String, Boolean) -> Unit
) {
    val policy = child.policy
    val context = LocalContext.current
    val prefs = remember(context) { AppPreferences(context) }
    var draftCustomLimits by remember(policy.childDeviceId) {
        mutableStateOf(prefs.getCustomReelsDraftLimits(policy.childDeviceId))
    }
    var draftLimit by rememberSaveable(policy.childDeviceId) {
        mutableIntStateOf(policy.reelsLimit.coerceIn(0, 500))
    }
    var numberText by rememberSaveable(policy.childDeviceId) {
        mutableStateOf(if (policy.reelsLimit > 0) policy.reelsLimit.coerceIn(1, 500).toString() else "")
    }
    var searchQuery by rememberSaveable(policy.childDeviceId) { mutableStateOf("") }
    var selectedFilter by rememberSaveable(policy.childDeviceId) { mutableStateOf(AppFilterTab.ALL) }
    var editingReelsApp by remember { mutableStateOf<ManagedAppRowModel?>(null) }
    var activateOnDialogSave by remember { mutableStateOf(false) }

    val expandedBlockedPackages = remember(policy.blockedPackages) {
        SocialAppCatalog.expandWithAliases(policy.blockedPackages)
    }
    val expandedStudyBlockedPackages = remember(policy.studyModeBlockedPackages) {
        policy.effectiveStudyModeBlockedPackages()
    }

    LaunchedEffect(policy.childDeviceId, policy.reelsLimit) {
        val synced = policy.reelsLimit.coerceIn(0, 500)
        draftLimit = synced
        numberText = if (synced > 0) synced.toString() else ""
    }

    val allApps = remember(
        child.installedApps,
        child.socialAppUsageMs,
        child.appNetworkStats,
        policy.blockedPackages,
        policy.studyModeBlockedPackages,
        policy.perAppReelsLimits
    ) {
        buildSmartMonitoredApps(child)
    }

    val filteredApps = remember(allApps, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allApps.filter { app ->
            val matchesFilter = when (selectedFilter) {
                AppFilterTab.ALL -> true
                AppFilterTab.REELS_VIDEO -> app.supportsReels || app.categoryLabel == "Reels & Video"
                AppFilterTab.SOCIAL -> app.categoryLabel == SocialAppCategory.SOCIAL_NETWORK.label
                AppFilterTab.MESSAGING -> app.categoryLabel == SocialAppCategory.MESSAGING.label || app.categoryLabel == "Messaging"
                AppFilterTab.BROWSERS_RISKY -> app.categoryLabel == "Browsers" ||
                    app.categoryLabel == "Dating & Adult" ||
                    app.categoryLabel == "VPN & Proxy" ||
                    (!app.isCatalogSocial && app.categoryLabel == "Monitored App")
            }
            val matchesSearch = q.isBlank() ||
                app.displayName.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q) ||
                app.categoryLabel.lowercase().contains(q)
            matchesFilter && matchesSearch
        }
    }

    val listState = rememberLazyListState()
    val customActiveCount = remember(allApps, policy.perAppReelsLimits) {
        allApps.count { policy.customReelsLimitForPackage(it.packageName) != null }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "allOverCard") {
            GuardianCard(borderColor = ElectricIndigo.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "All-Over Reels & Shorts",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (policy.perAppReelsLimits.isNotEmpty()) {
                            Text(
                                text = "${policy.perAppReelsLimits.size} custom app rule(s) active",
                                style = MaterialTheme.typography.labelSmall,
                                color = IndigoSoft
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (policy.hasGlobalReelsLimit()) ElectricIndigo.copy(alpha = 0.18f) else SlateBorder.copy(alpha = 0.25f),
                        border = BorderStroke(
                            1.dp,
                            if (policy.hasGlobalReelsLimit()) IndigoSoft.copy(alpha = 0.4f) else SlateBorder.copy(alpha = 0.5f)
                        )
                    ) {
                        Text(
                            text = if (policy.hasGlobalReelsLimit()) {
                                "${child.dailyReelsCount} / ${policy.reelsLimit}"
                            } else {
                                "${child.dailyReelsCount} • Off"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = if (policy.hasGlobalReelsLimit()) IndigoSoft else TextSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                val rawProgress = if (policy.hasGlobalReelsLimit()) {
                    (child.dailyReelsCount.toFloat() / policy.reelsLimit.coerceAtLeast(1)).coerceIn(0f, 1f)
                } else {
                    0f
                }
                val animatedProgress by animateFloatAsState(
                    targetValue = rawProgress,
                    animationSpec = tween(durationMillis = 450),
                    label = "reelsMeter"
                )
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    color = if (rawProgress >= 1f) CrimsonAlert else if (rawProgress >= 0.75f) AmberWarn else EmeraldSafe,
                    trackColor = SlateBorder.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(50))
                )

                Spacer(modifier = Modifier.height(6.dp))

                Slider(
                    value = draftLimit.coerceIn(0, 500).toFloat(),
                    onValueChange = { value ->
                        val rounded = value.roundToInt().coerceIn(0, 500)
                        draftLimit = rounded
                        numberText = if (rounded > 0) rounded.toString() else ""
                    },
                    valueRange = 0f..500f,
                    colors = SliderDefaults.colors(
                        thumbColor = IndigoBright,
                        activeTrackColor = ElectricIndigo,
                        inactiveTrackColor = SlateBorder
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                val hasPendingChange = draftLimit != policy.reelsLimit
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = numberText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(3)
                            numberText = digits
                            draftLimit = if (digits.isEmpty()) 0 else digits.toIntOrNull()?.coerceIn(0, 500) ?: 0
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        placeholder = { Text("No limit") },
                        label = { Text("Limit") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricIndigo,
                            unfocusedBorderColor = SlateBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Button(
                        onClick = {
                            val target = if (numberText.isBlank()) 0 else (numberText.toIntOrNull()?.coerceIn(0, 500) ?: draftLimit)
                            draftLimit = target
                            numberText = if (target > 0) target.toString() else ""
                            onApplyReelsLimit(target)
                        },
                        enabled = hasPendingChange,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricIndigo,
                            disabledContainerColor = IndigoBright.copy(alpha = 0.28f),
                            disabledContentColor = TextSecondary
                        ),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = if (hasPendingChange) "Apply" else "Applied",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (policy.hasGlobalReelsLimit() || draftLimit > 0) {
                        FilterChip(
                            selected = draftLimit == 0 && policy.hasGlobalReelsLimit(),
                            onClick = {
                                draftLimit = 0
                                numberText = ""
                            },
                            label = { Text("Off") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberWarn.copy(alpha = 0.25f),
                                selectedLabelColor = AmberWarn
                            )
                        )
                    }
                    listOf(25, 50, 100, 200).forEach { preset ->
                        FilterChip(
                            selected = draftLimit == preset,
                            onClick = {
                                draftLimit = preset
                                numberText = preset.toString()
                            },
                            label = { Text("$preset") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricIndigo,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }
        }

        item(key = "controlsHeader") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Custom App Reels (${allApps.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "$customActiveCount ON • ${allApps.size - customActiveCount} OFF",
                        style = MaterialTheme.typography.labelMedium,
                        color = IndigoSoft
                    )
                }

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = TextSecondary
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = TextSecondary
                                )
                            }
                        }
                    },
                    placeholder = { Text("Search apps...") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricIndigo,
                        unfocusedBorderColor = SlateBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AppFilterTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedFilter == tab,
                            onClick = { selectedFilter = tab },
                            label = { Text(tab.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricIndigo,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }
        }

        if (filteredApps.isEmpty()) {
            item(key = "emptyApps") {
                GuardianCard {
                    Text(
                        text = if (allApps.isEmpty()) "No apps synced yet" else "No matching apps",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (allApps.isEmpty()) {
                            "Allow permissions on child device to sync installed apps."
                        } else {
                            "Try another filter or search term."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        } else {
            items(filteredApps, key = { it.packageName }) { app ->
                val activeCustomLimit = policy.customReelsLimitForPackage(app.packageName)
                val draftCustomLimit = draftCustomLimits[app.packageName]
                val isCustomActive = activeCustomLimit != null
                val explicitlyBlocked = app.packageName in expandedBlockedPackages
                val blockedByStudyMode = policy.studyModeEnabled && app.packageName in expandedStudyBlockedPackages

                val cardBorder = when {
                    isCustomActive -> EmeraldSafe.copy(alpha = 0.55f)
                    blockedByStudyMode || explicitlyBlocked -> CrimsonAlert.copy(alpha = 0.45f)
                    else -> SlateBorder
                }
                val badgeBg = when {
                    isCustomActive -> EmeraldSafe.copy(alpha = 0.16f)
                    blockedByStudyMode || explicitlyBlocked -> CrimsonBg.copy(alpha = 0.78f)
                    else -> SlateBorder.copy(alpha = 0.25f)
                }

                GuardianCard(borderColor = cardBorder) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(app.accentHex).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = app.displayName.take(2).uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(app.accentHex)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = app.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(badgeBg)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = when {
                                            blockedByStudyMode -> "STUDY OFF"
                                            explicitlyBlocked -> "BLOCKED"
                                            isCustomActive -> "ON"
                                            else -> "OFF"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            blockedByStudyMode || explicitlyBlocked -> CrimsonAlert
                                            isCustomActive -> EmeraldSafe
                                            else -> TextSecondary
                                        }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))
                            val netText = if (app.totalNetworkBytes > 0L) {
                                " • ${Formatters.formatBytes(app.totalNetworkBytes)}"
                            } else {
                                ""
                            }
                            Text(
                                text = "${app.categoryLabel} • ${Formatters.formatDurationMs(app.usageMs)}$netText",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = TextSecondary
                            )

                            Spacer(modifier = Modifier.height(6.dp))
                            val appReelsCount = child.perAppReelsCount[app.packageName] ?: 0
                            val chipLimit = activeCustomLimit ?: draftCustomLimit
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (chipLimit != null) {
                                        ElectricIndigo.copy(alpha = 0.16f)
                                    } else {
                                        Color.Transparent
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (chipLimit != null) IndigoSoft.copy(alpha = 0.65f) else SlateBorder.copy(alpha = 0.45f)
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            activateOnDialogSave = false
                                            editingReelsApp = app
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                isCustomActive -> "Active: $appReelsCount / $activeCustomLimit"
                                                draftCustomLimit != null -> "Set: $draftCustomLimit Reels • Turn ON"
                                                else -> "Set custom limit"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (chipLimit != null) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (chipLimit != null) IndigoSoft else TextSecondary
                                        )
                                        if (chipLimit != null) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Clear custom limit",
                                                tint = IndigoSoft,
                                                modifier = Modifier
                                                    .size(13.dp)
                                                    .clickable {
                                                        prefs.setCustomReelsDraftLimit(policy.childDeviceId, app.packageName, null)
                                                        draftCustomLimits = draftCustomLimits - app.packageName
                                                        if (isCustomActive) {
                                                            onSetAppReelsLimit(app.packageName, null)
                                                        }
                                                    }
                                            )
                                        }
                                    }
                                }

                                if (explicitlyBlocked && !blockedByStudyMode) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = CrimsonBg.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onToggleAppLock(app.packageName, false) }
                                    ) {
                                        Text(
                                            text = "Unlock App",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CrimsonAlert,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Switch(
                            checked = isCustomActive,
                            onCheckedChange = { turnOn ->
                                if (turnOn) {
                                    val prepared = activeCustomLimit ?: draftCustomLimit
                                    if (prepared != null && prepared > 0) {
                                        onSetAppReelsLimit(app.packageName, prepared)
                                    } else {
                                        activateOnDialogSave = true
                                        editingReelsApp = app
                                    }
                                } else {
                                    if (activeCustomLimit != null && activeCustomLimit > 0) {
                                        prefs.setCustomReelsDraftLimit(policy.childDeviceId, app.packageName, activeCustomLimit)
                                        draftCustomLimits = draftCustomLimits + (app.packageName to activeCustomLimit)
                                    }
                                    onSetAppReelsLimit(app.packageName, null)
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = EmeraldSafe,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = SlateBorder.copy(alpha = 0.55f),
                                uncheckedBorderColor = SlateBorder
                            )
                        )
                    }
                }
            }
        }

        item(key = "bottomSpacer") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    val targetApp = editingReelsApp
    if (targetApp != null) {
        val currentCustom = policy.customReelsLimitForPackage(targetApp.packageName)
            ?: draftCustomLimits[targetApp.packageName]
        val isAlreadyActive = policy.customReelsLimitForPackage(targetApp.packageName) != null
        val watchedToday = child.perAppReelsCount[targetApp.packageName] ?: 0
        var modalDraft by remember(targetApp.packageName, currentCustom) {
            mutableIntStateOf(currentCustom ?: 0)
        }
        var modalText by remember(targetApp.packageName, currentCustom) {
            mutableStateOf(currentCustom?.toString() ?: "")
        }

        AlertDialog(
            onDismissRequest = { editingReelsApp = null },
            containerColor = SlateCard,
            title = { Text("${targetApp.displayName} Reels Limit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val globalLabel = if (policy.hasGlobalReelsLimit()) "${policy.reelsLimit}" else "Off"
                    Text(
                        text = "Watched today: $watchedToday • Global: $globalLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightSlate,
                        border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (modalDraft > 0) "$modalDraft Reels / day" else "Select custom limit",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (modalDraft > 0) IndigoSoft else TextSecondary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = when {
                                    isAlreadyActive -> "Active"
                                    activateOnDialogSave -> "Will turn ON"
                                    currentCustom != null -> "Ready • OFF"
                                    else -> "Not set"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Slider(
                            value = modalDraft.coerceIn(0, 500).toFloat(),
                            onValueChange = { value ->
                                val rounded = value.roundToInt().coerceIn(0, 500)
                                modalDraft = rounded
                                modalText = if (rounded > 0) rounded.toString() else ""
                            },
                            valueRange = 0f..500f,
                            colors = SliderDefaults.colors(
                                thumbColor = IndigoBright,
                                activeTrackColor = ElectricIndigo,
                                inactiveTrackColor = SlateBorder
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = modalText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                modalText = digits
                                modalDraft = if (digits.isEmpty()) 0 else digits.toIntOrNull()?.coerceIn(1, 500) ?: 0
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            placeholder = { Text("Cap") },
                            label = { Text("Cap") },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = ElectricIndigo,
                                unfocusedBorderColor = SlateBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.width(84.dp)
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(15, 25, 50, 100, 200).forEach { preset ->
                            FilterChip(
                                selected = modalDraft == preset,
                                onClick = {
                                    modalDraft = preset
                                    modalText = preset.toString()
                                },
                                label = { Text("$preset") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = ElectricIndigo,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    if (currentCustom != null) {
                        TextButton(
                            onClick = {
                                editingReelsApp = null
                                prefs.setCustomReelsDraftLimit(policy.childDeviceId, targetApp.packageName, null)
                                draftCustomLimits = draftCustomLimits - targetApp.packageName
                                if (isAlreadyActive) {
                                    onSetAppReelsLimit(targetApp.packageName, null)
                                }
                            },
                            modifier = Modifier.align(Alignment.Start)
                        ) {
                            Text(
                                text = "Remove Custom Limit",
                                color = AmberWarn,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = modalDraft > 0,
                    onClick = {
                        val finalLimit = modalText.toIntOrNull()?.coerceIn(1, 500) ?: modalDraft
                        editingReelsApp = null
                        prefs.setCustomReelsDraftLimit(policy.childDeviceId, targetApp.packageName, finalLimit)
                        draftCustomLimits = draftCustomLimits + (targetApp.packageName to finalLimit)
                        if (isAlreadyActive || activateOnDialogSave) {
                            onSetAppReelsLimit(targetApp.packageName, finalLimit)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo)
                ) {
                    Text(
                        text = if (isAlreadyActive || activateOnDialogSave) "Save & Turn ON" else "Save Limit",
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { editingReelsApp = null }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

internal fun buildSmartMonitoredApps(child: ChildDeviceDashboardState): List<ManagedAppRowModel> {
    val byPackage = LinkedHashMap<String, ManagedAppRowModel>()
    val netByCanonical = HashMap<String, Pair<String, Long>>()

    for (stat in child.appNetworkStats) {
        val canonical = SocialAppCatalog.canonicalPackageFor(stat.packageName)
        val prev = netByCanonical[canonical]
        val prevBytes = prev?.second ?: 0L
        val chosenName = if (stat.appName.isNotBlank()) stat.appName else (prev?.first ?: canonical)
        netByCanonical[canonical] = chosenName to (prevBytes + stat.totalBytes)
    }

    val usageByCanonical = HashMap<String, Long>()
    for ((rawPkg, ms) in child.socialAppUsageMs) {
        val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
        usageByCanonical[canonical] = maxOf(usageByCanonical[canonical] ?: 0L, ms)
    }

    val installedCanonical = LinkedHashMap<String, String>()
    for ((rawPkg, label) in child.installedApps) {
        val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
        if (canonical.isNotBlank() && label.isNotBlank()) {
            installedCanonical[canonical] = label
        }
    }

    val expandedBlocked = SocialAppCatalog.expandWithAliases(child.policy.blockedPackages)
    val blockedCanonical = child.policy.blockedPackages.map { SocialAppCatalog.canonicalPackageFor(it) }.toSet()
    val studyBlockedCanonical = child.policy.studyModeBlockedPackages.map { SocialAppCatalog.canonicalPackageFor(it) }.toSet()
    val customLimitCanonical = child.policy.perAppReelsLimits.keys.map { SocialAppCatalog.canonicalPackageFor(it) }.toSet()

    val hasInstalledSnapshot = installedCanonical.isNotEmpty()
    val candidatePackages = if (hasInstalledSnapshot) {
        (installedCanonical.keys + blockedCanonical + studyBlockedCanonical + customLimitCanonical).distinct()
    } else {
        (usageByCanonical.keys + netByCanonical.keys + blockedCanonical + studyBlockedCanonical + customLimitCanonical).distinct()
    }

    for (rawPkg in candidatePackages) {
        val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
        if (canonical.isBlank() || byPackage.containsKey(canonical)) continue
        val social = SocialAppCatalog.findByPackage(canonical)
        val usageMs = usageByCanonical[canonical] ?: 0L
        val netBytes = netByCanonical[canonical]?.second ?: 0L
        val perAppReels = child.perAppReelsCount[canonical] ?: 0
        val isRuleSet = canonical in blockedCanonical ||
            canonical in expandedBlocked ||
            canonical in studyBlockedCanonical ||
            canonical in customLimitCanonical

        if (!hasInstalledSnapshot && usageMs == 0L && netBytes == 0L && perAppReels == 0 && !isRuleSet) {
            continue
        }

        if (social != null) {
            byPackage[canonical] = ManagedAppRowModel(
                packageName = social.primaryPackage,
                displayName = social.displayName,
                accentHex = social.accentHex,
                categoryLabel = social.category.label,
                supportsReels = social.supportsShortFormReels,
                usageMs = usageMs,
                totalNetworkBytes = netBytes,
                isCatalogSocial = true
            )
        } else {
            val resolvedName = installedCanonical[canonical]
                ?: netByCanonical[canonical]?.first?.takeIf { it.isNotBlank() }
                ?: canonical.substringAfterLast('.').replaceFirstChar { it.uppercase() }
            if (SocialAppCatalog.isExcludedUtilityApp(canonical, resolvedName) && !isRuleSet) {
                continue
            }
            val fromInstalledSnapshot = canonical in installedCanonical
            if (!isRuleSet && !fromInstalledSnapshot && !SocialAppCatalog.isRelevantMonitoredApp(canonical, resolvedName)) {
                continue
            }
            val category = SocialAppCatalog.guessCategoryLabel(canonical, resolvedName)
            byPackage[canonical] = ManagedAppRowModel(
                packageName = canonical,
                displayName = resolvedName,
                accentHex = 0xFF6366F1,
                categoryLabel = category,
                supportsReels = SocialAppCatalog.isShortFormCapablePackage(canonical) || category == "Reels & Video",
                usageMs = usageMs,
                totalNetworkBytes = netBytes,
                isCatalogSocial = false
            )
        }
    }

    return byPackage.values.sortedWith(
        compareByDescending<ManagedAppRowModel> { it.usageMs > 0L || it.totalNetworkBytes > 0L }
            .thenByDescending { it.isCatalogSocial }
            .thenBy { it.displayName.lowercase() }
    )
}
