package io.github.adamroach.alarmpanel.panel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The panel as the app shows it. */
public data class PanelSnapshot(
    val phase: Phase = Phase.Stopped,
    /** The last known state; see [isCurrent]. */
    val state: PanelState? = null,
    /** When dscd last sent anything: how old [state] is once it isn't live. */
    val lastHeard: Instant? = null,
    /** Recent activity, newest first. */
    val activity: List<Activity> = emptyList(),
) {
    /** Whether [state] is live: we hear from dscd, and dscd from the panel. */
    val isCurrent: Boolean get() = phase == Phase.Live && state?.isReachable == true

    public sealed interface Phase {
        public data object Stopped : Phase

        public data object Connecting : Phase

        public data object Live : Phase

        /** The connection was lost; the state may be old. */
        public data class Reconnecting(val error: PanelError) : Phase

        /** The server refused to sign us in. Trying again won't help until the credentials change. */
        public data class Refused(val error: PanelError) : Phase
    }
}

/** What came of a command. */
public sealed interface CommandResult {
    /** The panel did it. */
    public data object Confirmed : CommandResult

    public data class Refused(val reason: Refusal) : CommandResult

    /** The panel hasn't said, or its answer was lost. It may have acted, or still act. */
    public data object Unconfirmed : CommandResult

    /** It can't have worked. */
    public data class Failed(val error: PanelError) : CommandResult
}

public enum class Refusal(internal val event: String) {
    InvalidCode("invalid_access_code"),
    FailedToArm("fail_to_arm"),
    NotAvailable("function_not_available"),
    LockedOut("keypad_lockout"),
}

