package com.example.app.service.monitor

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.app.GuardianApplication
import com.example.app.domain.model.PinHasher
import com.example.app.ui.components.PinEntryPanel
import com.example.app.ui.components.lockBackdrop
import com.example.app.ui.components.protectionAppInfoIntent
import com.example.app.ui.parent.BiometricAuthHelper
import com.example.app.ui.theme.ShieldGuardTheme
import kotlinx.coroutines.delay

class TamperPinActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val actionLabel = intent?.getStringExtra(EXTRA_ACTION_LABEL)
            ?.takeIf { it.isNotBlank() }
            ?: "ShieldGuard protection settings"
        val container = (application as GuardianApplication).container
        val prefs = container.preferences

        val pinLabel = if (prefs.isPersonalUse()) "Personal PIN" else "Parent PIN"

        setContent {
            ShieldGuardTheme {
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var isUnlocked by remember { mutableStateOf(false) }

                fun unlock() {
                    prefs.grantTamperBypass(TAMPER_UNLOCK_DURATION_MS)
                    wrongAttempts = 0
                    isUnlocked = true
                    errorMessage = null
                    Toast.makeText(
                        this@TamperPinActivity,
                        "Verified. Unlocked for 3 minutes",
                        Toast.LENGTH_LONG
                    ).show()
                }

                BackHandler {
                    navigateHomeAndFinish()
                }

                LaunchedEffect(lockedUntilElapsedMs) {
                    while (lockedUntilElapsedMs > SystemClock.elapsedRealtime()) {
                        val secs = ((lockedUntilElapsedMs - SystemClock.elapsedRealtime() + 999L) / 1000L)
                            .coerceAtLeast(1L)
                        errorMessage = "Too many wrong attempts. Wait ${secs}s"
                        delay(500L)
                    }
                    if (lockedUntilElapsedMs > 0L) {
                        lockedUntilElapsedMs = 0L
                        errorMessage = null
                    }
                }

                LaunchedEffect(isUnlocked) {
                    if (isUnlocked) {
                        delay(380L)
                        finish()
                        continueUninstall(applicationContext, actionLabel)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .lockBackdrop()
                        .safeDrawingPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 380.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        PinEntryPanel(
                            title = "$pinLabel Required",
                            subtitle = "Unlocks $actionLabel for 3 minutes.",
                            errorMessage = errorMessage,
                            enabled = !isUnlocked && lockedUntilElapsedMs <= SystemClock.elapsedRealtime(),
                            requireManualSubmit = true,
                            isUnlocked = isUnlocked,
                            submitButtonText = "Slide to Unlock",
                            onFingerprint = if (prefs.isPersonalUse()) ({
                                BiometricAuthHelper.promptFingerprint(
                                    context = this@TamperPinActivity,
                                    onSuccess = ::unlock,
                                    onError = { message ->
                                        if (message != null) {
                                            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            }) else null,
                            secondaryActionText = "Cancel & Return Home",
                            onSecondaryAction = { navigateHomeAndFinish() },
                            onPinInputChanged = {
                                if (lockedUntilElapsedMs <= SystemClock.elapsedRealtime()) {
                                    errorMessage = null
                                }
                            },
                            onPinComplete = { enteredPin ->
                                val nowElapsed = SystemClock.elapsedRealtime()
                                if (lockedUntilElapsedMs > nowElapsed) {
                                    val secs = ((lockedUntilElapsedMs - nowElapsed + 999L) / 1000L)
                                        .coerceAtLeast(1L)
                                    errorMessage = "Too many wrong attempts. Wait ${secs}s"
                                    return@PinEntryPanel
                                }

                                val (parentId, pinHash) = prefs.resolveEffectiveParentAuthPair()
                                val valid = parentId.isNotBlank() &&
                                    pinHash.isNotBlank() &&
                                    PinHasher.verifyPin(enteredPin, parentId, pinHash)

                                if (valid) {
                                    unlock()
                                } else {
                                    wrongAttempts++
                                    if (wrongAttempts >= 3) {
                                        lockedUntilElapsedMs = nowElapsed + 30_000L
                                        errorMessage = "Too many wrong attempts. Wait 30s"
                                    } else {
                                        errorMessage = "Incorrect $pinLabel"
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    private fun navigateHomeAndFinish() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(homeIntent) }
        finish()
    }

    companion object {
        private const val EXTRA_ACTION_LABEL = "extra_action_label"
        private const val TAMPER_UNLOCK_DURATION_MS = 3 * 60_000L

        // Kept outside the page: leaving it and coming back must not give new tries.
        private var wrongAttempts by mutableIntStateOf(0)
        private var lockedUntilElapsedMs by mutableLongStateOf(0L)

        /**
         * The guard leaves the Settings screen before it asks for the PIN, so after a correct PIN
         * for an uninstall it goes back to ShieldGuard's App info, where Uninstall now works.
         */
        fun continueUninstall(context: Context, actionLabel: String) {
            if (!actionLabel.startsWith("app uninstall")) return
            (context.applicationContext as? com.example.app.GuardianApplication)?.container?.let { container ->
                val prefs = container.preferences
                when {
                    prefs.getRole() == com.example.app.domain.model.AppRole.CHILD && prefs.isChildPaired() ->
                        container.presenceManager.markRemovalStarted(prefs.getOrCreateChildDeviceId())
                    prefs.getRole() == com.example.app.domain.model.AppRole.PARENT && prefs.getParentId().isNotBlank() ->
                        container.presenceManager.markParentRemovalStarted(prefs.getParentId())
                }
            }
            runCatching {
                context.startActivity(protectionAppInfoIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }

        fun launch(context: Context, actionLabel: String) {
            val intent = Intent(context, TamperPinActivity::class.java).apply {
                putExtra(EXTRA_ACTION_LABEL, actionLabel)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION
                )
            }
            runCatching { context.startActivity(intent) }
        }
    }
}
