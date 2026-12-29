package com.forexlab.data

import androidx.room.*
import com.forexlab.common.*

/** Inserts abort on an existing key, so nothing is ever overwritten. Staged commit is Stage 2. */
@Dao
interface MarketDao {
    @Insert suspend fun insert(instrument: InstrumentRow): Long
    @Insert suspend fun insert(dataset: DatasetRow): Long
    @Insert suspend fun insert(candles: List<CandleM1Row>)
    @Query("SELECT * FROM dataset ORDER BY id") suspend fun datasets(): List<DatasetRow>
    @Query("SELECT * FROM candle_m1 WHERE id >= :first AND id < :until ORDER BY id LIMIT :limit")
    suspend fun candles(first: Long, until: Long, limit: Int): List<CandleM1Row>
}

class MarketStore(private val dao: MarketDao) {
    /** A bounded window of M1 bars. The caller picks the limit; the last bucket may be partial. */
    suspend fun bars(datasetId: Int, from: Long, until: Long, timeframe: Timeframe, limit: Int): List<Bar> {
        val rows = dao.candles(CandleKey.encode(datasetId, from), CandleKey.encode(datasetId, until), limit)
        val m1 = rows.asSequence().map {
            Bar(CandleKey.openTimeMs(it.id), it.o, it.h, it.l, it.c, it.volumePacked?.let(VolumeCodec::decode))
        }
        return aggregate(timeframe, m1).toList()
    }
}
