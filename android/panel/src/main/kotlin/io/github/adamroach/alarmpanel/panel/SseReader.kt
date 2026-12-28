package io.github.adamroach.alarmpanel.panel

import okio.BufferedSource

internal sealed interface SseItem {
    data class Event(val name: String, val data: String) : SseItem

    /** A comment line, which servers send to show they're still there. */
    data object Comment : SseItem
}

/**
 * Reads Server-Sent Events. OkHttp's own reader discards comments, and those are how dscd shows
 * that a quiet connection is alive. Lines must end with LF or CRLF, not CR alone.
 */
internal class SseReader(private val source: BufferedSource) {
    private var isFirstLine = true

    /** The next event or comment, or null at the end. */
    fun next(): SseItem? {
        var name = ""
        val data = mutableListOf<String>()
        while (true) {
            // An event that the end cuts short doesn't count.
            val line = readLine() ?: return null
            when {
                line.isEmpty() -> {
                    if (data.isNotEmpty()) return SseItem.Event(name.ifEmpty { "message" }, data.joinToString("\n"))
                    name = ""
                }
                // Servers put comments between events, not inside them.
                line.startsWith(":") -> if (name.isEmpty() && data.isEmpty()) return SseItem.Comment
                else -> {
                    val value = line.substringAfter(':', "").removePrefix(" ")
                    when (line.substringBefore(':')) {
                        "event" -> name = value
                        "data" -> data += value
                    }
                }
            }
        }
    }

    private fun readLine(): String? {
        val line = source.readUtf8Line() ?: return null
        return if (isFirstLine) line.removePrefix("\uFEFF").also { isFirstLine = false } else line
    }
}
