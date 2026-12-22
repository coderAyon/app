package com.example.app.ui.parent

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
import androidx.compose.material.icons.rounded.NotificationsActive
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

@Composable
internal fun PrayerReminderCard(
    settings: PrayerReminderSettings,
    onChange: (PrayerReminderSettings) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val count = Prayer.entries.count(settings::isEnabled)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = SlateCard,
        border = BorderStroke(1.dp, SlateBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = RoundedCornerShape(12.dp), color = IndigoTintBg) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.NotificationsActive, null, tint = ElectricIndigo, modifier = Modifier.size(20.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text("Prayer Reminder", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                    Text(
                        buildString {
                            append(if (count > 0) "$count of 5 on · ${settings.leadMinutes} min before" else "Five daily prayer times")
                            if (settings.autoFocusPauseEnabled) append(" · Focus pause ${settings.pauseMinutes}m")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Icon(Icons.Rounded.ExpandMore, null, tint = TextSecondary, modifier = Modifier.rotate(if (expanded) 180f else 0f))
            }
            AnimatedVisibility(expanded) {
                PrayerReminderOptions(settings, onChange)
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
    var dateMillis by remember { mutableLongStateOf(PrayerTimetable.day(System.currentTimeMillis()).timeInMillis) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            dateMillis = PrayerTimetable.day(now).timeInMillis
            delay((PrayerTimetable.day(now, 1).timeInMillis - now).coerceIn(1_000L, 60_000L))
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
        Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        HorizontalDivider(color = SlateBorder)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(dateFormat.format(Date(dateMillis)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Box {
                TextButton(onClick = { citiesOpen = true }) {
                    Text(settings.city.label)
                    Icon(Icons.Rounded.ExpandMore, contentDescription = "Choose city", modifier = Modifier.size(18.dp))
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
        PrayerOptionRow("All prayers", null, settings.enabledMask == Prayer.ALL) { on ->
            onChange(settings.copy(enabledMask = if (on) Prayer.ALL else 0))
        }
        HorizontalDivider(color = SlateBorder)
        timetable.forEach { entry ->
            PrayerOptionRow(
                entry.prayer.label, timeFormat.format(Date(entry.atMillis)), settings.isEnabled(entry.prayer)
            ) { enabled ->
                onChange(settings.withPrayer(entry.prayer, enabled))
            }
        }
        HorizontalDivider(color = SlateBorder)
        Text("Ring before prayer", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrayerReminderSettings.leadOptions.forEach { minutes ->
                FilterChip(
                    selected = settings.leadMinutes == minutes,
                    onClick = { onChange(settings.copy(leadMinutes = minutes)) },
                    label = { Text("$minutes min") }
                )
            }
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
                checked = settings.autoFocusPauseEnabled,
                onCheckedChange = { onChange(settings.copy(autoFocusPauseEnabled = it)) },
                modifier = Modifier.semantics { contentDescription = "Auto Salah Focus Pause" }
            )
        }
        AnimatedVisibility(settings.autoFocusPauseEnabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrayerReminderSettings.pauseOptions.forEach { mins ->
                    FilterChip(
                        selected = settings.pauseMinutes == mins,
                        onClick = { onChange(settings.copy(pauseMinutes = mins)) },
                        label = { Text("${mins}m pause") }
                    )
                }
            }
        }
        Text(
            "The phone’s ringtone plays at alarm volume for up to 30 seconds. Allow notifications and exact alarms on that phone.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Text("Calculated times · Karachi / Hanafi", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
private fun PrayerOptionRow(label: String, time: String?, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            label, Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (time == null) FontWeight.SemiBold else FontWeight.Normal
        )
        if (time != null) {
            Text(time, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"), color = TextSecondary)
        }
        Switch(checked = enabled, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = "$label reminder" })
    }
}
