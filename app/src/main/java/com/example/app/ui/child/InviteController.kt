package com.example.app.ui.child

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.app.data.local.AppPreferences
import com.example.app.data.remote.FirebaseRepository
import com.example.app.domain.model.InvitePreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The one invite this phone is being asked about. It is checked as soon as it is known, so its question
 * can open together with the app. Call from the main thread.
 */
class InviteController(
    private val preferences: AppPreferences,
    private val firebaseRepository: FirebaseRepository
) {
    /** [relink]: a parent this phone was linked to before asks to link it again. */
    data class Invite(val url: String, val relink: Boolean = false, val quietIfInvalid: Boolean = false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var checking: Job? = null

    /** The invite whose question is open. */
    var asking by mutableStateOf<Invite?>(null)
        private set

    /** The invite put aside with "Not now", behind the bell icon. */
    var parked by mutableStateOf<Invite?>(null)
        private set
    var parkedUntilMs = 0L
        private set
    var preview by mutableStateOf<InvitePreview?>(null)
        private set
    var offline by mutableStateOf(false)
        private set

    /** True while the app is on the screen. */
    @Volatile
    var appVisible = false

    init {
        preferences.getParkedInvite()?.let { saved ->
            if (saved.untilMs > System.currentTimeMillis()) {
                parked = Invite(saved.url, saved.relink)
                parkedUntilMs = saved.untilMs
            } else {
                preferences.setParkedInvite(null)
            }
        }
    }

    fun wasPutAside(url: String): Boolean = url == preferences.getDeclinedInviteUrl()

    fun ask(invite: Invite) {
        if (asking?.url == invite.url) return
        asking = invite
        preview = null
        offline = false
        check(invite)
    }

    private fun check(invite: Invite) {
        checking?.cancel()
        checking = scope.launch {
            firebaseRepository.previewInvite(invite.url)
                .onSuccess {
                    if (asking?.url != invite.url) return@launch
                    if (it.problem != null && invite.quietIfInvalid) finish(invite.url) else preview = it
                }
                .onFailure { if (asking?.url == invite.url) offline = true }
        }
    }

    /** Joins with the invite that is open. Returns its link. */
    fun join(): String? {
        val url = asking?.url ?: return null
        clear()
        return url
    }

    /** "Not now": the invite stays behind the bell for [PARKED_MS]. An invite that is no good is dropped. */
    fun putAside() {
        val invite = asking ?: return
        if (preview?.problem != null) return finish(invite.url)
        preferences.setDeclinedInviteUrl(invite.url)
        parkedUntilMs = System.currentTimeMillis() + PARKED_MS
        parked = invite.copy(quietIfInvalid = false)
        preferences.setParkedInvite(AppPreferences.ParkedInvite(invite.url, invite.relink, parkedUntilMs))
        asking = null
        checking?.cancel()
    }

    fun openParked() {
        val invite = parked ?: return
        ask(invite)
    }

    fun clearParked() {
        parked = null
        parkedUntilMs = 0L
        preferences.setParkedInvite(null)
    }

    /** Hides the bell once its time is over, or when the invite was used or taken back meanwhile. */
    fun refreshParked() {
        val invite = parked ?: return
        if (System.currentTimeMillis() >= parkedUntilMs) return clearParked()
        scope.launch {
            val found = firebaseRepository.previewInvite(invite.url).getOrNull() ?: return@launch
            if (found.problem != null && parked?.url == invite.url) clearParked()
        }
    }

    private fun finish(url: String) {
        preferences.setDeclinedInviteUrl(url)
        clear()
    }

    private fun clear() {
        checking?.cancel()
        asking = null
        preview = null
        offline = false
        clearParked()
    }

    companion object {
        const val PARKED_MS = 30 * 60_000L
    }
}
