package com.example.app.ui.child

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.app.service.reminders.PrayerReminderAlarm
import com.example.app.ui.theme.SlateBorder
import com.example.app.ui.theme.SlateCard
import com.example.app.ui.theme.TextSecondary

@Composable
internal fun PrayerReminderSetup() {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    var notificationsOn by remember { mutableStateOf(manager?.areNotificationsEnabled() == true) }
    var alarmsOn by remember { mutableStateOf(PrayerReminderAlarm.canScheduleExact(context)) }
    var channelBlocked by remember { mutableStateOf(PrayerReminderAlarm.channelBlocked(manager)) }
    var muted by remember { mutableStateOf(audio?.getStreamVolume(AudioManager.STREAM_ALARM) == 0) }
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val requestNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsOn = granted
    }
    LifecycleResumeEffect(context) {
        notificationsOn = manager?.areNotificationsEnabled() == true
        alarmsOn = PrayerReminderAlarm.canScheduleExact(context)
        channelBlocked = PrayerReminderAlarm.channelBlocked(manager)
        muted = audio?.getStreamVolume(AudioManager.STREAM_ALARM) == 0
        onPauseOrDispose { }
    }

    if (notificationsOn && alarmsOn && !channelBlocked && !muted) return
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = SlateCard,
        border = BorderStroke(1.dp, SlateBorder)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Prayer Reminders", style = MaterialTheme.typography.titleSmall)
            Text(
                if (muted) "Alarm volume is muted on this phone." else "Allow these permissions to hear reminders on this phone.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!notificationsOn) {
                    TextButton(onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !askedForNotifications) {
                            askedForNotifications = true
                            requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                            } else {
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                            }
                            context.startActivity(intent)
                        }
                    }) { Text("Allow notifications") }
                } else if (channelBlocked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                .putExtra(Settings.EXTRA_CHANNEL_ID, PrayerReminderAlarm.CHANNEL_ID)
                        )
                    }) { Text("Enable prayer notifications") }
                }
                if (muted) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
                    }) { Text("Sound settings") }
                }
                if (!alarmsOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
                        )
                    }) { Text("Allow exact alarms") }
                }
            }
        }
    }
}
