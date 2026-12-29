package com.forexlab.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class TimestampBoundaryTest {
    private fun result(stamp: String) = CsvImporter(Profiles.dukascopy)
        .parse("timestamp,open,high,low,close,volume\n$stamp,1.1,1.2,1.0,1.1,1".reader().buffered()).single()
    private fun accepted(stamp: String) = result(stamp) is RowResult.Valid

    @Test fun boundaries() {
        assertEquals(true, accepted("0"))
        assertEquals(true, accepted("4102444740000"))
        listOf("-60000", "4102444800000", "9223372036854720000", "-9223372036854720000",
            "99999999999999999999", "abc").forEach { assertEquals(it, false, accepted(it)) }
    }
}
