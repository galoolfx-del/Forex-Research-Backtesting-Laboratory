package com.forexlab.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SpaceGuardTest {
    @Test fun addsReserve() = assertEquals(620L, SpaceGuard.requiredBytes(20, 6, 500))
    @Test(expected = ArithmeticException::class) fun refusesOverflow() {
        SpaceGuard.requiredBytes(Long.MAX_VALUE, 2, 0)
    }
}
