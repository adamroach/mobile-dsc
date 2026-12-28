package io.github.adamroach.alarmpanel.panel

/** One item of dscd's event stream. */
public sealed interface PanelEvent {
    /** Everything: sent first, and again if dscd had to skip events. */
    public data class State(val state: PanelState) : PanelEvent

    public data class ZoneChanged(val zone: Zone) : PanelEvent

    public data class PartitionChanged(val partition: Partition) : PanelEvent

    public data class KeypadChanged(val keypad: Keypad) : PanelEvent

    public data class TroublesChanged(val troubles: Troubles) : PanelEvent

    public data class ThermostatChanged(val thermostat: Thermostat) : PanelEvent

    public data class LinkChanged(val link: Link) : PanelEvent

    public data class Happened(val activity: Activity) : PanelEvent

    /** Nothing changed, but dscd is still there. */
    public data object Ping : PanelEvent

    public companion object {
        /** Decodes an event, or returns null for a kind this version doesn't know. */
        internal fun decode(item: SseItem): PanelEvent? = when (item) {
            SseItem.Comment -> Ping
            is SseItem.Event -> when (item.name) {
                "state" -> State(DscdJson.decodeFromString(item.data))
                "zone" -> ZoneChanged(DscdJson.decodeFromString(item.data))
                "partition" -> PartitionChanged(DscdJson.decodeFromString(item.data))
                "keypad" -> KeypadChanged(DscdJson.decodeFromString(item.data))
                "troubles" -> TroublesChanged(DscdJson.decodeFromString(item.data))
                "thermostat" -> ThermostatChanged(DscdJson.decodeFromString(item.data))
                "link" -> LinkChanged(DscdJson.decodeFromString(item.data))
                "activity" -> Happened(DscdJson.decodeFromString(item.data))
                else -> null
            }
        }
    }
}

/** The state after what [event] changed. */
public operator fun PanelState.plus(event: PanelEvent): PanelState = when (event) {
    is PanelEvent.State -> event.state
    is PanelEvent.ZoneChanged -> copy(zones = zones.upsert(event.zone) { it.number })
    is PanelEvent.PartitionChanged -> copy(partitions = partitions.upsert(event.partition) { it.number })
    is PanelEvent.KeypadChanged -> copy(keypad = event.keypad)
    is PanelEvent.TroublesChanged -> copy(troubles = event.troubles)
    is PanelEvent.ThermostatChanged -> copy(thermostats = thermostats.upsert(event.thermostat) { it.number })
    is PanelEvent.LinkChanged -> copy(link = event.link)
    is PanelEvent.Happened, PanelEvent.Ping -> this
}

/** Replaces the item with the same number, or inserts it in order. */
private fun <T> List<T>.upsert(item: T, number: (T) -> Int): List<T> =
    (filterNot { number(it) == number(item) } + item).sortedBy(number)
