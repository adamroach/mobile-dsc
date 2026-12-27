package io.github.adamroach.alarmpanel.panel

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlin.enums.EnumEntries
import kotlin.time.Instant

// The JSON model of dscd's API (go-dsc internal/view/model.go).

/** Reads dscd's JSON, including what a newer dscd may add to it. */
internal val DscdJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/** Everything dscd knows about the panel. */
@Serializable
public data class PanelState(
    val time: Instant,
    val link: Link,
    /** All 64 zones, in order. */
    val zones: List<Zone> = emptyList(),
    /** The partitions the panel has reported. */
    val partitions: List<Partition> = emptyList(),
    val keypad: Keypad = Keypad(),
    val troubles: Troubles = Troubles(),
    val thermostats: List<Thermostat> = emptyList(),
    val firmware: String? = null,
)

/** The connection between dscd and the IT-100. */
@Serializable
public data class Link(
    val connected: Boolean,
    /** When the link last went up or down, if it has since dscd started. */
    val since: Instant? = null,
    val error: String? = null,
)

@Serializable
public data class Zone(
    val number: Int,
    val name: String,
    /** Whether the zone has a real name, not just "Zone 7". */
    val named: Boolean = true,
    /** Whether the panel has reported the zone. */
    val seen: Boolean = true,
    val open: Boolean = false,
    val alarm: Boolean = false,
    val tamper: Boolean = false,
    val fault: Boolean = false,
    @SerialName("low_battery") val lowBattery: Boolean = false,
    /** When the zone last opened or closed, if known. */
    val changed: Instant? = null,
)

@Serializable
public data class Partition(
    val number: Int,
    val name: String,
    val named: Boolean = true,
    val status: Status,
    val ready: Boolean = false,
    @SerialName("ready_to_force_arm") val readyToForceArm: Boolean = false,
    val armed: Boolean = false,
    @SerialName("arm_mode") val armMode: String? = null,
    val alarm: Boolean = false,
    @SerialName("exit_delay") val exitDelay: Boolean = false,
    @SerialName("entry_delay") val entryDelay: Boolean = false,
    val trouble: Boolean = false,
    val lockout: Boolean = false,
    @SerialName("last_user") val lastUser: Int? = null,
    @SerialName("last_user_name") val lastUserName: String? = null,
    /** When the partition was last armed or disarmed, if known. */
    val changed: Instant? = null,
) {
    /** The most important thing about a partition, as dscd ranks them. */
    @Serializable(with = StatusSerializer::class)
    public enum class Status(internal val wire: String) {
        Alarm("alarm"),
        EntryDelay("entry_delay"),
        ExitDelay("exit_delay"),
        ArmedAway("armed_away"),
        ArmedStay("armed_stay"),
        ArmedAwayInstant("armed_zero_entry_away"),
        ArmedStayInstant("armed_zero_entry_stay"),
        Ready("ready"),
        ReadyToForceArm("ready_to_force_arm"),
        NotReady("not_ready"),

        /** One this version doesn't know. */
        Unknown(""),
    }
}

/** The virtual keypad's display and lights. */
@Serializable
public data class Keypad(
    /** Two lines of 16 characters. */
    val lcd: List<String> = listOf("", ""),
    /** ready, armed, memory, bypass, trouble, program, fire, backlight and ac. */
    val leds: Map<String, Led> = emptyMap(),
    val cursor: Cursor = Cursor(),
) {
    @Serializable(with = LedSerializer::class)
    public enum class Led(internal val wire: String) {
        Off("off"),
        On("on"),
        Flashing("flashing"),
    }

    @Serializable
    public data class Cursor(val type: Type = Type.Off, val line: Int = 0, val column: Int = 0) {
        @Serializable(with = CursorTypeSerializer::class)
        public enum class Type(internal val wire: String) {
            Off("off"),
            Underline("underline"),
            Block("block"),
        }
    }
}

@Serializable
public data class Troubles(val active: List<Trouble> = emptyList())

@Serializable
public data class Trouble(val id: String, val title: String)

/** One thermostat's readings, in the panel's units. */
@Serializable
public data class Thermostat(
    val number: Int,
    val indoor: Int,
    val outdoor: Int,
    @SerialName("cool_point") val coolPoint: Int,
    @SerialName("heat_point") val heatPoint: Int,
)

/** Something that happened, for the activity feed. */
@Serializable
public data class Activity(
    val time: Instant,
    /** What happened, e.g. zone_open or link_down. */
    val event: String,
    val code: Int? = null,
    val title: String,
    val severity: Severity = Severity.Info,
    val zone: Int? = null,
    @SerialName("zone_name") val zoneName: String? = null,
    val partition: Int? = null,
    @SerialName("partition_name") val partitionName: String? = null,
    val user: Int? = null,
    @SerialName("user_name") val userName: String? = null,
    /** Depends on the event. */
    val fields: JsonObject? = null,
) {
    @Serializable(with = SeveritySerializer::class)
    public enum class Severity(internal val wire: String) {
        Info("info"),
        Trouble("trouble"),
        Alarm("alarm"),
    }
}

/** An enum in dscd's words, where a word this version doesn't know becomes [fallback]. */
internal abstract class OpenEnumSerializer<E : Enum<E>>(
    name: String,
    entries: EnumEntries<E>,
    private val fallback: E,
    private val wire: (E) -> String,
) : KSerializer<E> {
    private val byWire = entries.associateBy(wire)

    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor(name, PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): E = byWire[decoder.decodeString()] ?: fallback

    override fun serialize(encoder: Encoder, value: E) = encoder.encodeString(wire(value))
}

internal object StatusSerializer : OpenEnumSerializer<Partition.Status>(
    "Partition.Status",
    Partition.Status.entries,
    Partition.Status.Unknown,
    Partition.Status::wire,
)

internal object LedSerializer : OpenEnumSerializer<Keypad.Led>(
    "Keypad.Led",
    Keypad.Led.entries,
    Keypad.Led.Off,
    Keypad.Led::wire,
)

internal object CursorTypeSerializer : OpenEnumSerializer<Keypad.Cursor.Type>(
    "Keypad.Cursor.Type",
    Keypad.Cursor.Type.entries,
    Keypad.Cursor.Type.Off,
    Keypad.Cursor.Type::wire,
)

internal object SeveritySerializer : OpenEnumSerializer<Activity.Severity>(
    "Activity.Severity",
    Activity.Severity.entries,
    Activity.Severity.Info,
    Activity.Severity::wire,
)
