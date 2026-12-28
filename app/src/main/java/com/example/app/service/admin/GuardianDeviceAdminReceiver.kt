package com.example.app.service.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
import com.example.app.service.monitor.LockOverlayMode
import com.example.app.service.monitor.TamperPinActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GuardianDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Toast.makeText(context, "ShieldGuard Device Protection enabled", Toast.LENGTH_SHORT).show()
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val app = context.applicationContext as? GuardianApplication
        val prefs = app?.container?.preferences ?: AppPreferences(context)
        if (prefs.isTamperGuardSetupActive() && !prefs.isTamperBypassActive()) {
            triggerDeviceAdminPinLock(
                context = context,
                actionLabel = "app uninstall & Device Admin"
            )
            val pinLabel = if (prefs.isPersonalUse()) "Personal PIN" else "Parent PIN"
            return "Enter your ShieldGuard $pinLabel before disabling uninstall protection."
        }
        return "Disabling Device Admin will remove remote lock protection."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Toast.makeText(context, "ShieldGuard Device Admin disabled", Toast.LENGTH_SHORT).show()
        val app = context.applicationContext as? GuardianApplication ?: return
        val prefs = app.container.preferences
        if (prefs.isTamperGuardSetupActive() && !prefs.isTamperBypassActive()) {
            triggerDeviceAdminPinLock(
                context = context,
                actionLabel = "app uninstall & Device Admin"
            )
        }
        if (prefs.getRole() == AppRole.CHILD && prefs.isChildPaired() && !prefs.isTamperBypassActive()) {
            val childId = prefs.getOrCreateChildDeviceId()
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    app.container.firebaseRepository.pushSecurityAlert(
                        childDeviceId = childId,
                        alert = SecurityAlert(
                            type = SecurityAlertType.TAMPER_ATTEMPT,
                            title = "Device Admin Disabled",
                            detail = "ShieldGuard Device Admin was deactivated on child device without active bypass.",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    private fun triggerDeviceAdminPinLock(context: Context, actionLabel: String) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (nowElapsed - lastPinLockLaunchElapsedMs < 700L) return
        lastPinLockLaunchElapsedMs = nowElapsed

        val app = context.applicationContext as? GuardianApplication ?: return
        val appContext = app.applicationContext
        val prefs = app.container.preferences
        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            if (prefs.isTamperBypassActive()) return@post
            val goHome: () -> Unit = {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                runCatching { appContext.startActivity(homeIntent) }
            }
            goHome()

            val overlayMgr = app.container.policyEnforcementCoordinator.overlayLockManager
            val hasOverlay = Settings.canDrawOverlays(appContext)
            if (hasOverlay) {
                val pinLabel = if (prefs.isPersonalUse()) "Personal PIN" else "Parent PIN"
                overlayMgr.showTamperPinPrompt(
                    actionLabel = actionLabel,
                    pinLabel = pinLabel,
                    onReturnHome = goHome,
                    onPinVerified = {
                        prefs.grantTamperBypass(TAMPER_UNLOCK_DURATION_MS)
                        Toast.makeText(
                            appContext,
                            "$pinLabel verified — unlocked for 3 minutes",
                            Toast.LENGTH_LONG
                        ).show()
                        TamperPinActivity.continueUninstall(appContext, actionLabel)
                    }
                )
            }

            mainHandler.postDelayed({
                if (prefs.isTamperBypassActive()) return@postDelayed
                val forceActivityOnAndroid12Plus =
                    android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                val overlayVisible = hasOverlay &&
                    !forceActivityOnAndroid12Plus &&
                    overlayMgr.currentMode() == LockOverlayMode.TAMPER_PIN_PROMPT &&
                    overlayMgr.isOverlayAttached()
                if (!overlayVisible) {
                    overlayMgr.hideOverlay()
                    TamperPinActivity.launch(appContext, actionLabel)
                }
            }, if (hasOverlay) 140L else 40L)
        }
    }

    companion object {
        private const val TAMPER_UNLOCK_DURATION_MS = 3 * 60_000L

        @Volatile
        private var lastPinLockLaunchElapsedMs: Long = 0L
    }
}

object DeviceAdminHelper {
    const val PERSONAL_ACTIVATION_EXPLANATION =
        "Allows you to use phone lock and gives ShieldGuard Android's Device Admin uninstall protection."

    fun componentName(context: Context): ComponentName {
        return ComponentName(context.applicationContext, GuardianDeviceAdminReceiver::class.java)
    }

    fun isAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        return dpm.isAdminActive(componentName(context))
    }

    fun lockNow(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        if (!dpm.isAdminActive(componentName(context))) return false
        return runCatching {
            dpm.lockNow()
            true
        }.getOrDefault(false)
    }

    fun createActivationIntent(context: Context, personalUse: Boolean = false): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName(context))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                if (personalUse) {
                    PERSONAL_ACTIVATION_EXPLANATION
                } else {
                    "Required so your Parent can remotely lock this device and enforce daily wellbeing limits."
                }
            )
        }
    }

    fun removeActiveAdminIfEnabled(context: Context) {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return
        val component = componentName(context)
        if (dpm.isAdminActive(component)) {
            runCatching { dpm.removeActiveAdmin(component) }
        }
    }
}
