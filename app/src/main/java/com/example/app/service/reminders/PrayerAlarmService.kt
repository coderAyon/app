package com.example.app.service.reminders

import com.example.app.domain.model.PrayerReminderSettings
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import com.example.app.domain.model.Prayer
import com.example.app.domain.model.PrayerTime

class PrayerAlarmService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private var activeReminder: PrayerTime? = null
        set(value) {
            field = value
            ringingPrayer.value = value
        }
    private var settings = PrayerReminderSettings()
    private var repeatsDone = 0
    private var focusRequest: Any? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            activeReminder?.let { finishReminder(it, silent = true) } ?: run {
                PrayerReminderAlarm.releaseWakeLock()
                stopSelf()
            }
        }
    }
    private var player: MediaPlayer? = null

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION") // STREAM_ALARM also supports devices running Android 7.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val flag = intent?.getIntExtra(PrayerReminderAlarm.PRAYER_FLAG, 0)
        val prayer = Prayer.entries.firstOrNull { it.flag == flag }
        val at = intent?.getLongExtra(PrayerReminderAlarm.PRAYER_AT, 0L) ?: 0L
        val now = System.currentTimeMillis()
        val repeats = intent?.getIntExtra(PrayerReminderAlarm.REPEAT, 0) ?: 0
        if (prayer == null || (repeats == 0 && now - at > 120_000L)) {
            val fallback = androidx.core.app.NotificationCompat.Builder(this, PrayerReminderAlarm.CHANNEL_ID)
                .setSmallIcon(applicationInfo.icon)
                .setContentTitle("Prayer reminder")
                .setSilent(true)
                .build()
            try {
                startAlarmForeground(fallback)
                androidx.core.app.ServiceCompat.stopForeground(
                    this,
                    androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE
                )
            } catch (_: RuntimeException) {
            }
            PrayerReminderAlarm.releaseWakeLock()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val reminder = PrayerTime(prayer, at)
        repeatsDone = repeats
        settings = PrayerReminderSettings.decode(intent?.getStringExtra(PrayerReminderAlarm.CONFIG).orEmpty())
        val ringMs = settings.ringSeconds * 1_000L
        PrayerReminderAlarm.dismiss(this)
        val notification = PrayerReminderAlarm.notification(this, reminder, ringing = true, silent = true)
        try {
            startAlarmForeground(notification)
        } catch (_: RuntimeException) {
            finishReminder(reminder, silent = false)
            return START_NOT_STICKY
        }
        PrayerReminderAlarm.acquireWakeLock(this, ringMs + 15_000L)
        activeReminder = reminder
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        requestAlarmFocus()
        handler.postDelayed({ finishReminder(reminder, silent = true) }, ringMs)
        PrayerAlarmActivity.showOverOtherApps(this)
        play(reminder, RingtoneManager.TYPE_ALARM)
        return START_NOT_STICKY
    }

    private fun startAlarmForeground(notification: android.app.Notification) {
        val serviceType = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        androidx.core.app.ServiceCompat.startForeground(
            this,
            PrayerReminderAlarm.RINGING_ID,
            notification,
            serviceType
        )
    }

    private fun requestAlarmFocus() {
        val manager = audioManager ?: return
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val request = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = request
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_ALARM,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
            )
        }
    }

    private fun play(reminder: PrayerTime, soundType: Int) {
        val next = MediaPlayer()
        player = next
        fun onFailure() {
            if (player !== next) return
            next.release()
            player = null
            if (soundType == RingtoneManager.TYPE_ALARM) {
                play(reminder, RingtoneManager.TYPE_RINGTONE)
            } else {
                finishReminder(reminder, silent = false)
            }
        }
        try {
            next.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
            next.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            val soundUri = RingtoneManager.getDefaultUri(soundType)
            if (soundUri == null) {
                onFailure()
                return
            }
            next.setDataSource(this, soundUri)
            next.isLooping = true
            next.setOnErrorListener { _, _, _ ->
                onFailure()
                true
            }
            next.setOnPreparedListener {
                if (player === it) runCatching { it.start() }.onFailure { onFailure() }
            }
            next.prepareAsync()
        } catch (_: Exception) {
            onFailure()
        }
    }

    private fun abandonAlarmFocus() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            (focusRequest as? android.media.AudioFocusRequest)?.let {
                audioManager?.abandonAudioFocusRequest(it)
            }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            audioManager?.abandonAudioFocus(focusListener)
        }
    }

    private fun finishReminder(reminder: PrayerTime, silent: Boolean) {
        activeReminder = null
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        abandonAlarmFocus()
        PrayerReminderAlarm.releaseWakeLock()
        stopSelf()
        val ringsAgain = PrayerReminderAlarm.scheduleRepeat(this, reminder, settings, repeatsDone)
        PrayerReminderAlarm.notify(this, reminder, silent, ringsAgain)
    }

    override fun onDestroy() {
        activeReminder = null
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        abandonAlarmFocus()
        PrayerReminderAlarm.releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private val ringingPrayer = MutableStateFlow<PrayerTime?>(null)

        /** The prayer whose alarm is sounding now. The full screen closes when this becomes null. */
        val ringing: StateFlow<PrayerTime?> = ringingPrayer.asStateFlow()
    }
}
