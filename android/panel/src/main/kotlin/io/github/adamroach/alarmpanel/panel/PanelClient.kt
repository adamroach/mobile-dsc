package io.github.adamroach.alarmpanel.panel

import kotlinx.coroutines.flow.Flow
import java.io.IOException

/** A connection to a panel: dscd's API, or a stand-in for it. Functions throw [PanelException]. */
public interface PanelClient {
    public suspend fun state(): PanelState

    /** Recent activity, oldest first. */
    public suspend fun activity(): List<Activity>

    /**
     * The state, then every change, until the connection ends or collecting stops. It always ends
     * by throwing, unless canceled.
     */
    public fun events(): Flow<PanelEvent>

    /**
     * Sends a command. Returning means the IT-100 acknowledged it, not that the panel did it;
     * [PanelStore.perform] waits for that. After some errors it may have been done too; see
     * [PanelException.mayHaveWorked].
     */
    public suspend fun send(command: PanelCommand)
}

/** @property mayHaveWorked whether a command that failed like this may have reached the panel anyway. */
public class PanelException(
    public val error: PanelError,
    cause: Throwable? = null,
    public val mayHaveWorked: Boolean = error.mayHaveWorked,
) : IOException(error.toString(), cause)

/** Why a request failed. */
public sealed interface PanelError {
    /**
     * Whether a command that failed like this may have reached the panel anyway, because only the
     * answer was lost.
     */
    public val mayHaveWorked: Boolean get() = false

    /** Which of the two sign-ins was refused. */
    public enum class SignIn {
        /** dscd's token. */
        Token,

        /** The reverse proxy's user name and password. */
        Basic,
    }

    public data class Unauthorized(val signIn: SignIn) : PanelError

    /** dscd limits failed sign-ins to 10 a minute. */
    public data object TooManySignIns : PanelError

    /** An HTTP error, with dscd's message unless a proxy answered for it. */
    public data class Server(val status: Int, val message: String?) : PanelError {
        // dscd says 502, with a message, when the IT-100 rejected the command. Without one, a
        // proxy lost dscd's answer. A 408 can come from a proxy too.
        override val mayHaveWorked: Boolean
            get() = if (status == 502) message == null else status >= 500 || status == 408
    }

    /** Something answered, but not like dscd. */
    public data object NotDscd : PanelError

    public data class Unreachable(val reason: Reason) : PanelError {
        override val mayHaveWorked: Boolean get() = reason == Reason.TimedOut || reason == Reason.ConnectionLost
    }

    public enum class Reason {
        UnknownHost,
        NoNetwork,
        CannotConnect,

        /** Nothing answered at all. So it goes too when Android blocks the local network. */
        ConnectTimedOut,
        Certificate,

        // From here on, the server had been reached.
        TimedOut,
        ConnectionLost,
    }
}
