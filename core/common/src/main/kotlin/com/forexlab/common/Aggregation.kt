package com.forexlab.common

import java.math.BigDecimal

/** volume is null when unknown. m1Count lets H4 and W1 be built from H1 without losing counts. */
data class Bar(val openTime: Long, val open: Long, val high: Long, val low: Long, val close: Long,
               val volume: BigDecimal?, val m1Count: Int = 1)

/** Single pass over strictly increasing bars of ONE dataset. Missing bars are never filled. */
fun aggregate(timeframe: Timeframe, bars: Sequence<Bar>): Sequence<Bar> = sequence {
    var current: Bar? = null
    var previous = Long.MIN_VALUE
    for (bar in bars) {
        require(bar.openTime > previous) { "Bars must be strictly increasing" }
        previous = bar.openTime
        val start = Sessions.bucketStart(timeframe, bar.openTime)
        val held = current
        if (held != null && held.openTime == start) {
            val total = held.volume
            val added = bar.volume
            current = held.copy(
                high = maxOf(held.high, bar.high), low = minOf(held.low, bar.low), close = bar.close,
                // One unknown volume makes the total unknown; a partial sum would look complete.
                volume = if (total == null || added == null) null else total.add(added),
                m1Count = held.m1Count + bar.m1Count,
            )
        } else {
            if (held != null) yield(held)
            current = bar.copy(openTime = start)
        }
    }
    current?.let { yield(it) }
}
