package com.example.app.service.monitor

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Looper
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.HideAppMode
import java.util.concurrent.Executors

/**
 * Controls launcher icon visibility and stealth disguise on the child phone.
 *
 * On Android 10+ (API 29+), non-Device-Owner apps that disable every MAIN/LAUNCHER component
 * trigger the OS synthetic AppDetailsActivity icon, keeping the original app name/logo visible.
 * Switching to `.StealthCalculatorAlias` keeps one valid launcher entry active so Android 10–16
 * completely removes the ShieldGuard icon & name from both the home screen and app drawer.
 */
object AppIconManager {

    private const val LAUNCHER_ALIAS_CLASS = "com.example.app.MainLauncherAlias"
    private const val STEALTH_ALIAS_CLASS = "com.example.app.StealthCalculatorAlias"
    private val iconExecutor = Executors.newSingleThreadExecutor()

    fun shouldHideLauncherIcon(
        hideAppIcon: Boolean,
        role: AppRole,
        isChildPaired: Boolean
    ): Boolean = hideAppIcon && role == AppRole.CHILD && isChildPaired

    fun resolveEffectiveMode(
        hideAppMode: HideAppMode,
        hideAppIcon: Boolean,
        role: AppRole,
        isChildPaired: Boolean
    ): HideAppMode {
        if (!shouldHideLauncherIcon(hideAppIcon, role, isChildPaired)) {
            return HideAppMode.VISIBLE
        }
        return if (hideAppMode == HideAppMode.VISIBLE) {
            HideAppMode.STEALTH_CALCULATOR
        } else {
            hideAppMode
        }
    }

    fun syncLauncherVisibility(
        context: Context,
        hideAppIcon: Boolean,
        role: AppRole,
        isChildPaired: Boolean
    ) {
        val defaultHiddenMode = if (hideAppIcon) HideAppMode.STEALTH_CALCULATOR else HideAppMode.VISIBLE
        syncLauncherVisibility(
            context = context,
            hideAppMode = defaultHiddenMode,
            hideAppIcon = hideAppIcon,
            role = role,
            isChildPaired = isChildPaired
        )
    }

    fun syncLauncherVisibility(
        context: Context,
        hideAppMode: HideAppMode,
        hideAppIcon: Boolean,
        role: AppRole,
        isChildPaired: Boolean
    ) {
        val appContext = context.applicationContext
        val effectiveMode = resolveEffectiveMode(hideAppMode, hideAppIcon, role, isChildPaired)
        val applyTask = Runnable { applyModeInternal(appContext, effectiveMode) }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            iconExecutor.execute(applyTask)
        } else {
            applyTask.run()
        }
    }

    fun ensureLauncherVisible(context: Context) {
        val appContext = context.applicationContext
        val applyTask = Runnable { applyModeInternal(appContext, HideAppMode.VISIBLE) }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            iconExecutor.execute(applyTask)
        } else {
            applyTask.run()
        }
    }

    fun isLaunchedFromStealthAlias(intent: Intent?): Boolean {
        return intent?.component?.className == STEALTH_ALIAS_CLASS
    }

    fun syncTaskVisibility(activity: Activity, hideMode: HideAppMode) {
        val exclude = hideMode != HideAppMode.VISIBLE
        val am = activity.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        runCatching {
            am?.appTasks?.forEach { task ->
                task.setExcludeFromRecents(exclude)
            }
        }
        runCatching {
            val label = when (hideMode) {
                HideAppMode.STEALTH_CALCULATOR -> "Calculator"
                HideAppMode.HIDDEN_NO_ICON -> "System Utility"
                HideAppMode.VISIBLE -> "ShieldGuard"
            }
            @Suppress("DEPRECATION")
            activity.setTaskDescription(ActivityManager.TaskDescription(label))
        }
    }

    fun isLauncherIconHidden(context: Context): Boolean {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val mainAlias = ComponentName(appContext, LAUNCHER_ALIAS_CLASS)
        return runCatching {
            pm.getComponentEnabledSetting(mainAlias) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }.getOrDefault(false)
    }

    private fun applyModeInternal(appContext: Context, mode: HideAppMode) {
        val pm = appContext.packageManager
        val mainAlias = ComponentName(appContext, LAUNCHER_ALIAS_CLASS)
        val stealthAlias = ComponentName(appContext, STEALTH_ALIAS_CLASS)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            PackageManager.DONT_KILL_APP or PackageManager.SYNCHRONOUS
        } else {
            PackageManager.DONT_KILL_APP
        }

        when (mode) {
            HideAppMode.VISIBLE -> {
                // Enable original alias before disabling stealth so at least one launcher remains active.
                setComponentStateIfNeeded(pm, mainAlias, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags)
                setComponentStateIfNeeded(pm, stealthAlias, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags)
            }

            HideAppMode.STEALTH_CALCULATOR -> {
                // Enable Calculator alias first so Android 10+ never injects synthetic ShieldGuard AppDetails icon.
                setComponentStateIfNeeded(pm, stealthAlias, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, flags)
                setComponentStateIfNeeded(pm, mainAlias, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags)
            }

            HideAppMode.HIDDEN_NO_ICON -> {
                setComponentStateIfNeeded(pm, stealthAlias, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags)
                setComponentStateIfNeeded(pm, mainAlias, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, flags)
            }
        }
    }

    private fun setComponentStateIfNeeded(
        pm: PackageManager,
        component: ComponentName,
        desiredState: Int,
        flags: Int
    ) {
        val currentState = runCatching { pm.getComponentEnabledSetting(component) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        if (currentState == desiredState) return

        runCatching {
            pm.setComponentEnabledSetting(component, desiredState, flags)
        }.onFailure {
            runCatching {
                pm.setComponentEnabledSetting(component, desiredState, PackageManager.DONT_KILL_APP)
            }
        }
    }
}
