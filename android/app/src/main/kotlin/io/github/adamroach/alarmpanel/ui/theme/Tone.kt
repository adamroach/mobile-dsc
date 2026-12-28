package io.github.adamroach.alarmpanel.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/** What a color says about a state. It is never the only cue: an icon and words say the same. */
enum class Tone(val light: Color, val dark: Color) {
    Alarm(light = Color(0xFFBA1A1A), dark = Color(0xFFFF897D)),
    Armed(light = Color(0xFF3F4DB8), dark = Color(0xFFB4BCFF)),
    Ready(light = Color(0xFF1B7F3B), dark = Color(0xFF7BD88F)),
    Caution(light = Color(0xFF9A5000), dark = Color(0xFFFFB868)),
    Neutral(light = Color(0xFF5C5F66), dark = Color(0xFFB9BCC4)),
    ;

    val color: Color
        @Composable @ReadOnlyComposable
        get() = if (isSystemInDarkTheme()) dark else light
}
