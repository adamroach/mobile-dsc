package io.github.adamroach.alarmpanel

import io.github.adamroach.alarmpanel.panel.CommandResult
import io.github.adamroach.alarmpanel.panel.PanelCommand
import io.github.adamroach.alarmpanel.panel.PanelError
import io.github.adamroach.alarmpanel.panel.PanelException
import io.github.adamroach.alarmpanel.panel.PanicType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.security.ProviderException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PanelSessionTest {
    private val fire = PanelCommand.Panic(PanicType.Fire)

    @Test
    fun `signing out finishes, though it closes the screen that asked`() = runTest {
        val fixture = Fixture(backgroundScope)
        runCurrent()
        assertIs<PanelSession.State.Connected>(fixture.session.state.value)
        val screen = launch { fixture.session.signOut() }
        runCurrent()
        screen.cancel()
        advanceUntilIdle()
        fixture.session.state.first { it == PanelSession.State.SignedOut }
        assertNull(fixture.configurationData.data.value)
        assertNull(fixture.vault.code)
    }

    /** Whatever follows the state, such as the widget, reads what is saved. */
    @Test
    fun `everything is erased by the time it says signed out`() = runTest {
        val fixture = Fixture(backgroundScope)
        runCurrent()
        launch { fixture.session.signOut() }
        fixture.session.state.first { it == PanelSession.State.SignedOut }
        assertNull(fixture.configurationData.data.value)
        assertNull(fixture.vault.code)
    }

    @Test
    fun `signing out works even if the storage or the Keystore doesn't`() = runTest {
        for (failure in listOf(IOException(), ProviderException())) {
            val fixture = Fixture(backgroundScope)
            runCurrent()
            fixture.configurationData.failure = failure
            fixture.settingsData.failure = IOException()
            fixture.session.signOut()
            assertEquals(PanelSession.State.SignedOut, fixture.session.state.value)
            assertFalse(fixture.hasKey, "what is left must be unreadable")
        }
    }

    @Test
    fun `connecting finishes, though the screen that asked closes`() = runTest {
        val fixture = Fixture(backgroundScope)
        runCurrent()
        val other = configuration("https://other.example.com")
        val screen = launch { fixture.session.connect(other) }
        runCurrent()
        screen.cancel()
        advanceUntilIdle()
        fixture.session.state.first { (it as? PanelSession.State.Connected)?.configuration == other }
        assertEquals(other, fixture.configurationData.data.value)
        assertNull(fixture.vault.code, "another server must not get this one's code")
    }

    @Test
    fun `a new token for the same server keeps the code`() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.session.connect(configuration(token = "new"))
        assertEquals("1234", fixture.vault.code)
    }

    @Test
    fun `a failed command is reported after its screen closed`() = runTest {
        val fixture = Fixture(backgroundScope)
        runCurrent()
        fixture.client.onSend = {
            delay(1.seconds)
            throw PanelException(PanelError.NotDscd)
        }
        val screen = launch { fixture.session.perform(fire) }
        runCurrent()
        screen.cancel()
        fixture.session.problem.first { it != null }
        assertEquals(Problem(fire, CommandResult.Failed(PanelError.NotDscd)), fixture.session.problem.value)
    }

    @Test
    fun `a command's failure is no problem of the next panel's`() = runTest {
        val fixture = Fixture(backgroundScope)
        runCurrent()
        fixture.client.onSend = {
            delay(1.seconds)
            throw PanelException(PanelError.NotDscd)
        }
        val command = launch { fixture.session.perform(fire) }
        runCurrent()
        fixture.session.signOut()
        command.join()
        assertNull(fixture.session.problem.value)
    }
}
