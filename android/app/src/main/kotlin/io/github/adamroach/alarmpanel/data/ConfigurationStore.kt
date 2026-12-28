package io.github.adamroach.alarmpanel.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.dataStoreFile
import androidx.datastore.tink.AeadSerializer
import com.google.crypto.tink.Aead
import com.google.crypto.tink.integration.android.AndroidKeystore
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import kotlinx.coroutines.flow.Flow
import java.security.GeneralSecurityException

/**
 * Keeps where the panel is and how to sign in, encrypted with a key in the Android Keystore. The
 * widget reads it in the background, so the key doesn't need the device to be unlocked.
 */
class ConfigurationStore(context: Context) {
    private val store: DataStore<ServerConfiguration?> = DataStoreFactory.create(
        serializer = AeadSerializer(
            KeystoreAead("configuration"),
            JsonSerializer(ServerConfiguration.serializer()),
            associatedData = FILE.encodeToByteArray(),
        ),
        // A file that can't be decrypted means signing in again.
        corruptionHandler = ReplaceFileCorruptionHandler { null },
        produceFile = { context.dataStoreFile(FILE) },
    )

    /** The saved configuration, or null if there is none. */
    val configuration: Flow<ServerConfiguration?> = store.data

    suspend fun save(configuration: ServerConfiguration) {
        store.updateData { configuration }
    }

    suspend fun clear() {
        store.updateData { null }
    }

    private companion object {
        const val FILE = "configuration"
    }
}

/** Encrypts with an AES key that never leaves the Android Keystore, made when it's first needed. */
private class KeystoreAead(private val alias: String) : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray?): ByteArray {
        if (!AndroidKeystore.hasKey(alias)) generateKey()
        return try {
            AndroidKeystore.getAead(alias).encrypt(plaintext, associatedData)
        } catch (_: GeneralSecurityException) {
            // Keys can go bad, e.g. after a system update. What it protected is being replaced.
            generateKey()
            AndroidKeystore.getAead(alias).encrypt(plaintext, associatedData)
        }
    }

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray?): ByteArray {
        if (!AndroidKeystore.hasKey(alias)) throw GeneralSecurityException("the key is gone")
        return AndroidKeystore.getAead(alias).decrypt(ciphertext, associatedData)
    }

    private fun generateKey() = AndroidKeystore.generateNewKeyWithSpec(
        KeyGenParameterSpec
            .Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build(),
    )
}
