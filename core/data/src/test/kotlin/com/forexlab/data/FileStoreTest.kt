package com.forexlab.data

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class FileStoreTest {
    private val store = FileStore(Files.createTempDirectory("lab").toFile())
    @Test fun writesAndOverwrites() {
        store.write("notes/a.txt", "1".toByteArray())
        store.write("notes/a.txt", "2".toByteArray())
        assertEquals("2", store.resolve("notes/a.txt").readText())
    }
    @Test fun readsAndDeletes() {
        store.write("a.bin", byteArrayOf(7))
        assertEquals(7, store.read("a.bin").single().toInt())
        assertEquals(true, store.delete("a.bin"))
        assertEquals(false, store.resolve("a.bin").exists())
    }
    @Test fun cleansOnlyOldTempFiles() {
        val old = store.resolve("write1.tmp").apply { writeText("x"); setLastModified(0) }
        val fresh = store.resolve("write2.tmp").apply { writeText("x") }
        store.cleanTemp()
        assertEquals(false, old.exists())
        assertEquals(true, fresh.exists())
    }
    @Test(expected = IllegalArgumentException::class)
    fun blocksTraversal() { store.resolve("../outside") }
}
