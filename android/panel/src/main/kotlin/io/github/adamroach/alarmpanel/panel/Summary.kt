package io.github.adamroach.alarmpanel.panel

import kotlin.math.ln
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

// What the state means to a person, as in dscd's dashboard (go-dsc internal/httpapi/web/app.js).

public val Zone.needsAttention: Boolean get() = alarm || tamper || fault || lowBattery

/**
 * How recently a closed zone was open, from 1 (the last minute) to 0 (12 hours ago or unknown),
 * falling evenly on a logarithmic scale.
 */
public fun Zone.recency(now: Instant): Float {
    if (!seen || open || changed == null) return 0f
    val full = 1.minutes
    val gone = 12.hours
    val age = (now - changed).coerceAtLeast(full)
    return if (age >= gone) 0f else (1 - ln(age / full) / ln(gone / full)).toFloat()
}

/** Whether there is something to disarm: it's armed, arming or in alarm. */
public val Partition.canDisarm: Boolean get() = armed || alarm || exitDelay || entryDelay

public val Partition.canArm: Boolean get() = !canDisarm && (ready || readyToForceArm)

/** The system as a whole, most urgent first. */
public enum class Summary {
    /** dscd or the IT-100 can't reach the panel, so nothing here is live. */
    Offline,

    /** The panel hasn't reported its partitions yet. */
    Unknown,
    Alarm,
    EntryDelay,
    ExitDelay,
    Armed,
    PartlyArmed,
    Ready,
    NotReady,
}

public val PanelState.summary: Summary
    get() = when {
        !isReachable -> Summary.Offline
        partitions.isEmpty() -> Summary.Unknown
        partitions.any { it.alarm } -> Summary.Alarm
        partitions.any { it.entryDelay } -> Summary.EntryDelay
        partitions.any { it.exitDelay } -> Summary.ExitDelay
        partitions.all { it.armed } -> Summary.Armed
        partitions.any { it.armed } -> Summary.PartlyArmed
        partitions.all { it.ready } -> Summary.Ready
        else -> Summary.NotReady
    }

/**
 * Whether changes at the panel get through to dscd. With a Keybus fault the IT-100 answers, but
 * knows nothing new.
 */
public val PanelState.isReachable: Boolean get() = link.connected && !hasKeybusFault

public val PanelState.hasKeybusFault: Boolean get() = troubles.active.any { it.id == "keybus" }

/** Whether the panel has reported any zone. Until then, no open zones doesn't mean everything is closed. */
public val PanelState.hasReportedZones: Boolean get() = zones.any { it.seen }

public val PanelState.openZones: List<Zone> get() = zones.filter { it.open }

public val PanelState.alarmZones: List<Zone> get() = zones.filter { it.alarm }

/**
 * Zones worth listing. Once any zone has a real name, the unnamed ones are probably unused, and
 * show only when something is up with them.
 */
public fun PanelState.listedZones(includingUnnamed: Boolean = false): List<Zone> =
    if (includingUnnamed || zones.none { it.named }) {
        zones.filter { it.seen || it.named }
    } else {
        zones.filter { it.named || it.open || it.needsAttention }
    }

/**
 * Partitions whose trouble light is on although the IT-100 reported no trouble. Pressing *2 on the
 * keypad shows what it is.
 */
public val PanelState.unexplainedTrouble: List<Partition>
    get() {
        val explained = troubles.active.isNotEmpty() || zones.any { it.lowBattery || it.tamper || it.fault }
        return if (explained) emptyList() else partitions.filter { it.trouble }
    }
