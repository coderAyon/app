package com.example.app.ui.parent

import androidx.compose.material3.TimeInput
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Keyboard
import com.example.app.ui.theme.TextMuted
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.prayer.PrayerSkyTile
import com.example.app.ui.prayer.PrayerBanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.draw.clip
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.TimePicker
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import kotlinx.coroutines.launch
import com.example.app.ui.components.pillChipColors
import com.example.app.ui.components.PrimaryButton
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import com.example.app.ui.components.appSwitchColors
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.Prayer
import com.example.app.domain.model.PrayerCity
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.PrayerTimetable
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

internal val PrayerSettingsSaver = Saver<PrayerReminderSettings, String>(
    save = { it.encode() },
    restore = { PrayerReminderSettings.decode(it) }
)

internal fun prayerReminderSummary(settings: PrayerReminderSettings): String {
    val count = Prayer.entries.count(settings::isEnabled)
    return buildList {
        if (count > 0) add("$count of 5 on · ${if (settings.leadMinutes == 0) "at prayer time" else "${settings.leadMinutes} min before"}")
        if (settings.autoFocusPauseEnabled) add("Focus pause ${settings.pauseMinutes}m")
    }.joinToString(" · ").ifEmpty { "Five daily prayer times" }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrayerReminderSheet(
    childDeviceId: String,
    settings: PrayerReminderSettings,
    onSave: (PrayerReminderSettings) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by rememberSaveable(childDeviceId, stateSaver = PrayerSettingsSaver) { mutableStateOf(settings) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = SlateCard) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Prayer Reminder", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                    Text(prayerReminderSummary(draft), style = MaterialTheme.typography.bodySmall, color = TextSecondary)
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
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                PrayerReminderOptions(draft) { draft = it }
            }
            PrimaryButton(
                onClick = {
                    onSave(draft)
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Save Reminders", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PrayerReminderOptions(
    settings: PrayerReminderSettings,
    onChange: (PrayerReminderSettings) -> Unit
) {
    val context = LocalContext.current
    var citiesOpen by remember { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf<Prayer?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val dateMillis = PrayerTimetable.day(now).timeInMillis
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000L - now % 60_000L)
        }
    }
    val timetable = remember(settings.city, dateMillis) {
        PrayerTimetable.forDay(settings.city, PrayerTimetable.day(dateMillis))
    }
    val locale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val timeFormat = remember(context, locale) {
        DateFormat.getTimeFormat(context).apply { timeZone = PrayerTimetable.timeZone() }
    }
    val dateFormat = remember(locale) {
        SimpleDateFormat("EEE, MMM d", locale).apply { timeZone = PrayerTimetable.timeZone() }
    }

    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // The banner tells the time of the next prayer even while its reminder is off.
        val upcoming = PrayerTimetable.next(settings.copy(enabledMask = Prayer.ALL, leadMinutes = 0), now)
        if (upcoming != null) {
            PrayerBanner(upcoming.prayer, Modifier.fillMaxWidth().height(148.dp)) {
                Column(Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 16.dp)) {
                    Text("Next prayer", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.9f))
                    Text(upcoming.prayer.label, style = MaterialTheme.typography.headlineLarge, color = Color.White)
                    Text(
                        "${timeFormat.format(Date(upcoming.atMillis))} · ${timeLeft(upcoming.atMillis - now)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White
                    )
                }
                Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp)) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .clickable(onClickLabel = "Choose city") { citiesOpen = true }
                            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(settings.city.label, style = MaterialTheme.typography.labelLarge, color = ElectricIndigo)
                        Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = ElectricIndigo, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = citiesOpen, onDismissRequest = { citiesOpen = false }) {
                        PrayerCity.entries.forEach { city ->
                            DropdownMenuItem(
                                text = { Text(city.label) },
                                onClick = {
                                    onChange(settings.copy(city = city))
                                    citiesOpen = false
                                }
                            )
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("All prayers", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                Text(
                    "${dateFormat.format(Date(dateMillis))} · Tap a time to change it",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Switch(
                checked = settings.enabledMask == Prayer.ALL,
                onCheckedChange = { on -> onChange(settings.copy(enabledMask = if (on) Prayer.ALL else 0)) },
                thumbContent = {},
                colors = appSwitchColors(),
                modifier = Modifier.semantics { contentDescription = "All prayer reminders" }
            )
        }
        timetable.forEach { calculated ->
            val prayer = calculated.prayer
            val custom = settings.customMinutes[prayer]
            PrayerCard(
                prayer = prayer,
                time = timeFormat.format(Date(custom?.let { dateMillis + it * 60_000L } ?: calculated.atMillis)),
                note = if (custom == null) prayer.moment else "Default ${timeFormat.format(Date(calculated.atMillis))}",
                enabled = settings.isEnabled(prayer),
                onEditTime = { editing = prayer },
                onChange = { onChange(settings.withPrayer(prayer, it)) }
            )
        }
        PrayerChipRow("Ring before prayer", PrayerReminderSettings.leadOptions, settings.leadMinutes, { if (it == 0) "On time" else "$it min" }) {
            onChange(settings.copy(leadMinutes = it))
        }
        PrayerChipRow("Ring for", PrayerReminderSettings.ringOptions, settings.ringSeconds, { if (it < 60) "$it sec" else "${it / 60} min" }) {
            onChange(settings.copy(ringSeconds = it))
        }
        PrayerChipRow("Ring again every", PrayerReminderSettings.repeatOptions, settings.repeatMinutes, { if (it == 0) "Off" else "$it min" }) {
            onChange(settings.copy(repeatMinutes = it))
        }
        if (settings.repeatMinutes > 0) {
            Text(
                "Up to ${PrayerReminderSettings.MAX_REPEATS} more times, until someone taps Stop alarm.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        HorizontalDivider(color = SlateBorder)
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text("Auto Salah Focus Pause", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                Text(
                    "Pauses Reels, Shorts & games during enabled prayers (all 5 if none picked).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Switch(
                thumbContent = {},
                colors = appSwitchColors(),
                checked = settings.autoFocusPauseEnabled,
                onCheckedChange = { onChange(settings.copy(autoFocusPauseEnabled = it)) },
                modifier = Modifier.semantics { contentDescription = "Auto Salah Focus Pause" }
            )
        }
        AnimatedVisibility(settings.autoFocusPauseEnabled) {
            Column {
                PrayerChipRow("Pause for", PrayerReminderSettings.pauseOptions, settings.pauseMinutes, { "$it min" }) {
                    onChange(settings.copy(pauseMinutes = it))
                }
            }
        }
        Text(
            "The mosque screen opens with the phone’s alarm sound. Allow notifications and exact alarms on that phone.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Text("Default times · Karachi / Hanafi", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }

    editing?.let { prayer ->
        val default = ((timetable.first { it.prayer == prayer }.atMillis - dateMillis) / 60_000L).toInt()
        PrayerTimeDialog(
            prayer = prayer,
            minuteOfDay = settings.customMinutes[prayer] ?: default,
            isCustom = prayer in settings.customMinutes,
            onSet = { minutes ->
                // Someone who sets a time wants it to ring.
                onChange(settings.withCustomTime(prayer, minutes.takeIf { it != default }).withPrayer(prayer, true))
                editing = null
            },
            onUseDefault = {
                onChange(settings.withCustomTime(prayer, null))
                editing = null
            },
            onDismiss = { editing = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrayerTimeDialog(
    prayer: Prayer,
    minuteOfDay: Int,
    isCustom: Boolean,
    onSet: (Int) -> Unit,
    onUseDefault: () -> Unit,
    onDismiss: () -> Unit
) {
    val picker = rememberTimePickerState(minuteOfDay / 60, minuteOfDay % 60, is24Hour = false)
    // The clock is quick for round times, typing for an exact minute.
    var typing by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier.padding(horizontal = 16.dp).widthIn(max = 380.dp),
        containerColor = SlateCard,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${prayer.label} time", Modifier.weight(1f), color = TextPrimary, fontWeight = FontWeight.Bold)
                IconButton(onClick = { typing = !typing }) {
                    Icon(
                        if (typing) Icons.Outlined.Schedule else Icons.Outlined.Keyboard,
                        contentDescription = if (typing) "Use the clock" else "Type the time",
                        tint = ElectricIndigo
                    )
                }
            }
        },
        text = {
            Box(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                if (typing) TimeInput(state = picker) else TimePicker(state = picker)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSet(picker.hour * 60 + picker.minute) }) {
                Text("Set", color = ElectricIndigo, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            if (isCustom) TextButton(onClick = onUseDefault) { Text("Use default", color = ElectricIndigo) }
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

@Composable
private fun PrayerChipRow(title: String, options: List<Int>, selected: Int, label: (Int) -> String, onSelect: (Int) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            FilterChip(
                colors = pillChipColors(), border = null, shape = RoundedCornerShape(14.dp),
                selected = selected == option,
                onClick = { onSelect(option) },
                label = { Text(label(option)) }
            )
        }
    }
}

private val Prayer.moment: String
    get() = when (this) {
        Prayer.FAJR -> "Dawn"
        Prayer.DHUHR -> "Midday"
        Prayer.ASR -> "Afternoon"
        Prayer.MAGHRIB -> "Sunset"
        Prayer.ISHA -> "Night"
    }

private fun timeLeft(millis: Long): String {
    val minutes = ((millis + 59_999L) / 60_000L).coerceAtLeast(1L)
    return if (minutes < 60) "in $minutes min" else "in ${minutes / 60}h ${minutes % 60}m"
}

@Composable
private fun PrayerCard(
    prayer: Prayer,
    time: String,
    note: String,
    enabled: Boolean,
    onEditTime: () -> Unit,
    onChange: (Boolean) -> Unit
) {
    val background by animateColorAsState(if (enabled) IndigoTintBg else SlateCardElevated, label = "prayer")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .padding(start = 10.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PrayerSkyTile(prayer, Modifier.size(46.dp))
        Column(Modifier.weight(1f)) {
            Text(prayer.label, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Text(note, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 1)
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(SlateCard)
                .clickable(onClickLabel = "Change ${prayer.label} time", onClick = onEditTime)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(time, style = MaterialTheme.typography.labelLarge, color = if (enabled) ElectricIndigo else TextPrimary, maxLines = 1)
            Icon(Icons.Outlined.Edit, contentDescription = null, tint = TextMuted, modifier = Modifier.size(14.dp))
        }
        Switch(
            checked = enabled,
            onCheckedChange = onChange,
            thumbContent = {},
            colors = appSwitchColors(),
            modifier = Modifier.semantics { contentDescription = "${prayer.label} reminder" }
        )
    }
}
