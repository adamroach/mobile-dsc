package io.github.adamroach.alarmpanel

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.adamroach.alarmpanel.data.PanelStatus
import io.github.adamroach.alarmpanel.panel.Credentials
import io.github.adamroach.alarmpanel.panel.ServerAddress
import io.github.adamroach.alarmpanel.panel.ServerConfiguration
import io.github.adamroach.alarmpanel.ui.common.appearance
import io.github.adamroach.alarmpanel.ui.common.detail
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.minutes

/** What the widget and the tile say, with the app closed. Needs the development backend, like [SetupTest]. */
@RunWith(AndroidJUnit4::class)
class StatusTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val container = (context.applicationContext as AlarmPanelApp).container

    private fun fetch(url: String, token: String): PanelStatus = runBlocking {
        val address = checkNotNull(ServerAddress.parseOrNull(url))
        container.configurations.save(ServerConfiguration(address, Credentials(token)))
        container.settings.setUsesDemo(false)
        container.statusSource.fetch()
    }

    private fun PanelStatus.title() = context.getString(appearance(asOf).title)

    @After
    fun signOut() = runBlocking { container.session.signOut() }

    @Test
    fun showsTheServersStatusUntilItIsOld() {
        val status = fetch("http://127.0.0.1:18080", "development-token")
        assertNotNull(status.state)
        val later = status.asOf + 61.minutes
        assertEquals("Out of Date", context.getString(status.appearance(later).title))
        assertEquals("Last known: ${status.title()}", context.detail(status, later))
    }

    @Test
    fun saysWhyThereIsNoStatus() {
        assertEquals("Signed Out", fetch("http://127.0.0.1:18080", "wrong-token-wrong").title())
        assertEquals("Can’t Connect", fetch("http://127.0.0.1:1", "development-token").title())
        runBlocking { container.session.signOut() }
        assertEquals("Not Set Up", runBlocking { container.statusSource.fetch() }.title())
    }
}
