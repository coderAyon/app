package com.example.app.ui.parent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ScheduleEvaluator
import com.example.app.domain.model.ScheduleRule
import com.example.app.domain.model.ScheduleType
import com.example.app.ui.theme.CrimsonAlert
import com.example.app.ui.theme.ElectricIndigo
import com.example.app.ui.theme.IndigoSoft
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchedulesSheet(
    schedules: List<ScheduleRule>,
    onSaveSchedules: (List<ScheduleRule>) -> Unit,
    onDismiss: () -> Unit
) {
    var draftRules by remember(schedules) { mutableStateOf(schedules) }
    var editingIndex by rememberSaveable { mutableIntStateOf(-1) }
    var editingIsStart by rememberSaveable { mutableStateOf(true) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = SlateCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(
                    text = "Offline Smart Schedules",
                    style = MaterialTheme.typography.headlineMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Enforced automatically on the child device even without internet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }

            draftRules.forEachIndexed { index, rule ->
                val isBedtime = rule.type == ScheduleType.BEDTIME_LOCK
                val accent = if (isBedtime) CrimsonAlert else ElectricIndigo
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MidnightSlate,
                    border = BorderStroke(
                        1.dp,
                        if (rule.enabled) accent.copy(alpha = 0.6f) else SlateBorder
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
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isBedtime) Icons.Rounded.Bedtime else Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = if (isBedtime) Color(0xFFFCA5A5) else IndigoSoft
                                )
                                Column {
                                    Text(
                                        text = rule.label,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (isBedtime) "Locks full phone" else "Blocks all social apps",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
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
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = accent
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
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("From: ${ScheduleEvaluator.formatClock(rule.startHour, rule.startMinute)}")
                            }
                            OutlinedButton(
                                onClick = {
                                    editingIndex = index
                                    editingIsStart = false
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("To: ${ScheduleEvaluator.formatClock(rule.endHour, rule.endMinute)}")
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

            Button(
                onClick = {
                    val sanitized = draftRules.map { rule ->
                        if (rule.startHour == rule.endHour && rule.startMinute == rule.endMinute) {
                            rule.copy(enabled = false)
                        } else {
                            rule
                        }
                    }
                    onSaveSchedules(sanitized)
                    onDismiss()
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text("Save Schedules", fontWeight = FontWeight.Bold)
            }
        }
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
            containerColor = SlateCard,
            title = {
                Text(
                    text = "${targetRule.label} • ${if (isStart) "Start Time" else "End Time"}",
                    color = TextPrimary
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
                    Text("Set", color = IndigoSoft, fontWeight = FontWeight.Bold)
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
