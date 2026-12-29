package com.forexlab.common

/** Approved key: (datasetId shl 32) or UTC epoch minute. */
object CandleKey {
    private const val MAX_MINUTE = 0xFFFF_FFFFL
    fun encode(datasetId: Int, openTimeMs: Long): Long {
        require(datasetId > 0) { "datasetId must be positive" }
        require(openTimeMs >= 0 && openTimeMs % 60_000 == 0L) { "Not a whole minute from 1970" }
        val minute = openTimeMs / 60_000
        require(minute <= MAX_MINUTE) { "Time out of range" }
        return (datasetId.toLong() shl 32) or minute
    }
    fun datasetId(key: Long): Int = (key ushr 32).toInt()
    fun openTimeMs(key: Long): Long = (key and MAX_MINUTE) * 60_000
}
