package com.forexlab.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

private val CREATE = listOf(
    """CREATE TABLE IF NOT EXISTS `instrument` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `symbol` TEXT NOT NULL, `baseCurrency` TEXT NOT NULL, `quoteCurrency` TEXT NOT NULL, `pipSize` TEXT, `displayDigits` INTEGER)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_instrument_symbol` ON `instrument` (`symbol`)""",
    """CREATE TABLE IF NOT EXISTS `dataset` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `instrumentId` INTEGER NOT NULL, `source` TEXT NOT NULL, `priceSide` TEXT NOT NULL, `volumeKind` TEXT NOT NULL, `volumeUnit` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `metadata` TEXT, FOREIGN KEY(`instrumentId`) REFERENCES `instrument`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT)""",
    """CREATE UNIQUE INDEX IF NOT EXISTS `index_dataset_instrumentId_source_priceSide` ON `dataset` (`instrumentId`, `source`, `priceSide`)""",
    """CREATE TABLE IF NOT EXISTS `candle_m1` (`id` INTEGER PRIMARY KEY NOT NULL, `o` INTEGER NOT NULL, `h` INTEGER NOT NULL, `l` INTEGER NOT NULL, `c` INTEGER NOT NULL, `volumePacked` INTEGER)""",
    """CREATE TABLE IF NOT EXISTS `candle_agg` (`datasetId` INTEGER NOT NULL, `timeframe` TEXT NOT NULL, `openTime` INTEGER NOT NULL, `o` INTEGER NOT NULL, `h` INTEGER NOT NULL, `l` INTEGER NOT NULL, `c` INTEGER NOT NULL, `volume` TEXT, `m1Count` INTEGER NOT NULL, PRIMARY KEY(`datasetId`, `timeframe`, `openTime`))""",
    """CREATE TABLE IF NOT EXISTS `import_job` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `datasetId` INTEGER NOT NULL, `filename` TEXT NOT NULL, `sha256` TEXT NOT NULL, `profileSnapshot` TEXT NOT NULL, `settings` TEXT NOT NULL, `status` TEXT NOT NULL, `checkpointLine` INTEGER NOT NULL, `acceptedRows` INTEGER NOT NULL, `rejectedRows` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)""",
    """CREATE TABLE IF NOT EXISTS `import_issue` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `jobId` INTEGER NOT NULL, `line` INTEGER NOT NULL, `type` TEXT NOT NULL, `description` TEXT NOT NULL)""",
    """CREATE TABLE IF NOT EXISTS `data_gap` (`datasetId` INTEGER NOT NULL, `startTime` INTEGER NOT NULL, `endTime` INTEGER NOT NULL, `classification` TEXT NOT NULL, PRIMARY KEY(`datasetId`, `startTime`))""",
    """CREATE TABLE IF NOT EXISTS `staging_candle` (`jobId` INTEGER NOT NULL, `openTime` INTEGER NOT NULL, `o` INTEGER NOT NULL, `h` INTEGER NOT NULL, `l` INTEGER NOT NULL, `c` INTEGER NOT NULL, `volumePacked` INTEGER, `line` INTEGER NOT NULL, PRIMARY KEY(`jobId`, `openTime`))""",
    """CREATE TABLE IF NOT EXISTS `import_profile` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `delimiter` TEXT NOT NULL, `header` TEXT NOT NULL, `encoding` TEXT NOT NULL, `decimalSeparator` TEXT NOT NULL, `columnMapping` TEXT NOT NULL, `dateTimePattern` TEXT, `timezone` TEXT NOT NULL, `timestampMeaning` TEXT NOT NULL, `priceSide` TEXT, `volumeMeaning` TEXT NOT NULL, `volumeUnit` TEXT NOT NULL, `flatBarSetting` TEXT NOT NULL)"""
)

// The v1 table is copied, never dropped. Rows that are invalid or cannot be keyed stay there and are listed in import_issue.
private const val COPYABLE = "openTime >= 0 AND openTime < 4102444800000 AND openTime % 60000 = 0 AND volume BETWEEN 0 AND 99999999999999999 AND low > 0 AND low <= min(open, close) AND high >= max(open, close) AND trim(candles_m1.symbol) <> ''"

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        CREATE.forEach(db::execSQL)
        db.execSQL("""INSERT INTO instrument(symbol, baseCurrency, quoteCurrency)
            SELECT DISTINCT symbol, substr(symbol,1,3), substr(symbol,4,3) FROM candles_m1""")
        db.execSQL("""INSERT INTO dataset(instrumentId, source, priceSide, volumeKind, volumeUnit, createdAt)
            SELECT id, 'unknown-v1', 'UNKNOWN', 'UNKNOWN', 'UNKNOWN', 0 FROM instrument""")
        db.execSQL("""INSERT INTO candle_m1(id, o, h, l, c, volumePacked)
            SELECT (d.id << 32) | (candles_m1.openTime / 60000), candles_m1.open, candles_m1.high, candles_m1.low, candles_m1.close, candles_m1.volume * 32
            FROM candles_m1 JOIN instrument i ON i.symbol = candles_m1.symbol JOIN dataset d ON d.instrumentId = i.id
            WHERE $COPYABLE""")
        db.execSQL("""INSERT INTO import_issue(jobId, line, type, description)
            SELECT 0, rowid, 'LEGACY_NOT_MIGRATED', symbol || ' ' || openTime FROM candles_m1 WHERE NOT ($COPYABLE)""")
    }
}
