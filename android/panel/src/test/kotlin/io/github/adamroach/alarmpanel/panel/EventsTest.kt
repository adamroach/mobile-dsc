package io.github.adamroach.alarmpanel.panel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SseReaderTest {
    @Test
    fun `splits events and reports comments`() {
        assertEquals(
            listOf(SseItem.Comment, SseItem.Event("zone", """{"a":1}"""), SseItem.Event("message", "x\ny")),
            sse("retry: 3000\n\n: ping\n\nevent: zone\ndata: {\"a\":1}\n\ndata:x\ndata: y\nid: 7\n\n"),
        )
    }

    @Test
    fun `lines end with LF or CRLF`() {
        for (end in listOf("\n", "\r\n")) {
            val text = listOf("event: a", "data: 1", "", "event: b", "data: 2", "", "").joinToString(end)
            assertEquals(listOf(SseItem.Event("a", "1"), SseItem.Event("b", "2")), sse(text))
        }
    }

    @Test
    fun `byte order mark and multibyte text`() {
        assertEquals(listOf<SseItem>(SseItem.Event("message", "Küche 🚪")), sse("\uFEFFdata: Küche 🚪\n\n"))
    }

    @Test
    fun `an incomplete event is held back`() {
        assertTrue(sse("event: a\ndata: 1\n").isEmpty())
    }

    @Test
    fun `an event name without data is dropped`() {
        assertEquals(listOf<SseItem>(SseItem.Event("message", "1")), sse("event: a\n\ndata: 1\n\n"))
    }
}

class PanelEventTest {
    /** Replays a captured session: arm, wrong code, alarm, disarm. */
    @Test
    fun `replays the capture`() {
        val events = sse(fixture("events.txt"))
            .filterIsInstance<SseItem.Event>()
            .map { assertNotNull(PanelEvent.decode(it)) }
        val start = assertIs<PanelEvent.State>(events.first()).state
        val states = events.drop(1).runningFold(start) { state, event -> state + event }
        val statuses = events.filterIsInstance<PanelEvent.PartitionChanged>().map { it.partition.status }
        val changes = statuses.filterIndexed { i, s -> i == 0 || statuses[i - 1] != s }
        assertEquals(
            listOf("not_ready", "ready", "exit_delay", "armed_stay", "alarm", "not_ready", "ready"),
            changes.map { it.wire },
        )
        val end = states.last()
        assertEquals(64, end.zones.size)
        assertEquals("User 1", end.partitions[0].lastUserName)
        assertEquals(1, end.troubles.active.size)
    }

    @Test
    fun `new items go in order`() {
        fun partition(n: Int, name: String) = PanelEvent.PartitionChanged(armed.copy(number = n, name = name))
        val s = ready.copy(partitions = emptyList()) +
            partition(2, "B") + partition(1, "A") + partition(3, "C") + partition(2, "B2")
        assertEquals(listOf("A", "B2", "C"), s.partitions.map { it.name })
    }

    @Test
    fun `unknown events are ignored`() {
        assertNull(PanelEvent.decode(SseItem.Event("weather", "{}")))
    }
}
