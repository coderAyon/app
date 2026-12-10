package com.example.app.ui.parent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.PublicOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import com.example.app.domain.model.BlockedDomainsCatalog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.AppListSortOrder
import com.example.app.domain.model.AppNetworkStats
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NetworkMonitorTab(
    child: ChildDeviceDashboardState,
    onToggleInternetKillSwitch: (String, Boolean) -> Unit,
    onUpdateDnsShield: (Boolean, Boolean, Boolean, Set<String>) -> Unit,
    onAddBlockedDomain: (String) -> Unit,
    onRemoveBlockedDomain: (String) -> Unit
) {
    val policy = child.policy
    var domainInput by rememberSaveable(policy.childDeviceId) { mutableStateOf("") }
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "networkSummaryCard") {
            GuardianCard(borderColor = ElectricIndigo.copy(alpha = 0.5f)) {
                Text(
                    text = "Today's Network Consumption",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Wi-Fi & Mobile data usage",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SummaryStatChip(
                        label = "Wi-Fi Data",
                        value = Formatters.formatBytes(totalWifi),
                        icon = Icons.Rounded.Wifi,
                        accent = EmeraldSafe,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatChip(
                        label = "Mobile Data",
                        value = Formatters.formatBytes(totalMobile),
                        icon = Icons.Rounded.CellTower,
                        accent = IndigoSoft,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "safeBrowsingCard") {
            // Browser Bypass & DNS Domain Blocker Card (minimal by default, expandable)
            GuardianCard(
                borderColor = if (policy.dnsFilterEnabled) EmeraldSafe.copy(alpha = 0.55f) else SlateBorder
            ) {
                var isSafeBrowsingExpanded by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
                val safeSummaryText = if (!policy.dnsFilterEnabled) {
                    "Off"
                } else {
                    buildList {
                        if (policy.blockAdultDomains) add("Safe filter on")
                        if (policy.blockSocialWeb) add("Social web blocked")
                        if (policy.blockedDomains.isNotEmpty()) add("${policy.blockedDomains.size} custom site(s)")
                    }.joinToString(" • ").ifBlank { "Active" }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(EmeraldSafe.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = EmeraldSafe
                            )
                        }
                        Column {
                            Text(
                                text = "Safe Browsing",
                                style = MaterialTheme.typography.titleMedium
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
                                    "Hide Safe Browsing options"
                                } else {
                                    "Expand Safe Browsing options"
                                },
                                tint = IndigoSoft
                            )
                        }

                        Switch(
                            checked = policy.dnsFilterEnabled,
                            onCheckedChange = { enabled ->
                                if (!enabled) isSafeBrowsingExpanded = false
                                onUpdateDnsShield(
                                    enabled,
                                    policy.blockSocialWeb,
                                    policy.blockAdultDomains,
                                    policy.blockedDomains
                                )
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = EmeraldSafe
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
                                    onUpdateDnsShield(
                                        true,
                                        !policy.blockSocialWeb,
                                        policy.blockAdultDomains,
                                        policy.blockedDomains
                                    )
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
                                    onUpdateDnsShield(
                                        true,
                                        policy.blockSocialWeb,
                                        !policy.blockAdultDomains,
                                        policy.blockedDomains
                                    )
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
                                    focusedBorderColor = ElectricIndigo,
                                    unfocusedBorderColor = SlateBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            )

                            IconButton(onClick = submitDomain) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Add domain",
                                    tint = IndigoSoft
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

        item(key = "appWiseHeader") {
            Text(
                text = "App-Wise Data & Internet Kill-Switches",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        items(statsList, key = { it.packageName }) { app ->
            val canonicalPkg = SocialAppCatalog.canonicalPackageFor(app.packageName)
            val socialApp = SocialAppCatalog.findByPackage(app.packageName)
            val isExplicitlyBlocked = canonicalPkg in expandedInternetBlocked ||
                app.packageName in expandedInternetBlocked
            val isEffectiveBlocked = isExplicitlyBlocked ||
                (socialApp != null && policy.cutAllSocialInternet)
            val borderColor = if (isEffectiveBlocked) CrimsonAlert.copy(alpha = 0.65f) else SlateBorder
            val barColor = if (isEffectiveBlocked) CrimsonAlert else ElectricIndigo

            GuardianCard(borderColor = borderColor) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                (socialApp?.let { Color(it.accentHex) } ?: ElectricIndigo)
                                    .copy(alpha = 0.18f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isEffectiveBlocked) {
                            Icon(
                                imageVector = Icons.Rounded.PublicOff,
                                contentDescription = null,
                                tint = CrimsonAlert,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Text(
                                text = app.appName.take(2).uppercase(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = socialApp?.let { Color(it.accentHex) } ?: IndigoSoft
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = app.appName,
                                style = MaterialTheme.typography.titleMedium,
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
                                        .background(CrimsonBg.copy(alpha = 0.8f))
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

                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "Wi-Fi ${Formatters.formatBytes(app.wifiBytes)} • Mobile ${Formatters.formatBytes(app.mobileBytes)}",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = TextSecondary
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        val fraction = (app.totalBytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f)
                        LinearProgressIndicator(
                            progress = { fraction },
                            color = barColor,
                            trackColor = SlateBorder.copy(alpha = 0.4f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }

                    val isMonitoredSocial = socialApp != null || SocialAppCatalog.isSocialPackage(app.packageName)
                    val forcedByCutAll = isMonitoredSocial && policy.cutAllSocialInternet
                    Switch(
                        checked = isEffectiveBlocked,
                        enabled = !forcedByCutAll,
                        onCheckedChange = { cut ->
                            onToggleInternetKillSwitch(app.packageName, cut)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonAlert,
                            uncheckedBorderColor = SlateBorder
                        )
                    )
                }
            }
        }

        item(key = "netBottomSpacer") {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SummaryStatChip(
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.12f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
        Column {
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = TextPrimary
            )
        }
    }
}
