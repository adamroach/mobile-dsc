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
import kotlinx.coroutines.flow.catch
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

/**
 * Keeps where the panel is and how to sign in, encrypted with a key in the Android Keystore. The
 * widget reads it in the background, so the key doesn't need the device to be unlocked.
 */
class ConfigurationStore(
    private val store: DataStore<ServerConfiguration?>,
    private val deleteKey: () -> Unit,
) {
    constructor(context: Context) : this(
        DataStoreFactory.create(
            serializer = AeadSerializer(
                KeystoreAead(KEY),
                JsonSerializer(ServerConfiguration.serializer()),
                associatedData = FILE.encodeToByteArray(),
            ),
            // A file that can't be decrypted means signing in again.
            corruptionHandler = ReplaceFileCorruptionHandler { null },
            produceFile = { context.dataStoreFile(FILE) },
        ),
        deleteKey = { AndroidKeystore.deleteKey(KEY) },
    )

    /** The saved configuration, or null if there is none, or it can't be read now. */
    val configuration: Flow<ServerConfiguration?> = store.data.catch { if (it is IOException) emit(null) else throw it }

    suspend fun save(configuration: ServerConfiguration) {
        store.updateData { configuration }
    }

    suspend fun clear() {
        catchingStorageFailure({ store.updateData { null } }) {
            // Without its key, nobody can read what is left in the file.
            catchingStorageFailure(deleteKey) {}
        }
    }

    private companion object {
        const val FILE = "configuration"
        const val KEY = "configuration"
    }
}

/** Encrypts with an AES key that never leaves the Android Keystore, made when it's first needed. */
private class KeystoreAead(private val alias: String) : Aead {
    override fun encrypt(plaintext: ByteArray, associatedData: ByteArray?): ByteArray {
        fun encrypt() = AndroidKeystore.getAead(alias).encrypt(plaintext, associatedData)
        return catchingStorageFailure({
            if (!AndroidKeystore.hasKey(alias)) generateKey()
            encrypt()
        }) {
            // Keys can go bad, e.g. after a system update. What it protected is being replaced.
            generateKey()
            encrypt()
        }
    }

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray?): ByteArray {
        try {
            if (!AndroidKeystore.hasKey(alias)) throw GeneralSecurityException("the key is gone")
            return AndroidKeystore.getAead(alias).decrypt(ciphertext, associatedData)
        } catch (e: ProviderException) {
            // The Keystore isn't working, which says nothing about the file: don't replace it.
            throw IOException(e)
        }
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
