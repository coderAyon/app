package com.example.app.di

import android.content.Context
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.GuardianDatabase
import com.example.app.data.remote.FirebasePresenceManager
import com.example.app.data.remote.FirebaseRepository
import com.example.app.data.remote.NetworkUsageCollector
import com.example.app.data.remote.ReelsRulesLoader
import com.example.app.data.remote.UsageStatsCollector
import com.example.app.service.monitor.ChildUnlinkManager
import com.example.app.service.monitor.OverlayLockManager
import com.example.app.service.monitor.PolicyEnforcementCoordinator

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val preferences: AppPreferences by lazy { AppPreferences(appContext) }
    val database: GuardianDatabase get() = GuardianDatabase.getInstance(appContext, preferences.isPersonalUse())

    val policyDao get() = database.policyDao()
    val dailyUsageDao get() = database.dailyUsageDao()
    val appNetworkUsageDao get() = database.appNetworkUsageDao()
    val pendingSyncEventDao by lazy { GuardianDatabase.getInstance(appContext).pendingSyncEventDao() }

    val usageStatsCollector: UsageStatsCollector by lazy { UsageStatsCollector(appContext) }
    val networkUsageCollector: NetworkUsageCollector by lazy {
        NetworkUsageCollector(appContext, usageStatsCollector)
    }

    val reelsRulesLoader: ReelsRulesLoader by lazy { ReelsRulesLoader() }

    val presenceManager: FirebasePresenceManager by lazy { FirebasePresenceManager(preferences) }

    val firebaseRepository: FirebaseRepository by lazy {
        FirebaseRepository(
            preferences = preferences,
            policyDao = GuardianDatabase.getInstance(appContext).policyDao(),
            dailyUsageDao = GuardianDatabase.getInstance(appContext).dailyUsageDao(),
            networkUsageDao = GuardianDatabase.getInstance(appContext).appNetworkUsageDao(),
            pendingSyncEventDao = pendingSyncEventDao,
            context = appContext
        )
    }

    val inviteController by lazy { com.example.app.ui.child.InviteController(preferences, firebaseRepository) }
    val relinkWatcher by lazy {
        com.example.app.service.monitor.RelinkWatcher(appContext, preferences, firebaseRepository, inviteController)
    }

    val overlayLockManager: OverlayLockManager by lazy {
        OverlayLockManager(appContext, preferences)
    }

    private val remoteCoordinator by lazy { createCoordinator(GuardianDatabase.getInstance(appContext)) }
    private val personalCoordinator by lazy { createCoordinator(GuardianDatabase.getInstance(appContext, personal = true)) }
    val policyEnforcementCoordinator get() = if (preferences.isPersonalUse()) personalCoordinator else remoteCoordinator

    private fun createCoordinator(db: GuardianDatabase): PolicyEnforcementCoordinator {
        return PolicyEnforcementCoordinator(
            context = appContext,
            preferences = preferences,
            policyDao = db.policyDao(),
            dailyUsageDao = db.dailyUsageDao(),
            usageStatsCollector = usageStatsCollector,
            firebaseRepository = firebaseRepository,
            overlayLockManager = overlayLockManager
        )
    }

    val childUnlinkManager: ChildUnlinkManager by lazy {
        val childDb = GuardianDatabase.getInstance(appContext, personal = false)
        ChildUnlinkManager(
            context = appContext,
            preferences = preferences,
            policyDao = childDb.policyDao(),
            dailyUsageDao = childDb.dailyUsageDao(),
            networkUsageDao = childDb.appNetworkUsageDao(),
            pendingSyncEventDao = childDb.pendingSyncEventDao(),
            firebaseRepository = firebaseRepository,
            presenceManager = presenceManager,
            overlayLockManager = overlayLockManager
        )
    }
}
