package com.nimbus.launcher.util

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal

/** Fingerprint, face or the phone's own PIN, asked by Android itself. */
object AppLock {
    fun ask(a: Activity, title: String, onOk: () -> Unit) {
        try {
            val how = Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
            val can = a.getSystemService(BiometricManager::class.java)?.canAuthenticate(how)
            if (can != null && can != BiometricManager.BIOMETRIC_SUCCESS) {
                a.toast("Set up a fingerprint or screen lock first (Settings › Password & security)")
                return
            }
            BiometricPrompt.Builder(a).setTitle("Unlock $title").setSubtitle("Tubelight App Lock").setAllowedAuthenticators(how).build()
                .authenticate(CancellationSignal(), a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { onOk() }
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED) a.toast(errString ?: "Authentication failed")
                    }
                })
        } catch (e: Exception) {
            a.toast("Set a screen lock first to use App Lock")
        }
    }

    /** Before showing or changing which apps are locked or hidden. Without a screen lock there is nothing to ask for. */
    fun guard(a: Activity, title: String, needed: Boolean, onOk: () -> Unit) {
        if (needed && a.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true) ask(a, title, onOk) else onOk()
    }
}
