package com.example.app.service.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.app.GuardianApplication
import com.example.app.data.local.AppPreferences
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.SecurityAlert
import com.example.app.domain.model.SecurityAlertType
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
        val prefs = (context.applicationContext as? GuardianApplication)?.container?.preferences
            ?: AppPreferences(context)
        if (prefs.isTamperGuardSetupActive() && !prefs.isTamperBypassActive()) {
            return "ShieldGuard Uninstall & Data Protection is managed by a Parent PIN."
        }
        return "Disabling Device Admin will remove remote lock protection."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Toast.makeText(context, "ShieldGuard Device Admin disabled", Toast.LENGTH_SHORT).show()
        val app = context.applicationContext as? GuardianApplication ?: return
        val prefs = app.container.preferences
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
}

object DeviceAdminHelper {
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

    fun createActivationIntent(context: Context): Intent {
        return Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, componentName(context))
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                "Required so your Parent can remotely lock this device and enforce daily wellbeing limits."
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
