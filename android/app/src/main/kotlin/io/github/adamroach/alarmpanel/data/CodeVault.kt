package io.github.adamroach.alarmpanel.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the access code on this device, released only by a fingerprint or face. The key lives in
 * the Android Keystore, works for one use each time a strong biometric is recognized, and is
 * destroyed when the enrolled biometrics change.
 */
class CodeVault(private val context: Context) {
    data class Status(val hasCode: Boolean = false, val canUseBiometrics: Boolean = false) {
        val canUnlock: Boolean get() = hasCode && canUseBiometrics
    }

    @Serializable
    private class Sealed(val iv: ByteArray, val ciphertext: ByteArray)

    private val store: DataStore<Sealed?> = DataStoreFactory.create(
        serializer = JsonSerializer(Sealed.serializer()),
        corruptionHandler = ReplaceFileCorruptionHandler { null },
        produceFile = { context.dataStoreFile("access_code") },
    )

    /** Can change whenever the app isn't on screen. */
    suspend fun status() = Status(
        // Notices, and cleans up, a code whose key was destroyed.
        hasCode = unlockingCipher() != null,
        canUseBiometrics = BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS,
    )

    /** A cipher for [save], once a biometric prompt has unlocked it. Null if there can be no key. */
    suspend fun savingCipher(): Cipher? = withContext(Dispatchers.IO) {
        try {
            Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, newKey()) }
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    /** Remembers [code]. Returns whether that worked. */
    suspend fun save(code: String, unlocked: Cipher): Boolean = withContext(Dispatchers.IO) {
        try {
            val sealed = Sealed(iv = unlocked.iv, ciphertext = unlocked.doFinal(code.encodeToByteArray()))
            store.updateData { sealed }
            true
        } catch (_: GeneralSecurityException) {
            false
        }
    }

    /** A cipher for [code], once a biometric prompt has unlocked it. Null if there is no code to release. */
    suspend fun unlockingCipher(): Cipher? = withContext(Dispatchers.IO) {
        val sealed = store.data.first() ?: return@withContext null
        try {
            val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: throw KeyPermanentlyInvalidatedException()
            Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, sealed.iv))
            }
        } catch (_: KeyPermanentlyInvalidatedException) {
            forget()
            null
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    suspend fun code(unlocked: Cipher): String? = withContext(Dispatchers.IO) {
        val sealed = store.data.first() ?: return@withContext null
        try {
            unlocked.doFinal(sealed.ciphertext).decodeToString()
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    suspend fun forget() = withContext(Dispatchers.IO) {
        store.updateData { null }
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (_: GeneralSecurityException) {
            // Without the file, the key opens nothing.
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private fun newKey(): SecretKey = KeyGenerator
        .getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        .apply {
            init(
                KeyGenParameterSpec
                    .Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                    .setInvalidatedByBiometricEnrollment(true)
                    .build(),
            )
        }.generateKey()

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "access-code"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}
