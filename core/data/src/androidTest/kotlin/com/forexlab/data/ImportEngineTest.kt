package com.forexlab.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.forexlab.common.Timeframe
import com.forexlab.importer.PriceSide
import com.forexlab.importer.Profiles
import java.io.File
import java.math.BigDecimal
import java.nio.charset.Charset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class ImportEngineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val db = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
    private val dir = File(context.cacheDir, "import-test-${System.nanoTime()}")
    private var free = Long.MAX_VALUE
    private val engine = ImportEngine(db, dir, { free }, reserve = 1, batch = 2)
    private val t = 1577959200000L // 2020-01-02 10:00 UTC
    @After fun close() { db.close(); dir.deleteRecursively() }

    private fun row(minute: Int, close: String = "1.10000", volume: String = "0.1") =
        "${t + minute * 60_000L},1.10000,1.20000,1.00000,$close,$volume"
    private fun start(vararg rows: String, side: PriceSide = PriceSide.BID, stop: () -> Boolean = { false }): Long {
        val bytes = ("timestamp,open,high,low,close,volume\n" + rows.joinToString("\n")).toByteArray()
        return engine.start("x.csv", { bytes.inputStream() }, bytes.size.toLong(), "EURUSD", "test", side, Profiles.dukascopy, stop)
    }
    private fun bars(job: Long, tf: Timeframe = Timeframe.M1) = runBlocking {
        val dataset = engine.history().first { it.id == job }.datasetId.toInt()
        MarketStore(db.market()).bars(dataset, t, t + 3_600_000, tf, 100)
    }
    private fun status(job: Long) = engine.history().first { it.id == job }.status

    @Test fun importsExactlyAndBuildsDerivedData() {
        val job = start(row(0, volume = "97254.4900000001"), row(3), row(3))
        engine.commit(job)
        assertEquals("DONE", status(job))
        assertEquals(BigDecimal("97254.4900000001"), bars(job).first().volume)
        assertEquals("1", engine.report(job)["fileDuplicates"])
        assertEquals("1", engine.report(job)["gaps"])
        assertEquals(2, bars(job, Timeframe.H1).single().m1Count)
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }
    @Test fun keepsExistingUnlessReplaceIsChosen() {
        engine.commit(start(row(0)))
        val keep = start(row(0, "1.15000")); engine.commit(keep)
        assertEquals(110000L, bars(keep).single().close)
        assertEquals("1", engine.report(keep)["conflicts"])
        val replace = start(row(0, "1.15000")); engine.commit(replace, engine.report(replace)["review"])
        assertEquals(115000L, bars(replace).single().close)
    }
    @Test fun rejectedRowsNeedConfirmation() {
        val job = start(row(0), "bad")
        assertThrows(IllegalStateException::class.java) { engine.commit(job) }
        engine.commit(job, allowRejected = true)
        assertEquals("DONE", status(job))
    }
    @Test fun conflictingRowsInsideCsvNeedExplicitConfirmation() {
        val job = start(row(0, "1.10000"), row(0, "1.15000"))
        assertEquals("1", engine.report(job)["fileConflicts"])
        assertTrue(engine.issues(job).any { it.type == "CONFLICT_IN_FILE" })

        assertThrows(IllegalStateException::class.java) { engine.commit(job) }
        assertEquals("AWAITING_CONFIRMATION", status(job))
        assertTrue(bars(job).isEmpty())

        // Approval for rejected rows must not authorize conflicting duplicate timestamps.
        assertThrows(IllegalStateException::class.java) { engine.commit(job, allowRejected = true) }

        engine.commit(job, allowFileConflicts = true)
        assertEquals("DONE", status(job))
        // Explicit approval preserves the existing first-row-wins import policy.
        assertEquals(110000L, bars(job).single().close)
    }

    @Test fun stoppedCommitRollsBack() {
        val job = start(row(0))
        engine.commit(job, stop = { true })
        assertEquals("AWAITING_CONFIRMATION", status(job))
        assertTrue(bars(job).isEmpty())
    }
    @Test fun pausedStagingResumesWithoutDoubleCounting() {
        var polls = 0
        val job = start(row(0), row(1), row(2), row(3), stop = { ++polls > 3 })
        assertEquals("STAGING", status(job))
        engine.recover()
        engine.resume(job, Profiles.dukascopy)
        assertEquals(4L, engine.history().first().acceptedRows)
    }
    @Test fun interruptedCommitCanBeRetried() {
        val job = start(row(0))
        val saved = db.imports().job(job)!!
        db.imports().update(saved.copy(status = "COMMITTING"))
        engine.commit(job)
        assertEquals("DONE", status(job))
    }
    @Test fun failureInsideCommitRollsBack() {
        val job = start(row(0))
        assertThrows(RuntimeException::class.java) { engine.commit(job, stop = { throw RuntimeException("boom") }) }
        assertEquals("AWAITING_CONFIRMATION", status(job))
        assertTrue(bars(job).isEmpty())
    }
    @Test fun gapAcrossWeekendWithMissingMinutesNeedsReview() {
        val job = start("1578088620000,1.1,1.2,1.0,1.1,1", "1578261720000,1.1,1.2,1.0,1.1,1")
        engine.commit(job)
        db.query("SELECT classification FROM data_gap", null).use {
            it.moveToFirst(); assertEquals("REVIEW_REQUIRED", it.getString(0))
        }
    }
    @Test fun copyResumesAfterShortage() {
        free = 0
        val job = start(row(0))
        free = Long.MAX_VALUE
        val bytes = ("timestamp,open,high,low,close,volume\n" + row(0)).toByteArray()
        engine.run(job, { bytes.inputStream() }, bytes.size.toLong(), Profiles.dukascopy)
        assertEquals("AWAITING_CONFIRMATION", status(job))
    }
    @Test fun failedStagingCanBeRetriedFromPrivateCopy() {
        val job = start(row(0), row(1))
        val saved = db.imports().job(job)!!
        db.imports().clearStaging(job)
        db.imports().update(saved.copy(status = "FAILED", checkpointLine = 0,
            acceptedRows = 0, rejectedRows = 0, settings = "symbol=EURUSD;side=BID"))
        engine.run(job, { error("private copy should be reused") }, 0, Profiles.dukascopy)
        assertEquals("AWAITING_CONFIRMATION", status(job))
        assertEquals(2L, engine.history().first { it.id == job }.acceptedRows)
    }

    @Test fun copyCanRetryAfterRecoveryBeforePrivateCopy() {
        val bytes = ("timestamp,open,high,low,close,volume\n" + row(0)).toByteArray()
        val job = engine.create("x.csv", "EURUSD", "test", PriceSide.BID, Profiles.dukascopy)
        engine.recover() // COPYING without a private copy becomes FAILED.
        assertEquals("FAILED", status(job))
        engine.run(job, { bytes.inputStream() }, bytes.size.toLong(), Profiles.dukascopy)
        assertEquals("AWAITING_CONFIRMATION", status(job))
    }
    @Test fun newConflictSinceReviewNeedsNewReview() {
        val first = start(row(0))
        val second = start(row(0, "1.15000"))
        val seen = engine.report(second)["review"]
        engine.commit(first)
        engine.commit(second, seen)
        assertEquals("AWAITING_CONFIRMATION", status(second))
        assertEquals(110000L, bars(first).single().close)
        engine.commit(second, engine.report(second)["review"])
        assertEquals(115000L, bars(first).single().close)
    }
    @Test fun sameCountButDifferentValuesIsRefused() {
        engine.commit(start(row(0)))
        val reviewed = start(row(0, "1.15000"))
        val seen = engine.report(reviewed)["review"]
        assertEquals(110000L, engine.conflicts(reviewed).single().oldC)
        val other = start(row(0, "1.12000"))
        engine.commit(other, engine.report(other)["review"])
        engine.commit(reviewed, seen)
        assertEquals("AWAITING_CONFIRMATION", status(reviewed))
        assertEquals("1", engine.report(reviewed)["conflicts"])
        assertEquals(112000L, bars(other).single().close)
    }
    @Test fun unknownTokenReplacesNothing() {
        engine.commit(start(row(0)))
        val job = start(row(0, "1.15000"))
        engine.commit(job, "not-a-review")
        assertEquals("AWAITING_CONFIRMATION", status(job))
        assertEquals(110000L, bars(job).single().close)
    }
    @Test fun rebuildingEarlierRangeDoesNotTruncateFollowingDailyAggregate() {
        // Jan 2 17:00 New York is 22:00 UTC. Keep three bars in that D1
        // session, then import an earlier bar whose range ends before 17:00 NY.
        val later = start(row(12), row(13), row(15))
        engine.commit(later)
        val dataset = engine.history().first { it.id == later }.datasetId
        val dailyStart = com.forexlab.common.Sessions.bucketStart(Timeframe.D1, t + 12 * 60_000L)
        val before = db.query(
            "SELECT m1Count FROM candle_agg WHERE datasetId = ? AND timeframe = 'D1' AND openTime = ?",
            arrayOf(dataset, dailyStart)
        ).use { c -> check(c.moveToFirst()); c.getInt(0) }
        assertEquals(3, before)

        val earlier = start(row(-780))
        engine.commit(earlier)
        val after = db.query(
            "SELECT m1Count FROM candle_agg WHERE datasetId = ? AND timeframe = 'D1' AND openTime = ?",
            arrayOf(dataset, dailyStart)
        ).use { c -> check(c.moveToFirst()); c.getInt(0) }
        assertEquals(3, after)
    }
    @Test fun importUsesProfileEncoding() {
        val profile = com.forexlab.importer.ImportProfile(
            "encoded-test", com.forexlab.importer.Columns(0, 1, 2, 3, 4, 5),
            com.forexlab.importer.TimeFormat.EpochMillis,
            expectedHeader = listOf("tímestamp", "open", "high", "low", "close", "volume"),
            encoding = "ISO-8859-1",
        )
        val text = "tímestamp,open,high,low,close,volume\n" + row(0)
        val bytes = text.toByteArray(Charset.forName("ISO-8859-1"))
        val job = engine.start("encoded.csv", { bytes.inputStream() }, bytes.size.toLong(),
            "EURUSD", "test", PriceSide.BID, profile)
        assertEquals("AWAITING_CONFIRMATION", status(job))
    }

    @Test fun cancelledJobCannotCommit() {
        val job = start(row(0))
        engine.cancel(job)
        assertThrows(IllegalStateException::class.java) { engine.commit(job) }
        assertTrue(bars(job).isEmpty())
    }
    @Test fun lowSpacePauses() {
        free = 0
        assertEquals("PAUSED_NO_SPACE", status(start(row(0))))
    }
    @Test fun bidAndAskStaySeparate() {
        val bid = start(row(0)); engine.commit(bid)
        val ask = start(row(0, "1.15000"), side = PriceSide.ASK); engine.commit(ask)
        assertEquals(110000L, bars(bid).single().close)
        assertEquals(115000L, bars(ask).single().close)
    }
}
