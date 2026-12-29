package com.forexlab.common

import java.math.BigDecimal
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class AggregationTest {
    private fun ms(text: String) = Instant.parse(text).toEpochMilli()
    private fun bar(at: String, o: Long, h: Long, l: Long, c: Long, v: String? = "0.1") =
        Bar(ms(at), o, h, l, c, v?.let(::BigDecimal))
    private val bars = listOf(
        bar("2026-07-01T09:00:00Z", 10, 15, 9, 12), bar("2026-07-01T09:04:00Z", 12, 20, 11, 13, "0.2"),
        bar("2026-07-01T09:05:00Z", 13, 14, 5, 6), bar("2026-07-01T12:59:00Z", 6, 8, 6, 7),
    )
    private fun run(tf: Timeframe, input: List<Bar> = bars) = aggregate(tf, input.asSequence()).toList()

    @Test fun m5UsesFirstHighLowLast() {
        val first = run(Timeframe.M5).first()
        assertEquals(Bar(ms("2026-07-01T09:00:00Z"), 10, 20, 9, 13, BigDecimal("0.3"), 2), first)
        assertEquals(3, run(Timeframe.M5).size)
    }
    @Test fun everyTimeframeKeepsAllMinutesAndVolume() = Timeframe.values().forEach { tf ->
        val out = run(tf)
        assertEquals(4, out.sumOf { it.m1Count })
        assertEquals(0, BigDecimal("0.5").compareTo(out.fold(BigDecimal.ZERO) { a, b -> a + b.volume!! }))
    }
    @Test fun higherTimeframesFromH1MatchM1() = listOf(Timeframe.H4, Timeframe.D1, Timeframe.W1).forEach {
        assertEquals(run(it), run(it, run(Timeframe.H1)))
    }
    @Test fun unknownVolumeStaysUnknown() =
        assertNull(run(Timeframe.H1, listOf(bars[0], bars[1].copy(volume = null))).single().volume)

    @Test(expected = IllegalArgumentException::class) fun rejectsDisorder() { run(Timeframe.M5, bars.reversed()) }
}
