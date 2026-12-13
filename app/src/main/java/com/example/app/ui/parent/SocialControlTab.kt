package com.example.app.ui.parent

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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SportsEsports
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.ChildDeviceDashboardState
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
import com.example.app.ui.theme.SlateCard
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
    val limits = remember(rows, policy.perAppReelsLimits, policy.perAppTimeLimitsMinutes) {
        buildMap {
            for (app in rows) {
                val pkg = app.packageName
                val limit = if (app.countsReels) policy.customReelsLimitForPackage(pkg) else policy.timeLimitForPackage(pkg)
                if (limit != null) put(pkg, limit)
            }
        }
    }
    val games = remember(rows) { rows.filter(AppControlRow::isGame) }
    val regular = remember(rows, socialPackages) {
        rows.filter { !it.isGame && it.packageName in socialPackages }.map { app ->
            if (app.category == "Other Apps") app.copy(category = if (app.countsReels) "Reels & Video" else "Social")
            else app
        }
    }
    val otherLimits = remember(rows, socialPackages, limits) {
        rows.filter { !it.isGame && it.packageName !in socialPackages && it.packageName in limits }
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
    val networkBytes = remember(child.appNetworkStats) {
        child.appNetworkStats.groupingBy { SocialAppCatalog.canonicalPackageFor(it.packageName) }
            .fold(0L) { total, usage -> total + usage.totalBytes }
    }
    val blockedPackages = remember(policy.blockedPackages) {
        policy.blockedPackages.mapTo(mutableSetOf(), SocialAppCatalog::canonicalPackageFor)
    }
    val studyBlockedPackages = remember(policy.studyModeEnabled, policy.studyModeBlockedPackages) {
        if (policy.studyModeEnabled) policy.effectiveStudyModeBlockedPackages() else emptySet()
    }
    val appRow: @Composable (AppControlRow) -> Unit = { app ->
        val pkg = app.packageName
        AppControlCard(
            app = app,
            syncedIcon = child.installedAppIcons[pkg],
            dataBytes = networkBytes[pkg] ?: 0L,
            usage = child.socialAppUsageMs[pkg] ?: 0L,
            count = child.perAppReelsCount[pkg] ?: 0,
            limit = limits[pkg],
            explicitlyLocked = pkg in blockedPackages,
            studyLocked = pkg in studyBlockedPackages,
            onEdit = { editingPackage = pkg },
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
        item(key = "header") {
            Column {
                Text("Social & Reels", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = TextPrimary)
                Text("${policy.deviceName} · Daily app limits", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }
        reelsNotice?.let { (message, action) ->
            item(key = "reels-notice") {
                Surface(shape = RoundedCornerShape(18.dp), color = AmberBg) {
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
        item(key = "daily") {
            AppShortcut(
                title = "Daily Reels limit",
                detail = "${child.dailyReelsCount} watched today",
                icon = Icons.Rounded.PlayCircleOutline,
                trailingText = if (policy.hasGlobalReelsLimit()) policy.reelsLimit.toString() else "Off",
                onClick = { showDaily = true }
            )
        }
        if (floatingCounter != null) item(key = "floating-counter") { floatingCounter() }
        if (search.isBlank()) {
            if (popular.isNotEmpty()) {
                item(key = "popular-heading") { AppListHeading("Popular Apps") }
                items(popular, key = AppControlRow::packageName, contentType = { "app" }) { appRow(it) }
            }
            item(key = "games") {
                AppShortcut(
                    title = AppGroup.GAMES.title,
                    detail = if (games.size == 1) "1 installed game" else "${games.size} installed games",
                    icon = Icons.Rounded.SportsEsports,
                    onClick = { openGroup = AppGroup.GAMES }
                )
            }
        }
        if (regular.isNotEmpty() || search.isNotBlank()) {
            item(key = "search") {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    label = { Text("Find a social or video app") },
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
            item(key = "other-heading") { AppListHeading(if (popular.isEmpty()) "Social & video apps" else "More social & video apps") }
        }
        items(other, key = AppControlRow::packageName, contentType = { "app" }) { appRow(it) }
        if (regular.isEmpty() || (search.isNotBlank() && other.isEmpty())) {
            item(key = "empty") {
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
            item(key = "other-limits") {
                AppShortcut(
                    title = AppGroup.OTHER_LIMITS.title,
                    detail = if (otherLimits.size == 1) "1 app" else "${otherLimits.size} apps",
                    icon = Icons.Rounded.Schedule,
                    onClick = { openGroup = AppGroup.OTHER_LIMITS }
                )
            }
        }
    }

    val editing = editingPackage?.let { pkg -> rows.firstOrNull { it.packageName == pkg } }
    if (editing != null) {
        val pkg = editing.packageName
        val initialValue = limits[pkg] ?: if (editing.countsReels) {
            preferences.getCustomReelsDraftLimits(policy.childDeviceId)[pkg]
        } else null
        val currentUsage = if (editing.countsReels) "${child.perAppReelsCount[pkg] ?: 0} Reels today" else
            "${Formatters.formatDurationMs(child.socialAppUsageMs[pkg] ?: 0L)} used today"
        AppLimitSheet(
            app = editing,
            syncedIcon = child.installedAppIcons[pkg],
            currentUsage = currentUsage,
            initialValue = initialValue,
            globalLimit = policy.reelsLimit.takeIf { editing.countsReels && policy.hasGlobalReelsLimit() },
            isAppLocked = pkg in blockedPackages,
            onToggleAppLock = { locked ->
                editingPackage = null
                onToggleAppLock(pkg, locked)
            },
            onDismiss = { editingPackage = null },
            onSave = { value ->
                editingPackage = null
                if (editing.countsReels) {
                    preferences.setCustomReelsDraftLimit(policy.childDeviceId, pkg, value)
                    onSetAppReelsLimit(pkg, value)
                } else {
                    onSetAppTimeLimit(pkg, value)
                }
            }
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
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
        shape = shape, color = SlateCard, border = BorderStroke(1.dp, SlateBorder)
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(IndigoTintBg), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = ElectricIndigo)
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
    dataBytes: Long,
    usage: Long,
    count: Int,
    limit: Int?,
    explicitlyLocked: Boolean,
    studyLocked: Boolean,
    onEdit: () -> Unit,
    onLock: ((Boolean) -> Unit)?
) {
    val reached = if (app.countsReels) limit != null && count >= limit else limit != null && usage >= limit * 60_000L
    val limitText = when {
        explicitlyLocked -> "App locked"
        studyLocked -> "Paused by Study Mode"
        app.countsReels && limit != null -> "$count / $limit Reels"
        app.countsReels -> "$count Reels today"
        limit != null -> "Daily limit · $limit min"
        else -> null
    }
    val rightBadgeText = when {
        explicitlyLocked -> "Locked"
        studyLocked -> "Study Lock"
        app.countsReels && limit != null -> {
            val remaining = (limit - count).coerceAtLeast(0)
            if (reached) "0 left · Hit" else "$remaining left"
        }
        !app.countsReels && limit != null -> {
            val usedMin = (usage / 60_000L).toInt()
            val leftMin = (limit - usedMin).coerceAtLeast(0)
            if (reached) "0m left" else "${leftMin}m left"
        }
        else -> null
    }
    val hasActiveRule = rightBadgeText != null
    val data = remember(dataBytes, app.isGame) {
        if (dataBytes > 0L && !app.isGame) " · ${Formatters.formatBytes(dataBytes)}" else ""
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SlateCard,
        border = BorderStroke(
            width = if (hasActiveRule) 1.25.dp else 1.dp,
            color = if (hasActiveRule) {
                CrimsonAlert.copy(alpha = if (explicitlyLocked || studyLocked || reached) 0.58f else 0.38f)
            } else {
                SlateBorder
            }
        )
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = if (app.countsReels) "Edit Reels limit" else "Edit time limit", onClick = onEdit)
                    .heightIn(min = 58.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ManagedAppIcon(app.packageName, size = 40.dp, syncedIcon = syncedIcon)
                Column(Modifier.weight(1f)) {
                    Text(app.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${app.category} · ${Formatters.formatDurationMs(usage)}$data", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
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
                    if (explicitlyLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                    if (explicitlyLocked) "Unlock ${app.name}" else "Lock ${app.name}",
                    tint = if (explicitlyLocked) CrimsonAlert else TextSecondary,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AppLimitSheet(
    app: AppControlRow,
    syncedIcon: String?,
    currentUsage: String,
    initialValue: Int?,
    globalLimit: Int?,
    isAppLocked: Boolean = false,
    onToggleAppLock: ((Boolean) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (Int?) -> Unit
) {
    var input by rememberSaveable(app.packageName) { mutableStateOf(initialValue?.toString().orEmpty()) }
    val maximum = if (app.countsReels) 500 else 1440
    val unit = if (app.countsReels) "Reels" else "Minutes"
    val value = input.toIntOrNull()?.takeIf { it in 1..maximum }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SlateCard
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ManagedAppIcon(app.packageName, size = 40.dp, syncedIcon = syncedIcon)
                Column(Modifier.weight(1f)) {
                    Text(app.name, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Text(currentUsage, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close") }
            }
            Text(if (app.countsReels) "Daily Reels limit" else "Daily app time limit", style = MaterialTheme.typography.titleSmall)
            if (globalLimit != null) {
                Text("Uses the global limit of $globalLimit Reels when the custom limit is off.",
                    style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val presets = if (app.countsReels) listOf(15, 30, 50) else listOf(15, 30, 60)
                presets.forEach { preset ->
                    FilterChip(selected = value == preset, onClick = { input = preset.toString() }, label = { Text("$preset") })
                }
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.filter(Char::isDigit).take(if (app.countsReels) 3 else 4) },
                label = { Text(unit) },
                supportingText = { Text("1–$maximum") },
                isError = input.isNotEmpty() && value == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = { value?.let(onSave) },
                enabled = value != null,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White)
            ) { Text("Save limit", color = if (value != null) Color.White else TextMuted) }
            if (initialValue != null) {
                TextButton(modifier = Modifier.align(Alignment.CenterHorizontally), onClick = { onSave(null) }) {
                    Text("Remove limit")
                }
            }
            if (onToggleAppLock != null) {
                HorizontalDivider(color = SlateBorder)
                TextButton(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onToggleAppLock(!isAppLocked) }
                ) {
                    Icon(
                        imageVector = if (isAppLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (isAppLocked) ElectricIndigo else CrimsonAlert,
                        modifier = Modifier.padding(end = 6.dp).size(18.dp)
                    )
                    Text(
                        text = if (isAppLocked) "Unlock ${app.name}" else "Lock ${app.name} right now",
                        color = if (isAppLocked) ElectricIndigo else CrimsonAlert,
                        fontWeight = FontWeight.SemiBold
                    )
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
