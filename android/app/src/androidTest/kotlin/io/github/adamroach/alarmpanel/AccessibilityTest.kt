package io.github.adamroach.alarmpanel

import android.view.WindowInsets
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckPreset
import com.google.android.apps.common.testing.accessibility.framework.AccessibilityCheckResult.AccessibilityCheckResultType
import com.google.android.apps.common.testing.accessibility.framework.Parameters
import com.google.android.apps.common.testing.accessibility.framework.uielement.AccessibilityHierarchyAndroid
import com.google.android.apps.common.testing.accessibility.framework.uielement.ViewHierarchyElement
import com.google.android.apps.common.testing.accessibility.framework.utils.contrast.BitmapImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/**
 * Runs Google's accessibility checks on every screen, as a screen reader sees it. Compose's own
 * `enableAccessibilityChecks` isn't used: it never found anything to check here, and passed.
 */
@RunWith(AndroidJUnit4::class)
class AccessibilityTest : AppTest(inDemo = true) {
    /** @param allowed part of a report that is fine there. */
    private fun check(screen: String, allowed: String? = null) {
        compose.waitForIdle()
        val automation = instrumentation.uiAutomation
        automation.waitForIdle(200, 5_000)
        val hierarchy = AccessibilityHierarchyAndroid
            .newBuilder(automation.rootInActiveWindow, instrumentation.targetContext)
            .build()
        val parameters = Parameters().apply { putScreenCapture(BitmapImage(automation.takeScreenshot())) }
        val results = AccessibilityCheckPreset
            .getAccessibilityHierarchyChecksForPreset(AccessibilityCheckPreset.LATEST)
            .flatMap { it.runCheckOnHierarchy(hierarchy, null, parameters) }

        val elements = hierarchy.activeWindow.allViews.size
        assertTrue("$screen has only $elements elements", elements > 10)
        val problems = results.filter { it.type in problems && !isExempt(it.element) }.map {
            val element = it.element
            "${it.type} ${it.sourceCheckClass.simpleName}: ${element?.text ?: element?.contentDescription} " +
                "${element?.boundsInScreen} ${it.getMessage(Locale.US)}"
        }
        assertEquals(screen, "", problems.filterNot { allowed != null && allowed in it }.joinToString("\n"))
    }

    /** Disabled controls are faint on purpose, and what is behind the system bars scrolls out from there. */
    private fun isExempt(element: ViewHierarchyElement?): Boolean {
        if (element == null) return false
        val decor = compose.activity.window.decorView
        val bars = decor.rootWindowInsets.getInsets(WindowInsets.Type.systemBars())
        val bounds = element.boundsInScreen
        val isBehindBar = bounds.top < bars.top || bounds.bottom > decor.height - bars.bottom
        return isBehindBar || generateSequence(element) { it.parentView }.any { it.isEnabled == false }
    }

    private val problems = setOf(AccessibilityCheckResultType.ERROR, AccessibilityCheckResultType.WARNING)

    @Test
    fun screens() {
        check("Panel")
        listOf("Zones", "Keypad", "Activity").forEach {
            open(it)
            check(it)
        }
        open("Keypad")
        tag("panic.Fire").performScrollTo()
        check("Emergency buttons")
        open("Zones")
        tag("zone.7").performClick()
        // Its list of what happened is called the same as the tab.
        check("Zone", allowed = "speakable text: \"Activity\" is identical")
        open("Panel")
        tag("partition.2.disarm").performClick()
        waitFor(hasTestTag("code.9"))
        check("Disarm")
    }

    @Test
    fun settingsAndSetup() {
        tag("settings").performClick()
        waitFor(hasTestTag("settings.leaveDemo"))
        check("Settings")
        tag("settings.licenses").performScrollTo()
        check("End of settings")
        tag("settings.leaveDemo").performScrollTo().performClick()
        waitFor(hasTestTag("setup.address"))
        check("Setup")
    }
}
