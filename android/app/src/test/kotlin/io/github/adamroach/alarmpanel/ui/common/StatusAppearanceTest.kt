package io.github.adamroach.alarmpanel.ui.common

import io.github.adamroach.alarmpanel.READY
import io.github.adamroach.alarmpanel.data.PanelStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class StatusAppearanceTest {
    private val asOf = Instant.fromEpochSeconds(1_800_000_000)
    private val status = PanelStatus(asOf, READY)

    /** However long after that the widget got it. */
    @Test
    fun `a status is old an hour after it was true`() {
        assertEquals(asOf + 1.hours, status.expires)
        assertFalse(status.isOld(asOf + 59.minutes))
        assertTrue(status.isOld(asOf + 1.hours))
    }

    @Test
    fun `a status from the future is old, unless the clock was only corrected`() {
        assertFalse(status.isOld(asOf - 5.seconds))
        assertTrue(status.isOld(asOf - 2.hours))
    }

    @Test
    fun `a problem doesn't become old`() {
        val problem = PanelStatus(asOf, problem = PanelStatus.Problem.Unreachable)
        assertNull(problem.expires)
        assertFalse(problem.isOld(asOf + 2.hours))
    }
}
