package com.forexlab.common

import java.math.BigDecimal

/** Approved lossless form: coefficient * 32 + scale. Rejects what it cannot hold; never rounds. */
object VolumeCodec {
    private val MAX_COEFFICIENT = BigDecimal("99999999999999999").toBigInteger() // 17 digits

    fun encode(volume: BigDecimal): Long {
        require(volume.signum() >= 0) { "Negative volume" }
        if (volume.signum() == 0) return 0
        var value = volume.stripTrailingZeros()
        // Checked before setScale so an absurd exponent cannot allocate a huge number.
        require(value.scale() <= 31 && value.precision().toLong() - value.scale() <= 17) { "Unsupported volume" }
        if (value.scale() < 0) value = value.setScale(0)
        require(value.unscaledValue() <= MAX_COEFFICIENT) { "Unsupported volume precision" }
        return value.unscaledValue().toLong() * 32 + value.scale()
    }

    fun decode(packed: Long): BigDecimal {
        require(packed >= 0) { "Invalid packed volume" }
        return BigDecimal.valueOf(packed ushr 5, (packed and 31).toInt())
    }
}
