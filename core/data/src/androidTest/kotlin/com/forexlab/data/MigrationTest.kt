package com.forexlab.data

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.forexlab.common.Timeframe
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

class MigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    @get:Rule val helper = MigrationTestHelper(instrumentation, LabDatabase::class.java)

    private fun SupportSQLiteDatabase.count(table: String) =
        query("SELECT COUNT(*) FROM $table").use { it.moveToFirst(); it.getInt(0) }

    @Test fun invalidRowsStayAndAreListed() {
        val name = "migration-invalid.db"
        helper.createDatabase(name, 1).apply {
            listOf("'EURUSD',60000,2,4,1,3,10", "'eurusd',60000,2,4,1,3,10", "'EURUSD',61000,2,4,1,3,10",
                "'EURUSD',120000,2,1,4,3,10", "'EURUSD',180000,2,4,1,3,-1", "'EURUSD',240000,2,4,1,3,100000000000000000")
                .forEach { execSQL("INSERT INTO candles_m1 VALUES($it)") }
            // The version 1 primary key makes exact duplicates impossible.
            assertThrows(SQLiteConstraintException::class.java) { execSQL("INSERT INTO candles_m1 VALUES('EURUSD',60000,9,9,9,9,9)") }
            close()
        }
        helper.runMigrationsAndValidate(name, 2, false, MIGRATION_1_2).use {
            assertEquals(6, it.count("candles_m1"))
            assertEquals(2, it.count("candle_m1"))
            assertEquals(4, it.count("import_issue"))
        }
    }

    @Test fun failedMigrationRollsBackAndCanBeRetried() {
        val name = "migration-retry.db"
        helper.createDatabase(name, 1).apply { execSQL("INSERT INTO candles_m1 VALUES('EURUSD',60000,2,4,1,3,10)"); close() }
        val failing = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) { MIGRATION_1_2.migrate(db); error("interrupted") }
        }
        val broken = Room.databaseBuilder(instrumentation.targetContext, LabDatabase::class.java, name)
            .addMigrations(failing).build()
        assertThrows(Exception::class.java) { broken.openHelper.writableDatabase }
        broken.close()
        helper.runMigrationsAndValidate(name, 2, false, MIGRATION_1_2).use {
            assertEquals(1, it.count("candles_m1"))
            assertEquals(1, it.count("candle_m1"))
        }
    }

    @Test fun oneToTwoKeepsAndCopiesData() {
        val name = "migration-test.db"
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO candles_m1 VALUES('EURUSD', 60000, 2, 4, 1, 3, 10)")
            execSQL("INSERT INTO candles_m1 VALUES('EURUSD', 120000, 3, 5, 2, 4, 5)")
            close()
        }
        helper.runMigrationsAndValidate(name, 2, false, MIGRATION_1_2).close()
        val db = Room.databaseBuilder(instrumentation.targetContext, LabDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2).build()
        runBlocking {
            val id = db.market().datasets().single().id.toInt()
            val bar = MarketStore(db.market()).bars(id, 0, 600_000, Timeframe.M5, 10).single()
            assertEquals(listOf(2L, 5L, 1L, 4L), listOf(bar.open, bar.high, bar.low, bar.close))
            assertEquals(0, BigDecimal(15).compareTo(bar.volume!!))
            assertEquals(2, db.candles().range("EURUSD", 0, 600_000).first().size)
        }
        db.close()
    }
}
