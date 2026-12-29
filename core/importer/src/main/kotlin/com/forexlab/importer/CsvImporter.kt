package com.forexlab.importer

import com.forexlab.common.VolumeCodec
import com.forexlab.common.parsePrice
import java.io.BufferedReader
import java.math.BigDecimal
import java.time.*
import java.time.format.*
import java.util.Locale

/** volume is the exact decimal from the file, already checked to fit VolumeCodec. */
data class ParsedBar(val openTime: Long, val open: Long, val high: Long, val low: Long,
                     val close: Long, val volume: BigDecimal?)

enum class Reason { FIELD_COUNT, TIMESTAMP, AMBIGUOUS_TIME, NONEXISTENT_TIME, NOT_MINUTE_ALIGNED, PRICE, OHLC, VOLUME }

sealed interface RowResult {
    val line: Long
    data class Valid(override val line: Long, val bar: ParsedBar) : RowResult
    data class Rejected(override val line: Long, val reason: Reason) : RowResult
}

private class Bad(val reason: Reason) : Exception()

class CsvImporter(private val profile: ImportProfile) {
    private val formatter = (profile.time as? TimeFormat.Pattern)?.let {
        DateTimeFormatter.ofPattern(it.pattern, Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
    }

    /** Lazy and single-pass, so memory does not grow with file size. The caller closes the reader. */
    fun parse(reader: BufferedReader): Sequence<RowResult> = sequence {
        var line = 0L
        var width: Int? = null
        for (raw in reader.lineSequence()) {
            line++
            val text = if (line == 1L) raw.removePrefix("\uFEFF") else raw
            if (line == 1L && profile.hasHeader) {
                val header = split(text)
                profile.expectedHeader?.let {
                    require(header.map(String::lowercase) == it) { "Header does not match ${profile.name}" }
                }
                width = header.size
                continue
            }
            if (text.isBlank()) continue
            val fields = split(text)
            if (width == null) width = fields.size
            yield(try {
                if (fields.size != width) throw Bad(Reason.FIELD_COUNT)
                RowResult.Valid(line, bar(fields))
            } catch (e: Bad) {
                RowResult.Rejected(line, e.reason)
            })
        }
    }

    // Quoted delimiters are not supported; such rows fail the field count.
    private fun split(line: String) = line.split(profile.delimiter).map { it.trim().removeSurrounding("\"") }

    private fun bar(f: List<String>): ParsedBar {
        val c = profile.columns
        fun field(i: Int) = f.getOrNull(i) ?: throw Bad(Reason.FIELD_COUNT)
        fun price(i: Int): Long = try {
            parsePrice(number(field(i)) ?: throw Bad(Reason.PRICE))
        } catch (e: ArithmeticException) { throw Bad(Reason.PRICE) }
          catch (e: NumberFormatException) { throw Bad(Reason.PRICE) }

        val time = time(field(c.time))
        val open = price(c.open); val high = price(c.high); val low = price(c.low); val close = price(c.close)
        if (low <= 0 || low > minOf(open, close) || high < maxOf(open, close)) throw Bad(Reason.OHLC)
        val volume = c.volume?.let { index ->
            val value = number(field(index))?.toBigDecimalOrNull() ?: throw Bad(Reason.VOLUME)
            if (value.signum() < 0) throw Bad(Reason.VOLUME)
            try { VolumeCodec.encode(value) } catch (e: IllegalArgumentException) { throw Bad(Reason.VOLUME) }
            value
        }
        return ParsedBar(time, open, high, low, close, volume)
    }

    /** Normalizes the decimal separator; the length cap blocks pathological input. */
    private fun number(text: String): String? = when {
        text.isEmpty() || text.length > 64 -> null
        profile.decimalSeparator == '.' -> text
        '.' in text -> null
        else -> text.replace(profile.decimalSeparator, '.')
    }

    private fun time(text: String): Long {
        val stamp = when (val format = profile.time) {
            TimeFormat.EpochMillis -> text.toLongOrNull() ?: throw Bad(Reason.TIMESTAMP)
            is TimeFormat.Pattern -> {
                val local = try { LocalDateTime.parse(text, formatter) }
                    catch (e: DateTimeParseException) { throw Bad(Reason.TIMESTAMP) }
                val offsets = format.zone.rules.getValidOffsets(local)
                if (offsets.isEmpty()) throw Bad(Reason.NONEXISTENT_TIME)
                if (offsets.size > 1) throw Bad(Reason.AMBIGUOUS_TIME)
                try { local.toInstant(offsets[0]).toEpochMilli() } catch (e: ArithmeticException) { throw Bad(Reason.TIMESTAMP) }
            }
        }
        if (stamp % 60_000 != 0L) throw Bad(Reason.NOT_MINUTE_ALIGNED)
        val openTime = if (profile.stampIsBarClose) stamp - 60_000 else stamp
        // Valid bar opens: 1970-01-01 up to, but excluding, 2100-01-01 UTC.
        if (openTime < 0 || openTime >= 4_102_444_800_000L) throw Bad(Reason.TIMESTAMP)
        return openTime
    }
}
