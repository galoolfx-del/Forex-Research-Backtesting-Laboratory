package com.forexlab.common

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class KeyAndSessionTest {
    private fun ms(text: String) = Instant.parse(text).toEpochMilli()
    private fun check(tf: Timeframe, at: String, start: String) =
        assertEquals(ms(start), Sessions.bucketStart(tf, ms(at)))

    @Test fun keyRoundTripAndOrder() {
        val t = ms("2020-01-02T00:00:00Z")
        val key = CandleKey.encode(7, t)
        assertEquals(7, CandleKey.datasetId(key))
        assertEquals(t, CandleKey.openTimeMs(key))
        assertEquals(key + 1, CandleKey.encode(7, t + 60_000))
    }
    @Test(expected = IllegalArgumentException::class) fun keyRejectsSeconds() { CandleKey.encode(1, 1_000) }

    @Test fun summerBoundaries() {
        check(Timeframe.H4, "2026-07-01T12:00:00Z", "2026-07-01T09:00:00Z")
        check(Timeframe.D1, "2026-07-01T12:00:00Z", "2026-06-30T21:00:00Z")
        check(Timeframe.W1, "2026-07-01T12:00:00Z", "2026-06-28T21:00:00Z")
    }
    @Test fun daylightSavingChanges() {
        check(Timeframe.D1, "2026-03-09T01:00:00Z", "2026-03-08T21:00:00Z")
        check(Timeframe.D1, "2026-11-02T01:00:00Z", "2026-11-01T22:00:00Z")
    }
}
