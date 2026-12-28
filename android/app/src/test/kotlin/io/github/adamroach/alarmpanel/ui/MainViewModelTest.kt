package io.github.adamroach.alarmpanel.ui

import io.github.adamroach.alarmpanel.Fixture
import io.github.adamroach.alarmpanel.LaunchRequest
import io.github.adamroach.alarmpanel.data.LocalNetwork
import io.github.adamroach.alarmpanel.panel.PanelSnapshot
import io.github.adamroach.alarmpanel.panel.ServerAddress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest : MainDispatcherTest() {
    private val isNeeded = CompletableDeferred<Boolean>()
    private val localNetwork = object : LocalNetwork {
        override suspend fun isNeededFor(address: ServerAddress) = isNeeded.await()
    }

    /** Whether the local network is to blame can take a name lookup, which is slow without a network. */
    @Test
    fun `a lost connection shows before its cause is known`() = runTest {
        val fixture = Fixture(backgroundScope)
        val viewModel = MainViewModel(fixture.session, localNetwork)
        backgroundScope.launch { fixture.session.follow() }
        runCurrent()
        fixture.client.goLive()
        runCurrent()
        assertTrue(viewModel.connection.value.snapshot.isCurrent)

        fixture.client.disconnect()
        runCurrent()
        val lost = viewModel.connection.value
        assertIs<PanelSnapshot.Phase.Reconnecting>(lost.snapshot.phase)
        assertFalse(lost.isBlocked)

        isNeeded.complete(true)
        runCurrent()
        assertTrue(viewModel.connection.value.isBlocked)
    }

    @Test
    fun `a shortcut is answered only by the panel it was for`() = runTest {
        val fixture = Fixture(backgroundScope)
        val viewModel = MainViewModel(fixture.session, localNetwork)
        runCurrent()
        viewModel.request(LaunchRequest.Disarm)
        assertEquals(LaunchRequest.Disarm, viewModel.launchRequest.value)
        viewModel.disarm(1)
        viewModel.request(LaunchRequest.Disarm)
        fixture.session.signOut()
        runCurrent()
        assertNull(viewModel.launchRequest.value)
        assertNull(viewModel.disarming.value)
    }

    @Test
    fun `a shortcut used while signed out is forgotten`() = runTest {
        val fixture = Fixture(backgroundScope, saved = null)
        val viewModel = MainViewModel(fixture.session, localNetwork)
        // The app is still reading what is saved.
        viewModel.request(LaunchRequest.Disarm)
        runCurrent()
        assertNull(viewModel.launchRequest.value)
    }
}
