package com.forexlab.common

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** M1 bar. Prices are integers in 1/100000 units to avoid floating-point drift. */
data class Candle(val symbol: String, val openTime: Long, val open: Long, val high: Long,
                  val low: Long, val close: Long, val volume: Long) {
    val isValid get() = symbol.isNotBlank() && openTime % 60_000 == 0L && volume >= 0 &&
        low > 0 && low <= minOf(open, close) && high >= maxOf(open, close)
}

interface Logger { fun error(message: String, cause: Throwable? = null) }
data class Dispatch(val io: CoroutineDispatcher = Dispatchers.IO)

suspend fun <T> guarded(logger: Logger, block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    logger.error("Operation failed", e)
    Result.failure(e)
}

/** Exact text-to-price conversion: throws instead of rounding digits past the fifth decimal. */
fun parsePrice(text: String): Long = java.math.BigDecimal(text.trim()).movePointRight(5).longValueExact()
