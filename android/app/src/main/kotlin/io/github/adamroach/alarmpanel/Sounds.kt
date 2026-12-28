package io.github.adamroach.alarmpanel

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import io.github.adamroach.alarmpanel.data.SettingsStore
import io.github.adamroach.alarmpanel.panel.Activity
import io.github.adamroach.alarmpanel.panel.PanelEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Short sounds for what happens at the panel, made on the fly: a pop when a zone opens (higher) or
 * closes (lower), and two tones for an alarm. Like other interface sounds, they follow the
 * device's volume and silent mode.
 */
class Sounds(
    private val session: PanelSession,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    private enum class Sound { Open, Close, Alarm }

    private val tracks = mutableMapOf<Sound, AudioTrack>()
    private var lastAlarm: TimeMark? = null

    fun follow() {
        scope.launch {
            session.events.filterIsInstance<PanelEvent.Happened>().collect { event ->
                val sound = soundFor(event.activity) ?: return@collect
                if (settings.playsSounds.first()) play(sound)
            }
        }
    }

    private fun soundFor(activity: Activity): Sound? = when {
        // A duress code is meant to go unnoticed.
        activity.event == "duress_alarm" -> null
        activity.severity == Activity.Severity.Alarm -> {
            // One alarm causes several events.
            val isRepeat = lastAlarm?.let { it.elapsedNow() < 3.seconds } == true
            if (!isRepeat) lastAlarm = TimeSource.Monotonic.markNow()
            Sound.Alarm.takeUnless { isRepeat }
        }
        activity.event == "zone_open" -> Sound.Open
        activity.event == "zone_restored" -> Sound.Close
        else -> null
    }

    private suspend fun play(sound: Sound) = withContext(Dispatchers.Default) {
        val track = tracks.getOrPut(sound) { track(samples(sound)) }
        track.stop()
        track.reloadStaticData()
        track.play()
    }

    private fun samples(sound: Sound): ShortArray = when (sound) {
        Sound.Open -> tone(0.1) { 880 * 0.5.pow(it / 0.08) }
        Sound.Close -> tone(0.1) { 520 * 0.5.pow(it / 0.08) }
        Sound.Alarm -> tone(1.2, volume = 0.6) { if ((it / 0.2).toInt() % 2 == 0) 960.0 else 720.0 }
    }

    /** A sine whose pitch follows [frequency]. */
    private fun tone(seconds: Double, volume: Double = 0.25, frequency: (Double) -> Double): ShortArray {
        var phase = 0.0
        return ShortArray((seconds * RATE).toInt()) { i ->
            val t = i.toDouble() / RATE
            phase += 2 * PI * frequency(t) / RATE
            val fade = minOf(t / 0.005, (seconds - t) / 0.03, 1.0)
            (sin(phase) * fade * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun track(samples: ShortArray): AudioTrack = AudioTrack
        .Builder()
        .setAudioAttributes(
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).setAudioFormat(
            AudioFormat
                .Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build(),
        ).setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(samples.size * Short.SIZE_BYTES)
        .build()
        .apply { write(samples, 0, samples.size) }

    private companion object {
        const val RATE = 22_050
    }
}
