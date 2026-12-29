package com.forexlab.importer

import java.math.BigDecimal
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class CsvImporterTest {
    private val head = "timestamp,open,high,low,close,volume\n"
    private fun run(text: String, p: ImportProfile = Profiles.dukascopy) =
        CsvImporter(p).parse(text.reader().buffered()).toList()
    private fun reason(row: String, p: ImportProfile = Profiles.dukascopy) =
        (run(head + row, p).single() as RowResult.Rejected).reason

    @Test fun keepsExactValues() {
        val row = run(head + "1577916000000,1.12120,1.12130,1.12110,1.12125,97254.4900000001").single()
        val bar = (row as RowResult.Valid).bar
        assertEquals(112120L, bar.open)
        assertEquals(BigDecimal("97254.4900000001"), bar.volume)
    }
    @Test fun rejectsBadRows() {
        assertEquals(Reason.PRICE, reason("1577916000000,1.121201,1.2,1.1,1.15,1"))
        assertEquals(Reason.PRICE, reason("1577916000000,NaN,1.2,1.1,1.15,1"))
        assertEquals(Reason.OHLC, reason("1577916000000,1.2,1.1,1.0,1.05,1"))
        assertEquals(Reason.VOLUME, reason("1577916000000,1.1,1.2,1.0,1.1,"))
        assertEquals(Reason.VOLUME, reason("1577916000000,1.1,1.2,1.0,1.1,1.00000000000000001"))
        assertEquals(Reason.NOT_MINUTE_ALIGNED, reason("1577916000001,1.1,1.2,1.0,1.1,1"))
        assertEquals(Reason.FIELD_COUNT, reason("1577916000000,1.1"))
    }
    @Test fun rejectsDaylightSavingGapAndOverlap() {
        val p = Profiles.dukascopy.copy(time = TimeFormat.Pattern("uuuu-MM-dd HH:mm", ZoneId.of("America/New_York")))
        assertEquals(Reason.NONEXISTENT_TIME, reason("2026-03-08 02:30,1.1,1.2,1.0,1.1,1", p))
        assertEquals(Reason.AMBIGUOUS_TIME, reason("2026-11-01 01:30,1.1,1.2,1.0,1.1,1", p))
        assertEquals(Reason.TIMESTAMP, reason("2026-02-30 01:30,1.1,1.2,1.0,1.1,1", p))
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsWrongHeader() { run("a,b\n1,2") }
}
