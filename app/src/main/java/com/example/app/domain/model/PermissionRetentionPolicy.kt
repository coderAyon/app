package com.example.app.domain.model

/**
 * Pure policy decisions governing whether previously configured devices can bypass repeated
 * onboarding/permission screens after unlink, re-link, or mode switches.
 */
object PermissionRetentionPolicy {

    /**
     * Once all mandatory child OS permissions are already granted (including Device Admin retained
     * across unlink/mode switch), pairing can transition straight to protected monitoring without
     * re-opening the permission setup checklist.
     */
    fun shouldAutoCompleteChildSetup(allMandatoryPermissionsGranted: Boolean): Boolean =
        allMandatoryPermissionsGranted

    /**
     * When returning to Personal mode after a prior Child/Personal setup (even if child binding was
     * unlinked in between), skip the onboarding permission screen whenever every mandatory OS guard
     * remains enabled.
     */
    fun shouldAutoActivatePersonalSetup(
        hasCompletedSetupOnce: Boolean,
        accessibilityGranted: Boolean,
        usageAccessGranted: Boolean,
        overlayGranted: Boolean,
        deviceAdminGranted: Boolean
    ): Boolean = hasCompletedSetupOnce &&
        accessibilityGranted &&
        usageAccessGranted &&
        overlayGranted &&
        deviceAdminGranted

    /**
     * Non-Reels apps (e.g., WhatsApp, Messenger, Browsers) must only display the floating minute
     * counter when the user explicitly configured a daily time limit for that package.
     */
    fun shouldShowPersonalFloatingCounter(
        isPersonalProtected: Boolean,
        isReelsTrackingApp: Boolean,
        hasExplicitAppTimeLimit: Boolean
    ): Boolean = isPersonalProtected && (isReelsTrackingApp || hasExplicitAppTimeLimit)
}
