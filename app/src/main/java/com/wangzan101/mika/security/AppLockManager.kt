package com.wangzan101.mika.security

import android.app.Activity
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr

/**
 * Platform biometric / device-credential prompt wrapper using API 29+ framework APIs
 * (zero extra AndroidX dependency required).
 */
object AppLockManager {
    fun canAuthenticate(context: Context): Boolean = runCatching {
        val bm = context.getSystemService(BiometricManager::class.java) ?: return@runCatching false
        if (Build.VERSION.SDK_INT >= 30) {
            val res = bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            res == BiometricManager.BIOMETRIC_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            bm.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
        }
    }.getOrDefault(false)

    fun authenticate(
        activity: Activity,
        onSuccess: () -> Unit,
        onFailure: (String?) -> Unit = {},
    ) {
        runCatching {
            val executor = activity.mainExecutor
            val builder = BiometricPrompt.Builder(activity)
                .setTitle(tr(R.string.biometric_prompt_title))
                .setSubtitle(tr(R.string.biometric_prompt_subtitle))

            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
            } else {
                @Suppress("DEPRECATION")
                builder.setDeviceCredentialAllowed(true)
            }

            val prompt = builder.build()
            prompt.authenticate(
                CancellationSignal(),
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        onSuccess()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        onFailure(errString?.toString())
                    }

                    override fun onAuthenticationFailed() {
                        onFailure(null)
                    }
                },
            )
        }.onFailure { e ->
            onFailure(e.message ?: "Biometric prompt unavailable")
        }
    }
}
