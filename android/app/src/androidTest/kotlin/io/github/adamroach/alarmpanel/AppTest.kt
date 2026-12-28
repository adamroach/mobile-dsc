package io.github.adamroach.alarmpanel

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.ExternalResource

/** Drives the app, which starts signed out, or in the demo. */
abstract class AppTest(private val inDemo: Boolean) {
    protected val container: AppContainer
        get() = (instrumentation.targetContext.applicationContext as AlarmPanelApp).container
    protected val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @get:Rule(order = 0)
    val reset = object : ExternalResource() {
        override fun before() = runBlocking(Dispatchers.Main) {
            container.session.signOut()
            if (inDemo) container.session.startDemo()
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    protected fun tag(tag: String) = compose.onNodeWithTag(tag)

    protected fun waitFor(matcher: SemanticsMatcher, timeout: Long = 5_000) =
        compose.waitUntil("shows ${matcher.description}", timeout) {
            compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }

    protected fun waitForStatus(partition: Int, text: String) =
        waitFor(hasTestTag("partition.$partition.status") and hasText(text))

    protected fun assertGone(tag: String) = compose.onAllNodesWithTag(tag).assertCountEquals(0)

    protected fun open(tab: String) = tag("tab.$tab").performClick()

    protected fun enter(code: String) {
        code.forEach { tag("code.$it").performClick() }
        tag("disarm.submit").performClick()
    }

    protected fun type(tag: String, text: String) {
        waitFor(hasTestTag(tag))
        tag(tag).performScrollTo().performTextInput(text)
    }
}
