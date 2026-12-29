package com.forexlab.data

import androidx.room.*

data class TimeRange(val minTime: Long?, val maxTime: Long?)

private const val JOINED = "FROM staging_candle s JOIN candle_m1 m ON m.id = ((:dataset << 32) | (s.openTime / 60000)) WHERE s.jobId = :job"
private const val MERGE = "INTO candle_m1(id, o, h, l, c, volumePacked) SELECT (:dataset << 32) | (openTime / 60000), o, h, l, c, volumePacked FROM staging_candle WHERE jobId = :job"

private const val DIFFERS = "NOT (m.o = s.o AND m.h = s.h AND m.l = s.l AND m.c = s.c AND m.volumePacked IS s.volumePacked)"

/** A stored bar and the imported bar that disagrees with it. Volumes are packed. */
data class ConflictRow(val openTime: Long, val oldO: Long, val oldH: Long, val oldL: Long, val oldC: Long, val oldVolume: Long?,
                       val newO: Long, val newH: Long, val newL: Long, val newC: Long, val newVolume: Long?)

/** Blocking queries: the engine calls them from a background thread inside transactions. */
@Dao
interface ImportDao {
    @Insert fun add(row: InstrumentRow): Long
    @Insert fun add(row: DatasetRow): Long
    @Insert fun add(row: ImportJobRow): Long
    @Insert fun addIssues(rows: List<ImportIssueRow>)
    @Insert fun addAggregates(rows: List<CandleAggRow>)
    @Insert fun addGaps(rows: List<DataGapRow>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) fun stage(row: StagingCandleRow): Long
    @Update fun update(job: ImportJobRow)
    @Query("SELECT s.openTime AS openTime, m.o AS oldO, m.h AS oldH, m.l AS oldL, m.c AS oldC, m.volumePacked AS oldVolume, s.o AS newO, s.h AS newH, s.l AS newL, s.c AS newC, s.volumePacked AS newVolume $JOINED AND $DIFFERS AND s.openTime > :after ORDER BY s.openTime LIMIT :limit")
    fun conflicts(job: Long, dataset: Long, after: Long, limit: Int): List<ConflictRow>
    @Query("SELECT * FROM import_issue WHERE jobId = :job ORDER BY id LIMIT :limit")
    fun issues(job: Long, limit: Int): List<ImportIssueRow>

    @Query("SELECT id FROM instrument WHERE symbol = :symbol") fun instrumentId(symbol: String): Long?
    @Query("SELECT id FROM dataset WHERE instrumentId = :instrument AND source = :source AND priceSide = :side")
    fun datasetId(instrument: Long, source: String, side: String): Long?
    @Query("SELECT * FROM import_job WHERE id = :id") fun job(id: Long): ImportJobRow?
    @Query("SELECT * FROM import_job ORDER BY id DESC") fun jobs(): List<ImportJobRow>
    @Query("SELECT COUNT(*) FROM import_job WHERE sha256 = :sha AND status = 'DONE'") fun doneWithHash(sha: String): Int
    @Query("SELECT COUNT(*) FROM import_issue WHERE jobId = :job") fun issueCount(job: Long): Int
    @Query("SELECT * FROM staging_candle WHERE jobId = :job AND openTime = :time")
    fun staged(job: Long, time: Long): StagingCandleRow
    @Query("SELECT MIN(openTime) AS minTime, MAX(openTime) AS maxTime FROM staging_candle WHERE jobId = :job")
    fun stagedRange(job: Long): TimeRange
    @Query("SELECT COUNT(*) $JOINED") fun overlapping(job: Long, dataset: Long): Long
    @Query("SELECT COUNT(*) $JOINED AND m.o = s.o AND m.h = s.h AND m.l = s.l AND m.c = s.c AND m.volumePacked IS s.volumePacked")
    fun identical(job: Long, dataset: Long): Long
    @Query("INSERT OR IGNORE $MERGE") fun mergeKeeping(job: Long, dataset: Long)
    @Query("INSERT OR REPLACE $MERGE") fun mergeReplacing(job: Long, dataset: Long)
    @Query("SELECT * FROM candle_m1 WHERE id >= :first AND id < :until ORDER BY id LIMIT 5000")
    fun page(first: Long, until: Long): List<CandleM1Row>
    @Query("SELECT MAX(id) FROM candle_m1 WHERE id >= :first AND id < :until") fun lastId(first: Long, until: Long): Long?
    @Query("SELECT MIN(id) FROM candle_m1 WHERE id >= :first AND id < :until") fun firstId(first: Long, until: Long): Long?
    // Aggregates and gaps are derived from candle_m1 and rebuilt after deletion.
    @Query("DELETE FROM candle_agg WHERE datasetId = :dataset AND openTime >= :from AND openTime < :until")
    fun deleteAggregates(dataset: Long, from: Long, until: Long)
    @Query("DELETE FROM data_gap WHERE datasetId = :dataset AND startTime >= :from AND startTime <= :until")
    fun deleteGaps(dataset: Long, from: Long, until: Long)
    @Query("DELETE FROM staging_candle WHERE jobId = :job") fun clearStaging(job: Long)
}
