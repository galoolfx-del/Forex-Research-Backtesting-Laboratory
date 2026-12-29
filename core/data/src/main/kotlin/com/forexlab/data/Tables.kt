package com.forexlab.data

import androidx.room.*

@Entity(tableName = "instrument", indices = [Index("symbol", unique = true)])
data class InstrumentRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val symbol: String, val baseCurrency: String, val quoteCurrency: String, val pipSize: String?, val displayDigits: Int?)

@Entity(tableName = "dataset", indices = [Index("instrumentId", "source", "priceSide", unique = true)], foreignKeys = [ForeignKey(entity = InstrumentRow::class, parentColumns = ["id"], childColumns = ["instrumentId"], onDelete = ForeignKey.RESTRICT)])
data class DatasetRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val instrumentId: Long, val source: String, val priceSide: String, val volumeKind: String, val volumeUnit: String, val createdAt: Long, val metadata: String?)

@Entity(tableName = "candle_m1")
data class CandleM1Row(@PrimaryKey val id: Long, val o: Long, val h: Long, val l: Long, val c: Long, val volumePacked: Long?)

@Entity(tableName = "candle_agg", primaryKeys = ["datasetId", "timeframe", "openTime"])
data class CandleAggRow(val datasetId: Long, val timeframe: String, val openTime: Long, val o: Long, val h: Long, val l: Long, val c: Long, val volume: String?, val m1Count: Int)

@Entity(tableName = "import_job")
data class ImportJobRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val datasetId: Long, val filename: String, val sha256: String, val profileSnapshot: String, val settings: String, val status: String, val checkpointLine: Long, val acceptedRows: Long, val rejectedRows: Long, val createdAt: Long, val updatedAt: Long)

@Entity(tableName = "import_issue")
data class ImportIssueRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val jobId: Long, val line: Long, val type: String, val description: String)

@Entity(tableName = "data_gap", primaryKeys = ["datasetId", "startTime"])
data class DataGapRow(val datasetId: Long, val startTime: Long, val endTime: Long, val classification: String)

@Entity(tableName = "staging_candle", primaryKeys = ["jobId", "openTime"])
data class StagingCandleRow(val jobId: Long, val openTime: Long, val o: Long, val h: Long, val l: Long, val c: Long, val volumePacked: Long?, val line: Long)

@Entity(tableName = "import_profile")
data class ImportProfileRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val delimiter: String, val header: String, val encoding: String, val decimalSeparator: String, val columnMapping: String, val dateTimePattern: String?, val timezone: String, val timestampMeaning: String, val priceSide: String?, val volumeMeaning: String, val volumeUnit: String, val flatBarSetting: String)
