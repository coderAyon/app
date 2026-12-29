package com.example.app.ui.parent

import com.example.app.ui.theme.MidnightDeep
import com.example.app.ui.components.CardSurface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.app.ui.components.PrimaryButton
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.ChildDevicePolicy
import com.example.app.domain.model.SocialAppCatalog
import com.example.app.ui.components.Formatters
import com.example.app.ui.components.ManagedAppIcon
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.CrimsonBg
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SwitchOffTrack
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val popularPackages = listOf(
    "com.instagram.android", "com.facebook.katana", "com.google.android.youtube",
    "com.zhiliaoapp.musically", "com.snapchat.android", "com.facebook.orca",
    "org.telegram.messenger", "com.whatsapp"
)

private enum class AppGroup(val title: String, val emptyMessage: String) {
    GAMES("Game Center", "No installed games found on this phone."),
    OTHER_LIMITS("Other active limits", "No other active limits.")
}

internal data class AppControlRow(
    val packageName: String,
    val name: String,
    val category: String,
    val isGame: Boolean,
    val countsReels: Boolean
)

internal fun installedAppControlRows(
    child: ChildDeviceDashboardState,
    include: (packageName: String, isGame: Boolean) -> Boolean = { _, _ -> true }
): List<AppControlRow> {
    val games = child.installedGamePackages.map(SocialAppCatalog::canonicalPackageFor).toSet()
    return child.installedApps.entries.mapNotNull { (pkg, name) ->
        val canonical = SocialAppCatalog.canonicalPackageFor(pkg)
        val isGame = canonical in games || SocialAppCatalog.isKnownGamePackage(canonical)
        if (!include(canonical, isGame)) return@mapNotNull null
        AppControlRow(
            canonical, name, if (isGame) "Game" else SocialAppCatalog.guessCategoryLabel(canonical, name),
            isGame, !isGame && SocialAppCatalog.isShortFormCapablePackage(canonical)
        )
    }.distinctBy(AppControlRow::packageName).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, AppControlRow::name))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialControlTab(
    child: ChildDeviceDashboardState,
    onApplyReelsLimit: (Int) -> Unit,
    onSetAppReelsLimit: (String, Int?) -> Unit,
    onSetAppTimeLimit: (String, Int?) -> Unit,
    onToggleAppLock: (String, Boolean) -> Unit,
    bottomContentPadding: Dp = 0.dp,
    reelsNotice: Pair<String, String>? = null,
    onReelsNoticeAction: () -> Unit = {},
    floatingCounter: (@Composable () -> Unit)? = null
) {
    val policy = child.policy
    val context = LocalContext.current
    val preferences = remember(context) { AppPreferences(context) }
    var search by rememberSaveable(policy.childDeviceId) { mutableStateOf("") }
    var showDaily by rememberSaveable(policy.childDeviceId) { mutableStateOf(false) }
    var openGroup by rememberSaveable(policy.childDeviceId) { mutableStateOf<AppGroup?>(null) }
    var editingPackage by rememberSaveable(policy.childDeviceId) { mutableStateOf<String?>(null) }
    val group = openGroup
    val groupListState = key(policy.childDeviceId, group) { rememberLazyListState() }
    val socialPackages = child.installedSocialPackages
    val rows = remember(
        child.installedApps, child.installedGamePackages, socialPackages,
        policy.perAppReelsLimits, policy.perAppTimeLimitsMinutes
    ) {
        val timeLimitedPackages = policy.perAppTimeLimitsMinutes.keys.mapTo(hashSetOf(), SocialAppCatalog::canonicalPackageFor)
        val reelsLimitedPackages = policy.perAppReelsLimits.keys.mapTo(hashSetOf(), SocialAppCatalog::canonicalPackageFor)
        installedAppControlRows(child) { pkg, game ->
            game || pkg in socialPackages || pkg in timeLimitedPackages || pkg in reelsLimitedPackages
        }
    }
    val reelsLimits = remember(rows, policy.perAppReelsLimits) {
        buildMap {
            for (app in rows) {
                if (!app.countsReels) continue
                val pkg = app.packageName
                val limit = policy.customReelsLimitForPackage(pkg)
                if (limit != null) put(pkg, limit)
            }
        }
    }
    val timeLimits = remember(rows, policy.perAppTimeLimitsMinutes) {
        buildMap {
            for (app in rows) {
                val pkg = app.packageName
                val limit = policy.timeLimitForPackage(pkg)
                if (limit != null) put(pkg, limit)
            }
        }
    }
    val globalReelsExceeded = remember(policy.reelsLimit, policy.protectionEnabled, policy.childSetupComplete, child.dailyReelsCount) {
        policy.isGlobalReelsLimitExceeded(child.dailyReelsCount)
    }
    val games = remember(rows) { rows.filter(AppControlRow::isGame) }
    val regular = remember(rows, socialPackages) {
        rows.filter { !it.isGame && it.packageName in socialPackages }.map { app ->
            if (app.category == "Other Apps") app.copy(category = if (app.countsReels) "Reels & Video" else "Social")
            else app
        }
    }
    val otherLimits = remember(rows, socialPackages, reelsLimits, timeLimits) {
        rows.filter {
            !it.isGame && it.packageName !in socialPackages &&
                (it.packageName in reelsLimits || it.packageName in timeLimits)
        }
    }
    val popular = remember(regular) {
        val byPackage = regular.associateBy(AppControlRow::packageName)
        popularPackages.mapNotNull(byPackage::get).take(5)
    }
    val other = remember(regular, popular, search) {
        val query = search.trim()
        if (query.isEmpty()) regular - popular.toSet()
        else regular.filter { it.name.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true) }
    }
    val blockedPackages = remember(policy.blockedPackages) {
        policy.blockedPackages.mapTo(mutableSetOf(), SocialAppCatalog::canonicalPackageFor)
    }
    val studyBlockedPackages = remember(policy.studyModeEnabled, policy.studyModeBlockedPackages) {
        if (policy.studyModeEnabled) policy.effectiveStudyModeBlockedPackages() else emptySet()
    }
    val onEditApp = remember(policy.childDeviceId) { { pkg: String -> editingPackage = pkg } }
    val appRow: @Composable (AppControlRow) -> Unit = { app ->
        val pkg = app.packageName
        AppControlCard(
            app = app,
            syncedIcon = child.installedAppIcons[pkg],
            usage = child.socialAppUsageMs[pkg] ?: 0L,
            count = child.perAppReelsCount[pkg] ?: 0,
            reelsLimit = reelsLimits[pkg],
            timeLimit = timeLimits[pkg],
            globalReelsExceeded = app.countsReels && globalReelsExceeded,
            explicitlyLocked = pkg in blockedPackages,
            studyLocked = pkg in studyBlockedPackages,
            onEdit = { onEditApp(pkg) },
            onLock = if (app.isGame) ({ locked -> onToggleAppLock(pkg, locked) }) else null
        )
    }

    val mainListState = key(policy.childDeviceId) { rememberLazyListState() }
    LazyColumn(
        state = mainListState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp + bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "header", contentType = "header") {
            Column {
                Text("Social & Reels", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("${policy.deviceName} · Daily app limits", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
        reelsNotice?.let { (message, action) ->
            item(key = "reels-notice", contentType = "notice") {
                Surface(shape = RoundedCornerShape(22.dp), color = AmberBg) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = AmberWarn)
                        TextButton(onClick = onReelsNoticeAction) { Text(action) }
                    }
                }
            }
        }
        item(key = "daily", contentType = "shortcut") {
            AppShortcut(
                title = "Daily Reels limit",
                detail = "${child.dailyReelsCount} watched today",
                icon = Icons.Rounded.PlayCircleOutline,
                trailingText = if (policy.hasGlobalReelsLimit()) policy.reelsLimit.toString() else "Off",
                onClick = { showDaily = true }
            )
        }
        if (floatingCounter != null) item(key = "floating-counter", contentType = "counter") { floatingCounter() }
        if (search.isBlank()) {
            if (popular.isNotEmpty()) {
                item(key = "popular-heading", contentType = "heading") { AppListHeading("Popular Apps") }
                items(popular, key = AppControlRow::packageName, contentType = { "app" }) { appRow(it) }
            }
            item(key = "games", contentType = "shortcut") {
                AppShortcut(
                    title = AppGroup.GAMES.title,
                    detail = if (games.size == 1) "1 installed game" else "${games.size} installed games",
                    icon = Icons.Outlined.SportsEsports,
                    onClick = { openGroup = AppGroup.GAMES }
                )
            }
        }
        if (regular.isNotEmpty() || search.isNotBlank()) {
            item(key = "search", contentType = "search") {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    placeholder = { Text("Find a social or video app", color = TextSecondary) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = SlateCard,
                        unfocusedContainerColor = MidnightDeep,
                        unfocusedBorderColor = Color.Transparent
                    ),
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    trailingIcon = {
                        if (search.isNotBlank()) IconButton(onClick = { search = "" }) {
                            Icon(Icons.Rounded.Close, "Clear search")
                        }
                    },
                    singleLine = true
                )
            }
        }
        if (search.isBlank() && other.isNotEmpty()) {
            item(key = "other-heading", contentType = "heading") { AppListHeading(if (popular.isEmpty()) "Social & video apps" else "More social & video apps") }
        }
        items(other, key = AppControlRow::packageName, contentType = { "app" }) { appRow(it) }
        if (regular.isEmpty() || (search.isNotBlank() && other.isEmpty())) {
            item(key = "empty", contentType = "empty") {
                Text(
                    when {
                        child.installedApps.isEmpty() -> "Waiting for installed apps."
                        regular.isEmpty() -> "No social or video apps found on this phone."
                        else -> "No matching social or video apps."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
        }
        if (otherLimits.isNotEmpty() && search.isBlank()) {
            item(key = "other-limits", contentType = "shortcut") {
                AppShortcut(
                    title = AppGroup.OTHER_LIMITS.title,
                    detail = if (otherLimits.size == 1) "1 app" else "${otherLimits.size} apps",
                    icon = Icons.Outlined.Schedule,
                    onClick = { openGroup = AppGroup.OTHER_LIMITS }
                )
            }
        }
    }

    val editing = editingPackage?.let { pkg -> rows.firstOrNull { it.packageName == pkg } }
    if (editing != null) {
        val pkg = editing.packageName
        val savedReelsLimit = reelsLimits[pkg]
        val draftReelsLimit = if (editing.countsReels) {
            savedReelsLimit ?: preferences.getCustomReelsDraftLimits(policy.childDeviceId)[pkg]
        } else null
        val savedTimeLimit = timeLimits[pkg]
        val usageStr = Formatters.formatDurationMs(child.socialAppUsageMs[pkg] ?: 0L)
        val currentUsage = if (editing.countsReels) {
            "${child.perAppReelsCount[pkg] ?: 0} Reels · $usageStr today"
        } else {
            "$usageStr used today"
        }
        AppLimitSheet(
            app = editing,
            syncedIcon = child.installedAppIcons[pkg],
            currentUsage = currentUsage,
            savedReelsLimit = savedReelsLimit,
            initialReelsLimit = draftReelsLimit,
            savedTimeLimit = savedTimeLimit,
            globalLimit = policy.reelsLimit.takeIf { editing.countsReels && policy.hasGlobalReelsLimit() },
            isAppLocked = pkg in blockedPackages,
            onToggleAppLock = { locked ->
                editingPackage = null
                onToggleAppLock(pkg, locked)
            },
            onDismiss = { editingPackage = null },
            onSaveReels = { value ->
                preferences.setCustomReelsDraftLimit(policy.childDeviceId, pkg, value)
                onSetAppReelsLimit(pkg, value)
            },
            onSaveTime = { value ->
                onSetAppTimeLimit(pkg, value)
            },
            onCloseSheet = { editingPackage = null }
        )
    } else if (group != null) {
        val groupApps = if (group == AppGroup.GAMES) games else otherLimits
        ModalBottomSheet(
            onDismissRequest = { openGroup = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = SlateCard
        ) {
            LazyColumn(
                state = groupListState,
                modifier = Modifier.navigationBarsPadding(),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "group-heading") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(group.title, style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                            Text(policy.deviceName, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                        IconButton(onClick = { openGroup = null }) { Icon(Icons.Rounded.Close, "Close ${group.title}") }
                    }
                }
                items(groupApps, key = AppControlRow::packageName, contentType = { "app" }) { appRow(it) }
                if (groupApps.isEmpty()) {
                    item { Text(group.emptyMessage, color = TextSecondary, modifier = Modifier.padding(vertical = 10.dp)) }
                }
            }
        }
    } else if (showDaily) {
        DailyReelsLimitSheet(
            currentLimit = policy.reelsLimit,
            watchedToday = child.dailyReelsCount,
            hasCurrentLimit = policy.hasGlobalReelsLimit(),
            onApplyLimit = { showDaily = false; onApplyReelsLimit(it) },
            onDismiss = { showDaily = false }
        )
    }
}

@Composable
private fun AppListHeading(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = TextPrimary)
}

