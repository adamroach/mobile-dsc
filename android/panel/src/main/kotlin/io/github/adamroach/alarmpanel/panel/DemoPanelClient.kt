package io.github.adamroach.alarmpanel.panel

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * A pretend panel in memory, with every feature, for trying the app without a server.
 *
 * @param scope runs the exit and entry delays.
 */
public class DemoPanelClient(
    private val scope: CoroutineScope,
    private val delay: Duration = 15.seconds,
    private val clock: Clock = Clock.System,
) : PanelClient {
    /** Something a person can make happen in the pretend house. */
    public enum class Happening { BackDoor, PowerFailure }

    private val lock = Any()

    // All guarded by lock.
    private var current: PanelState
    private val history: MutableList<Activity>
    private val watchers = mutableSetOf<SendChannel<PanelEvent>>()

    /** The exit or entry delay running on each partition. */
    private val delays = mutableMapOf<Int, Job>()
    private var typed = ""

    init {
        val now = clock.now()
        current = PanelState(
            time = now,
            link = Link(connected = true, since = now - 3.days),
            zones = List(ZONES) { i ->
                val name = zoneNames.getOrNull(i)
                Zone(
                    number = i + 1,
                    name = name ?: "Zone ${i + 1}",
                    named = name != null,
                    lowBattery = i + 1 == BEDROOM_WINDOW,
                    changed = name?.let { now - (1500 * (i * i + 1)).seconds },
                )
            },
            partitions = listOf(
                Partition(
                    HOUSE,
                    "House",
                    status = Partition.Status.Ready,
                    ready = true,
                    lastUserName = "Alex",
                    changed = now - 3.hours,
                ),
                Partition(
                    WORKSHOP,
                    "Workshop",
                    status = Partition.Status.ArmedAway,
                    armed = true,
                    armMode = "away",
                    lastUserName = "Sam",
                    changed = now - 20.hours,
                ),
            ),
            keypad = keypad("System is Ready", "to Arm", ready = true),
            thermostats = listOf(Thermostat(1, indoor = 21, outdoor = 4, coolPoint = 25, heatPoint = 20)),
            firmware = "Demo",
        )
        val (house, workshop) = current.partitions
        val frontDoor = current.zones.first()
        history = mutableListOf(
            entry("user_closing", now - 20.hours, partition = workshop, user = "Sam"),
            entry("user_opening", now - 3.hours, partition = house, user = "Alex"),
            entry("zone_open", now - 1560.seconds, zone = frontDoor),
            entry("zone_restored", now - 1500.seconds, zone = frontDoor),
        )
    }

    override suspend fun state(): PanelState = synchronized(lock) { current }

    override suspend fun activity(): List<Activity> = synchronized(lock) { history.toList() }

    override fun events(): Flow<PanelEvent> = callbackFlow {
        synchronized(lock) {
            trySend(PanelEvent.State(current))
            watchers += channel
        }
        awaitClose { synchronized(lock) { watchers -= channel } }
    }.buffer(Channel.UNLIMITED)

    override suspend fun send(command: PanelCommand): Unit = synchronized(lock) {
        when (command) {
            is PanelCommand.Arm -> arm(command.partition, command.mode)
            is PanelCommand.Disarm -> {
                if (!PanelCommand.isValidCode(command.code)) fail(400, "code must be 4 or 6 digits")
                disarm(command.partition, command.code)
            }
            is PanelCommand.Output -> record(
                "command_output",
                "Command output ${command.number}",
                partition = partition(command.partition),
            )
            is PanelCommand.Keys -> press(command.keys, command.hold)
            is PanelCommand.Panic -> {
                record("panic_key_alarm", "${command.type.name} alarm", Activity.Severity.Alarm)
                raiseAlarm(HOUSE)
            }
        }
    }

    // What happens in the house.

    public fun toggle(happening: Happening): Unit = synchronized(lock) {
        when (happening) {
            Happening.BackDoor -> setOpen(BACK_DOOR, !zone(BACK_DOOR).open)
            Happening.PowerFailure -> if (current.troubles.active.isEmpty()) {
                update(PanelEvent.TroublesChanged(Troubles(listOf(Trouble("ac", "AC power failure")))))
                record("panel_ac_trouble", "AC power failure", Activity.Severity.Trouble)
            } else {
                update(PanelEvent.TroublesChanged(Troubles()))
                record("panel_ac_restore", "AC power restored")
            }
        }
    }

    private fun setOpen(number: Int, open: Boolean) {
        val zone = zone(number).copy(open = open, changed = clock.now())
        update(PanelEvent.ZoneChanged(zone))
        record(if (open) "zone_open" else "zone_restored", zone = zone)
        val p = current.partitions.first { number in covers(it.number) }
        if (p.armed && open && !p.alarm && !p.entryDelay) {
            change(p.number) { it.copy(entryDelay = true) }
            record("entry_delay_in_progress", partition = p)
            after(p.number) { entryDelayEnded(p.number, number) }
        } else if (!p.canDisarm) {
            change(p.number) { it }
        }
    }

    private fun entryDelayEnded(partition: Int, zoneNumber: Int) {
        val zone = zone(zoneNumber).copy(alarm = true)
        update(PanelEvent.ZoneChanged(zone))
        record("zone_alarm", severity = Activity.Severity.Alarm, zone = zone)
        raiseAlarm(partition)
    }

    private fun raiseAlarm(number: Int) {
        change(number) { it.copy(alarm = true, entryDelay = false) }
        record("partition_in_alarm", severity = Activity.Severity.Alarm, partition = partition(number))
    }

    private fun arm(number: Int, mode: ArmMode) {
        val p = partition(number)
        when {
            !p.ready || p.canDisarm -> record("fail_to_arm", "Fail to arm", Activity.Severity.Trouble, partition = p)
            mode == ArmMode.Night -> armed(number, mode)
            else -> {
                change(number) { it.copy(exitDelay = true) }
                record("exit_delay_in_progress", partition = p)
                after(number) { armed(number, mode) }
            }
        }
    }

    private fun armed(number: Int, mode: ArmMode) {
        val name = when (mode) {
            ArmMode.Away -> "away"
            ArmMode.Stay -> "stay"
            ArmMode.Night -> "zero_entry_stay"
        }
        change(number) {
            it.copy(exitDelay = false, armed = true, armMode = name, lastUserName = null, changed = clock.now())
        }
        record(
            "partition_armed",
            partition = partition(number),
            fields = buildJsonObject { put("Mode", name.replace('_', '-')) },
        )
    }

    private fun disarm(number: Int, code: String) {
        val p = partition(number)
        if (code != ACCESS_CODE) {
            record("invalid_access_code", "Invalid access code", Activity.Severity.Trouble, partition = p)
            return
        }
        delays.remove(number)?.cancel()
        current.zones.filter { it.alarm && it.number in covers(number) }.forEach {
            update(PanelEvent.ZoneChanged(it.copy(alarm = false)))
        }
        change(number) {
            it.copy(
                armed = false,
                armMode = null,
                alarm = false,
                exitDelay = false,
                entryDelay = false,
                lastUserName = "Alex",
                changed = clock.now(),
            )
        }
        record("user_opening", partition = p, user = "Alex")
    }

    /** Shows typed digits as stars, and takes the access code as a toggle. */
    private fun press(keys: String, hold: Boolean) {
        if (hold) {
            if (keys == "a") arm(HOUSE, ArmMode.Stay)
            if (keys == "b") arm(HOUSE, ArmMode.Away)
            return
        }
        for (key in keys) {
            typed = if (key == '#') "" else typed + key
            if (typed == ACCESS_CODE) {
                typed = ""
                if (partition(HOUSE).canDisarm) disarm(HOUSE, ACCESS_CODE) else arm(HOUSE, ArmMode.Away)
            }
            if (typed.length >= LCD_WIDTH) typed = ""
        }
        refreshKeypad()
    }

    // Plumbing.

    private fun zone(number: Int) = current.zones[number - 1]

    private fun partition(number: Int): Partition = current.partitions.find { it.number == number }
        ?: fail(404, "the panel hasn't reported partition $number")

    private fun fail(status: Int, message: String): Nothing =
        throw PanelException(PanelError.Server(status, message))

    /** Changes a partition, and works out what follows from its flags. */
    private fun change(number: Int, edit: (Partition) -> Partition) {
        val p = edit(partition(number))
        val isOpen = current.zones.any { it.open && it.number in covers(number) }
        val ready = !p.armed && !p.alarm && !isOpen
        val status = when {
            p.alarm -> Partition.Status.Alarm
            p.entryDelay -> Partition.Status.EntryDelay
            p.exitDelay -> Partition.Status.ExitDelay
            p.armed -> Partition.Status.entries.first { it.wire == "armed_${p.armMode}" }
            ready -> Partition.Status.Ready
            else -> Partition.Status.NotReady
        }
        update(PanelEvent.PartitionChanged(p.copy(ready = ready, status = status)))
        if (number == HOUSE) refreshKeypad()
    }

    private fun refreshKeypad() {
        val p = partition(HOUSE)
        val new = when {
            typed.isNotEmpty() -> keypad(
                "Enter Your",
                "Access Code ${"*".repeat(typed.length.coerceAtMost(4))}",
                ready = p.ready,
                armed = p.armed,
            )
            p.alarm -> keypad("Alarm Occurred", "< > for Details", armed = p.armed)
            p.entryDelay -> keypad("Entry Delay", "Enter Your Code", armed = true)
            p.exitDelay -> keypad("Exit Delay", "in Progress", ready = true)
            p.armed -> keypad("System Armed", if (p.armMode == "away") "in Away Mode" else "in Stay Mode", armed = true)
            p.ready -> keypad("System is Ready", "to Arm", ready = true)
            else -> keypad("Secure System", "Before Arming")
        }
        if (new != current.keypad) update(PanelEvent.KeypadChanged(new))
    }

    private fun after(partition: Int, action: () -> Unit) {
        delays.remove(partition)?.cancel()
        delays[partition] = scope.launch {
            val self = coroutineContext[Job]
            delay(delay)
            synchronized(lock) {
                // Disarming may have come just before the lock.
                if (delays[partition] == self) {
                    delays -= partition
                    action()
                }
            }
        }
    }

    private fun update(event: PanelEvent) {
        current = (current + event).copy(time = clock.now())
        watchers.forEach { it.trySend(event) }
    }

    private fun record(
        event: String,
        title: String = "",
        severity: Activity.Severity = Activity.Severity.Info,
        zone: Zone? = null,
        partition: Partition? = null,
        user: String? = null,
        fields: JsonObject? = null,
    ) {
        val activity = entry(event, clock.now(), title, severity, zone, partition, user).copy(fields = fields)
        history += activity
        update(PanelEvent.Happened(activity))
    }

    public companion object {
        public const val ACCESS_CODE: String = "1234"
        public const val BACK_DOOR: Int = 3

        private const val BEDROOM_WINDOW = 7
        private const val HOUSE = 1
        private const val WORKSHOP = 2
        private const val ZONES = 64
        private const val LCD_WIDTH = 16

        private val zoneNames = listOf(
            "Front Door",
            "Garage Door",
            "Back Door",
            "Kitchen Window",
            "Living Room Motion",
            "Basement Smoke",
            "Bedroom Window",
            "Patio Door",
            "Workshop Door",
            "Workshop Motion",
        )

        /** The zones a partition covers. */
        private fun covers(partition: Int) = if (partition == HOUSE) 1..8 else 9..ZONES

        private fun keypad(top: String, bottom: String, ready: Boolean = false, armed: Boolean = false): Keypad {
            fun led(on: Boolean) = if (on) Keypad.Led.On else Keypad.Led.Off
            return Keypad(
                lcd = listOf(top.padEnd(LCD_WIDTH), bottom.padEnd(LCD_WIDTH)),
                leds = mapOf("ready" to led(ready), "armed" to led(armed), "ac" to Keypad.Led.On),
            )
        }

        private fun entry(
            event: String,
            time: Instant,
            title: String = "",
            severity: Activity.Severity = Activity.Severity.Info,
            zone: Zone? = null,
            partition: Partition? = null,
            user: String? = null,
        ) = Activity(
            time = time,
            event = event,
            title = title,
            severity = severity,
            zone = zone?.number,
            zoneName = zone?.name,
            partition = partition?.number,
            partitionName = partition?.name,
            userName = user,
        )
    }
}
