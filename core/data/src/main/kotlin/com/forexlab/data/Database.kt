package com.forexlab.data

import android.content.Context
import androidx.room.*
import com.forexlab.common.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

@Entity(tableName = "candles_m1", primaryKeys = ["symbol", "openTime"])
data class CandleEntity(val symbol: String, val openTime: Long, val open: Long, val high: Long,
                        val low: Long, val close: Long, val volume: Long)

@Dao
interface CandleDao {
    @Upsert suspend fun upsert(rows: List<CandleEntity>)
    @Query("SELECT * FROM candles_m1 WHERE symbol = :symbol AND openTime >= :from AND openTime < :to ORDER BY openTime")
    fun range(symbol: String, from: Long, to: Long): Flow<List<CandleEntity>>
}

// Schema changes: bump version and add a Migration. Destructive fallback is never enabled.
@Database(entities = [CandleEntity::class, InstrumentRow::class, DatasetRow::class, CandleM1Row::class, CandleAggRow::class, ImportJobRow::class, ImportIssueRow::class, DataGapRow::class, StagingCandleRow::class, ImportProfileRow::class], version = 2, exportSchema = true)
abstract class LabDatabase : RoomDatabase() {
    abstract fun candles(): CandleDao
    abstract fun market(): MarketDao
    abstract fun imports(): ImportDao
    companion object {
        fun open(context: Context) =
            Room.databaseBuilder(context, LabDatabase::class.java, "forexlab.db")
                .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
                .openHelperFactory(DurableOpenHelperFactory())
                .addMigrations(*MIGRATIONS).build()
        val MIGRATIONS = arrayOf(MIGRATION_1_2)
    }
}

class CandleRepository(private val dao: CandleDao, private val logger: Logger,
                       private val dispatch: Dispatch = Dispatch()) {
    /** Rejects the whole batch if any bar is invalid. A single upsert call is one transaction. */
    suspend fun save(candles: List<Candle>): Result<Unit> = guarded(logger) {
        require(candles.all { it.isValid }) { "Invalid candle in batch" }
        withContext(dispatch.io) {
            dao.upsert(candles.map { CandleEntity(it.symbol, it.openTime, it.open, it.high, it.low, it.close, it.volume) })
        }
    }
    fun observe(symbol: String, from: Long, to: Long): Flow<List<Candle>> =
        dao.range(symbol, from, to).map { rows ->
            rows.map { Candle(it.symbol, it.openTime, it.open, it.high, it.low, it.close, it.volume) }
        }.catch { logger.error("Candle query failed", it); throw it }.flowOn(dispatch.io)
}
