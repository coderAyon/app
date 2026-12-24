package com.example.app.service.monitor

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.widget.Toast
import com.example.app.ui.parent.BiometricAuthHelper

/**
 * Transparent host for the system fingerprint prompt when a PIN is asked from a window overlay.
 * Android only shows that prompt for an app whose activity is in front, which an overlay is not.
 */
class FingerprintGateActivity : Activity() {

    private var cancelSignal: CancellationSignal? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After process death the overlay that asked is gone, so there is nothing left to unlock.
        if (pendingSuccess == null) {
            finish()
            return
        }
        isActive = true
        cancelSignal = BiometricAuthHelper.promptFingerprint(
            context = this,
            onSuccess = {
                val onVerified = pendingSuccess
                pendingSuccess = null
                finishQuietly()
                onVerified?.invoke()
            },
            onError = { message ->
                if (message != null) Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
                finishQuietly()
            }
        )
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) finishQuietly()
    }

    override fun onDestroy() {
        cancelSignal?.cancel()
        cancelSignal = null
        if (!isChangingConfigurations) {
            isActive = false
            pendingSuccess = null
        }
        super.onDestroy()
    }

    private fun finishQuietly() {
        if (isFinishing) return
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    companion object {
        /** True while the prompt is up, so the accessibility service keeps the overlay behind it. */
        @Volatile
        var isActive: Boolean = false
            private set

        private var pendingSuccess: (() -> Unit)? = null

        /** Call on the main thread. */
        fun launch(context: Context, onSuccess: () -> Unit) {
            val problem = BiometricAuthHelper.fingerprintProblem(context)
            if (problem != null) {
                Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
                return
            }
            pendingSuccess = onSuccess
            val intent = Intent(context, FingerprintGateActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION or
                    // Keeps the app behind the overlay from jumping into picture-in-picture.
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION
            )
            runCatching { context.startActivity(intent) }.onFailure {
                pendingSuccess = null
                Toast.makeText(context, "Could not open the fingerprint prompt", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
