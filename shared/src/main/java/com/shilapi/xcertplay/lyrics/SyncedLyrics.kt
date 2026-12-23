package com.shilapi.xcertplay.lyrics

data class LyricLine(val startMillis: Long, val text: String)

/** Timed lyric lines, sorted by start time. */
class SyncedLyrics(val lines: List<LyricLine>) {
    /** The line playing at [positionMillis]; -1 before the first line starts. */
    fun indexAt(positionMillis: Long): Int {
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].startMillis <= positionMillis) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    /** The longest time without a new line, up to [durationMillis] when known: a large one means missing lyrics. */
    fun longestGapMillis(durationMillis: Long?): Long =
        (lines.map { it.startMillis } + listOfNotNull(durationMillis)).zipWithNext { from, to -> to - from }.maxOrNull() ?: 0L

    /** Some files leave out whole sections. A blank line ends a line that would look stuck until the next timestamp. */
    fun withRests(durationMillis: Long?): SyncedLyrics {
        val rested = lines.flatMapIndexed { index, line ->
            val end = lines.getOrNull(index + 1)?.startMillis ?: durationMillis
            val stuck = line.text.isNotBlank() && end != null && end - line.startMillis > LONG_GAP_MILLIS
            if (stuck) listOf(line, LyricLine(line.startMillis + HOLD_MILLIS, "")) else listOf(line)
        }
        // The file's own blank after an added one would show as two rests in the rail.
        return SyncedLyrics(rested.filterIndexed { index, line -> index == 0 || line.text.isNotBlank() || rested[index - 1].text.isNotBlank() })
    }

    private companion object {
        const val LONG_GAP_MILLIS = 15_000L
        const val HOLD_MILLIS = 10_000L
    }
}
