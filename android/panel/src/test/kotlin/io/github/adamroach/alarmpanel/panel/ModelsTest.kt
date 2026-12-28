package io.github.adamroach.alarmpanel.panel

import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The fixtures were captured from dscd with it100sim. */
class ModelsTest {
    @Test
    fun `decodes the state`() {
        val s = DscdJson.decodeFromString<PanelState>(fixture("state.json"))
        assertEquals((1..64).toList(), s.zones.map { it.number })
        assertTrue(s.zones[2].name == "Back Door" && s.zones[2].alarm)
        assertTrue(s.zones[3].tamper && s.zones[3].changed == null)
        assertEquals(Partition.Status.Alarm, s.partitions[0].status)
        assertEquals("stay", s.partitions[0].armMode)
        assertEquals(listOf("ac"), s.troubles.active.map { it.id })
        assertEquals(listOf("System Ready Ent", "er Your Code    "), s.keypad.lcd)
        assertEquals("010102", s.firmware)
    }

    @Test
    fun `decodes activity`() {
        val a = DscdJson.decodeFromString<List<Activity>>(fixture("activity.json"))
        assertEquals("partition_in_alarm" to Activity.Severity.Alarm, a.last().run { event to severity })
        val armed = a.first { it.event == "partition_armed" }
        assertEquals(
            "stay",
            armed.fields
                ?.get("Mode")
                ?.jsonPrimitive
                ?.content,
        )
    }

    @Test
    fun `parses times as Go writes them`() {
        val whole = Instant.fromEpochSeconds(1_798_383_559)
        val times = mapOf(
            "2026-12-27T14:59:19Z" to 0,
            "2026-12-27T08:59:19-06:00" to 0,
            "2026-12-27T14:59:19.5Z" to 500_000_000,
            "2026-12-27T08:59:19.75871-06:00" to 758_710_000,
            "2026-12-27T14:59:19.123456789Z" to 123_456_789,
        )
        for ((text, nanos) in times) {
            val link = DscdJson.decodeFromString<Link>("""{"connected":true,"since":"$text"}""")
            assertEquals(Instant.fromEpochSeconds(whole.epochSeconds, nanos), link.since, text)
        }
        for (text in listOf("", "yesterday", "2026-12-27T14:59:19.Z", "2026-12-27")) {
            assertFails(text) { DscdJson.decodeFromString<Link>("""{"connected":true,"since":"$text"}""") }
        }
    }

    @Test
    fun `a newer dscd's values decode`() {
        val p = DscdJson.decodeFromString<Partition>(
            """{"number":1,"name":"Home","named":true,"status":"armed_by_robot","armed":true,"new_field":[1]}""",
        )
        assertEquals(Partition.Status.Unknown, p.status)
        val k = DscdJson.decodeFromString<Keypad>("""{"leds":{"ready":"purple","ac":"on"},"cursor":{"type":"beam"}}""")
        assertEquals(mapOf("ready" to Keypad.Led.Off, "ac" to Keypad.Led.On), k.leds)
        assertEquals(Keypad.Cursor.Type.Off, k.cursor.type)
    }
}

class SummaryTest {
    private val now = Instant.fromEpochSeconds(1_000_000)

    private fun zone(secondsAgo: Int, open: Boolean = false) =
        Zone(1, "Z", open = open, changed = now - secondsAgo.seconds)

    @Test
    fun `recency fades`() {
        assertEquals(1f, zone(10).recency(now))
        assertEquals(0f, zone(12.hours.inWholeSeconds.toInt()).recency(now))
        assertEquals(0f, zone(10, open = true).recency(now))
        val steps = listOf(120, 600, 3600, 6 * 3600).map { zone(it).recency(now) }
        assertEquals(steps.sortedDescending(), steps)
        assertTrue(steps.all { it > 0 && it < 1 })
    }

