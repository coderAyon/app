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
        onSuccess: () -> Unit,
        onError: (code: Int, message: String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(context)
        val cancelSignal = CancellationSignal()
        val builder = BiometricPrompt.Builder(context)
            .setTitle("Verify Device Fingerprint")
            .setSubtitle(subtitle)
            .setNegativeButton("Cancel", executor) { _, _ ->
                onError(
                    BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                    "Fingerprint verification cancelled. Try again."
                )
            }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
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
