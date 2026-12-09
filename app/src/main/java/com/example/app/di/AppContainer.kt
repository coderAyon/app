package com.example.app.di

import android.content.Context
import com.example.app.data.local.AppPreferences
import com.example.app.data.local.GuardianDatabase
import com.example.app.data.remote.FirebasePresenceManager
import com.example.app.data.remote.FirebaseRepository
import com.example.app.data.remote.NetworkUsageCollector
import com.example.app.data.remote.UsageStatsCollector
import com.example.app.service.monitor.ChildUnlinkManager
import com.example.app.service.monitor.OverlayLockManager
import com.example.app.service.monitor.PolicyEnforcementCoordinator

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val preferences: AppPreferences by lazy { AppPreferences(appContext) }
    val database: GuardianDatabase by lazy { GuardianDatabase.getInstance(appContext) }

    val policyDao by lazy { database.policyDao() }
    val dailyUsageDao by lazy { database.dailyUsageDao() }
    val appNetworkUsageDao by lazy { database.appNetworkUsageDao() }
    val pendingSyncEventDao by lazy { database.pendingSyncEventDao() }

    val usageStatsCollector: UsageStatsCollector by lazy { UsageStatsCollector(appContext) }
    val networkUsageCollector: NetworkUsageCollector by lazy {
        NetworkUsageCollector(appContext, usageStatsCollector)
    }

    val presenceManager: FirebasePresenceManager by lazy { FirebasePresenceManager() }

    val firebaseRepository: FirebaseRepository by lazy {
        FirebaseRepository(
            preferences = preferences,
            policyDao = policyDao,
            dailyUsageDao = dailyUsageDao,
            networkUsageDao = appNetworkUsageDao,
            pendingSyncEventDao = pendingSyncEventDao,
            context = appContext
        )
    }

    val overlayLockManager: OverlayLockManager by lazy {
        OverlayLockManager(appContext, preferences)
    }

    val policyEnforcementCoordinator: PolicyEnforcementCoordinator by lazy {
        PolicyEnforcementCoordinator(
            context = appContext,
            preferences = preferences,
            policyDao = policyDao,
            dailyUsageDao = dailyUsageDao,
            usageStatsCollector = usageStatsCollector,
            firebaseRepository = firebaseRepository,
            overlayLockManager = overlayLockManager
        )
    }

    val childUnlinkManager: ChildUnlinkManager by lazy {
        ChildUnlinkManager(
            context = appContext,
            preferences = preferences,
            policyDao = policyDao,
            dailyUsageDao = dailyUsageDao,
            networkUsageDao = appNetworkUsageDao,
            pendingSyncEventDao = pendingSyncEventDao,
            firebaseRepository = firebaseRepository,
            presenceManager = presenceManager,
            overlayLockManager = overlayLockManager
        )
    }
}
