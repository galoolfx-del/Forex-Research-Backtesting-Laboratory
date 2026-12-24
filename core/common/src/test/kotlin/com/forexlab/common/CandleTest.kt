package com.forexlab.common

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class CandleTest {
    private val ok = Candle("EURUSD", 60_000, 110000, 110010, 109990, 110005, 1)
    @Test fun acceptsValid() = assertTrue(ok.isValid)
    @Test fun rejectsBadHigh() = assertFalse(ok.copy(high = 109999).isValid)
    @Test fun rejectsUnalignedTime() = assertFalse(ok.copy(openTime = 61_000).isValid)
}

class GuardedTest {
    private val silent = object : Logger { override fun error(message: String, cause: Throwable?) {} }
    @Test(expected = CancellationException::class) fun rethrowsCancellation() {
        runBlocking { guarded<Unit>(silent) { throw CancellationException() } }
    }
    @Test fun capturesFailure() = runBlocking {
        assertTrue(guarded<Unit>(silent) { error("boom") }.isFailure)
    }
}

class PriceTest {
    @Test fun parsesExactly() {
        assertEquals(110350L, parsePrice("1.103500"))
        assertEquals(15012300L, parsePrice("150.123"))
    }
    @Test(expected = ArithmeticException::class) fun refusesToRound() { parsePrice("1.103501") }
}
