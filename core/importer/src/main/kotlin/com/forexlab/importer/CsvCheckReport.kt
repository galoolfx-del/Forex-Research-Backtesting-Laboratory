package com.forexlab.importer

import com.forexlab.common.findGaps
import java.io.BufferedReader

data class CsvCheckReport(val valid: Long, val rejected: Map<Reason, Long>, val notIncreasing: Long,
                          val gaps: Long, val missingSessionMinutes: Long)

/** Dry run in one pass: reads and reports, writes nothing. Gap counts assume sorted input. */
fun CsvImporter.check(reader: BufferedReader): CsvCheckReport {
    var valid = 0L
    var notIncreasing = 0L
    var last = -1L
    val rejected = mutableMapOf<Reason, Long>()
    val times = parse(reader).mapNotNull { row ->
        when (row) {
            is RowResult.Rejected -> { rejected[row.reason] = (rejected[row.reason] ?: 0L) + 1; null }
            is RowResult.Valid -> {
                valid++
                val time = row.bar.openTime
                if (time > last) { last = time; time } else { notIncreasing++; null }
            }
        }
    }
    var gaps = 0L
    var missing = 0L
    findGaps(times).forEach { gaps++; missing += it.openSessionMinutes }
    return CsvCheckReport(valid, rejected, notIncreasing, gaps, missing)
}
