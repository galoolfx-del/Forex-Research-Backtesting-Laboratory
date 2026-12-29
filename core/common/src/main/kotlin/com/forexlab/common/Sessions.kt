package com.forexlab.common

import java.time.*
import java.time.temporal.TemporalAdjusters

enum class Timeframe(val minutes: Int) { M1(1), M5(5), M15(15), M30(30), H1(60), H4(240), D1(1440), W1(10080) }

/** Bucket start in UTC ms. H4, D1 and W1 follow the approved 17:00 New York boundaries. */
object Sessions {
    private val NY = ZoneId.of("America/New_York")

    /** The Friday close and following Sunday open for the trading week containing timeMs. */
    fun weekend(timeMs: Long): Pair<Long, Long> {
        val open = Instant.ofEpochMilli(bucketStart(Timeframe.W1, timeMs)).atZone(NY)
        return open.plusDays(5).toInstant().toEpochMilli() to open.plusDays(7).toInstant().toEpochMilli()
    }

    fun bucketStart(timeframe: Timeframe, timeMs: Long): Long {
        if (timeframe <= Timeframe.H1) {
            val size = timeframe.minutes * 60_000L
            return Math.floorDiv(timeMs, size) * size
        }
        // Local time plus 7 hours turns the 17:00 session start into midnight of the trading date.
        val shifted = Instant.ofEpochMilli(timeMs).atZone(NY).toLocalDateTime().plusHours(7)
        val date = shifted.toLocalDate()
        fun open(day: LocalDate) = day.minusDays(1).atTime(17, 0)
        val start = when (timeframe) {
            Timeframe.H4 -> open(date).plusHours(shifted.hour / 4 * 4L)
            Timeframe.D1 -> open(date)
            else -> open(date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
        }
        return start.atZone(NY).toInstant().toEpochMilli()
    }
}
