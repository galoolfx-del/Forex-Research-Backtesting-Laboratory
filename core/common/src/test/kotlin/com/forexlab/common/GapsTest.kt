package com.forexlab.common

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class GapsTest {
    private fun gaps(vararg times: String) =
        findGaps(times.asSequence().map { Instant.parse(it).toEpochMilli() }).toList()

    @Test fun noGapBetweenNeighbours() = assertTrue(gaps("2020-01-02T10:00:00Z", "2020-01-02T10:01:00Z").isEmpty())

    @Test fun shortGap() {
        val gap = gaps("2020-01-02T10:00:00Z", "2020-01-02T10:03:00Z").single()
        assertEquals(2L, gap.missingMinutes)
        assertEquals(0L, gap.closedMinutes)
    }
    @Test fun weekendIsSeparatedFromMissingSessionMinutes() {
        val gap = gaps("2020-01-03T21:57:00Z", "2020-01-05T22:02:00Z").single()
        assertEquals(2884L, gap.missingMinutes)
        assertEquals(2880L, gap.closedMinutes)
        assertEquals(4L, gap.openSessionMinutes)
    }
    @Test fun countsSeveralWeekends() =
        assertEquals(5760L, gaps("2020-01-03T21:59:00Z", "2020-01-12T22:00:00Z").single().closedMinutes)

    @Test fun summerWeekendFollowsDaylightSaving() {
        val gap = gaps("2026-07-03T20:59:00Z", "2026-07-05T21:00:00Z").single()
        assertEquals(2880L, gap.closedMinutes)
        assertEquals(0L, gap.openSessionMinutes)
    }
}
