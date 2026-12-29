package com.forexlab.data

import android.database.sqlite.SQLiteFullException
import com.forexlab.common.*
import com.forexlab.importer.*
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.nio.charset.Charset

enum class JobState { COPYING, STAGING, AWAITING_CONFIRMATION, COMMITTING, DONE, PAUSED_NO_SPACE, FAILED, CANCELLED }

private class Stopped : RuntimeException()
private class NoSpace : RuntimeException()

/**
 * Call from a background thread. One engine per process serializes imports.
 * stop() is polled between batches: it pauses staging and rolls back a commit.
 */
class ImportEngine(
    private val db: LabDatabase,
    private val directory: File,
    private val freeBytes: () -> Long = { directory.apply { mkdirs() }.usableSpace },
    private val reserve: Long = 500L * 1024 * 1024,
    private val batch: Int = 5000,
) {
    private val dao = db.imports()

    fun history(): List<ImportJobRow> = dao.jobs()
    fun report(jobId: Long): Map<String, String> = info(load(jobId))
    private fun load(id: Long) = requireNotNull(dao.job(id)) { "Unknown import job" }
    private fun file(id: Long) = File(directory, "job-$id.csv")
    private fun info(job: ImportJobRow): Map<String, String> =
        job.settings.split(';').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }

    private fun save(job: ImportJobRow, state: JobState = JobState.valueOf(job.status),
                     extra: Map<String, Any> = emptyMap()): ImportJobRow {
        val settings = (info(job) + extra.mapValues { it.value.toString() }).entries.joinToString(";") { "${it.key}=${it.value}" }
        return job.copy(status = state.name, settings = settings, updatedAt = System.currentTimeMillis()).also(dao::update)
    }

    /** Pages through the bars a replacement would change. Pass the last openTime to continue. */
    fun conflicts(jobId: Long, after: Long = -1, limit: Int = 200): List<ConflictRow> =
        dao.conflicts(jobId, load(jobId).datasetId, after, limit)

    /** jobId 0 lists version 1 rows that could not be migrated; they are still in candles_m1. */
    fun issues(jobId: Long, limit: Int = 1000): List<ImportIssueRow> = dao.issues(jobId, limit)
    fun legacyNotMigrated(): Int = dao.issueCount(0)

    /** Fingerprint of every conflicting bar, old and new values. Call inside a transaction. */
    private fun reviewToken(job: ImportJobRow): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("${job.id}:${job.datasetId}\n".toByteArray())
        var after = -1L
        while (true) {
            val page = dao.conflicts(job.id, job.datasetId, after, 1000)
            if (page.isEmpty()) break
            page.forEach { digest.update("$it\n".toByteArray()) }
            after = page.last().openTime
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun needSpace(bytes: Long) { if (freeBytes() < bytes) throw NoSpace() }

    /** Records the job quickly, so a background worker can be restarted against the same id. */
    fun create(filename: String, symbol: String, source: String, side: PriceSide, profile: ImportProfile): Long {
        require(symbol.matches(Regex("[A-Z0-9]{3,12}"))) { "Invalid symbol" }
        require(side != PriceSide.MID || "mid" in filename.lowercase()) { "Choose Bid or Ask" }
        val other = if (side == PriceSide.BID) "ask" else "bid"
        require(Regex("(^|[-_.])$other([-_.]|$)") !in filename.lowercase()) { "File name suggests the other price side" }
        return db.runInTransaction<Long> {
            val instrument = dao.instrumentId(symbol)
                ?: dao.add(InstrumentRow(symbol = symbol, baseCurrency = symbol.take(3), quoteCurrency = symbol.drop(3),
                    pipSize = null, displayDigits = null))
            val dataset = dao.datasetId(instrument, source, side.name)
                ?: dao.add(DatasetRow(instrumentId = instrument, source = source, priceSide = side.name,
                    volumeKind = "PROVIDER", volumeUnit = "UNKNOWN", createdAt = System.currentTimeMillis(), metadata = null))
            val now = System.currentTimeMillis()
            dao.add(ImportJobRow(datasetId = dataset, filename = filename, sha256 = "", profileSnapshot = profile.toString(),
                settings = "symbol=$symbol;side=${side.name}", status = JobState.COPYING.name, checkpointLine = 0,
                acceptedRows = 0, rejectedRows = 0, createdAt = now, updatedAt = now))
        }
    }

    /** Copies if still needed, then stages. Safe to call again after an interruption. */
    @Synchronized
    fun run(jobId: Long, open: () -> InputStream, sizeBytes: Long, profile: ImportProfile, stop: () -> Boolean = { false }) {
        val job = load(jobId)
        // A process may die during the initial copy. recover() marks that job FAILED;
        // if the user selects the source again, allow the private copy to be retried.
        val needsCopy = job.sha256.isEmpty() &&
            (job.status == JobState.COPYING.name || job.status == JobState.PAUSED_NO_SPACE.name ||
                job.status == JobState.FAILED.name)
        if (needsCopy && !copy(job, open, sizeBytes, stop)) return
        resume(jobId, profile, stop)
    }

    fun start(filename: String, open: () -> InputStream, sizeBytes: Long, symbol: String, source: String,
              side: PriceSide, profile: ImportProfile, stop: () -> Boolean = { false }): Long =
        create(filename, symbol, source, side, profile).also { run(it, open, sizeBytes, profile, stop) }

    private fun copy(job: ImportJobRow, open: () -> InputStream, sizeBytes: Long, stop: () -> Boolean): Boolean {
        val part = File(directory, "job-${job.id}.part")
        try {
            directory.mkdirs()
            part.delete()
            needSpace(Math.addExact(Math.multiplyExact(sizeBytes.coerceAtLeast(0), 6L), reserve))
            val digest = MessageDigest.getInstance("SHA-256")
            open().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (stop()) throw Stopped()
                        val count = input.read(buffer)
                        if (count < 0) break
                        needSpace(reserve)
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
            check(part.renameTo(file(job.id))) { "Could not finish the copy" }
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            save(job.copy(sha256 = sha), JobState.STAGING, mapOf("importedBefore" to (dao.doneWithHash(sha) > 0)))
            return true
        } catch (e: Stopped) { part.delete() } // still COPYING: a system stop must not cancel the job
          catch (e: NoSpace) { part.delete(); save(job, JobState.PAUSED_NO_SPACE) }
          catch (e: Exception) {
            part.delete()
            save(job, JobState.FAILED, mapOf("error" to "copy failed, select the file again"))
        }
        return false
    }

    /** Stages, or continues staging, from the private copy. */
    @Synchronized
    fun resume(jobId: Long, profile: ImportProfile, stop: () -> Boolean = { false }) {
        var job = load(jobId)
        if (job.sha256.isEmpty()) return // no private copy yet: run() needs the source
        if (job.status != JobState.STAGING.name && job.status != JobState.PAUSED_NO_SPACE.name &&
            job.status != JobState.FAILED.name) return
        try {
            check(file(jobId).isFile && sha256(file(jobId)) == job.sha256) { "Private copy missing or changed; select the file again" }
            require(profile.toString() == job.profileSnapshot) { "Resume needs the same import profile" }
            if (info(job)["staged"] == "true") { save(job, JobState.AWAITING_CONFIRMATION); return }
            job = save(job, JobState.STAGING)
            var issues = dao.issueCount(jobId)
            file(jobId).bufferedReader(Charset.forName(profile.encoding)).use { reader ->
                for (rows in CsvImporter(profile).parse(reader).filter { it.line > job.checkpointLine }.chunked(batch)) {
                    if (stop()) return
                    needSpace(reserve)
                    // Rows, issues, counts and checkpoint are committed together.
                    db.runInTransaction(Runnable {
                        var accepted = 0L; var rejected = 0L
                        var duplicates = info(job)["fileDuplicates"]?.toLong() ?: 0L
                        var conflicts = info(job)["fileConflicts"]?.toLong() ?: 0L
                        val found = mutableListOf<ImportIssueRow>()
                        fun issue(line: Long, type: String) {
                            if (issues < 1000) { found += ImportIssueRow(jobId = jobId, line = line, type = type, description = type); issues++ }
                        }
                        for (row in rows) when (row) {
                            is RowResult.Rejected -> { rejected++; issue(row.line, row.reason.name) }
                            is RowResult.Valid -> {
                                accepted++
                                val b = row.bar
                                val staged = StagingCandleRow(jobId, b.openTime, b.open, b.high, b.low, b.close,
                                    b.volume?.let(VolumeCodec::encode), row.line)
                                if (dao.stage(staged) == -1L) {
                                    if (dao.staged(jobId, b.openTime).copy(line = row.line) == staged) duplicates++
                                    else { conflicts++; issue(row.line, "CONFLICT_IN_FILE") }
                                }
                            }
                        }
                        dao.addIssues(found)
                        save(job.copy(checkpointLine = rows.last().line, acceptedRows = job.acceptedRows + accepted,
                            rejectedRows = job.rejectedRows + rejected),
                            extra = mapOf("fileDuplicates" to duplicates, "fileConflicts" to conflicts))
                    })
                    job = load(jobId)
                }
            }
            db.runInTransaction(Runnable {
                val same = dao.identical(jobId, job.datasetId)
                val range = dao.stagedRange(jobId)
                save(job, JobState.AWAITING_CONFIRMATION, mapOf("staged" to true,
                    "firstTime" to (range.minTime ?: ""), "lastTime" to (range.maxTime ?: ""), "duplicates" to same,
                    "conflicts" to dao.overlapping(jobId, job.datasetId) - same, "review" to reviewToken(job)))
            })
        } catch (e: NoSpace) { save(job, JobState.PAUSED_NO_SPACE) }
          catch (e: SQLiteFullException) { save(job, JobState.PAUSED_NO_SPACE) }
          catch (e: Exception) { save(job, JobState.FAILED, mapOf("error" to (e.message ?: e.javaClass.simpleName).replace(';', ','))) }
    }

    /**
     * Candles, aggregates, gaps and DONE share one transaction. Existing bars are kept unless replaceReview matches
     * report()["review"] and still matches the stored and staged values.
     */
    @Synchronized
    fun commit(
        jobId: Long,
        replaceReview: String? = null,
        allowRejected: Boolean = false,
        allowFileConflicts: Boolean = false,
        stop: () -> Boolean = { false },
    ) {
        val job = load(jobId)
        if (job.status == JobState.DONE.name) return
        check(info(job)["staged"] == "true" && (job.status == JobState.AWAITING_CONFIRMATION.name ||
            job.status == JobState.PAUSED_NO_SPACE.name ||
            job.status == JobState.COMMITTING.name)) { "Job is not ready to commit" }
        check(allowRejected || job.rejectedRows * 100 <= job.acceptedRows + job.rejectedRows) { "More than 1% rejected: confirm first" }
        val fileConflicts = info(job)["fileConflicts"]?.toLongOrNull() ?: 0L
        check(allowFileConflicts || fileConflicts == 0L) {
            "Conflicting duplicate timestamps in CSV: confirm first"
        }
        check(job.acceptedRows > 0) { "Nothing to import" }
        try {
            needSpace(Math.addExact(Math.multiplyExact(file(jobId).length(), 6L), reserve))
            val committing = save(job, JobState.COMMITTING)
            var reviewChanged = false
            db.runInTransaction(Runnable {
                val dataset = committing.datasetId
                val overlap = dao.overlapping(jobId, dataset)
                val same = dao.identical(jobId, dataset)
                // Authorization covers exactly the reviewed bars and values, rechecked inside this transaction.
                val current = if (replaceReview == null) null else reviewToken(job)
                if (current != replaceReview) {
                    reviewChanged = true
                    save(job, JobState.AWAITING_CONFIRMATION,
                        mapOf("duplicates" to same, "conflicts" to overlap - same, "review" to current!!))
                    return@Runnable
                }
                if (replaceReview != null) dao.mergeReplacing(jobId, dataset) else dao.mergeKeeping(jobId, dataset)
                if (stop()) throw Stopped()
                val gaps = rebuild(dataset, dao.stagedRange(jobId), stop)
                save(committing, JobState.DONE, mapOf("duplicates" to same, "conflicts" to overlap - same,
                    "replaced" to (if (replaceReview != null) overlap - same else 0L), "gaps" to gaps))
            })
            if (reviewChanged) return
        } catch (e: Stopped) { save(job, JobState.AWAITING_CONFIRMATION); return }
          catch (e: NoSpace) { save(job, JobState.PAUSED_NO_SPACE); return }
          catch (e: SQLiteFullException) { save(job, JobState.PAUSED_NO_SPACE); return }
          catch (e: Exception) { save(job, JobState.AWAITING_CONFIRMATION); throw e }
        // Outside the try: the import is committed, and startup recovery repeats cleanup if this fails.
        cleanUp(jobId)
    }

    private fun rebuild(dataset: Long, range: TimeRange, stop: () -> Boolean): Long {
        val id = Math.toIntExact(dataset)
        val low = CandleKey.encode(id, 0)
        val high = (dataset + 1) shl 32
        fun key(time: Long) = CandleKey.encode(id, time.coerceAtLeast(0))
        fun bars(first: Long, until: Long) = sequence {
            var next = first
            while (true) {
                if (stop()) throw Stopped()
                val rows = dao.page(next, until)
                if (rows.isEmpty()) break
                for (r in rows) yield(Bar(CandleKey.openTimeMs(r.id), r.o, r.h, r.l, r.c, r.volumePacked?.let(VolumeCodec::decode)))
                next = rows.last().id + 1
            }
        }
        val first = range.minTime!!
        val last = range.maxTime!!
        // Whole New York trading days around the imported range.
        val from = Sessions.bucketStart(Timeframe.D1, first).coerceAtLeast(0)
        // Find the next actual New York session boundary. Adding 26 hours to the
        // bucket start can stop inside the following D1 bucket and overwrite its
        // complete aggregate with a partial one when older data already exists.
        val until = Sessions.bucketStart(Timeframe.D1, last + 26 * 3_600_000L)
        dao.deleteAggregates(dataset, from, until)
        for (timeframe in listOf(Timeframe.H1, Timeframe.D1)) {
            aggregate(timeframe, bars(key(from), key(until))).map {
                CandleAggRow(dataset, timeframe.name, it.openTime, it.open, it.high, it.low, it.close,
                    it.volume?.toPlainString(), it.m1Count)
            }.chunked(500).forEach(dao::addAggregates)
        }
        // Gaps: from the candle before the import to the candle after it.
        val previous = dao.lastId(low, key(first))?.let(CandleKey::openTimeMs) ?: first
        val following = dao.firstId(key(last) + 1, high)?.let(CandleKey::openTimeMs) ?: last
        dao.deleteGaps(dataset, previous, following)
        var count = 0L
        findGaps(bars(key(previous), key(following) + 1).map { it.openTime }).chunked(500).forEach { gaps ->
            count += gaps.size
            dao.addGaps(gaps.map { DataGapRow(dataset, it.startTime, it.endTime,
                classify(it)) })
        }
        return count
    }

    // Only the closed weekend is proven. Quiet minutes and holidays cannot be told apart from lost data.
    private fun classify(gap: Gap) = when {
        gap.openSessionMinutes == 0L -> "WEEKEND"
        gap.closedMinutes > 0 -> "REVIEW_REQUIRED"
        else -> "UNEXPLAINED"
    }

    /** User action. Removes only this job's copy and staging rows, never candles. */
    @Synchronized
    fun cancel(jobId: Long) {
        val job = load(jobId)
        if (job.status == JobState.DONE.name) return
        save(job, JobState.CANCELLED)
        cleanUp(jobId)
    }

    /** At process start. Jobs that still have scheduled work are left to their worker. */
    @Synchronized
    fun recover(isScheduled: (Long) -> Boolean = { false }) = dao.jobs().forEach {
        val state = JobState.valueOf(it.status)
        when {
            state == JobState.DONE || state == JobState.CANCELLED -> cleanUp(it.id)
            isScheduled(it.id) -> Unit
            state == JobState.COPYING -> {
                File(directory, "job-${it.id}.part").delete()
                save(it, JobState.FAILED, mapOf("error" to "copy interrupted, select the file again"))
            }
            state == JobState.COMMITTING -> save(it, JobState.AWAITING_CONFIRMATION) // rolled back
            else -> Unit // staging, paused, failed and unconfirmed work is preserved
        }
    }

    private fun cleanUp(jobId: Long) {
        dao.clearStaging(jobId)
        file(jobId).delete()
        File(directory, "job-$jobId.part").delete()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
