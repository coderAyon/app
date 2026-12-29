package com.example.app

import android.app.Application
import com.example.app.data.local.AppPreferences
import com.example.app.di.AppContainer
import com.example.app.domain.model.AppRole
import com.example.app.domain.model.PrayerReminderSettings
import com.example.app.service.monitor.GuardianForegroundService
import com.example.app.service.reminders.PrayerReminderAlarm
import com.google.firebase.FirebaseApp
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class GuardianApplication : Application() {
    lateinit var container: AppContainer
        private set

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    override fun onCreate() {
        super.onCreate()
        runCatching {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
            FirebaseDatabase.getInstance().setPersistenceEnabled(false)
        }
        container = AppContainer(this)
        GuardianForegroundService.clearAllAppNotifications(this)

        val prefs: AppPreferences = container.preferences
        CoroutineScope(Dispatchers.Main).launch {
            combine(prefs.roleFlow, prefs.childPairedFlow, prefs.setupCompleteFlow, prefs.roleFlow.flatMapLatest { container.policyDao.observePolicy() }) {
                role, paired, setupComplete, policy ->
                if (policy != null && policy.protectionEnabled && ((role == AppRole.PERSONAL && policy.parentId == "personal") ||
                    (role == AppRole.CHILD && paired && setupComplete &&
                    policy.childDeviceId == prefs.getOrCreateChildDeviceId() && policy.parentId == prefs.getChildParentId()))
                ) {
                    PrayerReminderSettings.decode(policy.prayerRemindersConfig)
                } else {
                    null
                }
            }.distinctUntilChanged().collect { settings ->
                PrayerReminderAlarm.schedule(this@GuardianApplication, settings)
            }
        }
        container.relinkWatcher.start(CoroutineScope(Dispatchers.Main))
        if (prefs.isLocalProtectionDevice() && prefs.isChildSetupComplete()) {
            runCatching { GuardianForegroundService.start(this) }
        }
    }
}
