package com.example.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtectionPausedTelemetryTest {

    @Test
    fun telemetryGateBlocksCollectionWheneverProtectionIsPausedOrSetupIncomplete() {
        assertTrue(
            ChildTelemetryGate.shouldStreamTelemetry(
                role = AppRole.CHILD,
                isChildPaired = true,
                isChildSetupComplete = true,
                isProtectionEnabled = true,
                policyProtectionEnabled = true
            )
        )
        assertFalse(
            ChildTelemetryGate.shouldStreamTelemetry(
                role = AppRole.CHILD,
                isChildPaired = true,
                isChildSetupComplete = true,
                isProtectionEnabled = false,
                policyProtectionEnabled = true
            )
        )
        assertFalse(
            ChildTelemetryGate.shouldStreamTelemetry(
                role = AppRole.CHILD,
                isChildPaired = true,
                isChildSetupComplete = true,
                isProtectionEnabled = true,
                policyProtectionEnabled = false
            )
        )
        assertFalse(
            ChildTelemetryGate.shouldStreamTelemetry(
                role = AppRole.CHILD,
                isChildPaired = true,
                isChildSetupComplete = false,
                isProtectionEnabled = true,
                policyProtectionEnabled = true
            )
        )
        assertFalse(
            ChildTelemetryGate.shouldStreamTelemetry(
                role = AppRole.PARENT,
                isChildPaired = true,
                isChildSetupComplete = true,
                isProtectionEnabled = true,
                policyProtectionEnabled = true
            )
        )
        assertFalse(
            ChildTelemetryGate.shouldStreamTelemetry(
                role = AppRole.CHILD,
                isChildPaired = false,
                isChildSetupComplete = true,
                isProtectionEnabled = true,
                policyProtectionEnabled = true
            )
        )
    }

    @Test
    fun presenceSanitizationHidesLiveBatteryAndAppWhenPausedOrPendingSetup() {
        val rawPresence = ChildPresence(
            online = true,
            lastSeen = 123_456L,
            batteryLevel = 87,
            isCharging = true,
            activeAppPackage = "com.google.android.youtube",
            activeAppName = "YouTube"
        )

        val pausedPolicy = ChildDevicePolicy(
            childDeviceId = "SG-1",
            parentId = "P-1",
            childSetupComplete = true,
            protectionEnabled = false
        )
        val pausedPresence = rawPresence.sanitizeForPolicy(pausedPolicy)
        assertFalse(pausedPolicy.isEffectiveProtectionOn())
        assertFalse(pausedPresence.online)
        assertEquals(-1, pausedPresence.batteryLevel)
        assertFalse(pausedPresence.isCharging)
        assertEquals("", pausedPresence.activeAppPackage)
        assertEquals("Protection Paused", pausedPresence.activeAppName)
        assertEquals(123_456L, pausedPresence.lastSeen)

        val setupPendingPolicy = pausedPolicy.copy(childSetupComplete = false, protectionEnabled = true)
        val pendingPresence = rawPresence.copy(vpnReady = false).sanitizeForPolicy(setupPendingPolicy)
        assertFalse(setupPendingPolicy.isEffectiveProtectionOn())
        assertFalse(pendingPresence.online)
        assertEquals(-1, pendingPresence.batteryLevel)
        assertEquals("Allow Permissions on Child", pendingPresence.activeAppName)
        assertEquals(false, pendingPresence.vpnReady)

        val activePolicy = pausedPolicy.copy(childSetupComplete = true, protectionEnabled = true)
        val activePresence = rawPresence.sanitizeForPolicy(activePolicy)
        assertTrue(activePolicy.isEffectiveProtectionOn())
        assertTrue(activePresence.online)
        assertEquals(87, activePresence.batteryLevel)
        assertTrue(activePresence.isCharging)
        assertEquals("YouTube", activePresence.activeAppName)
    }

    @Test
    fun personalPolicyPresenceSanitizationClearsBatteryEvenWhenDeviceActive() {
        val livePresence = ChildPresence(
            online = true,
            lastSeen = 999_000L,
            batteryLevel = 44,
            isCharging = true,
            activeAppPackage = "com.instagram.android",
            activeAppName = "Instagram"
        )
        val personalPaused = ChildDevicePolicy(
            childDeviceId = "PERSONAL-1",
            parentId = "personal",
            childSetupComplete = true,
            protectionEnabled = false
        )
        val sanitized = livePresence.sanitizeForPolicy(personalPaused)
        assertFalse(sanitized.online)
        assertEquals(-1, sanitized.batteryLevel)
        assertFalse(sanitized.isCharging)
        assertEquals("", sanitized.activeAppPackage)
        assertEquals("Protection Paused", sanitized.activeAppName)
    }
}