/** Follows a panel through [client], reconnecting as needed, and runs commands on it. */
public class PanelStore(
    private val client: PanelClient,
    private val timing: Timing = Timing(),
    private val clock: Clock = Clock.System,
) {
    public data class Timing(
        /** How long to wait for the panel to act on a command. */
        val outcome: Duration = 10.seconds,
        val firstRetry: Duration = 1.seconds,
        val maxRetry: Duration = 30.seconds,
    )

    private val _snapshot = MutableStateFlow(PanelSnapshot())
    public val snapshot: StateFlow<PanelSnapshot> = _snapshot.asStateFlow()

    /** Each new event, e.g. to play a sound. What a new connection restates isn't here. */
    public val events: SharedFlow<PanelEvent> get() = _events.asSharedFlow()
    private val _events = MutableSharedFlow<PanelEvent>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val running = Mutex()
    private val retries = Channel<Unit>(Channel.CONFLATED)
    private val waiters = CopyOnWriteArrayList<Waiter>()

    /**
     * Connects, and stays connected until canceled. Returns only if the server refuses to sign us
     * in. Afterward the state is kept, but is no longer current.
     */
    public suspend fun run(): Unit = running.withLock {
        try {
            _snapshot.update { it.copy(phase = PanelSnapshot.Phase.Connecting) }
            var wait = timing.firstRetry
            while (true) {
                val error = follow { wait = timing.firstRetry }
                if (error is PanelError.Unauthorized) {
                    _snapshot.update { it.copy(phase = PanelSnapshot.Phase.Refused(error)) }
                    return
                }
                _snapshot.update { it.copy(phase = PanelSnapshot.Phase.Reconnecting(error)) }
                retries.tryReceive()
                withTimeoutOrNull(wait) { retries.receive() }
                wait = (wait * 2).coerceAtMost(timing.maxRetry)
            }
        } finally {
            _snapshot.update {
                if (it.phase is PanelSnapshot.Phase.Refused) it else it.copy(phase = PanelSnapshot.Phase.Stopped)
            }
        }
    }

    /** Tries to reconnect now instead of waiting. */
    public fun retry() {
        retries.trySend(Unit)
    }

    /** Follows one connection to its end, and returns why it ended. */
    private suspend fun follow(onEvent: () -> Unit): PanelError = try {
        coroutineScope {
            client.events().collect {
                onEvent()
                receive(it)
            }
            coroutineContext.cancelChildren()
        }
        PanelError.Unreachable(PanelError.Reason.ConnectionLost)
    } catch (e: PanelException) {
        e.error
    }

    private fun CoroutineScope.receive(event: PanelEvent) {
        val now = clock.now()
        when (event) {
            PanelEvent.Ping -> _snapshot.update { it.copy(lastHeard = now) }
            is PanelEvent.State -> {
                _snapshot.update {
                    it.copy(phase = PanelSnapshot.Phase.Live, state = event.state, lastHeard = now)
                }
                // Only now, so that nothing falls between the two.
                launch { loadActivity() }
            }
            else -> {
                _snapshot.update {
                    it.copy(
                        state = it.state?.plus(event),
                        lastHeard = now,
                        activity = if (event is PanelEvent.Happened) {
                            it.activity.merge(listOf(event.activity))
                        } else {
                            it.activity
                        },
                    )
                }
                _events.tryEmit(event)
            }
        }
        waiters.forEach { it.notice(event) }
    }

    private suspend fun loadActivity() {
        repeat(ACTIVITY_ATTEMPTS) { attempt ->
            try {
                val recent = client.activity()
                _snapshot.update { it.copy(activity = it.activity.merge(recent)) }
                return
            } catch (_: PanelException) {
                delay(timing.firstRetry * (attempt + 1))
            }
        }
    }

    /**
     * Sends a command, and for arming and disarming waits for what the panel does about it. Other
     * commands are confirmed once acknowledged. It is never sent twice.
     */
    public suspend fun perform(command: PanelCommand): CommandResult {
        val waiter = Waiter.of(command) ?: return send(command) ?: CommandResult.Confirmed
        // Wait before sending: the panel's answer can overtake dscd's.
        waiters += waiter
        try {
            // Even if the acknowledgment was lost, the panel may answer.
            (send(command) as? CommandResult.Failed)?.let { return it }
            return withTimeoutOrNull(timing.outcome) { waiter.result.await() } ?: CommandResult.Unconfirmed
        } finally {
            waiters -= waiter
        }
    }

    /** Returns null if the IT-100 acknowledged the command. */
    private suspend fun send(command: PanelCommand): CommandResult? {
        // dscd's 503 can mean that the link dropped during the command. But if it was already
        // down, dscd turned the command away.
        val wasDown = snapshot.value.run { phase == PanelSnapshot.Phase.Live && state?.link?.connected == false }
        return try {
            client.send(command)
            null
        } catch (e: PanelException) {
            val turnedAway = wasDown && (e.error as? PanelError.Server)?.status == 503
            if (e.error.mayHaveWorked && !turnedAway) CommandResult.Unconfirmed else CommandResult.Failed(e.error)
        }
    }

    private companion object {
        const val ACTIVITY_ATTEMPTS = 3
        const val MAX_ACTIVITY = 300

        /** Adds what is new. The receiver is newest first, [new] oldest first. */
        fun List<Activity>.merge(new: List<Activity>): List<Activity> {
            val added = new - toSet()
            if (added.isEmpty()) return this
            // Entries can share a time. Sorting is stable, so they keep the order they came in.
            return (asReversed() + added).sortedBy { it.time }.takeLast(MAX_ACTIVITY).asReversed()
        }
    }
}

/** Watches events for the panel's answer to a command, by the same rules as dscd's ArmAndWait and DisarmAndWait. */
private class Waiter(private val partition: Int, private val arming: Boolean) {
    val result = CompletableDeferred<CommandResult>()

    fun notice(event: PanelEvent) {
        outcome(event)?.let(result::complete)
    }

    private fun outcome(event: PanelEvent): CommandResult? = when (event) {
        is PanelEvent.PartitionChanged -> CommandResult.Confirmed.takeIf { event.partition.isDone() }
        is PanelEvent.State -> CommandResult.Confirmed.takeIf { event.state.partitions.any { it.isDone() } }
        is PanelEvent.Happened ->
            event.activity
                .takeIf { it.partition == null || it.partition == partition }
                ?.let { a -> Refusal.entries.find { it.event == a.event } }
                ?.let(CommandResult::Refused)
        else -> null
    }

    private fun Partition.isDone(): Boolean = number == partition &&
        if (arming) armed || exitDelay else !armed && !alarm && !exitDelay

    companion object {
        fun of(command: PanelCommand): Waiter? = when (command) {
            is PanelCommand.Arm -> Waiter(command.partition, arming = true)
            is PanelCommand.Disarm -> Waiter(command.partition, arming = false)
            else -> null
        }
    }
}
