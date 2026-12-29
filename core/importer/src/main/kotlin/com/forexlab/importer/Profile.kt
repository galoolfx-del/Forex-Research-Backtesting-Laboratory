package com.forexlab.importer

import java.time.ZoneId
import java.nio.charset.Charset

enum class PriceSide { BID, ASK, MID }

sealed interface TimeFormat {
    data object EpochMillis : TimeFormat
    /** Use uuuu for the year: parsing is strict. */
    data class Pattern(val pattern: String, val zone: ZoneId) : TimeFormat
}
data class Columns(val time: Int, val open: Int, val high: Int, val low: Int, val close: Int, val volume: Int?)
data class ImportProfile(
    val name: String, val columns: Columns, val time: TimeFormat,
    val delimiter: Char = ',', val decimalSeparator: Char = '.',
    val hasHeader: Boolean = true, val expectedHeader: List<String>? = null,
    val stampIsBarClose: Boolean = false,
    val encoding: String = "UTF-8",
) {
    init { Charset.forName(encoding) }
}

object Profiles {
    /** PROVISIONAL: from the reported dukascopy-node sample; not yet validated against the files. */
    val dukascopy = ImportProfile(
        "Dukascopy (dukascopy-node)", Columns(0, 1, 2, 3, 4, 5), TimeFormat.EpochMillis,
        expectedHeader = listOf("timestamp", "open", "high", "low", "close", "volume"),
    )
}