    @Test
    fun `summarizes the most urgent`() {
        assertEquals(Summary.Ready, ready.summary)
        val shop = Partition(2, "Shop", status = Partition.Status.ArmedAway, armed = true)
        val both = ready.copy(partitions = ready.partitions + shop)
        assertEquals(Summary.PartlyArmed, both.summary)
        val alarm = both.copy(partitions = listOf(both.partitions[0].copy(alarm = true), shop))
        assertEquals(Summary.Alarm, alarm.summary)
        assertEquals(Summary.Offline, alarm.copy(link = Link(connected = false)).summary)
        assertEquals(Summary.Unknown, ready.copy(partitions = emptyList()).summary)
    }

    @Test
    fun `hides unnamed zones unless they matter`() {
        val zones = listOf(
            Zone(1, "Door"),
            Zone(2, "Zone 2", named = false),
            Zone(3, "Zone 3", named = false, open = true),
        )
        val s = ready.copy(zones = zones)
        assertEquals(listOf(1, 3), s.listedZones().map { it.number })
        assertEquals(3, s.listedZones(includingUnnamed = true).size)
        assertEquals(3, s.copy(zones = zones.map { it.copy(named = false) }).listedZones().size)
    }

    @Test
    fun `explains trouble only when it's known`() {
        val s = ready.copy(partitions = listOf(ready.partitions[0].copy(trouble = true)))
        assertEquals(1, s.unexplainedTrouble.size)
        assertTrue(s.copy(troubles = Troubles(listOf(Trouble("ac", "AC")))).unexplainedTrouble.isEmpty())
    }
}

class ServerAddressTest {
    @Test
    fun `normalizes what was typed`() {
        val addresses = mapOf(
            "example.net/alarm" to "https://example.net/alarm/",
            " https://Example.net/alarm// " to "https://example.net/alarm/",
            "https://example.net" to "https://example.net/",
            "https://me:secret@example.net/?q=1#x" to "https://example.net/",
            "192.168.1.5:8080" to "http://192.168.1.5:8080/",
            "alarm.local" to "http://alarm.local/",
            "pi:8080" to "http://pi:8080/",
            "http://[::1]:8080" to "http://[::1]:8080/",
        )
        for ((typed, url) in addresses) assertEquals(url, address(typed).toString(), typed)
    }

    @Test
    fun `rejects what isn't an address`() {
        for (text in listOf("", "  ", "ftp://example.net", "https://", "not a url")) {
            assertEquals(ServerAddress.ParseResult.Invalid, ServerAddress.parse(text), text)
        }
    }

    @Test
    fun `rejects cleartext to public hosts`() {
        for (text in listOf("http://example.net", "http://192.168.1.5.example.net", "http://local.example")) {
            assertEquals(ServerAddress.ParseResult.Insecure, ServerAddress.parse(text), text)
        }
        assertNull(ServerAddress.parseOrNull("http://example.net"))
    }

    @Test
    fun `knows what is sent in the clear`() {
        val addresses = mapOf(
            "http://127.0.0.1:8080" to false,
            "http://localhost" to false,
            "http://[::1]" to false,
            "http://192.168.1.5" to true,
            "https://example.net" to false,
        )
        for ((text, cleartext) in addresses) assertEquals(cleartext, address(text).isCleartext, text)
    }

    @Test
    fun `endpoints keep the prefix`() {
        assertEquals(
            "https://example.net/alarm/api/v1/state",
            address("https://example.net/alarm").endpoint("api/v1/state").toString(),
        )
    }
}

class SecretsTest {
    @Test
    fun `printing hides secrets`() {
        val c = Credentials("s3cret", Credentials.Basic("me", "s3cret"))
        val text = listOf(
            c,
            c.basic,
            ServerConfiguration(address("example.net"), c),
            PanelCommand.Disarm(1, "987654"),
            PanelCommand.Keys("987654"),
        ).toString()
        assertTrue("s3cret" !in text && "987654" !in text, text)
    }

    @Test
    fun `validates codes`() {
        val codes = mapOf(
            "1234" to true,
            "123456" to true,
            "12345" to false,
            "" to false,
            "12a4" to false,
            "١٢٣٤" to false,
        )
        for ((code, valid) in codes) assertEquals(valid, PanelCommand.isValidCode(code), code)
    }
}
