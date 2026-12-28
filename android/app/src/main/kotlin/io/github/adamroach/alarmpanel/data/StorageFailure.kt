package io.github.adamroach.alarmpanel.data

import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException

/**
 * Runs [block], or [otherwise] if storage or the Android Keystore fails. On some devices the
 * Keystore does, and says so with an unchecked ProviderException.
 */
internal inline fun <T> catchingStorageFailure(block: () -> T, otherwise: (Exception) -> T): T = try {
    block()
} catch (e: IOException) {
    otherwise(e)
} catch (e: GeneralSecurityException) {
    otherwise(e)
} catch (e: ProviderException) {
    otherwise(e)
}
