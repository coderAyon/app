package com.example.app.service.monitor

import com.example.app.domain.model.AppRole
import com.example.app.domain.model.ChildDevicePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootPinGuardTest {

    @Test
    fun `default child policy enables reboot PIN and power menu guard`() {
        val policy = ChildDevicePolicy(childDeviceId = "c1", parentId = "p1")
        assertTrue(policy.requirePinAfterBoot)
        assertTrue(policy.blockPowerMenu)
    }

    @Test
    fun `requires boot PIN after reboot or when pending in paired child mode`() {
        // Same boot already verified -> stays unlocked
        assertFalse(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = false,
                currentBootCount = 12,
                lastVerifiedBootCount = 12
            )
        )

        // Boot count incremented after force-off or restart -> demands PIN
        assertTrue(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = false,
                currentBootCount = 13,
                lastVerifiedBootCount = 12
            )
        )

        // Pending boot PIN flag persists across repeated force-reboots
        assertTrue(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = true,
                currentBootCount = -1,
                lastVerifiedBootCount = -1
            )
        )
    }

    @Test
    fun `never triggers boot PIN when disabled, unpaired, or parent role`() {
        assertFalse(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = false,
                pendingBootPin = true,
                currentBootCount = 14,
                lastVerifiedBootCount = 12
            )
        )
        assertFalse(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.PARENT,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = true,
                currentBootCount = 14,
                lastVerifiedBootCount = 12
            )
        )
        assertFalse(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = false,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = true,
                currentBootCount = 14,
                lastVerifiedBootCount = 12
            )
        )
    }

    @Test
    fun `boot broadcast trigger deduplicates same boot and re-arms on next boot`() {
        // Fresh reboot from boot 10 -> 11 triggers
        assertTrue(
            BootPinGuard.evaluateBootCompletedTrigger(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                currentBootCount = 11,
                lastVerifiedBootCount = 10,
                lastTriggeredBootCount = 10
            )
        )

        // Duplicate quickboot broadcast on same boot 11 does not re-trigger
        assertFalse(
            BootPinGuard.evaluateBootCompletedTrigger(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                currentBootCount = 11,
                lastVerifiedBootCount = 10,
                lastTriggeredBootCount = 11
            )
        )

        // Already unlocked in boot 11 does not lock again
        assertFalse(
            BootPinGuard.evaluateBootCompletedTrigger(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                currentBootCount = 11,
                lastVerifiedBootCount = 11,
                lastTriggeredBootCount = 11
            )
        )

        // Another force-off to boot 12 triggers again
        assertTrue(
            BootPinGuard.evaluateBootCompletedTrigger(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                currentBootCount = 12,
                lastVerifiedBootCount = 11,
                lastTriggeredBootCount = 11
            )
        )
    }

    @Test
    fun `detects reboot via monotonic elapsed realtime regression when BOOT_COUNT is unavailable`() {
        assertTrue(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = false,
                currentBootCount = -1,
                lastVerifiedBootCount = -1,
                currentElapsedMs = 45_000L,
                lastVerifiedElapsedMs = 300_000L
            )
        )
        assertFalse(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = false,
                currentBootCount = -1,
                lastVerifiedBootCount = -1,
                currentElapsedMs = 450_000L,
                lastVerifiedElapsedMs = 300_000L
            )
        )
    }

    @Test
    fun `never triggers boot PIN when protection is paused while remaining linked`() {
        assertTrue(ChildDevicePolicy(childDeviceId = "c1", parentId = "p1").protectionEnabled)
        assertFalse(
            BootPinGuard.shouldRequireBootPin(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                pendingBootPin = true,
                currentBootCount = 20,
                lastVerifiedBootCount = 12,
                protectionEnabled = false
            )
        )
        assertFalse(
            BootPinGuard.evaluateBootCompletedTrigger(
                role = AppRole.CHILD,
                isChildPaired = true,
                isSetupComplete = true,
                requirePinAfterBoot = true,
                currentBootCount = 20,
                lastVerifiedBootCount = 12,
                lastTriggeredBootCount = 12,
                protectionEnabled = false
            )
        )
    }
}
