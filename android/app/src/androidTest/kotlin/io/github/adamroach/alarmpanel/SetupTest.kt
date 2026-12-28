package io.github.adamroach.alarmpanel

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Needs the development backend, reached through `adb reverse`; `make test-ui` sees to both. */
@RunWith(AndroidJUnit4::class)
class SetupTest : AppTest(inDemo = false) {
    private fun submit(tag: String, text: String) {
        waitFor(hasTestTag(tag))
        tag(tag).performScrollTo().performTextReplacement(text)
        tag(tag).performImeAction()
    }

    private fun waitForError(text: String) =
        waitFor(hasTestTag("setup.error") and hasText(text, substring = true), timeout = 15_000)

    @Test
    fun explainsWhatIsWrong() {
        submit("setup.address", "not an address")
        waitForError("isn’t a valid")
        submit("setup.address", "http://example.net")
        waitForError("Use an https address")
        submit("setup.address", "127.0.0.1:1")
        waitForError("isn’t answering")
    }

    /** The server needs both sign-ins, and setup finds that out in turn. */
    @Test
    fun discoversWhatTheServerNeeds() {
        submit("setup.address", "127.0.0.1:18082/alarm")
        waitForError("needs a user name and password")
        type("setup.username", "dev")
        submit("setup.password", "development")
        waitForError("needs its access token")
        submit("setup.token", "wrong-token-wrong")
        waitForError("didn’t accept the token")
        submit("setup.token", "development-token")
        waitFor(hasTestTag("partition.1.status"), timeout = 15_000)

        val saved = runBlocking { container.configurations.configuration.first() }
        assertEquals("http://127.0.0.1:18082/alarm/", saved?.address.toString())
        assertEquals("development-token", saved?.credentials?.token)
    }

    /** Erasing takes longer than the screen that asks for it lasts. */
    @Test
    fun signingOutErasesTheSignIn() {
        submit("setup.address", "127.0.0.1:18080")
        waitForError("needs its access token")
        submit("setup.token", "development-token")
        waitFor(hasTestTag("partition.1.status"), timeout = 15_000)
        tag("settings").performClick()
        tag("settings.signOut").performScrollTo().performClick()
        tag("settings.confirmSignOut").performClick()
        waitFor(hasTestTag("setup.address"))
        assertNull(runBlocking { container.configurations.configuration.first() })
    }
}
