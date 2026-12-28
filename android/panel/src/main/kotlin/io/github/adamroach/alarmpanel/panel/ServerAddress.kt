package io.github.adamroach.alarmpanel.panel

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The address of a dscd server, perhaps under a path prefix.
 *
 * @property url always ends with a slash, so API paths can be resolved against it.
 */
@Serializable(with = ServerAddressSerializer::class)
@ConsistentCopyVisibility
public data class ServerAddress internal constructor(val url: HttpUrl) {
    public sealed interface ParseResult {
        public data class Valid(val address: ServerAddress) : ParseResult

        public data object Invalid : ParseResult

        /** Plain HTTP to a public host name, which the app doesn't allow. */
        public data object Insecure : ParseResult
    }

    /** Whether credentials would cross the network unencrypted. */
    val isCleartext: Boolean get() = !url.isHttps && !isLoopback(url.host)

    /** Whether the host is, by its name alone, likely on the local network. */
    val isLocal: Boolean get() = isLocal(url.host) && !isLoopback(url.host)

    public fun endpoint(path: String): HttpUrl = checkNotNull(url.resolve(path)) { "bad path $path" }

    override fun toString(): String = url.toString()

    public companion object {
        /** Reads what a person typed. Without a scheme, local addresses get http and others https. */
        public fun parse(text: String): ParseResult {
            val typed = text.trim()
            val url = if ("://" in typed) {
                typed.toHttpUrlOrNull()
            } else {
                "http://$typed".toHttpUrlOrNull()?.let {
                    if (isLocal(it.host)) it else "https://$typed".toHttpUrlOrNull()
                }
            }
            return when {
                url == null -> ParseResult.Invalid
                !url.isHttps && !isLocal(url.host) -> ParseResult.Insecure
                else -> ParseResult.Valid(ServerAddress(url.normalized()))
            }
        }

        public fun parseOrNull(text: String): ServerAddress? = (parse(text) as? ParseResult.Valid)?.address

        private fun HttpUrl.normalized(): HttpUrl = newBuilder()
            .username("")
            .password("")
            .query(null)
            .fragment(null)
            .encodedPath(encodedPath.trimEnd('/') + "/")
            .build()

        /** IP addresses, .local names and names without a dot, as on iOS. */
        private fun isLocal(host: String): Boolean =
            ':' in host || '.' !in host || host.endsWith(".local") || isIpv4(host)

        private fun isLoopback(host: String): Boolean =
            host == "localhost" || host == "::1" || (isIpv4(host) && host.startsWith("127."))

        private fun isIpv4(host: String): Boolean {
            val parts = host.split('.')
            return parts.size == 4 && parts.all { it.toUByteOrNull() != null }
        }
    }
}

internal object ServerAddressSerializer : KSerializer<ServerAddress> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("ServerAddress", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): ServerAddress = ServerAddress(decoder.decodeString().toHttpUrl())

    override fun serialize(encoder: Encoder, value: ServerAddress) = encoder.encodeString(value.url.toString())
}
