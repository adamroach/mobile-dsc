package io.github.adamroach.alarmpanel.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

/** Keeps one value, or none, as JSON in a DataStore. */
internal class JsonSerializer<T : Any>(serializer: KSerializer<T>) : Serializer<T?> {
    private val serializer = serializer.nullable

    override val defaultValue: T? = null

    override suspend fun readFrom(input: InputStream): T? {
        val text = input.readBytes().decodeToString()
        if (text.isEmpty()) return null
        return try {
            json.decodeFromString(serializer, text)
        } catch (e: SerializationException) {
            throw CorruptionException("not what was written", e)
        } catch (e: IllegalArgumentException) {
            throw CorruptionException("not what was written", e)
        }
    }

    override suspend fun writeTo(t: T?, output: OutputStream) {
        output.write(json.encodeToString(serializer, t).encodeToByteArray())
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
