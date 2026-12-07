package com.example.app.service.monitor

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import com.example.app.domain.model.AppRole

/**
 * Manages visibility of ShieldGuard's launcher icon on the child device via `.MainLauncherAlias`,
 * keeping `.MainActivity` permanently enabled so notifications, overlays, and lock screens never break.
 */
object AppIconManager {

    private const val LAUNCHER_ALIAS_SUFFIX = ".MainLauncherAlias"

    fun shouldHideLauncherIcon(
        hideAppIcon: Boolean,
        role: AppRole,
        isChildPaired: Boolean
    ): Boolean = hideAppIcon && role == AppRole.CHILD && isChildPaired

    fun syncLauncherVisibility(
        context: Context,
        hideAppIcon: Boolean,
        role: AppRole,
        isChildPaired: Boolean
    ) {
        val hide = shouldHideLauncherIcon(hideAppIcon, role, isChildPaired)
        applyComponentState(context.applicationContext, hide)
    }

    fun ensureLauncherVisible(context: Context) {
        applyComponentState(context.applicationContext, hide = false)
    }

    fun isLauncherIconHidden(context: Context): Boolean {
        val appContext = context.applicationContext
        val pm = appContext.packageManager
        val alias = aliasComponent(appContext)
        return runCatching {
            pm.getComponentEnabledSetting(alias) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        }.getOrDefault(false)
    }

    private fun applyComponentState(appContext: Context, hide: Boolean) {
        val pm = appContext.packageManager
        val alias = aliasComponent(appContext)
        val desiredState = if (hide) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        val currentState = runCatching { pm.getComponentEnabledSetting(alias) }
            .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        if (currentState == desiredState) return

        runCatching {
            pm.setComponentEnabledSetting(
                alias,
                desiredState,
                PackageManager.DONT_KILL_APP
            )
        }
    }

    private fun aliasComponent(appContext: Context): ComponentName {
        return ComponentName(appContext, "${appContext.packageName}$LAUNCHER_ALIAS_SUFFIX")
    }
}
