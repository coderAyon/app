package com.example.app.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionRetentionPolicyTest {

    @Test
    fun `relink skips permission wizard when all mandatory permissions remain granted`() {
        assertTrue(
            PermissionRetentionPolicy.shouldAutoCompleteChildSetup(
                allMandatoryPermissionsGranted = true
            )
        )
    }

    @Test
    fun `relink still opens setup wizard if user revoked a mandatory OS permission`() {
        assertFalse(
            PermissionRetentionPolicy.shouldAutoCompleteChildSetup(
                allMandatoryPermissionsGranted = false
            )
        )
    }

    @Test
    fun `personal mode auto activates without setup wizard after prior setup and retained permissions`() {
        assertTrue(
            PermissionRetentionPolicy.shouldAutoActivatePersonalSetup(
                hasCompletedSetupOnce = true,
                accessibilityGranted = true,
                usageAccessGranted = true,
                overlayGranted = true,
                deviceAdminGranted = true
            )
        )
    }

    @Test
    fun `personal mode requires setup wizard on first launch or missing permission`() {
        assertFalse(
            PermissionRetentionPolicy.shouldAutoActivatePersonalSetup(
                hasCompletedSetupOnce = false,
                accessibilityGranted = true,
                usageAccessGranted = true,
                overlayGranted = true,
                deviceAdminGranted = true
            )
        )
        assertFalse(
            PermissionRetentionPolicy.shouldAutoActivatePersonalSetup(
                hasCompletedSetupOnce = true,
                accessibilityGranted = true,
                usageAccessGranted = true,
                overlayGranted = true,
                deviceAdminGranted = false
            )
        )
    }

    @Test
    fun `floating counter stays off for whatsapp or non-reels apps when no time limit is configured`() {
        assertFalse(
            PermissionRetentionPolicy.shouldShowPersonalFloatingCounter(
                isPersonalProtected = true,
                isReelsTrackingApp = false,
                hasExplicitAppTimeLimit = false
            )
        )
        assertTrue(
            PermissionRetentionPolicy.shouldShowPersonalFloatingCounter(
                isPersonalProtected = true,
                isReelsTrackingApp = false,
                hasExplicitAppTimeLimit = true
            )
        )
        assertTrue(
            PermissionRetentionPolicy.shouldShowPersonalFloatingCounter(
                isPersonalProtected = true,
                isReelsTrackingApp = true,
                hasExplicitAppTimeLimit = false
            )
        )
    }
}
