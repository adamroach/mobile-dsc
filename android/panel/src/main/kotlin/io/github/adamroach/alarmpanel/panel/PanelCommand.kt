package io.github.adamroach.alarmpanel.panel

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

public enum class ArmMode(internal val wire: String) {
    Stay("stay"),
    Away("away"),

    /** Stay, with no entry delay. */
    Night("night"),
}

public enum class PanicType(internal val wire: String) {
    Fire("fire"),
    Ambulance("ambulance"),
    Police("police"),
}

public sealed class PanelCommand {
    internal abstract val path: String
    internal abstract val body: JsonObject

    public data class Arm(val partition: Int, val mode: ArmMode) : PanelCommand() {
        override val path: String get() = "api/v1/partitions/$partition/arm"
        override val body: JsonObject get() = buildJsonObject { put("mode", mode.wire) }
    }

    public data class Disarm(val partition: Int, val code: String) : PanelCommand() {
        override val path: String get() = "api/v1/partitions/$partition/disarm"
        override val body: JsonObject get() = buildJsonObject { put("code", code) }
    }

    public data class Output(val partition: Int, val number: Int) : PanelCommand() {
        override val path: String get() = "api/v1/partitions/$partition/outputs/$number"
        override val body: JsonObject get() = buildJsonObject { }
    }

    /** Presses keys in turn, or holds a single key. */
    public data class Keys(val keys: String, val hold: Boolean = false) : PanelCommand() {
        override val path: String get() = "api/v1/keypad/keys"
        override val body: JsonObject get() = buildJsonObject {
            put("keys", keys)
            put("hold", hold)
        }
    }

    public data class Panic(val type: PanicType) : PanelCommand() {
        override val path: String get() = "api/v1/panic"
        override val body: JsonObject get() = buildJsonObject { put("type", type.wire) }
    }

    /** Final, so that access codes and keys (which may be a code) stay out of logs. */
    final override fun toString(): String = path

    public companion object {
        /** Whether [code] could be an access code: 4 or 6 digits. */
        public fun isValidCode(code: String): Boolean =
            (code.length == 4 || code.length == 6) && code.all { it in '0'..'9' }
    }
}
