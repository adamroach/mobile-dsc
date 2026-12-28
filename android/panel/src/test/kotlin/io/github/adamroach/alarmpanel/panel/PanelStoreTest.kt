package io.github.adamroach.alarmpanel.panel

import io.github.adamroach.alarmpanel.panel.PanelSnapshot.Phase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** A client whose event stream and answers the test controls. */
private class FakeClient : PanelClient {
    val streams = mutableListOf<Channel<PanelEvent>>()
    val sent = mutableListOf<PanelCommand>()
    var recent = emptyList<Activity>()
    var onSend: suspend FakeClient.() -> Unit = {}

    override suspend fun state() = ready

    override suspend fun activity() = recent

    override fun events(): Flow<PanelEvent> =
        Channel<PanelEvent>(Channel.UNLIMITED).also { streams += it }.receiveAsFlow()

    override suspend fun send(command: PanelCommand) {
        sent += command
        onSend()
    }

    fun emit(vararg events: PanelEvent) = events.forEach { streams.last().trySend(it) }

    fun fail(error: PanelError) {
        streams.last().close(PanelException(error))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PanelStoreTest {
    private val client = FakeClient()

    private fun TestScope.newStore() = PanelStore(
        client,
        clock = object : Clock {
            override fun now() = Instant.fromEpochMilliseconds(currentTime)
        },
    )

    private fun TestScope.connect(store: PanelStore): Job {
        val job = backgroundScope.launch { store.run() }
        runCurrent()
        client.emit(PanelEvent.State(ready))
        runCurrent()
        assertTrue(store.snapshot.value.isCurrent)
        return job
    }

    /** Lists on screen can't show two entries they can't tell apart. */
    @Test
    fun `an entry that is repeated is kept once`() = runTest {
        client.recent = listOf(entry("zone_open", 1), entry("zone_open", 1), entry("zone_open", 2))
        val store = newStore()
        connect(store)
        assertEquals(listOf(entry("zone_open", 2), entry("zone_open", 1)), store.snapshot.value.activity)
    }

    @Test
    fun `follows events`() = runTest {
        val store = newStore()
        connect(store)
        client.emit(PanelEvent.ZoneChanged(Zone(1, "Door", open = true)))
        runCurrent()
        assertEquals(
            1,
            store.snapshot.value.state
                ?.openZones
                ?.size,
        )
        client.emit(PanelEvent.LinkChanged(Link(connected = false)))
        runCurrent()
        assertFalse(store.snapshot.value.isCurrent)
        assertEquals(Phase.Live, store.snapshot.value.phase)
    }

    @Test
    fun `reconnects with backoff, and marks the old state stale`() = runTest {
        val store = newStore()
        connect(store)
        val lost = unreachable(PanelError.Reason.TimedOut)
        client.fail(lost)
        runCurrent()
        assertEquals(Phase.Reconnecting(lost), store.snapshot.value.phase)
        assertTrue(store.snapshot.value.run { state != null && !isCurrent })
        advanceTimeBy(1.seconds + 1.seconds / 2)
        assertEquals(2, client.streams.size)
        client.fail(PanelError.Server(502, null))
        advanceTimeBy(1.seconds)
        assertEquals(2, client.streams.size, "the second wait is longer")
        store.retry()
        runCurrent()
        assertEquals(3, client.streams.size, "retry() doesn't wait")
        client.emit(PanelEvent.State(ready))
        runCurrent()
        assertTrue(store.snapshot.value.isCurrent)
    }

    /** The age shown is that of the last data, not of the latest failure. */
    @Test
    fun `remembers when it last heard`() = runTest {
        val store = newStore()
        val job = connect(store)
        val heard = assertNotNull(store.snapshot.value.lastHeard)
        job.cancelAndJoin()
        advanceTimeBy(1.minutes)
        backgroundScope.launch { store.run() }
        runCurrent()
        assertEquals(Phase.Connecting, store.snapshot.value.phase)
        client.fail(unreachable(PanelError.Reason.NoNetwork))
        advanceTimeBy(2.seconds)
        assertEquals(heard, store.snapshot.value.lastHeard)
        client.emit(PanelEvent.Ping)
        runCurrent()
        assertTrue(store.snapshot.value.lastHeard!! > heard)
        assertFalse(store.snapshot.value.isCurrent, "a ping alone doesn't make old state live")
    }

    @Test
    fun `a keybus fault means not current`() = runTest {
        val store = newStore()
        connect(store)
        client.emit(PanelEvent.TroublesChanged(Troubles(listOf(Trouble("keybus", "Keybus fault")))))
        runCurrent()
        assertFalse(store.snapshot.value.isCurrent)
        assertEquals(
            Summary.Offline,
            store.snapshot.value.state
                ?.summary,
        )
        client.emit(PanelEvent.TroublesChanged(Troubles()))
        runCurrent()
        assertTrue(store.snapshot.value.isCurrent)
    }

    @Test
    fun `gives up when the sign-in is refused`() = runTest {
        val store = newStore()
        val job = connect(store)
        val refused = PanelError.Unauthorized(PanelError.SignIn.Token)
        client.fail(refused)
        advanceTimeBy(5.minutes)
        assertEquals(Phase.Refused(refused), store.snapshot.value.phase)
        assertTrue(job.isCompleted)
        assertEquals(1, client.streams.size)
    }

    @Test
    fun `stopping keeps the state, but not as current`() = runTest {
        val store = newStore()
        connect(store).cancelAndJoin()
        assertEquals(Phase.Stopped, store.snapshot.value.phase)
        assertTrue(store.snapshot.value.run { state != null && !isCurrent })
        connect(store)
        assertEquals(2, client.streams.size)
    }

    @Test
    fun `merges activity without duplicates`() = runTest {
        client.recent = listOf(entry("a", 1), entry("b", 2), entry("c", 2))
        val store = newStore()
        connect(store)
        client.emit(PanelEvent.Happened(entry("b", 2)), PanelEvent.Happened(entry("d", 3)))
        runCurrent()
        assertEquals(
            listOf("d", "c", "b", "a"),
            store.snapshot.value.activity
                .map { it.event },
        )
    }

    @Test
    fun `reports only new events`() = runTest {
        val store = newStore()
        val seen = mutableListOf<PanelEvent>()
        backgroundScope.launch { store.events.collect { seen += it } }
        connect(store)
        assertTrue(seen.isEmpty())
        val event = PanelEvent.PartitionChanged(armed)
        client.emit(event)
        runCurrent()
        assertEquals(listOf<PanelEvent>(event), seen)
    }

    // What came of a command.

    private val arm = PanelCommand.Arm(1, ArmMode.Stay)

    @Test
    fun `confirms arming`() = runTest {
        val store = newStore()
        connect(store)
        client.onSend = { emit(PanelEvent.PartitionChanged(armed)) }
        assertEquals(CommandResult.Confirmed, store.perform(arm))
    }

    @Test
    fun `confirms when the answer overtakes the acknowledgment`() = runTest {
        val store = newStore()
        connect(store)
        client.onSend = {
            emit(PanelEvent.PartitionChanged(armed))
            store.snapshot.first { it.state!!.partitions[0].armed }
        }
        assertEquals(CommandResult.Confirmed, store.perform(arm))
        assertTrue(currentTime < 10_000)
    }

    @Test
    fun `reports refusals`() = runTest {
        val store = newStore()
        connect(store)
        client.emit(PanelEvent.PartitionChanged(armed))
        val cases = listOf(
            entry("invalid_access_code", 1) to CommandResult.Refused(Refusal.InvalidCode),
            entry("keypad_lockout", 1, partition = null) to CommandResult.Refused(Refusal.LockedOut),
            entry("invalid_access_code", 1, partition = 2) to CommandResult.Unconfirmed,
            entry("zone_open", 1, partition = null) to CommandResult.Unconfirmed,
        )
        for ((answer, expected) in cases) {
            client.onSend = { emit(PanelEvent.Happened(answer)) }
            assertEquals(expected, store.perform(PanelCommand.Disarm(1, "9999")), "$answer")
        }
    }

    @Test
    fun `confirms across a reconnect`() = runTest {
        val store = newStore()
        connect(store)
        client.onSend = { fail(unreachable(PanelError.Reason.ConnectionLost)) }
        val result = async { store.perform(arm) }
        advanceTimeBy(2.seconds)
        assertEquals(2, client.streams.size)
        client.emit(PanelEvent.State(ready.copy(partitions = listOf(armed))))
        assertEquals(CommandResult.Confirmed, result.await())
    }

    @Test
    fun `a rejected command fails and isn't repeated`() = runTest {
        val store = newStore()
        connect(store)
        val error = PanelError.Server(502, "rejected")
        client.onSend = { throw PanelException(error) }
        assertEquals(CommandResult.Failed(error), store.perform(arm))
        assertEquals(1, client.sent.size)
    }

    /** The panel acted, but dscd's answer got lost. */
    @Test
    fun `a lost acknowledgment isn't a failure`() = runTest {
        val store = newStore()
        connect(store)
        val errors = listOf(
            unreachable(PanelError.Reason.TimedOut),
            unreachable(PanelError.Reason.ConnectionLost),
            PanelError.Server(504, "no answer"),
            PanelError.Server(502, null),
            PanelError.Server(408, null),
        )
        for (error in errors) {
            client.sent.clear()
            client.onSend = {
                emit(PanelEvent.PartitionChanged(armed))
                throw PanelException(error)
            }
            assertEquals(CommandResult.Confirmed, store.perform(arm), "$error")
            client.onSend = { throw PanelException(error) }
            assertEquals(CommandResult.Unconfirmed, store.perform(PanelCommand.Disarm(1, "1234")), "$error")
            assertEquals(CommandResult.Unconfirmed, store.perform(PanelCommand.Panic(PanicType.Fire)), "$error")
            assertEquals(3, client.sent.size)
        }
    }

    @Test
    fun `a link known to be down is a failure`() = runTest {
        val store = newStore()
        connect(store)
        val error = PanelError.Server(503, "the IT-100 is not connected")
        val panic = PanelCommand.Panic(PanicType.Fire)
        client.onSend = { throw PanelException(error) }
        assertEquals(CommandResult.Unconfirmed, store.perform(panic))
        client.emit(PanelEvent.LinkChanged(Link(connected = false)))
        runCurrent()
        assertEquals(CommandResult.Failed(error), store.perform(panic))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DemoPanelClientTest {
    private class Demo(scope: TestScope) {
        val client = DemoPanelClient(scope.backgroundScope)
        val store = PanelStore(client)
        val state get() = checkNotNull(store.snapshot.value.state)
        val house get() = state.partitions[0].status
    }

    private fun demoTest(test: suspend TestScope.(Demo) -> Unit) = runTest {
        val demo = Demo(this)
        backgroundScope.launch { demo.store.run() }
        runCurrent()
        test(demo)
    }

    private val rightCode = PanelCommand.Disarm(1, DemoPanelClient.ACCESS_CODE)

    @Test
    fun `arms and disarms`() = demoTest { demo ->
        assertEquals(CommandResult.Confirmed, demo.store.perform(PanelCommand.Arm(1, ArmMode.Away)))
        assertEquals(Partition.Status.ExitDelay, demo.house)
        advanceTimeBy(16.seconds)
        assertEquals(Partition.Status.ArmedAway, demo.house)
        assertEquals(
            CommandResult.Refused(Refusal.InvalidCode),
            demo.store.perform(PanelCommand.Disarm(1, "9999")),
        )
        assertEquals(CommandResult.Confirmed, demo.store.perform(rightCode))
        assertEquals(Partition.Status.Ready, demo.house)
        assertTrue(demo.state.partitions[1].armed)
    }

    @Test
    fun `opening a door while armed raises the alarm`() = demoTest { demo ->
        assertEquals(CommandResult.Confirmed, demo.store.perform(PanelCommand.Arm(1, ArmMode.Night)))
        assertEquals(Partition.Status.ArmedStayInstant, demo.house)
        demo.client.toggle(DemoPanelClient.Happening.BackDoor)
        runCurrent()
        assertEquals(Partition.Status.EntryDelay, demo.house)
        advanceTimeBy(16.seconds)
        assertEquals(Partition.Status.Alarm, demo.house)
        assertEquals(listOf("Back Door"), demo.state.alarmZones.map { it.name })
        assertEquals(CommandResult.Confirmed, demo.store.perform(rightCode))
        assertEquals(Partition.Status.NotReady, demo.house)
        assertTrue(demo.state.alarmZones.isEmpty())
        assertEquals(
            CommandResult.Refused(Refusal.FailedToArm),
            demo.store.perform(PanelCommand.Arm(1, ArmMode.Away)),
        )
    }

    @Test
    fun `disarming cancels the exit delay`() = demoTest { demo ->
        demo.store.perform(PanelCommand.Arm(1, ArmMode.Stay))
        demo.store.perform(rightCode)
        advanceTimeBy(1.minutes)
        assertEquals(Partition.Status.Ready, demo.house)
    }

    @Test
    fun `the keypad takes the code`() = demoTest { demo ->
        for (key in "12") assertIs<CommandResult.Confirmed>(demo.store.perform(PanelCommand.Keys("$key")))
        runCurrent()
        assertTrue(
            demo.state.keypad.lcd[1]
                .endsWith("**  "),
        )
        for (key in "34") demo.store.perform(PanelCommand.Keys("$key"))
        advanceTimeBy(16.seconds)
        assertEquals(Partition.Status.ArmedAway, demo.house)
        demo.store.perform(PanelCommand.Panic(PanicType.Fire))
        runCurrent()
        assertEquals(Partition.Status.Alarm, demo.house)
    }
}
