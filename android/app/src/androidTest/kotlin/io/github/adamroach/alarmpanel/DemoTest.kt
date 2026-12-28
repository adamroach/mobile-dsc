package io.github.adamroach.alarmpanel

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.adamroach.alarmpanel.panel.canDisarm
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoTest : AppTest(inDemo = true) {
    @Test
    fun armsAndDisarms() {
        tag("partition.1.arm.Night").performClick()
        waitForStatus(1, "Armed Stay, No Entry Delay")

        tag("partition.1.disarm").performClick()
        waitFor(hasTestTag("code.9"))
        enter("9999")
        waitFor(hasText("Couldn’t Disarm"))
        tag("problem.ok").performClick()
        enter("1234")
        waitForStatus(1, "Ready")
        compose.waitUntil { compose.onAllNodes(hasTestTag("code.9")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun panicNeedsTheFullHold() {
        open("Keypad")
        tag("panic.Fire").performScrollTo().performTouchInput {
            down(center)
            advanceEventTime(2_500)
            up()
        }
        open("Panel")
        waitForStatus(1, "Ready")

        open("Keypad")
        tag("panic.Fire").performScrollTo().performTouchInput {
            down(center)
            advanceEventTime(3_500)
            up()
        }
        waitFor(hasTestTag("panic.Fire") and hasText("Sent"))
        open("Panel")
        waitForStatus(1, "Alarm")
    }

    /** Assistive technologies can't hold, so they are asked instead. */
    @Test
    fun panicAsksWithoutAHold() {
        open("Keypad")
        tag("panic.Police").performScrollTo().performTouchInput { click() }
        assertGone("panic.confirm")
        tag("panic.Police").performSemanticsAction(SemanticsActions.OnClick)
        waitFor(hasTestTag("panic.confirm"))
        tag("panic.confirm").performClick()
        waitFor(hasTestTag("panic.Police") and hasText("Sent"))
    }

    @Test
    fun keypadShowsWhatIsTyped() {
        open("Keypad")
        tag("key.1").performClick()
        tag("key.2").performClick()
        waitForDisplay(" **")
    }

    /** Beside its detail, the list gets the focus when it opens. */
    @Test
    fun searchWaitsForATap() {
        compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        open("Zones")
        waitFor(hasText("Choose a zone", substring = true))
        compose.waitForIdle()
        tag("zones.search").assertIsNotFocused()
        tag("zones.search").performClick().assertIsFocused()
    }

    /** Sliding off a key must neither press it nor swallow the next tap. */
    @Test
    fun keyWorksAfterSlidingOffIt() {
        open("Keypad")
        tag("key.1").performTouchInput {
            down(center)
            moveBy(Offset(width * 2f, 0f))
            up()
        }
        tag("key.1").performClick()
        waitForDisplay(" *")
    }

    private fun waitForDisplay(end: String) = waitFor(
        hasTestTag("keypad.display") and SemanticsMatcher("ends with '$end'") {
            it.config[SemanticsProperties.StateDescription].endsWith(end)
        },
    )

    @Test
    fun findsZones() {
        open("Zones")
        tag("choice.Attention").performClick()
        waitFor(hasTestTag("zone.7"))
        assertGone("zone.1")
        tag("choice.All").performClick()
        tag("zones.search").performTextInput("kitchen")
        waitFor(hasTestTag("zone.4"))
        assertGone("zone.7")
        tag("zone.4").performClick()
        waitFor(hasText("Last changed"))
    }

    /** Each tab stays where it was, and rotating the device changes nothing. */
    @Test
    fun keepsItsPlace() {
        open("Zones")
        tag("choice.Attention").performClick()
        open("Panel")
        open("Zones")
        assertGone("zone.1")
        compose.activityRule.scenario.onActivity {
            it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        waitFor(hasTestTag("choice.Attention"))
        assertGone("zone.1")
    }

    /** The code being typed survives rotation, but only in memory. */
    @Test
    fun codeSurvivesRotation() {
        tag("partition.2.disarm").performClick()
        waitFor(hasTestTag("code.1"))
        "123".forEach { tag("code.$it").performClick() }
        compose.activityRule.scenario.recreate()
        waitFor(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "3 digits entered"))
    }

    @Test
    fun openDoorStartsTheEntryDelay() {
        tag("partition.1.arm.Night").performClick()
        waitForStatus(1, "Armed Stay, No Entry Delay")
        tag("settings").performClick()
        tag("settings.demoDoor").performClick()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        waitForStatus(1, "Entry Delay")
        tag("partition.1.disarm").performClick()
        waitFor(hasTestTag("code.1"))
        enter("1234")
        waitForStatus(1, "Not Ready")
    }

    /** Any app can send what a shortcut sends, so it must do nothing without an answer. */
    @Test
    fun shortcutsOnlyAsk() {
        send(LaunchRequest.ARM_AWAY)
        waitFor(hasText("Arm House in Away mode?"))
        assertEquals(false, partition(1).canDisarm)
        tag("request.arm").performClick()
        waitForStatus(1, "Exit Delay")

        // Now both partitions can be disarmed.
        send(LaunchRequest.DISARM)
        waitFor(hasTestTag("request.2"))
        tag("request.2").performClick()
        waitFor(hasText("Disarm Workshop"))
        assertEquals(true, partition(2).armed)
    }

    private fun send(action: String) = compose.activityRule.scenario.onActivity {
        it.startActivity(Intent(it, MainActivity::class.java).setAction(action))
    }

    private fun partition(number: Int) =
        checkNotNull(container.session.snapshot.value.state).partitions.first { it.number == number }

    @Test
    fun leavesTheDemo() {
        tag("settings").performClick()
        tag("settings.leaveDemo").performScrollTo().performClick()
        waitFor(hasTestTag("setup.address"))
        assertEquals(false, runBlocking { container.settings.usesDemo.first() })
    }
}
