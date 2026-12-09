package com.example.app.service.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AntiTamperRegressionTest {

    @Test
    fun android13To16QuickSettingsShadeIsIgnoredOnPowerMenuCheck() {
        val qsShadeTexts = listOf(
            "Internet, Wi-Fi",
            "Bluetooth, Off",
            "Flashlight, Off",
            "Do not disturb, Off",
            "Airplane mode, Off",
            "System update ready — Restart to finish installing"
        )
        assertFalse(
            "Quick Settings shade notification containing 'Restart' must not trigger Power Menu anti-tamper",
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = qsShadeTexts,
                viewIds = listOf("com.android.systemui:id/qs_footer_actions"),
                classNames = listOf("android.widget.FrameLayout"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )

        val realPowerDialogTexts = listOf("Power off", "Restart", "Emergency")
        assertTrue(
            "Real Power Menu dialog with Power off / Restart must still trigger anti-tamper",
            AntiTamperDetector.isPowerMenuTamperAttempt(
                packageName = "com.android.systemui",
                screenTexts = realPowerDialogTexts,
                viewIds = listOf("com.android.systemui:id/global_actions_view"),
                classNames = listOf("com.android.internal.globalactions.ActionsDialog"),
                isSetupComplete = true,
                isTamperBypassActive = false,
                blockPowerMenuEnabled = true
            )
        )
    }
}
