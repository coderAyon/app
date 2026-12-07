package com.example.app.service.admin

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.example.app.data.local.AppPreferences

class GuardianDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Toast.makeText(context, "ShieldGuard Device Protection enabled", Toast.LENGTH_SHORT).show()
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val prefs = AppPreferences(context)
        if (prefs.isChildSetupComplete() && !prefs.isTamperBypassActive()) {
            return "ShieldGuard Device Protection is managed by a Parent PIN."
        }
        return "Disabling Device Admin will remove remote lock protection."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Toast.makeText(context, "ShieldGuard Device Admin disabled", Toast.LENGTH_SHORT).show()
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
