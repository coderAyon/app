package com.example.app.service.monitor

import android.content.Context
import android.content.Intent
import com.example.app.MainActivity
import com.example.app.data.local.AppPreferences
import com.example.app.data.remote.FirebaseRepository
import com.example.app.domain.model.AppRole
import com.example.app.ui.child.InviteController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/**
 * After an unlink the app stays on the phone with its permissions. When the parent taps Relink, this
 * brings the question to the child's screen, even while another app is open: the accessibility service
 * keeps the process alive, and the overlay permission allows opening the page.
 */
class RelinkWatcher(
    private val context: Context,
    private val preferences: AppPreferences,
    private val firebaseRepository: FirebaseRepository,
    private val invites: InviteController
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(preferences.roleFlow, preferences.childPairedFlow) { role, paired ->
                val free = role == AppRole.UNASSIGNED || (role == AppRole.CHILD && !paired)
                if (free) preferences.getLastLinkedDeviceId() else ""
            }.distinctUntilChanged().flatMapLatest { deviceId ->
                if (deviceId.isBlank()) emptyFlow() else firebaseRepository.observeRelinkInvite(deviceId)
            }.collect { url ->
                if (invites.wasPutAside(url) || invites.asking?.url == url) return@collect
                invites.ask(InviteController.Invite(url, relink = true))
                if (!invites.appVisible) openApp()
            }
        }
    }

    private fun openApp() {
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        }
    }
}
