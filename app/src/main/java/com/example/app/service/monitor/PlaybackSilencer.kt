package com.example.app.service.monitor

import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent

/**
 * Keeps other apps silent for as long as a lock popup is on screen. A single pause command is not
 * enough: video apps start again when they return to the front, continue in a floating window, or
 * take the audio focus back a moment later. All calls happen on the main thread.
 */
internal class PlaybackSilencer(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = appContext.getSharedPreferences("playback_silencer", Context.MODE_PRIVATE)

    /** Sends the blocked app out of the way when it is open or floating behind the popup. */
    var evictBehindPopup: ((mode: LockOverlayMode, targetKey: String, stillPlaying: Boolean) -> Unit)? = null

    private var active: Pair<LockOverlayMode, String>? = null
    private var checks = 0
    private var failedChecks = 0
    private var focusRequest: Any? = null

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0 && active != null) {
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, 120L)
        }
    }

    private val tick = Runnable { check() }

    init {
        // The process may have been killed while the sound was muted.
        if (prefs.getBoolean(KEY_MUTED, false)) unmute()
    }

    fun start(mode: LockOverlayMode, targetKey: String) {
        if (!silences(mode)) {
            stop()
            return
        }
        active = mode to targetKey
        checks = 0
        failedChecks = 0
        pauseAll()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, nextDelayMs(checks, failedChecks))
    }

    fun stop() {
        active = null
        handler.removeCallbacks(tick)
        abandonFocus()
        unmute()
    }

    private fun check() {
        val (mode, targetKey) = active ?: return
        checks++
        val playing = isPlaying()
        if (playing) pauseAll()
        evictBehindPopup?.invoke(mode, targetKey, playing)
        if (playing) {
            failedChecks++
            if (failedChecks >= MUTE_AFTER_FAILED_CHECKS) mute()
        } else {
            failedChecks = 0
        }
        handler.postDelayed(tick, nextDelayMs(checks, failedChecks))
    }

    private fun isPlaying(): Boolean =
        audioManager?.isMusicActive == true || playingControllers().isNotEmpty()

    /** Empty when notification access is off; the audio state is used then. */
    private fun playingControllers(): List<MediaController> = runCatching {
        val manager = appContext.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        manager?.getActiveSessions(ComponentName(appContext, ShieldNotificationHiderService::class.java))
            .orEmpty()
            .filter {
                val state = it.playbackState?.state
                it.packageName != appContext.packageName &&
                    (state == PlaybackState.STATE_PLAYING || state == PlaybackState.STATE_BUFFERING)
            }
    }.getOrDefault(emptyList())

    private fun pauseAll() {
        val am = audioManager ?: return
        playingControllers().forEach { runCatching { it.transportControls.pause() } }
        val now = SystemClock.uptimeMillis()
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
        }
        holdFocus(am)
    }

    private fun holdFocus(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = focusRequest as? AudioFocusRequest
                ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(focusListener, handler)
                    .build()
                    .also { focusRequest = it }
            runCatching { am.requestAudioFocus(request) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        }
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (focusRequest as? AudioFocusRequest)?.let { runCatching { am.abandonAudioFocusRequest(it) } }
            focusRequest = null
        } else {
            @Suppress("DEPRECATION")
            runCatching { am.abandonAudioFocus(focusListener) }
        }
    }

    /** Last resort for an app that ignores every pause request. Undone when the popup closes. */
    private fun mute() {
        val am = audioManager ?: return
        if (prefs.getBoolean(KEY_MUTED, false) || am.isStreamMute(AudioManager.STREAM_MUSIC)) return
        prefs.edit().putBoolean(KEY_MUTED, true).apply()
        runCatching { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0) }
    }

    private fun unmute() {
        if (!prefs.getBoolean(KEY_MUTED, false)) return
        runCatching { audioManager?.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0) }
        prefs.edit().putBoolean(KEY_MUTED, false).apply()
    }

    companion object {
        private const val KEY_MUTED = "muted_by_popup"
        private const val MUTE_AFTER_FAILED_CHECKS = 3

        /** The study popup keeps YouTube open and has its own pause logic; a PIN prompt blocks no video. */
        fun silences(mode: LockOverlayMode): Boolean =
            mode != LockOverlayMode.STUDY_CONTENT_PAUSED && mode != LockOverlayMode.TAMPER_PIN_PROMPT

        /** Apps usually start again within the first seconds, so those are watched more closely. */
        fun nextDelayMs(checks: Int, failedChecks: Int): Long =
            if (checks < 10 || failedChecks > 0) 350L else 1_000L
    }
}
