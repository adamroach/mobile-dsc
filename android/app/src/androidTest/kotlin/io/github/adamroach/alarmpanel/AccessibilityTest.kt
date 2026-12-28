package io.github.adamroach.alarmpanel

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Runs Google's accessibility checks on every screen. */
@RunWith(AndroidJUnit4::class)
class AccessibilityTest : AppTest(inDemo = true) {
    @Before
    fun enable() = compose.enableAccessibilityChecks()

    private fun check() {
        compose.waitForIdle()
        compose.onRoot().tryPerformAccessibilityChecks()
    }

    @Test
    fun screens() {
        check()
        listOf("Zones", "Keypad", "Activity").forEach {
            open(it)
            check()
        }
        open("Keypad")
        tag("panic.Fire").performScrollTo()
        check()
        open("Zones")
        tag("zone.7").performClick()
        check()
    }

    @Test
    fun settingsAndSetup() {
        tag("settings").performClick()
        waitFor(hasTestTag("settings.leaveDemo"))
        check()
        tag("settings.licenses").performScrollTo()
        check()
        tag("settings.leaveDemo").performScrollTo().performClick()
        waitFor(hasTestTag("setup.address"))
        check()
    }
}
