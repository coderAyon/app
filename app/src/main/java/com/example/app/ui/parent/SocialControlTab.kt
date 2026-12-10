package com.example.app.ui.parent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.SocialAppCategory
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class AppFilterTab(val label: String) {
    ALL("All"),
    REELS_VIDEO("Reels"),
    SOCIAL("Social"),
    MESSAGING("Messaging"),
    BROWSERS_RISKY("Other")
}

private val popularPackagesOrder = listOf(
    "com.instagram.android",
    "com.facebook.katana",
    "com.google.android.youtube",
    "com.zhiliaoapp.musically",
    "com.snapchat.android"
)

internal data class ManagedAppRowModel(
    val packageName: String,
    val displayName: String,
    val categoryLabel: String,
    val supportsReels: Boolean,
    val usageMs: Long,
    val totalNetworkBytes: Long,
    val isCatalogSocial: Boolean
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var searchQuery by rememberSaveable(policy.childDeviceId) { mutableStateOf("") }
    var selectedFilter by rememberSaveable(policy.childDeviceId) { mutableStateOf(AppFilterTab.ALL) }
    var showCustomAppsView by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var showDailyLimitSheet by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var editingReelsApp by remember { mutableStateOf<ManagedAppRowModel?>(null) }
    var activateOnDialogSave by remember { mutableStateOf(false) }

    val expandedBlockedPackages = remember(policy.blockedPackages) {
        SocialAppCatalog.expandWithAliases(policy.blockedPackages)
    }
    val expandedStudyBlockedPackages = remember(policy.studyModeBlockedPackages) {
        policy.effectiveStudyModeBlockedPackages()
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

    val popularApps = remember(allApps) {
        val prioritized = popularPackagesOrder.mapNotNull { pkg ->
            allApps.firstOrNull { it.packageName == pkg }
        }
        val extraReels = allApps.filter { app ->
            app.packageName !in popularPackagesOrder && (app.supportsReels || app.isCatalogSocial)
        }
        (prioritized + extraReels).take(5)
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

    val customActiveCount = remember(allApps, policy.perAppReelsLimits) {
        allApps.count { policy.customReelsLimitForPackage(it.packageName) != null }
    }

    val popularListState = rememberLazyListState()
    val customListState = rememberLazyListState()

    BackHandler(enabled = showCustomAppsView) {
        showCustomAppsView = false
    }

    val toggleCustomSwitch: (ManagedAppRowModel, Boolean) -> Unit = { app, turnOn ->
        val activeCustomLimit = policy.customReelsLimitForPackage(app.packageName)
        val draftCustomLimit = draftCustomLimits[app.packageName]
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
    }

    AnimatedContent(
        targetState = showCustomAppsView,
        transitionSpec = {
            val ease = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
            if (targetState) {
                (slideInHorizontally(tween(260, easing = ease)) { it / 5 } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(200)) { -it / 6 } + fadeOut(tween(150)))
            } else {
                (slideInHorizontally(tween(260, easing = ease)) { -it / 5 } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(200)) { it / 6 } + fadeOut(tween(150)))
            }
        },
        label = "socialCustomAppsTransition"
    ) { customView ->
        if (!customView) {
            LazyColumn(
                state = popularListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "socialHeader") {
                    val customRulesCount = policy.perAppReelsLimits.size
                    val blockedAppsCount = policy.blockedPackages.size
                    val badgeText = when {
                        !policy.isEffectiveProtectionOn() -> "Paused"
                        customRulesCount > 0 -> "$customRulesCount Custom"
                        blockedAppsCount > 0 -> "$blockedAppsCount Blocked"
                        policy.hasGlobalReelsLimit() -> "${policy.reelsLimit} Cap"
                        else -> "Active"
                    }
                    val badgeColor = if (!policy.isEffectiveProtectionOn()) AmberWarn else ElectricIndigo
                    val badgeBg = if (!policy.isEffectiveProtectionOn()) AmberBg else IndigoTintBg

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Social & Reels",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "${policy.deviceName} • Limits & app controls",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badgeBg,
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                item(key = "dailyLimitSummaryCard") {
                    val hasLimit = policy.hasGlobalReelsLimit()
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SlateCard,
                        shadowElevation = 2.dp,
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showDailyLimitSheet = true }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(IndigoTintBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircleOutline,
                                        contentDescription = null,
                                        tint = ElectricIndigo,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Daily Reels limit",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "${child.dailyReelsCount} watched today",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Text(
                                    text = if (hasLimit) "${policy.reelsLimit}/day" else "Off",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (hasLimit) ElectricIndigo else TextSecondary
                                )
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Edit daily limit",
                                    tint = TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            if (hasLimit) {
                                val progress = (child.dailyReelsCount.toFloat() / policy.reelsLimit).coerceIn(0f, 1f)
                                val animatedProgress by animateFloatAsState(
                                    targetValue = progress,
                                    animationSpec = spring(stiffness = 380f, dampingRatio = 1f),
                                    label = "dailyReelsProgress"
                                )
                                Spacer(Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { animatedProgress },
                                    color = when {
                                        progress >= 1f -> CrimsonAlert
                                        progress >= 0.75f -> AmberWarn
                                        else -> ElectricIndigo
                                    },
                                    trackColor = MidnightDeep,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                            }
                        }
                    }
                }

                item(key = "popularHeader") {
                    Text(
                        text = "Popular Apps",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }

                if (popularApps.isEmpty()) {
                    item(key = "popularEmpty") {
                        GuardianCard {
                            Text("No apps synced yet", style = MaterialTheme.typography.titleSmall)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Allow permissions on child device to sync installed apps.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                } else {
                    items(popularApps, key = { "pop_${it.packageName}" }) { app ->
                        AppReelsRowCard(
                            app = app,
                            policy = policy,
                            child = child,
                            draftCustomLimit = draftCustomLimits[app.packageName],
                            expandedBlockedPackages = expandedBlockedPackages,
                            expandedStudyBlockedPackages = expandedStudyBlockedPackages,
                            onRowClick = {
                                activateOnDialogSave = false
                                editingReelsApp = app
                            },
                            onUnlockClick = { onToggleAppLock(app.packageName, false) },
                            onSwitchChange = { turnOn -> toggleCustomSwitch(app, turnOn) }
                        )
                    }
                }

                item(key = "manageAllAppsBtn") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = IndigoTintBg,
                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { showCustomAppsView = true }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.HourglassBottom,
                                contentDescription = null,
                                tint = ElectricIndigo,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Manage per-app reels & limits",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ElectricIndigo
                                )
                                Text(
                                    text = if (customActiveCount > 0) {
                                        "$customActiveCount custom limits active • Set custom limits for any app"
                                    } else {
                                        "Set custom limits for any app (${allApps.size} apps)"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = "Open Custom App Reels",
                                tint = ElectricIndigo
                            )
                        }
                    }
                }

                item(key = "popBottomSpacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }
        } else {
            LazyColumn(
                state = customListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "customHeader") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = SlateCard,
                                border = BorderStroke(1.dp, SlateBorder),
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { showCustomAppsView = false }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back to Social & Reels",
                                        tint = TextPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Custom App Reels",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Control reels, Shorts & video feeds",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "$customActiveCount ON • ${allApps.size - customActiveCount} OFF",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ElectricIndigo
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
                                focusedContainerColor = SlateCard,
                                unfocusedContainerColor = SlateCard,
                                focusedBorderColor = ElectricIndigo,
                                unfocusedBorderColor = SlateBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            shape = RoundedCornerShape(16.dp),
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
                                        containerColor = SlateCard,
                                        labelColor = TextSecondary,
                                        selectedContainerColor = ElectricIndigo,
                                        selectedLabelColor = Color.White
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = selectedFilter == tab,
                                        borderColor = SlateBorder
                                    )
                                )
                            }
                        }
                    }
                }

                if (filteredApps.isEmpty()) {
                    item(key = "emptyCustomApps") {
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
                    items(filteredApps, key = { "custom_${it.packageName}" }) { app ->
                        AppReelsRowCard(
                            app = app,
                            policy = policy,
                            child = child,
                            draftCustomLimit = draftCustomLimits[app.packageName],
                            expandedBlockedPackages = expandedBlockedPackages,
                            expandedStudyBlockedPackages = expandedStudyBlockedPackages,
                            onRowClick = {
                                activateOnDialogSave = false
                                editingReelsApp = app
                            },
                            onUnlockClick = { onToggleAppLock(app.packageName, false) },
                            onSwitchChange = { turnOn -> toggleCustomSwitch(app, turnOn) }
                        )
                    }
                }

                item(key = "customBottomSpacer") {
                    Spacer(modifier = Modifier.height(14.dp))
                }
            }
        }
    }

    if (showDailyLimitSheet) {
        DailyReelsLimitSheet(
            currentLimit = policy.reelsLimit,
            watchedToday = child.dailyReelsCount,
            hasCurrentLimit = policy.hasGlobalReelsLimit(),
            onApplyLimit = { newLimit ->
                showDailyLimitSheet = false
                onApplyReelsLimit(newLimit)
            },
            onDismiss = { showDailyLimitSheet = false }
        )
    }

    val targetApp = editingReelsApp
    if (targetApp != null) {
        val currentCustom = policy.customReelsLimitForPackage(targetApp.packageName)
            ?: draftCustomLimits[targetApp.packageName]
        val isAlreadyActive = policy.customReelsLimitForPackage(targetApp.packageName) != null
        val watchedToday = child.perAppReelsCount[targetApp.packageName] ?: 0
        PerAppReelsLimitSheet(
            app = targetApp,
            watchedToday = watchedToday,
            globalLimit = policy.reelsLimit.takeIf { policy.hasGlobalReelsLimit() },
            initialCustom = currentCustom,
            isAlreadyActive = isAlreadyActive,
            activateOnSave = activateOnDialogSave,
            onRemove = {
                editingReelsApp = null
                prefs.setCustomReelsDraftLimit(policy.childDeviceId, targetApp.packageName, null)
                draftCustomLimits = draftCustomLimits - targetApp.packageName
                if (isAlreadyActive) {
                    onSetAppReelsLimit(targetApp.packageName, null)
                }
            },
            onApply = { finalLimit ->
                editingReelsApp = null
                prefs.setCustomReelsDraftLimit(policy.childDeviceId, targetApp.packageName, finalLimit)
                draftCustomLimits = draftCustomLimits + (targetApp.packageName to finalLimit)
                if (isAlreadyActive || activateOnDialogSave) {
                    onSetAppReelsLimit(targetApp.packageName, finalLimit)
                }
            },
            onDismiss = { editingReelsApp = null }
        )
    }
}