@Composable
private fun AppShortcut(
    title: String,
    detail: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    trailingText: String? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    CardSurface(
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
        shape = shape, color = SlateCard
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(IndigoTintBg), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = ElectricIndigo, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            if (trailingText != null) Text(trailingText, color = TextSecondary, style = MaterialTheme.typography.labelLarge)
            Icon(if (trailingText != null) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.ChevronRight, null, tint = TextMuted)
        }
    }
}

@Composable
private fun AppControlCard(
    app: AppControlRow,
    syncedIcon: String?,
    usage: Long,
    count: Int,
    reelsLimit: Int?,
    timeLimit: Int?,
    globalReelsExceeded: Boolean,
    explicitlyLocked: Boolean,
    studyLocked: Boolean,
    onEdit: () -> Unit,
    onLock: ((Boolean) -> Unit)?
) {
    val usedMin = (usage / 60_000L).toInt()
    val customReelsReached = app.countsReels && reelsLimit != null && count >= reelsLimit
    val reelsReached = customReelsReached || (app.countsReels && globalReelsExceeded)
    val timeReached = timeLimit != null && usage >= timeLimit * 60_000L
    val reached = reelsReached || timeReached
    val limitText = when {
        explicitlyLocked -> "App locked"
        studyLocked -> "Paused by Study Mode"
        app.countsReels -> {
            val parts = buildList {
                when {
                    reelsLimit != null && !customReelsReached && globalReelsExceeded ->
                        add("$count / $reelsLimit Reels · Daily total used up")
                    reelsLimit != null -> add("$count / $reelsLimit Reels")
                    globalReelsExceeded -> add("$count Reels today · Daily total used up")
                    else -> add("$count Reels today")
                }
                if (timeLimit != null) {
                    add("Long videos · ${usedMin}m / ${timeLimit}m")
                }
            }
            parts.joinToString(" · ")
        }
        timeLimit != null -> "Daily limit · $timeLimit min"
        else -> null
    }
    val rightBadgeText = when {
        explicitlyLocked -> "Locked"
        studyLocked -> "Study Lock"
        timeReached && app.countsReels -> "Time up"
        timeReached -> "0m left"
        customReelsReached -> "0 left · Hit"
        app.countsReels && globalReelsExceeded -> "Cap hit"
        app.countsReels && reelsLimit != null -> "${(reelsLimit - count).coerceAtLeast(0)} left"
        timeLimit != null -> "${(timeLimit - usedMin).coerceAtLeast(0)}m left"
        else -> null
    }
    val hasActiveRule = rightBadgeText != null
    CardSurface(
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        border = BorderStroke(
            width = if (hasActiveRule) 1.25.dp else 1.dp,
            color = if (hasActiveRule) {
                CrimsonAlert.copy(alpha = if (explicitlyLocked || studyLocked || reached) 0.58f else 0.38f)
            } else {
                Color.Transparent
            }
        )
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                    .clickable(onClickLabel = if (app.countsReels) "Edit Reels & Long video limits" else "Edit time limit", onClick = onEdit)
                    .heightIn(min = 68.dp).padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val subtitleText = remember(app.category, usage) {
                    "${app.category} · ${Formatters.formatDurationMs(usage)}"
                }
                ManagedAppIcon(app.packageName, size = 44.dp, syncedIcon = syncedIcon)
                Column(Modifier.weight(1f)) {
                    Text(app.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(subtitleText, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (limitText != null) {
                        Text(limitText, style = MaterialTheme.typography.labelSmall,
                            color = if (explicitlyLocked || studyLocked || reached) CrimsonAlert else ElectricIndigo)
                    }
                }
                if (rightBadgeText != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = CrimsonBg,
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = rightBadgeText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = CrimsonAlert,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
            }
            if (onLock != null) IconButton(onClick = { onLock(!explicitlyLocked) }) {
                Icon(
                    if (explicitlyLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                    if (explicitlyLocked) "Unlock ${app.name}" else "Lock ${app.name}",
                    tint = if (explicitlyLocked) CrimsonAlert else TextSecondary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

private enum class LimitTargetTab(val label: String) {
    REELS("Reels & Shorts"),
    LONG_VIDEOS("Long Videos")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AppLimitSheet(
    app: AppControlRow,
    syncedIcon: String?,
    currentUsage: String,
    savedReelsLimit: Int?,
    initialReelsLimit: Int?,
    savedTimeLimit: Int?,
    globalLimit: Int?,
    isAppLocked: Boolean = false,
    onToggleAppLock: ((Boolean) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSaveReels: (Int?) -> Unit,
    onSaveTime: (Int?) -> Unit,
    onCloseSheet: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var selectedTab by rememberSaveable(app.packageName) {
        mutableStateOf(
            if (app.countsReels && savedReelsLimit == null && savedTimeLimit != null) {
                LimitTargetTab.LONG_VIDEOS
            } else if (app.countsReels) {
                LimitTargetTab.REELS
            } else {
                LimitTargetTab.LONG_VIDEOS
            }
        )
    }
    var reelsInput by rememberSaveable(app.packageName) {
        mutableStateOf(initialReelsLimit?.toString().orEmpty())
    }
    var timeInput by rememberSaveable(app.packageName) {
        mutableStateOf(savedTimeLimit?.toString().orEmpty())
    }
    var reelsEdited by rememberSaveable(app.packageName) { mutableStateOf(false) }
    var timeEdited by rememberSaveable(app.packageName) { mutableStateOf(false) }

    val isReelsMode = app.countsReels && selectedTab == LimitTargetTab.REELS
    val maximum = if (isReelsMode) 500 else 1440
    val sliderCap = if (isReelsMode) 200 else 240
    val unit = if (isReelsMode) "Reels" else "Minutes"
    val shortUnit = if (isReelsMode) "Reels" else "min"
    val presets = if (isReelsMode) listOf(5, 15, 30, 50, 100) else listOf(5, 15, 30, 60, 120)

    val parsedReels = reelsInput.toIntOrNull()?.takeIf { it in 1..500 }
    val parsedTime = timeInput.toIntOrNull()?.takeIf { it in 1..1440 }
    val activeInput = if (isReelsMode) reelsInput else timeInput
    val activeValue = if (isReelsMode) parsedReels else parsedTime
    val activeModeHasSavedLimit = if (isReelsMode) savedReelsLimit != null else savedTimeLimit != null
    val canApply = (activeValue != null) ||
        (app.countsReels && reelsEdited && parsedReels != null && parsedReels != savedReelsLimit) ||
        (timeEdited && parsedTime != null && parsedTime != savedTimeLimit)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = SlateCardElevated,
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ManagedAppIcon(app.packageName, size = 34.dp, syncedIcon = syncedIcon)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = app.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${app.category} · $currentUsage",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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

            if (app.countsReels) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MidnightSlate,
                    border = BorderStroke(1.dp, SlateBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LimitTargetTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            val activeSaved = if (tab == LimitTargetTab.REELS) savedReelsLimit else savedTimeLimit
                            val suffix = when {
                                activeSaved == null -> ""
                                tab == LimitTargetTab.REELS -> " · $activeSaved"
                                else -> " · ${activeSaved}m"
                            }
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = if (selected) SlateCard else Color.Transparent,
                                shadowElevation = if (selected) 1.dp else 0.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable { selectedTab = tab }
                            ) {
                                Text(
                                    text = "${tab.label}$suffix",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) ElectricIndigo else TextSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 13.dp)
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = SlateCardElevated,
                border = BorderStroke(1.dp, SlateBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isReelsMode) Icons.Rounded.PlayCircleOutline else Icons.Outlined.Timer,
                                contentDescription = null,
                                tint = ElectricIndigo,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = when {
                                    isReelsMode -> "Daily Reels Limit"
                                    app.countsReels -> "Daily Long Video Limit"
                                    else -> "Daily Time Limit"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (activeValue != null) IndigoTintBg else SlateCard,
                            border = BorderStroke(
                                1.dp,
                                if (activeValue != null) ElectricIndigo.copy(alpha = 0.4f) else SlateBorder
                            )
                        ) {
                            Text(
                                text = if (activeValue != null) "$activeValue $shortUnit / day" else "No custom limit",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (activeValue != null) ElectricIndigo else TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (isReelsMode && globalLimit != null) {
                        Text(
                            text = "All apps together: $globalLimit Reels a day. That total still counts with a limit here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    } else if (!isReelsMode && app.countsReels) {
                        Text(
                            text = "Limits daily watch time including full-length videos on ${app.name}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }

                    OutlinedTextField(
                        value = activeInput,
                        onValueChange = { raw ->
                            val clean = raw.filter(Char::isDigit).take(if (isReelsMode) 3 else 4)
                            if (isReelsMode) {
                                reelsInput = clean
                                reelsEdited = true
                            } else {
                                timeInput = clean
                                timeEdited = true
                            }
                        },
                        placeholder = { Text("Enter $unit (1–$maximum)") },
                        suffix = { Text(unit, color = TextSecondary, style = MaterialTheme.typography.bodySmall) },
                        isError = activeInput.isNotEmpty() && activeValue == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SlateCard,
                            unfocusedContainerColor = SlateCard,
                            focusedBorderColor = ElectricIndigo,
                            unfocusedBorderColor = SlateBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Slider(
                        value = (activeValue ?: 0).coerceIn(0, sliderCap).toFloat(),
                        onValueChange = { raw ->
                            val rounded = raw.roundToInt().coerceIn(0, sliderCap)
                            val updated = if (rounded > 0) rounded.toString() else ""
                            if (isReelsMode) {
                                reelsInput = updated
                                reelsEdited = true
                            } else {
                                timeInput = updated
                                timeEdited = true
                            }
                        },
                        valueRange = 0f..sliderCap.toFloat(),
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
                        presets.forEach { preset ->
                            val selected = activeValue == preset
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (isReelsMode) {
                                        reelsInput = preset.toString()
                                        reelsEdited = true
                                    } else {
                                        timeInput = preset.toString()
                                        timeEdited = true
                                    }
                                },
                                label = {
                                    Text(
                                        text = if (isReelsMode) "$preset" else "${preset}m",
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = SlateCard,
                                    labelColor = TextPrimary,
                                    selectedContainerColor = IndigoTintBg,
                                    selectedLabelColor = ElectricIndigo
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = SlateBorder,
                                    selectedBorderColor = ElectricIndigo
                                )
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activeModeHasSavedLimit) {
                    OutlinedButton(
                        onClick = {
                            if (isReelsMode) onSaveReels(null) else onSaveTime(null)
                            onCloseSheet()
                        },
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Remove", color = CrimsonAlert, fontWeight = FontWeight.SemiBold)
                    }
                }
                Button(
                    onClick = {
                        if (app.countsReels && (isReelsMode || reelsEdited) && parsedReels != null &&
                            (isReelsMode || parsedReels != savedReelsLimit)
                        ) {
                            onSaveReels(parsedReels)
                        }
                        if ((!isReelsMode || timeEdited) && parsedTime != null &&
                            (!isReelsMode || parsedTime != savedTimeLimit)
                        ) {
                            onSaveTime(parsedTime)
                        }
                        onCloseSheet()
                    },
                    enabled = canApply,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricIndigo,
                        contentColor = Color.White,
                        disabledContainerColor = SlateCardElevated,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .weight(if (activeModeHasSavedLimit) 1.4f else 1f)
                        .height(48.dp)
                ) {
                    Text(
                        text = if (activeModeHasSavedLimit) "Update Limit" else "Apply Limit",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }

            if (onToggleAppLock != null) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (isAppLocked) CrimsonBg else SlateCard,
                    border = BorderStroke(1.dp, if (isAppLocked) CrimsonAlert.copy(alpha = 0.45f) else SlateBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onToggleAppLock(!isAppLocked) }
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
                                .size(44.dp)
                                .clip(RoundedCornerShape(15.dp))
                                .background(if (isAppLocked) CrimsonAlert.copy(alpha = 0.14f) else IndigoTintBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isAppLocked) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                                contentDescription = null,
                                tint = if (isAppLocked) CrimsonAlert else ElectricIndigo,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Instant App Lock",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = if (isAppLocked) "App is locked immediately" else "Block app access right now",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isAppLocked) CrimsonAlert else TextSecondary
                            )
                        }
                        Switch(
                            thumbContent = {},
                            checked = isAppLocked,
                            onCheckedChange = { onToggleAppLock(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = CrimsonAlert,
                                uncheckedThumbColor = Color.White,
                                uncheckedTrackColor = SwitchOffTrack,
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                    }
                }
            }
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
                shape = RoundedCornerShape(16.dp),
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

            PrimaryButton(
                onClick = {
                    val target = if (numberText.isBlank()) 0 else (numberText.toIntOrNull()?.coerceIn(0, 500) ?: draftLimit)
                    onApplyLimit(target)
                },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Apply Limit", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
