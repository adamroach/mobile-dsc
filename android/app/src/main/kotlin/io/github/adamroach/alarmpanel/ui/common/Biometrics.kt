package io.github.adamroach.alarmpanel.ui.common

import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricPrompt.CryptoObject
import androidx.biometric.compose.rememberAuthenticationLauncher
import androidx.compose.runtime.Composable
import javax.crypto.Cipher

/**
 * Asks for a fingerprint or face that unlocks a cipher, and hands the cipher to [onUnlock]. If the
 * person cancels, nothing happens: they still have the screen they asked from.
 */
@Composable
fun rememberCipherUnlocker(title: String, onUnlock: (Cipher) -> Unit): (Cipher) -> Unit {
    val launcher = rememberAuthenticationLauncher { result ->
        if (result is AuthenticationResult.Success) result.crypto?.cipher?.let(onUnlock)
    }
    return { cipher ->
        launcher.launch(
            AuthenticationRequest.biometricRequest(title) {
                setMinStrength(Biometric.Strength.Class3(CryptoObject(cipher)))
                // Looking at the device by chance must not disarm.
                setIsConfirmationRequired(true)
            },
        )
    }
}
