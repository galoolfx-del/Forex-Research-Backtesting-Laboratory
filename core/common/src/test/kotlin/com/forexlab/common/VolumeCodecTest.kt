package com.forexlab.common

import java.math.BigDecimal
import java.math.BigInteger
import java.util.Random
import org.junit.Assert.*
import org.junit.Test

class VolumeCodecTest {
    private fun roundTrip(value: BigDecimal) =
        assertEquals("$value", 0, value.compareTo(VolumeCodec.decode(VolumeCodec.encode(value))))

    @Test fun edgeValues() = listOf("0", "0.000", "1", "125.07", "125.06999969482422", "99999999999999999",
        "1E+16", "1E-31", "97254.4900").forEach { roundTrip(BigDecimal(it)) }

    @Test fun randomValues() {
        val random = Random(7)
        repeat(20_000) {
            val digits = BigInteger(56, random) // below 10^17
            roundTrip(BigDecimal(digits, random.nextInt(32)))
        }
    }
    @Test fun equalValuesEncodeEqually() =
        assertEquals(VolumeCodec.encode(BigDecimal("1.5")), VolumeCodec.encode(BigDecimal("1.5000")))

    @Test fun rejectsInsteadOfRounding() =
        listOf("-1", "100000000000000001", "1E+17", "1E-32", "1.00000000000000001", "1E+1000000000").forEach {
            assertThrows(it, IllegalArgumentException::class.java) { VolumeCodec.encode(BigDecimal(it)) }
        }
}
