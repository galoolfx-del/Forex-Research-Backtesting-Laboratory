package com.forexlab.importer

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvCheckReportTest {
    @Test fun countsRowsGapsAndDisorder() {
        val rows = listOf(1577959200000, 1577959380000, 1577959200000).joinToString("\n") { "$it,1.1,1.2,1.0,1.1,1" }
        val text = "timestamp,open,high,low,close,volume\n$rows\nbad"
        val report = CsvImporter(Profiles.dukascopy).check(text.reader().buffered())
        assertEquals(CsvCheckReport(3, mapOf(Reason.FIELD_COUNT to 1L), 1, 1, 2), report)
    }
}
