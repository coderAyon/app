package com.example.app

import android.app.Application
import com.example.app.data.local.AppPreferences
import com.example.app.di.AppContainer
import com.example.app.domain.model.AppRole
import com.example.app.service.monitor.GuardianForegroundService
import com.google.firebase.FirebaseApp
import com.google.firebase.database.FirebaseDatabase

class GuardianApplication : Application() {
    lateinit var container: AppContainer
        private set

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
        if (prefs.getRole() == AppRole.CHILD && prefs.isChildPaired() && prefs.isChildSetupComplete()) {
            runCatching { GuardianForegroundService.start(this) }
        }
    }
}
