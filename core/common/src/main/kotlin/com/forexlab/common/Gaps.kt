package com.forexlab.common

/** endTime is exclusive. closedMinutes fall between Friday and Sunday 17:00 New York. */
data class Gap(val startTime: Long, val endTime: Long, val closedMinutes: Long) {
    val missingMinutes get() = (endTime - startTime) / 60_000
    val openSessionMinutes get() = missingMinutes - closedMinutes
}

/** Reports facts only: naming a cause (quiet, holiday, feed error) is not decided here. */
fun findGaps(openTimes: Sequence<Long>): Sequence<Gap> = sequence {
    var previous: Long? = null
    for (time in openTimes) {
        val last = previous
        previous = time
        if (last == null) continue
        require(time > last) { "Times must be strictly increasing" }
        val start = last + 60_000
        if (time > start) yield(Gap(start, time, closedMinutes(start, time)))
    }
}

private fun closedMinutes(start: Long, end: Long): Long {
    var total = 0L
    var cursor = start
    while (cursor < end) {
        val (close, nextOpen) = Sessions.weekend(cursor)
        total += maxOf(0L, minOf(end, nextOpen) - maxOf(start, close))
        cursor = nextOpen
    }
    return total / 60_000
}
