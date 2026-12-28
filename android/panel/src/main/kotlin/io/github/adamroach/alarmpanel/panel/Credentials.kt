package io.github.adamroach.alarmpanel.panel

import kotlinx.serialization.Serializable

/** How to sign in: dscd's own token, a reverse proxy's Basic auth, both, or neither. */
@Serializable
public data class Credentials(val token: String? = null, val basic: Basic? = null) {
    @Serializable
    public data class Basic(val username: String, val password: String) {
        override fun toString(): String = "Basic(redacted)"
    }

    // Printing credentials, even by accident, must not reveal them.
    override fun toString(): String = "Credentials(token=${token.presence()}, basic=${basic.presence()})"

    private fun Any?.presence() = if (this == null) "none" else "set"
}

/** Where the panel is and how to sign in. Kept together so that neither is ever used with another server's. */
@Serializable
public data class ServerConfiguration(val address: ServerAddress, val credentials: Credentials)