@Composable
private fun AppReelsRowCard(
    app: ManagedAppRowModel,
    policy: com.example.app.domain.model.ChildDevicePolicy,
    child: ChildDeviceDashboardState,
    draftCustomLimit: Int?,
    expandedBlockedPackages: Set<String>,
    expandedStudyBlockedPackages: Set<String>,
    onRowClick: () -> Unit,
    onUnlockClick: () -> Unit,
    onSwitchChange: (Boolean) -> Unit
) {
    val activeCustomLimit = policy.customReelsLimitForPackage(app.packageName)
    val isCustomActive = activeCustomLimit != null
    val explicitlyBlocked = app.packageName in expandedBlockedPackages
    val blockedByStudyMode = policy.studyModeEnabled && app.packageName in expandedStudyBlockedPackages
    val cut = blockedByStudyMode || explicitlyBlocked
    val count = child.perAppReelsCount[app.packageName] ?: 0
    val netText = app.totalNetworkBytes.takeIf { it > 0L }?.let { " • ${Formatters.formatBytes(it)}" }.orEmpty()

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = "Edit Reels limit", onClick = onRowClick)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                ManagedAppIcon(app.packageName, size = 40.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${app.categoryLabel} • ${Formatters.formatDurationMs(app.usageMs)}$netText",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val limitLabel = when {
                        blockedByStudyMode -> "Paused by Study Mode"
                        explicitlyBlocked -> "App blocked"
                        activeCustomLimit != null -> "$count / $activeCustomLimit Reels"
                        draftCustomLimit != null -> "$draftCustomLimit Reels saved"
                        else -> null
                    }
                    if (limitLabel != null) {
                        Text(
                            text = limitLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (cut) CrimsonAlert else ElectricIndigo
                        )
                    }
                }
            }

            if (explicitlyBlocked && !blockedByStudyMode) {
                TextButton(onClick = onUnlockClick) {
                    Text("Unlock", color = ElectricIndigo, fontWeight = FontWeight.SemiBold)
                }
            }

            Switch(
                checked = isCustomActive,
                modifier = Modifier
                    .scale(0.9f)
                    .semantics { contentDescription = "${app.displayName} Reels limit" },
                onCheckedChange = onSwitchChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = ElectricIndigo,
                    uncheckedThumbColor = Color.White,
                    uncheckedTrackColor = SlateBorder,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DailyReelsLimitSheet(
    currentLimit: Int,
    watchedToday: Int,
    hasCurrentLimit: Boolean,
    onApplyLimit: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var draftLimit by remember(currentLimit) { mutableIntStateOf(currentLimit.coerceIn(0, 500)) }
    var numberText by remember(currentLimit) {
        mutableStateOf(if (currentLimit > 0) currentLimit.coerceIn(1, 500).toString() else "")
    }

    LaunchedEffect(currentLimit) {
        val synced = currentLimit.coerceIn(0, 500)
        draftLimit = synced
        numberText = if (synced > 0) synced.toString() else ""
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Daily Reels Limit",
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

            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(IndigoTintBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayCircleOutline,
                    contentDescription = null,
                    tint = ElectricIndigo,
                    modifier = Modifier.size(32.dp)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Set daily reels limit",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Limit total reels/shorts watched per day ($watchedToday watched today)",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            OutlinedTextField(
                value = numberText,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(3)
                    numberText = digits
                    draftLimit = if (digits.isEmpty()) 0 else digits.toIntOrNull()?.coerceIn(0, 500) ?: 0
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                placeholder = { Text("Off (No daily cap)") },
                trailingIcon = {
                    Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextMuted)
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MidnightSlate,
                    unfocusedContainerColor = MidnightSlate,
                    focusedBorderColor = ElectricIndigo,
                    unfocusedBorderColor = SlateBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Slider(
                value = draftLimit.coerceIn(0, 500).toFloat(),
                onValueChange = { value ->
                    val rounded = value.roundToInt().coerceIn(0, 500)
                    draftLimit = rounded
                    numberText = if (rounded > 0) rounded.toString() else ""
                },
                valueRange = 0f..500f,
                colors = SliderDefaults.colors(
                    thumbColor = ElectricIndigo,
                    activeTrackColor = ElectricIndigo,
                    inactiveTrackColor = SlateBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (hasCurrentLimit || draftLimit > 0) {
                    FilterChip(
                        selected = draftLimit == 0,
                        onClick = {
                            draftLimit = 0
                            numberText = ""
                        },
                        label = { Text("Off") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SlateCard,
                            labelColor = AmberWarn,
                            selectedContainerColor = AmberBg,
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
                            containerColor = SlateCard,
                            labelColor = TextPrimary,
                            selectedContainerColor = IndigoTintBg,
                            selectedLabelColor = ElectricIndigo
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = draftLimit == preset,
                            borderColor = SlateBorder,
                            selectedBorderColor = ElectricIndigo
                        )
                    )
                }
            }

            Button(
                onClick = {
                    val target = if (numberText.isBlank()) 0 else (numberText.toIntOrNull()?.coerceIn(0, 500) ?: draftLimit)
                    onApplyLimit(target)
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Apply Limit", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PerAppReelsLimitSheet(
    app: ManagedAppRowModel,
    watchedToday: Int,
    globalLimit: Int?,
    initialCustom: Int?,
    isAlreadyActive: Boolean,
    activateOnSave: Boolean,
    onRemove: () -> Unit,
    onApply: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var modalDraft by remember(app.packageName, initialCustom) {
        mutableIntStateOf(initialCustom ?: 15)
    }
    var modalText by remember(app.packageName, initialCustom) {
        mutableStateOf((initialCustom ?: 15).toString())
    }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${app.displayName} Limit",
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

            ManagedAppIcon(app.packageName, size = 54.dp)

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Set reels/shorts limit",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                val globalStr = globalLimit?.toString() ?: "Off"
                Text(
                    text = "Limit ${app.displayName} reels & shorts per day ($watchedToday watched • Global: $globalStr)",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            OutlinedTextField(
                value = modalText,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(3)
                    modalText = digits
                    modalDraft = if (digits.isEmpty()) 0 else digits.toIntOrNull()?.coerceIn(1, 500) ?: 0
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                placeholder = { Text("Enter Reels cap (1–500)") },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(end = 10.dp)
                    ) {
                        Text(
                            text = when {
                                isAlreadyActive -> "Active"
                                activateOnSave -> "Will turn ON"
                                initialCustom != null -> "Saved"
                                else -> "New"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = IndigoSoft
                        )
                        Icon(Icons.Rounded.KeyboardArrowRight, contentDescription = null, tint = TextMuted)
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MidnightSlate,
                    unfocusedContainerColor = MidnightSlate,
                    focusedBorderColor = ElectricIndigo,
                    unfocusedBorderColor = SlateBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Slider(
                value = modalDraft.coerceIn(0, 500).toFloat(),
                onValueChange = { value ->
                    val rounded = value.roundToInt().coerceIn(0, 500)
                    modalDraft = rounded
                    modalText = if (rounded > 0) rounded.toString() else ""
                },
                valueRange = 0f..500f,
                colors = SliderDefaults.colors(
                    thumbColor = ElectricIndigo,
                    activeTrackColor = ElectricIndigo,
                    inactiveTrackColor = SlateBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(5, 15, 30, 60, 100).forEach { preset ->
                    FilterChip(
                        selected = modalDraft == preset,
                        onClick = {
                            modalDraft = preset
                            modalText = preset.toString()
                        },
                        label = { Text("$preset") },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SlateCard,
                            labelColor = TextPrimary,
                            selectedContainerColor = ElectricIndigo,
                            selectedLabelColor = Color.White
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = modalDraft == preset,
                            borderColor = SlateBorder
                        )
                    )
                }
            }

            Button(
                enabled = modalDraft > 0,
                onClick = {
                    val finalLimit = modalText.toIntOrNull()?.coerceIn(1, 500) ?: modalDraft
                    onApply(finalLimit)
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(
                    text = if (isAlreadyActive || activateOnSave) "Apply Limit" else "Save Limit",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            if (initialCustom != null) {
                OutlinedButton(
                    onClick = onRemove,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Remove Custom Limit",
                        color = AmberWarn,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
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
