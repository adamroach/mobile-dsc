package io.github.adamroach.alarmpanel.panel

import okio.Buffer
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

internal fun fixture(name: String): String =
    checkNotNull(ModelsTest::class.java.getResource("/$name")) { "no fixture $name" }.readText()

internal fun sse(text: String): List<SseItem> {
    val reader = SseReader(Buffer().writeUtf8(text))
    return generateSequence { reader.next() }.toList()
}

internal fun address(text: String): ServerAddress = checkNotNull(ServerAddress.parseOrNull(text)) { text }

internal suspend fun assertPanelError(expected: PanelError, message: String? = null, block: suspend () -> Unit) {
    val e = assertFailsWith<PanelException>(message) { block() }
    assertEquals(expected, e.error, message)
}

internal fun unreachable(reason: PanelError.Reason) = PanelError.Unreachable(reason)

internal val ready = PanelState(
    time = Instant.fromEpochSeconds(0),
    link = Link(connected = true),
    zones = listOf(Zone(1, "Door")),
    partitions = listOf(Partition(1, "Home", status = Partition.Status.Ready, ready = true)),
)
internal val armed = Partition(1, "Home", status = Partition.Status.ArmedStay, armed = true)

internal fun entry(event: String, seconds: Long, partition: Int? = 1) =
    Activity(Instant.fromEpochSeconds(seconds), event, title = event, partition = partition)
