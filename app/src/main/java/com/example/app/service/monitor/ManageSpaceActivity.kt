package com.example.app.service.monitor

import android.app.ActivityManager
import android.app.AlertDialog
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import com.example.app.GuardianApplication
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Takes the place of "Clear data" in Settings, so ShieldGuard cannot be reset without the PIN. */
class ManageSpaceActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as GuardianApplication).container
        val prefs = container.preferences
        if (prefs.isTamperGuardSetupActive() && !prefs.isTamperBypassActive()) {
            TamperPinActivity.launch(this, "clearing app data")
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Clear ShieldGuard data?")
            .setMessage("All settings, limits and history on this phone will be deleted.")
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .setPositiveButton("Clear data") { _, _ ->
                lifecycleScope.launch {
                    if (prefs.isChildPaired()) {
                        container.presenceManager.markRemovalConfirmed(prefs.getOrCreateChildDeviceId())
                        withTimeoutOrNull(5_000L) {
                            container.childUnlinkManager.unlinkLocally(deleteRemoteDocument = true, reason = "child_uninstall")
                        }
                    } else if (prefs.getRole() == com.example.app.domain.model.AppRole.PARENT && prefs.getParentId().isNotBlank()) {
                        val parentId = prefs.getParentId()
                        container.presenceManager.markParentRemovalConfirmed(parentId)
                        withTimeoutOrNull(4_000L) {
                            container.firebaseRepository.unlinkAllDevicesForParent(
                                parentId = parentId,
                                presenceManager = container.presenceManager
                            )
                        }
                    }
                    (getSystemService(ACTIVITY_SERVICE) as ActivityManager).clearApplicationUserData()
                    finish()
                }
            }
            .show()
    }
}
