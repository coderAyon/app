package com.example.app.ui.parent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.AppListSortOrder
import com.example.app.domain.model.AppNetworkStats
import com.example.app.domain.model.BlockedDomainsCatalog
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.EmeraldText
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NetworkMonitorTab(
    child: ChildDeviceDashboardState,
    onToggleInternetKillSwitch: (String, Boolean) -> Unit,
    onUpdateDnsShield: (Boolean?, Boolean?, Boolean?) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit
) {
    val policy = child.policy
    var domainInput by rememberSaveable(policy.childDeviceId) { mutableStateOf("") }
    var inspectedApp by remember { mutableStateOf<AppNetworkStats?>(null) }
    val expandedInternetBlocked = SocialAppCatalog.expandWithAliases(policy.internetBlockedPackages)

    val installedCanonical = remember(child.installedApps) {
        child.installedApps.keys.map { SocialAppCatalog.canonicalPackageFor(it) }.toSet()
    }
    val statsList = remember(child.appNetworkStats, child.installedApps, expandedInternetBlocked) {
        val rawStats = if (child.appNetworkStats.isNotEmpty()) {
            child.appNetworkStats.filter { stat ->
                val canonical = SocialAppCatalog.canonicalPackageFor(stat.packageName)
                val isBlockedRule = canonical in expandedInternetBlocked || stat.packageName in expandedInternetBlocked
                val isInstalledOrAllowed = if (installedCanonical.isNotEmpty()) {
                    canonical in installedCanonical
                } else {
                    stat.totalBytes > 0L || isBlockedRule
                }
                val isRelevant = SocialAppCatalog.isRelevantMonitoredApp(canonical, stat.appName) ||
                    isBlockedRule ||
                    stat.totalBytes >= 51_200L
                isInstalledOrAllowed && isRelevant
            }
        } else if (child.installedApps.isNotEmpty()) {
            child.installedApps.entries.map { (pkg, appName) ->
                val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
                AppNetworkStats(
                    packageName = canonical,
                    appName = appName,
                    wifiBytes = 0L,
                    mobileBytes = 0L,
                    isSocialApp = SocialAppCatalog.isSocialPackage(canonical)
                )
            }
        } else {
            emptyList()
        }
        AppListSortOrder.sortNetworkStatsStably(rawStats)
    }

    val totalWifi = statsList.sumOf { it.wifiBytes }
    val totalMobile = statsList.sumOf { it.mobileBytes }
    val maxBytes = statsList.maxOfOrNull { it.totalBytes }?.coerceAtLeast(1L) ?: 1L
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "networkTopHeader") {
            val dnsOn = policy.dnsFilterEnabled
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Network & Data",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "${policy.deviceName} • Data & safe browsing",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (dnsOn) EmeraldBg else SlateCardElevated,
                    border = BorderStroke(1.dp, if (dnsOn) EmeraldSafe.copy(alpha = 0.35f) else SlateBorder)
                ) {
                    Text(
                        text = if (dnsOn) "DNS Shield ON" else "DNS Off",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (dnsOn) EmeraldText else TextSecondary,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                    )
                }
            }
        }

        item(key = "networkSummaryCard") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Network Usage",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    NetworkStatTile(
                        label = "Wi-Fi Data",
                        value = Formatters.formatBytes(totalWifi),
                        icon = Icons.Rounded.Wifi,
                        iconBg = EmeraldBg,
                        iconTint = EmeraldText,
                        modifier = Modifier.weight(1f)
                    )
                    NetworkStatTile(
                        label = "Mobile Data",
                        value = Formatters.formatBytes(totalMobile),
                        icon = Icons.Rounded.CellTower,
                        iconBg = IndigoTintBg,
                        iconTint = ElectricIndigo,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "safeBrowsingCard") {
            var isSafeBrowsingExpanded by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
            val safeSummaryText = if (!policy.dnsFilterEnabled) {
                "Off · Internet rules paused"
            } else {
                buildList {
                    if (policy.blockAdultDomains) add("Safe filter on")
                    if (policy.blockSocialWeb) add("Social web blocked")
                    if (policy.blockedDomains.isNotEmpty()) add("${policy.blockedDomains.size} custom site(s)")
                }.joinToString(" • ").ifBlank { "Active" }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SlateCard,
                shadowElevation = 2.dp,
                border = BorderStroke(
                    1.dp,
                    if (policy.dnsFilterEnabled) EmeraldSafe.copy(alpha = 0.4f) else SlateBorder
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { isSafeBrowsingExpanded = !isSafeBrowsingExpanded }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (policy.dnsFilterEnabled) EmeraldBg else SlateCardElevated),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Language,
                                    contentDescription = null,
                                    tint = if (policy.dnsFilterEnabled) EmeraldText else TextSecondary
                                )
                            }
                            Column {
                                Text(
                                    text = "DNS Shield",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = safeSummaryText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { isSafeBrowsingExpanded = !isSafeBrowsingExpanded }
                            ) {
                                Icon(
                                    imageVector = if (isSafeBrowsingExpanded) {
                                        Icons.Rounded.KeyboardArrowUp
                                    } else {
                                        Icons.Rounded.KeyboardArrowDown
                                    },
                                    contentDescription = if (isSafeBrowsingExpanded) {
                                        "Hide DNS Shield options"
                                    } else {
                                        "Expand DNS Shield options"
                                    },
                                    tint = TextMuted
                                )
                            }

                            Switch(
                                checked = policy.dnsFilterEnabled,
                                modifier = Modifier
                                    .scale(0.9f)
                                    .semantics { contentDescription = "DNS Shield" },
                                onCheckedChange = { enabled ->
                                    if (!enabled) isSafeBrowsingExpanded = false
                                    onUpdateDnsShield(enabled, null, null)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = EmeraldSafe,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = SlateBorder,
                                    uncheckedBorderColor = Color.Transparent
                                )
                            )
                        }
                    }

                    AnimatedVisibility(visible = isSafeBrowsingExpanded) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = policy.blockSocialWeb,
                                    onClick = {
                                        onUpdateDnsShield(null, !policy.blockSocialWeb, null)
                                    },
                                    label = { Text("Social Web") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = ElectricIndigo,
                                        selectedLabelColor = Color.White
                                    )
                                )
                                FilterChip(
                                    selected = policy.blockAdultDomains,
                                    onClick = {
                                        onUpdateDnsShield(null, null, !policy.blockAdultDomains)
                                    },
                                    label = { Text("Safe Filter") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CrimsonAlert,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            val submitDomain = {
                                val normalized = BlockedDomainsCatalog.normalizeDomain(domainInput)
                                if (normalized.isNotBlank()) {
                                    onAddBlockedDomain(normalized)
                                    domainInput = ""
                                } else if (domainInput.isNotBlank()) {
                                    onAddBlockedDomain(domainInput)
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = domainInput,
                                    onValueChange = { domainInput = it },
                                    placeholder = { Text("Block website (e.g. site.com)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(onDone = { submitDomain() }),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MidnightSlate,
                                        unfocusedContainerColor = MidnightSlate,
                                        focusedBorderColor = ElectricIndigo,
                                        unfocusedBorderColor = SlateBorder,
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )

                                IconButton(onClick = submitDomain) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Add domain",
                                        tint = ElectricIndigo
                                    )
                                }
                            }

                            if (policy.blockedDomains.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    policy.blockedDomains.sorted().forEach { domain ->
                                        InputChip(
                                            selected = true,
                                            onClick = { onRemoveBlockedDomain(domain) },
                                            label = { Text(domain) },
                                            trailingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Remove",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "appWiseHeader") {
            Text(
                text = "App Data & Kill-Switches",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        items(statsList, key = { it.packageName }) { app ->
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(app.packageName)
            val socialApp = SocialAppCatalog.findByPackage(app.packageName)
            val isExplicitlyBlocked = canonicalPkg in expandedInternetBlocked ||
                app.packageName in expandedInternetBlocked
            val isMonitoredSocial = socialApp != null || SocialAppCatalog.isSocialPackage(app.packageName)
            val forcedByCutAll = isMonitoredSocial && policy.cutAllSocialInternet
            val isConfiguredBlocked = isExplicitlyBlocked || forcedByCutAll
            val isEffectiveBlocked = policy.dnsFilterEnabled && isConfiguredBlocked
            val borderColor = if (isEffectiveBlocked) CrimsonAlert.copy(alpha = 0.5f) else SlateBorder
            val barColor = if (isEffectiveBlocked) CrimsonAlert else ElectricIndigo

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = SlateCard,
                shadowElevation = 2.dp,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { inspectedApp = app }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (isEffectiveBlocked) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(CrimsonBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.PublicOff, null, Modifier.size(20.dp), tint = CrimsonAlert)
                        }
                    } else {
                        ManagedAppIcon(app.packageName, size = 40.dp)
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            AnimatedVisibility(
                                visible = isEffectiveBlocked,
                                enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180)),
                                exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.85f, animationSpec = tween(140))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(CrimsonBg)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "INTERNET CUT",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CrimsonAlert
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Wi-Fi ${Formatters.formatBytes(app.wifiBytes)} • Mobile ${Formatters.formatBytes(app.mobileBytes)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        val fraction = (app.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0.03f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            color = barColor,
                            trackColor = MidnightDeep,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    Switch(
                        checked = isConfiguredBlocked,
                        enabled = !forcedByCutAll,
                        onCheckedChange = { cut ->
                            onToggleInternetKillSwitch(app.packageName, cut)
                        },
                        modifier = Modifier.scale(0.9f),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonAlert,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = SlateBorder,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
            }
        }

        item(key = "netBottomSpacer") {
            Spacer(modifier = Modifier.height(14.dp))
        }
    }

    val appForDetails = inspectedApp
    if (appForDetails != null) {
        val canonicalPkg = SocialAppCatalog.canonicalPackageFor(appForDetails.packageName)
        val socialApp = SocialAppCatalog.findByPackage(appForDetails.packageName)
        val isExplicitlyBlocked = canonicalPkg in expandedInternetBlocked ||
            appForDetails.packageName in expandedInternetBlocked
        val isMonitoredSocial = socialApp != null || SocialAppCatalog.isSocialPackage(appForDetails.packageName)
        val forcedByCutAll = isMonitoredSocial && policy.cutAllSocialInternet
        val isConfiguredBlocked = isExplicitlyBlocked || forcedByCutAll

        AppDataUsageSheet(
            app = appForDetails,
            isInternetCut = isConfiguredBlocked,
            forcedByCutAll = forcedByCutAll,
            onToggleInternetCut = { cut ->
                onToggleInternetKillSwitch(appForDetails.packageName, cut)
            },
            onDismiss = { inspectedApp = null }
        )
    }
}

@Composable
private fun NetworkStatTile(
    label: String,
    value: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, SlateBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    maxLines = 1
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppDataUsageSheet(
    app: AppNetworkStats,
    isInternetCut: Boolean,
    forcedByCutAll: Boolean,
    onToggleInternetCut: (Boolean) -> Unit,
    onDismiss: () -> Unit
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Data Usage",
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

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                ManagedAppIcon(app.packageName, size = 40.dp)
                Text(
                    text = app.appName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            }

            DataUsageBreakdownCard(
                label = "Wi-Fi Usage",
                value = Formatters.formatBytes(app.wifiBytes),
                icon = Icons.Rounded.Wifi,
                iconBg = EmeraldBg,
                iconTint = EmeraldText
            )

            DataUsageBreakdownCard(
                label = "Mobile Data",
                value = Formatters.formatBytes(app.mobileBytes),
                icon = Icons.Rounded.CellTower,
                iconBg = IndigoTintBg,
                iconTint = ElectricIndigo
            )

            DataUsageBreakdownCard(
                label = "Total Usage",
                value = Formatters.formatBytes(app.totalBytes),
                icon = Icons.Rounded.Layers,
                iconBg = SlateCardElevated,
                iconTint = TextPrimary
            )

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MidnightSlate,
                border = BorderStroke(1.dp, if (isInternetCut) CrimsonAlert.copy(alpha = 0.4f) else SlateBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Cut App Internet",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            text = if (forcedByCutAll) {
                                "Blocked globally via Cut Social Internet"
                            } else if (isInternetCut) {
                                "Internet blocked via DNS Shield"
                            } else {
                                "App has normal internet access"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isInternetCut) CrimsonAlert else TextSecondary
                        )
                    }
                    Switch(
                        checked = isInternetCut,
                        enabled = !forcedByCutAll,
                        onCheckedChange = onToggleInternetCut,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonAlert,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = SlateBorder,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun DataUsageBreakdownCard(
    label: String,
    value: String,
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MidnightSlate,
        border = BorderStroke(1.dp, SlateBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(iconBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }
    }
}
