package io.github.adamroach.alarmpanel.ui.keypad

import io.github.adamroach.alarmpanel.Fixture
import io.github.adamroach.alarmpanel.Problem
import io.github.adamroach.alarmpanel.panel.CommandResult
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanelError
import io.github.adamroach.alarmpanel.panel.PanelException
import io.github.adamroach.alarmpanel.panel.PanicType
import io.github.adamroach.alarmpanel.ui.MainDispatcherTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class KeypadViewModelTest : MainDispatcherTest() {
    private val fire = PanelCommand.Panic(PanicType.Fire)

    /** As if the connection was lost while the person was asked to confirm. */
    private fun TestScope.loseConnection(fixture: Fixture) {
        backgroundScope.launch { fixture.session.follow() }
        runCurrent()
        fixture.client.goLive()
        runCurrent()
        fixture.client.disconnect()
        runCurrent()
        assertFalse(fixture.session.snapshot.value.isCurrent)
    }

    @Test
    fun `a confirmed alarm is still tried after the connection was lost`() = runTest {
        val fixture = Fixture(backgroundScope)
        val viewModel = KeypadViewModel(fixture.session, backgroundScope)
        loseConnection(fixture)
        viewModel.panic(PanicType.Fire)
        runCurrent()
        assertEquals(listOf<PanelCommand>(fire), fixture.client.sent)
        assertEquals(PanicProgress.Sent, viewModel.panics.value[PanicType.Fire])
    }

    @Test
    fun `an alarm that can't be sent says so`() = runTest {
        val fixture = Fixture(backgroundScope)
        val viewModel = KeypadViewModel(fixture.session, backgroundScope)
        loseConnection(fixture)
        val error = PanelError.Unreachable(PanelError.Reason.CannotConnect)
        fixture.client.onSend = { throw PanelException(error) }
        viewModel.panic(PanicType.Fire)
        runCurrent()
        assertEquals(Problem(fire, CommandResult.Failed(error)), fixture.session.problem.value)
        assertNull(viewModel.panics.value[PanicType.Fire])
    }

    /** Unlike an alarm: late, they could mean something else. */
    @Test
    fun `keys are dropped once the connection is lost`() = runTest {
        val fixture = Fixture(backgroundScope)
        val viewModel = KeypadViewModel(fixture.session, backgroundScope)
        loseConnection(fixture)
        viewModel.press('1', isHeld = false)
        runCurrent()
        assertEquals(emptyList(), fixture.client.sent)
    }
}
