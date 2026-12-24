package com.example.app.ui.parent

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

/**
 * Triggers Android's native fingerprint / biometric verification prompt (API 28+)
 * or falls back to the system lockscreen credential confirmation Intent when needed.
 */
object BiometricAuthHelper {

    /** Why fingerprint unlock cannot be used right now, or null when it can. */
    @Suppress("DEPRECATION")
    fun fingerprintProblem(context: Context): String? {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) {
            return "Fingerprint sensor not available"
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return "Fingerprint unlock needs Android 9 or newer"
        }
        // On Android 9 there is nothing to ask up front; the prompt itself reports a missing finger.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val manager = context.getSystemService(BiometricManager::class.java)
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager?.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        } else {
            manager?.canAuthenticate()
        }
        return when (result) {
            BiometricManager.BIOMETRIC_SUCCESS -> null
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                "No fingerprint added. Add one in phone Settings first."
            else -> "Fingerprint sensor not available"
        }
    }

    /**
     * Fingerprint in place of a Personal PIN. Never falls back to the phone's screen lock.
     * [onError] gets null when the user simply closed the prompt.
     */
    fun promptFingerprint(
        context: Context,
        onSuccess: () -> Unit,
        onError: (String?) -> Unit
    ): CancellationSignal? {
        val problem = fingerprintProblem(context)
        if (problem != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError(problem ?: "Fingerprint sensor not available")
            return null
        }
        val cancelSignal = CancellationSignal()
        launchFrameworkBiometricPrompt(
            context = context,
            title = "Unlock with fingerprint",
            subtitle = "Use your fingerprint instead of the Personal PIN",
            negativeText = "Use PIN",
            strongOnly = true,
            cancelSignal = cancelSignal,
            onSuccess = onSuccess,
            onError = { code, message ->
                onError(
                    when (code) {
                        BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                        BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> null
                        BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ->
                            "No fingerprint added. Add one in phone Settings first."
                        BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT,
                        BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE -> "Fingerprint sensor not available"
                        else -> message
                    }
                )
            }
        )
        return cancelSignal
    }

    fun canUseDeviceBiometricOrCredential(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager
            val bioRes = bm?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            if (bioRes == BiometricManager.BIOMETRIC_SUCCESS) return true
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) {
                return true
            }
        }
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return km?.isDeviceSecure == true
    }

    fun authenticateDeviceFingerprint(
        context: Context,
        subtitle: String = "Too many failed PIN attempts. Scan fingerprint to unlock Parent Mode.",
        onSuccess: () -> Unit,
        onError: (String) -> Unit,
        onFallbackCredentialIntent: (Intent) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager
            val canBio = bm?.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            if (canBio == BiometricManager.BIOMETRIC_SUCCESS) {
                launchFrameworkBiometricPrompt(
                    context = context,
                    subtitle = subtitle,
                    onSuccess = onSuccess,
                    onError = { code, errMsg ->
                        if (code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT ||
                            code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT
                        ) {
                            launchKeyguardCredentialFallback(context, subtitle, onError, onFallbackCredentialIntent)
                        } else {
                            onError(errMsg)
                        }
                    }
                )
                return
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        ) {
            launchFrameworkBiometricPrompt(
                context = context,
                subtitle = subtitle,
                onSuccess = onSuccess,
                onError = { code, errMsg ->
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS ||
                        code == BiometricPrompt.BIOMETRIC_ERROR_HW_NOT_PRESENT ||
                        code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT ||
                        code == BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT
                    ) {
                        launchKeyguardCredentialFallback(context, subtitle, onError, onFallbackCredentialIntent)
                    } else {
                        onError(errMsg)
                    }
                }
            )
            return
        }

        launchKeyguardCredentialFallback(context, subtitle, onError, onFallbackCredentialIntent)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.P)
    private fun launchFrameworkBiometricPrompt(
        context: Context,
        subtitle: String,
        title: String = "Verify Device Fingerprint",
        negativeText: String = "Cancel",
        strongOnly: Boolean = false,
        cancelSignal: CancellationSignal = CancellationSignal(),
        onSuccess: () -> Unit,
        onError: (code: Int, message: String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(context)
        val builder = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButton(negativeText, executor) { _, _ ->
                onError(
                    BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                    "Fingerprint verification cancelled. Try again."
                )
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                if (strongOnly) {
                    BiometricManager.Authenticators.BIOMETRIC_STRONG
                } else {
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                }
            )
        }
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                onSuccess()
            }

            override fun onAuthenticationFailed() {
                // System prompt remains open and notifies user on-dialog to retry finger
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                val msg = if (errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                ) {
                    "Fingerprint verification cancelled. Try again."
                } else {
                    errString?.toString()?.takeIf { it.isNotBlank() }
                        ?: "Fingerprint verification failed. Try again."
                }
                onError(errorCode, msg)
            }
        }
        runCatching {
            builder.build().authenticate(cancelSignal, executor, callback)
        }.onFailure { err ->
            onError(-1, err.localizedMessage ?: "Unable to open fingerprint prompt.")
        }
    }

    private fun launchKeyguardCredentialFallback(
        context: Context,
        subtitle: String,
        onError: (String) -> Unit,
        onFallbackCredentialIntent: (Intent) -> Unit
    ) {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km == null || !km.isDeviceSecure) {
            onError("No fingerprint or screen lock found on this phone. Use Email / Password reset instead.")
            return
        }
        @Suppress("DEPRECATION")
        val confirmIntent = km.createConfirmDeviceCredentialIntent(
            "Verify Device Owner",
            subtitle
        )
        if (confirmIntent != null) {
            onFallbackCredentialIntent(confirmIntent)
        } else {
            onError("Unable to verify device lock. Use Email / Password reset instead.")
        }
    }
}
