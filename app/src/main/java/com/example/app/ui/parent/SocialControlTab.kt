package com.example.app.ui.parent

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.domain.model.SocialAppCategory
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.GuardianCard
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.EmeraldBg
import com.example.app.ui.theme.EmeraldSafe
import com.example.app.ui.theme.IndigoBright
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlin.math.roundToInt

private enum class AppFilterTab(val label: String) {
    ALL("All Monitored"),
    REELS_VIDEO("Reels & Video"),
    SOCIAL("Social"),
    MESSAGING("Messaging"),
    BROWSERS_RISKY("Browsers & Risk")
}

private data class ManagedAppRowModel(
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
    onToggleAppLock: (String, Boolean) -> Unit
) {
    val policy = child.policy
    var draftLimit by rememberSaveable(policy.childDeviceId) {
        mutableIntStateOf(policy.reelsLimit.coerceIn(1, 500))
    }
    var numberText by rememberSaveable(policy.childDeviceId) {
        mutableStateOf(policy.reelsLimit.coerceIn(1, 500).toString())
    }
    var searchQuery by rememberSaveable(policy.childDeviceId) { mutableStateOf("") }
    var selectedFilter by rememberSaveable(policy.childDeviceId) { mutableStateOf(AppFilterTab.ALL) }
    val expandedBlockedPackages = remember(policy.blockedPackages) {
        SocialAppCatalog.expandWithAliases(policy.blockedPackages)
    }

    LaunchedEffect(policy.reelsLimit) {
        val synced = policy.reelsLimit.coerceIn(1, 500)
        draftLimit = synced
        numberText = synced.toString()
    }

    val allApps = remember(child.socialAppUsageMs, child.appNetworkStats, policy.blockedPackages) {
        buildManagedAppsList(child)
    }

    val filteredApps = remember(allApps, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase()
        allApps.filter { app ->
            val matchesFilter = when (selectedFilter) {
                AppFilterTab.ALL -> true
                AppFilterTab.REELS_VIDEO -> app.supportsReels || app.categoryLabel == "Reels & Video"
                AppFilterTab.SOCIAL -> app.categoryLabel == SocialAppCategory.SOCIAL_NETWORK.label
                AppFilterTab.MESSAGING -> app.categoryLabel == SocialAppCategory.MESSAGING.label || app.categoryLabel == "Messaging"
                AppFilterTab.BROWSERS_RISKY -> !app.isCatalogSocial || app.categoryLabel == "Browsers" || app.categoryLabel == "Dating & Adult" || app.categoryLabel == "VPN & Proxy"
            }
            val matchesSearch = q.isBlank() ||
                app.displayName.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q) ||
                app.categoryLabel.lowercase().contains(q)
            matchesFilter && matchesSearch
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .animateContentSize(animationSpec = tween(240))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        GuardianCard(borderColor = ElectricIndigo.copy(alpha = 0.5f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Daily Reels / Shorts Limit",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = "Auto-locks Reels, Shorts, TikTok & Spotlight on exact limit (1–500)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ElectricIndigo.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, IndigoSoft.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "${child.dailyReelsCount} / ${policy.reelsLimit}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = IndigoSoft,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val rawProgress = (child.dailyReelsCount.toFloat() / policy.reelsLimit.coerceAtLeast(1))
                .coerceIn(0f, 1f)
            val animatedProgress by animateFloatAsState(
                targetValue = rawProgress,
                animationSpec = tween(durationMillis = 500),
                label = "reelsMeter"
            )
            LinearProgressIndicator(
                progress = { animatedProgress },
                color = if (rawProgress >= 1f) CrimsonAlert else if (rawProgress >= 0.75f) AmberWarn else EmeraldSafe,
                trackColor = SlateBorder.copy(alpha = 0.5f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Slider(
                    value = draftLimit.toFloat(),
                    onValueChange = { value ->
                        val rounded = value.roundToInt().coerceIn(1, 500)
                        draftLimit = rounded
                        numberText = rounded.toString()
                    },
                    valueRange = 1f..500f,
                    colors = SliderDefaults.colors(
                        thumbColor = IndigoBright,
                        activeTrackColor = ElectricIndigo,
                        inactiveTrackColor = SlateBorder
                    ),
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = numberText,
                    onValueChange = { raw ->
                        val digits = raw.filter { it.isDigit() }.take(3)
                        numberText = digits
                        digits.toIntOrNull()?.let { parsed ->
                            draftLimit = parsed.coerceIn(1, 500)
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("Limit") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricIndigo,
                        unfocusedBorderColor = SlateBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.width(92.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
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

            Spacer(modifier = Modifier.height(12.dp))

            val hasPendingChange = draftLimit != policy.reelsLimit
            Button(
                onClick = {
                    val target = numberText.toIntOrNull()?.coerceIn(1, 500) ?: draftLimit
                    draftLimit = target
                    numberText = target.toString()
                    onApplyReelsLimit(target)
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (hasPendingChange) ElectricIndigo else IndigoBright.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text(
                    text = if (hasPendingChange) "Apply Limit ($draftLimit Reels)" else "Limit Applied ($draftLimit Reels)",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val allowedCount = allApps.count { app ->
                val locked = app.packageName in policy.blockedPackages ||
                    (policy.studyModeEnabled && app.isCatalogSocial)
                !locked
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Individual App Controls (${allApps.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "$allowedCount ON • ${allApps.size - allowedCount} OFF",
                    style = MaterialTheme.typography.labelMedium,
                    color = IndigoSoft
                )
            }
            Text(
                text = "Turn each app ON (allowed) or OFF (blocked on child phone)",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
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
            placeholder = { Text("Search Snapchat, TikTok, games, browsers...") },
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

        if (filteredApps.isEmpty()) {
            GuardianCard {
                Text(
                    text = "No matching apps found",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Try a different filter or wait for child device telemetry to report newly installed apps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        } else {
            filteredApps.forEach { app ->
                key(app.packageName) {
                val explicitlyBlocked = app.packageName in expandedBlockedPackages
                val blockedByStudyMode = policy.studyModeEnabled && app.isCatalogSocial
                val effectiveBlocked = explicitlyBlocked || blockedByStudyMode
                val isAppOn = !effectiveBlocked

                val cardBorder by animateColorAsState(
                    targetValue = if (effectiveBlocked) CrimsonAlert.copy(alpha = 0.65f) else EmeraldSafe.copy(alpha = 0.35f),
                    animationSpec = tween(260),
                    label = "appCardBorder"
                )
                val badgeBg by animateColorAsState(
                    targetValue = if (effectiveBlocked) CrimsonBg.copy(alpha = 0.78f) else EmeraldBg.copy(alpha = 0.62f),
                    animationSpec = tween(260),
                    label = "appBadgeBg"
                )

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
                                            blockedByStudyMode && !explicitlyBlocked -> "STUDY OFF"
                                            effectiveBlocked -> "OFF"
                                            else -> "ON"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (effectiveBlocked) CrimsonAlert else EmeraldSafe
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(2.dp))
                            val netText = if (app.totalNetworkBytes > 0L) {
                                " • ${Formatters.formatBytes(app.totalNetworkBytes)}"
                            } else {
                                ""
                            }
                            val reelsTag = if (app.supportsReels) " • Reels Guard" else ""
                            Text(
                                text = "${app.categoryLabel} • ${Formatters.formatDurationMs(app.usageMs)}$netText$reelsTag",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = TextSecondary
                            )
                        }

                        Switch(
                            checked = isAppOn,
                            enabled = !blockedByStudyMode,
                            onCheckedChange = { turnOn ->
                                onToggleAppLock(app.packageName, !turnOn)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = EmeraldSafe,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = CrimsonAlert.copy(alpha = 0.85f),
                                uncheckedBorderColor = CrimsonAlert
                            )
                        )
                    }
                }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun buildManagedAppsList(child: ChildDeviceDashboardState): List<ManagedAppRowModel> {
    val byPackage = LinkedHashMap<String, ManagedAppRowModel>()
    val netByCanonical = HashMap<String, Pair<String, Long>>()

    for (stat in child.appNetworkStats) {
        val canonical = SocialAppCatalog.canonicalPackageFor(stat.packageName)
        val prev = netByCanonical[canonical]
        val prevBytes = prev?.second ?: 0L
        val chosenName = if (stat.appName.isNotBlank()) stat.appName else (prev?.first ?: canonical)
        netByCanonical[canonical] = chosenName to (prevBytes + stat.totalBytes)
    }

    for (social in SocialAppCatalog.entriesList) {
        val usageMs = child.socialAppUsageMs[social.primaryPackage] ?: 0L
        val netBytes = netByCanonical[social.primaryPackage]?.second ?: 0L
        byPackage[social.primaryPackage] = ManagedAppRowModel(
            packageName = social.primaryPackage,
            displayName = social.displayName,
            accentHex = social.accentHex,
            categoryLabel = social.category.label,
            supportsReels = social.supportsShortFormReels,
            usageMs = usageMs,
            totalNetworkBytes = netBytes,
            isCatalogSocial = true
        )
    }

    val extraPackages = (child.socialAppUsageMs.keys + netByCanonical.keys + child.policy.blockedPackages).distinct()
    val expandedBlocked = SocialAppCatalog.expandWithAliases(child.policy.blockedPackages)
    for (rawPkg in extraPackages) {
        val canonical = SocialAppCatalog.canonicalPackageFor(rawPkg)
        if (byPackage.containsKey(canonical)) continue
        val resolvedName = netByCanonical[canonical]?.first
            ?.takeIf { it.isNotBlank() }
            ?: canonical.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        val isBlockedByParent = canonical in expandedBlocked || rawPkg in expandedBlocked
        if (!isBlockedByParent && !SocialAppCatalog.isRelevantMonitoredApp(canonical, resolvedName)) {
            continue
        }
        val category = SocialAppCatalog.guessCategoryLabel(canonical, resolvedName)
        byPackage[canonical] = ManagedAppRowModel(
            packageName = canonical,
            displayName = resolvedName,
            accentHex = 0xFF6366F1,
            categoryLabel = category,
            supportsReels = SocialAppCatalog.isShortFormCapablePackage(canonical) || category == "Reels & Video",
            usageMs = child.socialAppUsageMs[canonical] ?: 0L,
            totalNetworkBytes = netByCanonical[canonical]?.second ?: 0L,
            isCatalogSocial = false
        )
    }

    return byPackage.values.sortedWith(
        compareByDescending<ManagedAppRowModel> { it.usageMs > 0L || it.totalNetworkBytes > 0L }
            .thenByDescending { it.isCatalogSocial }
            .thenBy { it.displayName.lowercase() }
    )
}
