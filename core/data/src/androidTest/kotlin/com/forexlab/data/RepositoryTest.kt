package com.forexlab.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.forexlab.common.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RepositoryTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, LabDatabase::class.java).build()
    private val repo = CandleRepository(db.candles(), object : Logger {
        override fun error(message: String, cause: Throwable?) {}
    })
    private val bar = Candle("EURUSD", 60_000, 110000, 110010, 109990, 110005, 1)
    private suspend fun all() = repo.observe("EURUSD", 0, 600_000).first()
    @After fun close() = db.close()

    @Test fun dataSurvivesReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "persist-test.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, LabDatabase::class.java, name).build()
        val first = open()
        first.candles().upsert(listOf(CandleEntity("EURUSD", 60_000, 2, 3, 1, 2, 0)))
        first.close()
        val second = open()
        assertEquals(1, second.candles().range("EURUSD", 0, 120_000).first().size)
        second.close()
        assertTrue(context.deleteDatabase(name))
    }
    @Test fun upsertReplacesSameMinute() = runBlocking {
        repo.save(listOf(bar)).getOrThrow()
        repo.save(listOf(bar.copy(volume = 9))).getOrThrow()
        assertEquals(listOf(bar.copy(volume = 9)), all())
    }
    @Test fun invalidBatchWritesNothing() = runBlocking {
        assertTrue(repo.save(listOf(bar, bar.copy(openTime = 61_000))).isFailure)
        assertTrue(all().isEmpty())
    }
}
