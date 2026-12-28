package io.github.adamroach.alarmpanel.ui.keypad

import androidx.annotation.StringRes
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.adamroach.alarmpanel.R
import io.github.adamroach.alarmpanel.panel.Keypad
import io.github.adamroach.alarmpanel.panel.Keypad.Cursor
import io.github.adamroach.alarmpanel.panel.Keypad.Led
import io.github.adamroach.alarmpanel.ui.theme.Tone

private const val LCD_WIDTH = 16

@Composable
internal fun Display(keypad: Keypad) {
    val isBlank = keypad.lcd.all(String::isBlank)
    val label = stringResource(R.string.keypad_display)
    val idle = stringResource(R.string.keypad_idle)
    Surface(
        Modifier.fillMaxWidth().testTag("keypad.display").clearAndSetSemantics {
            contentDescription = label
            stateDescription = if (isBlank) idle else keypad.lcd.joinToString(" ", transform = String::trim)
        },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.heightIn(min = 96.dp).padding(16.dp), verticalArrangement = Arrangement.Center) {
            if (isBlank) {
                Text(idle, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val cursorColor = MaterialTheme.colorScheme.primaryContainer
                keypad.lcd.forEachIndexed { i, text ->
                    Text(
                        line(text, keypad.cursor.takeIf { it.line == i }, cursorColor),
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 28.sp),
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/** A line of the display, with the cursor if it's on this line. */
private fun line(text: String, cursor: Cursor?, cursorColor: Color): AnnotatedString = buildAnnotatedString {
    append(text.padEnd(LCD_WIDTH).replace(' ', '\u00A0'))
    if (cursor == null || cursor.column !in 0..<LCD_WIDTH) return@buildAnnotatedString
    when (cursor.type) {
        Cursor.Type.Off -> return@buildAnnotatedString
        Cursor.Type.Block -> SpanStyle(background = cursorColor)
        Cursor.Type.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
    }.let { addStyle(it, cursor.column, cursor.column + 1) }
}

private enum class Light(
    val id: String,
    @param:StringRes val label: Int,
    val tone: Tone,
) {
    Ready("ready", R.string.light_ready, Tone.Ready),
    Armed("armed", R.string.light_armed, Tone.Alarm),
    Memory("memory", R.string.light_memory, Tone.Caution),
    Bypass("bypass", R.string.light_bypass, Tone.Caution),
    Trouble("trouble", R.string.light_trouble, Tone.Caution),
    Program("program", R.string.light_program, Tone.Caution),
    Fire("fire", R.string.light_fire, Tone.Alarm),
    Ac("ac", R.string.light_ac, Tone.Ready),
}

@Composable
internal fun Lights(leds: Map<String, Led>) {
    fun led(light: Light) = leds[light.id] ?: Led.Off
    val label = stringResource(R.string.keypad_lights)
    // The lights that are on, as one thing to read.
    val lit = Light.entries
        .filter { led(it) != Led.Off }
        .map {
            stringResource(
                if (led(it) == Led.Flashing) R.string.light_flashing else R.string.light_on,
                stringResource(it.label),
            )
        }.ifEmpty { listOf(stringResource(R.string.keypad_lights_off)) }
        .joinToString()
    FlowRow(
        Modifier.fillMaxWidth().testTag("keypad.lights").clearAndSetSemantics {
            contentDescription = label
            stateDescription = lit
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = 4,
    ) {
        Light.entries.forEach { LightItem(it, led(it), Modifier.weight(1f).widthIn(min = 84.dp)) }
    }
}

@Composable
private fun LightItem(light: Light, led: Led, modifier: Modifier = Modifier) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painterResource(
                when (led) {
                    Led.Off -> R.drawable.ic_circle_empty
                    Led.On -> R.drawable.ic_circle_full
                    Led.Flashing -> R.drawable.ic_flashing
                },
            ),
            null,
            Modifier.size(16.dp).then(if (led == Led.Flashing) Modifier.pulsing() else Modifier),
            tint = if (led == Led.Off) quiet else light.tone.color,
        )
        Text(
            stringResource(light.label),
            color = if (led == Led.Off) quiet else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
private fun Modifier.pulsing(): Modifier {
    val alpha by rememberInfiniteTransition(label = "flashing").animateFloat(
        initialValue = 1f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "alpha",
    )
    return graphicsLayer { this.alpha = alpha }
}
