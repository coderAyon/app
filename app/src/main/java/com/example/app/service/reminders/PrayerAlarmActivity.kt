package com.example.app.service.reminders

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.app.ui.prayer.PrayerAlarmScreen
import com.example.app.ui.theme.ShieldGuardTheme

/** Full screen shown while [PrayerAlarmService] rings, like an incoming call. */
class PrayerAlarmActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        if (PrayerAlarmService.ringing.value == null) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        volumeControlStream = AudioManager.STREAM_ALARM

        setContent {
            val ringing by PrayerAlarmService.ringing.collectAsStateWithLifecycle()
            // Keeps the picture in place while the screen closes.
            var shown by remember { mutableStateOf(ringing) }
            LaunchedEffect(ringing) {
                if (ringing != null) shown = ringing else finishAndRemoveTask()
            }
            BackHandler(onBack = ::stopAlarm)
            shown?.let { prayer ->
                ShieldGuardTheme { PrayerAlarmScreen(prayer, onStop = ::stopAlarm) }
            }
        }
    }

    private fun stopAlarm() {
        sendBroadcast(Intent(this, PrayerReminderReceiver::class.java).setAction(PrayerReminderAlarm.ACTION_STOP))
        finishAndRemoveTask()
    }

    companion object {
        internal fun intent(context: Context): Intent = Intent(context, PrayerAlarmActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

        /**
         * On an unlocked phone Android turns a full-screen notification into a small banner. The
         * "display over other apps" permission lets the screen open anyway; without it the banner stays.
         */
        internal fun showOverOtherApps(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            runCatching { context.startActivity(intent(context)) }
        }
    }
}
