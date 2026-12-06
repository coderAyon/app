package com.example.app.ui.parent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.app.domain.model.ChildDeviceDashboardState
import com.example.app.domain.model.SocialAppCatalog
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
import com.example.app.ui.theme.MidnightSlate
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.TextPrimary
import com.example.app.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun SocialControlTab(
    child: ChildDeviceDashboardState,
    onApplyReelsLimit: (Int) -> Unit,
    onToggleAppLock: (String, Boolean) -> Unit
) {
    val policy = child.policy
    var draftLimit by remember(policy.childDeviceId) {
        mutableIntStateOf(policy.reelsLimit.coerceIn(1, 500))
    }
    var numberText by remember(policy.childDeviceId) {
        mutableStateOf(policy.reelsLimit.coerceIn(1, 500).toString())
    }

    LaunchedEffect(policy.reelsLimit) {
        val synced = policy.reelsLimit.coerceIn(1, 500)
        draftLimit = synced
        numberText = synced.toString()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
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
                        text = "Auto-locks Reels, Shorts & TikTok on exact limit (1–500)",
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

            val progress = (child.dailyReelsCount.toFloat() / policy.reelsLimit.coerceAtLeast(1))
                .coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                color = if (progress >= 1f) CrimsonAlert else if (progress >= 0.75f) AmberWarn else EmeraldSafe,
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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

        Text(
            text = "Detected Social Media Apps",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp)
        )

        SocialAppCatalog.entriesList.forEach { app ->
            val usageMs = child.socialAppUsageMs[app.primaryPackage] ?: 0L
            val explicitlyLocked = app.primaryPackage in policy.blockedPackages
            val effectiveLocked = explicitlyLocked || policy.studyModeEnabled

            GuardianCard(
                borderColor = if (effectiveLocked) CrimsonAlert.copy(alpha = 0.6f) else SlateBorder
            ) {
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = app.displayName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (effectiveLocked) CrimsonBg.copy(alpha = 0.75f)
                                        else EmeraldBg.copy(alpha = 0.6f)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = if (policy.studyModeEnabled && !explicitlyLocked) "STUDY LOCK"
                                    else if (effectiveLocked) "LOCKED"
                                    else "ACTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (effectiveLocked) CrimsonAlert else EmeraldSafe
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Today: ${Formatters.formatDurationMs(usageMs)} • ${app.primaryPackage}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }

                    Switch(
                        checked = explicitlyLocked,
                        onCheckedChange = { lock -> onToggleAppLock(app.primaryPackage, lock) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = CrimsonAlert,
                            uncheckedBorderColor = SlateBorder
                        )
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}
