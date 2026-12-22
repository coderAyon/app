package com.example.app.ui.parent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.app.data.local.ScheduleCodec
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.ScheduleType
import com.example.app.ui.theme.AmberBg
import com.example.app.ui.theme.AmberWarn
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoTintBg
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.SlateCardElevated
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private val ScheduleListSaver = Saver<List<ScheduleRule>, String>(
    save = { ScheduleCodec.encode(it) },
    restore = { ScheduleCodec.decode(it) }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchedulesSheet(
    schedules: List<ScheduleRule>,
    prayerReminders: PrayerReminderSettings,
    onSaveSchedules: (List<ScheduleRule>, PrayerReminderSettings) -> Unit,
    onDismiss: () -> Unit,
    childDeviceId: String = "",
    examModeEnabled: Boolean = false,
    examDateMs: Long = 0L,
    onSaveExamMode: ((Boolean, Long) -> Unit)? = null
) {
    var draftRules by rememberSaveable(childDeviceId, stateSaver = ScheduleListSaver) { mutableStateOf(schedules) }
    var draftPrayerReminders by rememberSaveable(childDeviceId, stateSaver = PrayerSettingsSaver) {
        mutableStateOf(prayerReminders)
    }
    var draftExamEnabled by rememberSaveable(childDeviceId) { mutableStateOf(examModeEnabled) }
    var draftExamDateMs by rememberSaveable(childDeviceId) { mutableStateOf(examDateMs) }
    var editingIndex by rememberSaveable(childDeviceId) { mutableIntStateOf(-1) }
    var editingIsStart by rememberSaveable(childDeviceId) { mutableStateOf(true) }
    var showAddSchedulePicker by remember { mutableStateOf(false) }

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
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Schedules",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Bedtime, focus and reminders",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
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

            Column(
                modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PrayerReminderCard(draftPrayerReminders) { draftPrayerReminders = it }

                if (onSaveExamMode != null) {
                    val nowMs = System.currentTimeMillis()
                    val daysLeft = if (draftExamEnabled && draftExamDateMs > 0L) {
                        ((draftExamDateMs - nowMs).coerceAtLeast(0L) + 86_400_000L - 1L).div(86_400_000L).toInt()
                    } else null
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SlateCard,
                        border = BorderStroke(1.dp, if (draftExamEnabled) ElectricIndigo.copy(alpha = 0.45f) else SlateBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(shape = RoundedCornerShape(12.dp), color = IndigoTintBg) {
                                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.School, null, tint = ElectricIndigo, modifier = Modifier.size(20.dp))
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text("Exam Mode", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                    Text(
                                        when {
                                            draftExamEnabled && daysLeft != null -> "$daysLeft days left · YouTube Study Filter ON"
                                            draftExamEnabled -> "Active · Tightens Reels & enables Study Filter"
                                            else -> "Progressive Reels taper & YouTube Study Filter"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary
                                    )
                                }
                                Switch(
                                    checked = draftExamEnabled,
                                    onCheckedChange = { enabled ->
                                        draftExamEnabled = enabled
                                        if (enabled && draftExamDateMs <= nowMs) {
                                            draftExamDateMs = nowMs + 14L * 86_400_000L
                                        }
                                    }
                                )
                            }
                            if (draftExamEnabled) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(7, 14, 30).forEach { days ->
                                        val selected = daysLeft != null && kotlin.math.abs(daysLeft - days) <= 1
                                        FilterChip(
                                            selected = selected,
                                            onClick = { draftExamDateMs = nowMs + days * 86_400_000L },
                                            label = { Text("In ${days}d") }
                                        )
                                    }
                                }
                                Text(
                                    "Reels limit scales to 75% (≤14d), 50% (≤7d), and 25% (≤3d) without changing your saved base limit.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                }

                draftRules.forEachIndexed { index, rule ->
                    val isBedtime = rule.type == ScheduleType.BEDTIME_LOCK
                    val iconBg = if (isBedtime) IndigoTintBg else AmberBg
                    val iconTint = if (isBedtime) ElectricIndigo else AmberWarn
                    val isCustomExtra = rule.id != "bedtime_default" && rule.id != "study_default"

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = SlateCard,
                        shadowElevation = 2.dp,
                        border = BorderStroke(
                            1.dp,
                            if (rule.enabled) ElectricIndigo.copy(alpha = 0.45f) else SlateBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(if (rule.enabled) iconBg else SlateCardElevated),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isBedtime) Icons.Rounded.Bedtime else Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = null,
                                            tint = if (rule.enabled) iconTint else TextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = rule.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "${ScheduleEvaluator.formatTimeRange(rule)} • ${if (isBedtime) "Locks phone" else "Study block"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = TextSecondary
                                        )
                                    }
                                }

                                if (isCustomExtra) {
                                    IconButton(
                                        onClick = {
                                            draftRules = draftRules.toMutableList().apply { removeAt(index) }
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete schedule",
                                            tint = CrimsonAlert,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { enabled ->
                                        draftRules = draftRules.toMutableList().apply {
                                            this[index] = rule.copy(enabled = enabled)
                                        }
                                    },
                                    modifier = Modifier.scale(0.9f),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = ElectricIndigo,
                                        uncheckedThumbColor = Color.White,
                                        uncheckedTrackColor = SlateBorder,
                                        uncheckedBorderColor = Color.Transparent
                                    )
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        editingIndex = index
                                        editingIsStart = true
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, SlateBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "From: ${ScheduleEvaluator.formatClock(rule.startHour, rule.startMinute)}",
                                        color = TextPrimary
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        editingIndex = index
                                        editingIsStart = false
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, SlateBorder),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = "To: ${ScheduleEvaluator.formatClock(rule.endHour, rule.endMinute)}",
                                        color = TextPrimary
                                    )
                                }
                            }

                            if (rule.enabled && rule.startHour == rule.endHour && rule.startMinute == rule.endMinute) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Start and End times cannot match — pick different times.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CrimsonAlert
                                )
                            }
                        }
                    }
                }

                if (draftRules.size < 6) {
                    OutlinedButton(
                        onClick = { showAddSchedulePicker = true },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = ElectricIndigo,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = " Add Schedule",
                            color = ElectricIndigo,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            val hasSameTimeConflict = draftRules.any {
                it.enabled && it.startHour == it.endHour && it.startMinute == it.endMinute
            }
            if (hasSameTimeConflict) {
                Text(
                    text = "Fix matching Start and End times on enabled schedules before saving.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CrimsonAlert
                )
            }
            Button(
                enabled = !hasSameTimeConflict,
                onClick = {
                    onSaveSchedules(draftRules, draftPrayerReminders)
                    if (shouldPersistExamModeChange(
                            draftEnabled = draftExamEnabled,
                            draftDateMs = draftExamDateMs,
                            savedEnabled = examModeEnabled,
                            savedDateMs = examDateMs
                        )
                    ) {
                        onSaveExamMode?.invoke(draftExamEnabled, draftExamDateMs)
                    }
                    onDismiss()
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo, contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Save Schedules", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showAddSchedulePicker) {
        AlertDialog(
            onDismissRequest = { showAddSchedulePicker = false },
            containerColor = SlateCard,
            title = { Text("New Schedule Type", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightSlate,
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showAddSchedulePicker = false
                                val n = draftRules.count { it.type == ScheduleType.BEDTIME_LOCK } + 1
                                draftRules = draftRules + ScheduleRule(
                                    id = "bedtime_${System.currentTimeMillis()}",
                                    label = "Bedtime Lock $n",
                                    type = ScheduleType.BEDTIME_LOCK,
                                    startHour = 22,
                                    startMinute = 0,
                                    endHour = 6,
                                    endMinute = 0,
                                    enabled = true
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = ElectricIndigo)
                            Column {
                                Text("Bedtime Lock", fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("Locks the phone on schedule", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MidnightSlate,
                        border = BorderStroke(1.dp, SlateBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                showAddSchedulePicker = false
                                val n = draftRules.count { it.type == ScheduleType.STUDY_MODE } + 1
                                draftRules = draftRules + ScheduleRule(
                                    id = "study_${System.currentTimeMillis()}",
                                    label = "Focus Time $n",
                                    type = ScheduleType.STUDY_MODE,
                                    startHour = 9,
                                    startMinute = 0,
                                    endHour = 12,
                                    endMinute = 0,
                                    enabled = true
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, tint = AmberWarn)
                            Column {
                                Text("Focus Time", fontWeight = FontWeight.Bold, color = TextPrimary)
                                Text("Pauses distracting apps automatically", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddSchedulePicker = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    val targetRule = draftRules.getOrNull(editingIndex)
    if (editingIndex >= 0 && targetRule == null) {
        editingIndex = -1
    }
    if (targetRule != null) {
        val idx = editingIndex
        val isStart = editingIsStart
        val pickerState = rememberTimePickerState(
            initialHour = if (isStart) targetRule.startHour else targetRule.endHour,
            initialMinute = if (isStart) targetRule.startMinute else targetRule.endMinute,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { editingIndex = -1 },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .widthIn(max = 380.dp),
            containerColor = SlateCard,
            title = {
                Text(
                    text = "${targetRule.label} • ${if (isStart) "Start Time" else "End Time"}",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Box(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    TimePicker(state = pickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        draftRules = draftRules.toMutableList().apply {
                            if (idx in indices) {
                                this[idx] = if (isStart) {
                                    targetRule.copy(
                                        startHour = pickerState.hour,
                                        startMinute = pickerState.minute
                                    )
                                } else {
                                    targetRule.copy(
                                        endHour = pickerState.hour,
                                        endMinute = pickerState.minute
                                    )
                                }
                            }
                        }
                        editingIndex = -1
                    }
                ) {
                    Text("Set", color = ElectricIndigo, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingIndex = -1 }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }
}

internal fun shouldPersistExamModeChange(
    draftEnabled: Boolean,
    draftDateMs: Long,
    savedEnabled: Boolean,
    savedDateMs: Long
): Boolean = draftEnabled != savedEnabled || (draftEnabled && draftDateMs != savedDateMs)
