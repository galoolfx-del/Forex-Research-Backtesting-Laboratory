package com.forexlab.data

import java.io.File

/** Factor and reserve have no defaults: the start rule still needs approval. Never deletes anything. */
object SpaceGuard {
    fun requiredBytes(sourceBytes: Long, factor: Int, reserveBytes: Long): Long {
        require(sourceBytes >= 0 && factor > 0 && reserveBytes >= 0)
        return Math.addExact(Math.multiplyExact(sourceBytes, factor.toLong()), reserveBytes)
    }
    /** usableSpace does not ask Android to evict other apps' caches. */
    fun hasRoom(directory: File, requiredBytes: Long): Boolean = directory.usableSpace >= requiredBytes
}
