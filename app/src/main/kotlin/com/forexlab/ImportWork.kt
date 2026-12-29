package com.forexlab

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.work.*
import com.forexlab.importer.PriceSide
import com.forexlab.importer.Profiles
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Entry point for Stage 3 screens. One unique work name per job prevents duplicate workers. */
object ImportScheduler {
    fun name(jobId: Long) = "import-$jobId"

    suspend fun importFile(context: Context, uri: Uri, filename: String, sizeBytes: Long, symbol: String,
                           source: String, side: PriceSide): Long = withContext(Dispatchers.IO) {
        // Lets a restarted worker read the source again, where the provider allows it.
        try { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        catch (e: SecurityException) { (context.applicationContext as LabApp).container.logger.error("No persistable access", e) }
        val engine = (context.applicationContext as LabApp).container.imports
        val id = engine.create(filename, symbol, source, side, Profiles.dukascopy)
        enqueue(context, id, workDataOf("job" to id, "uri" to uri.toString(), "size" to sizeBytes))
        id
    }

    /** Call only from an explicit user confirmation; the review token and flag are that authorization. */
    fun commit(
        context: Context,
        jobId: Long,
        replaceReview: String?,
        allowRejected: Boolean,
        allowFileConflicts: Boolean = false,
    ) =
        // Appended, so a confirmation sent while staging work is still finishing is not dropped.
        enqueue(context, jobId, workDataOf(
            "job" to jobId,
            "commit" to true,
            "review" to replaceReview,
            "allow" to allowRejected,
            "allowFileConflicts" to allowFileConflicts,
        ), ExistingWorkPolicy.APPEND_OR_REPLACE)

    /** Continues staging from the private copy. */
    /** Pass the source again if the job stopped before its private copy was complete. */
    fun resume(context: Context, jobId: Long, source: Uri? = null, sizeBytes: Long = 0) =
        enqueue(context, jobId, workDataOf("job" to jobId, "uri" to source?.toString(), "size" to sizeBytes))

    fun pause(context: Context, jobId: Long) { WorkManager.getInstance(context).cancelUniqueWork(name(jobId)) }

    suspend fun cancel(context: Context, jobId: Long) = withContext(Dispatchers.IO) {
        pause(context, jobId)
        (context.applicationContext as LabApp).container.imports.cancel(jobId) // waits for the worker to let go
    }

    private fun enqueue(context: Context, jobId: Long, data: Data,
                        policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        WorkManager.getInstance(context).enqueueUniqueWork(name(jobId), policy,
            OneTimeWorkRequestBuilder<ImportWorker>().setInputData(data).build())
    }
}

class ImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as LabApp).container
        val jobId = inputData.getLong("job", -1)
        try {
            setForeground(foreground(jobId))
        } catch (e: IllegalStateException) {
            // Android may refuse a foreground start from the background; continue as ordinary work.
            container.logger.error("Foreground start refused", e)
        }
        return withContext(Dispatchers.IO) {
            try {
                val engine = container.imports
                if (inputData.getBoolean("commit", false)) {
                    engine.commit(jobId, inputData.getString("review"),
                        inputData.getBoolean("allow", false),
                        inputData.getBoolean("allowFileConflicts", false)) { isStopped }
                } else {
                    val uri = inputData.getString("uri")
                    if (uri == null) engine.resume(jobId, Profiles.dukascopy) { isStopped }
                    else engine.run(jobId, { requireNotNull(applicationContext.contentResolver.openInputStream(Uri.parse(uri))) },
                        inputData.getLong("size", 0), Profiles.dukascopy) { isStopped }
                }
                Result.success() // the job row, not the work result, says how the import ended
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                container.logger.error("Import work failed", e)
                Result.failure()
            }
        }
    }

    private fun foreground(jobId: Long): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("imports", "Data imports", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(applicationContext, "imports")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Importing market data")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Pause",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)).build())
            .build()
        val notificationId = 1000 + jobId.toInt()
        return if (Build.VERSION.SDK_INT >= 29)
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(notificationId, notification)
    }
}
