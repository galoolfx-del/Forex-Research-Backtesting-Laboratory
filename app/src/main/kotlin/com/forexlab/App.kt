package com.forexlab

import android.app.Application
import android.content.Context
import android.graphics.Color
import androidx.activity.SystemBarStyle
import com.forexlab.common.guarded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.work.*
import com.forexlab.ui.*
import com.forexlab.common.Logger
import com.forexlab.data.*
import java.io.File

/** Manual dependency injection: one place that builds app-wide services. */
class AppContainer(app: Application) {
    val logger = object : Logger {
        override fun error(message: String, cause: Throwable?) { Log.e("ForexLab", message, if (BuildConfig.DEBUG) cause else null) }
    }
    private val database by lazy { LabDatabase.open(app) }
    val candles by lazy { CandleRepository(database.candles(), logger) }
    val imports by lazy { ImportEngine(database, File(app.filesDir, "imports")) }
    val files by lazy { FileStore(File(app.filesDir, "lab")) }
}

class LabApp : Application() {
    lateinit var container: AppContainer
        private set
    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        WorkManager.getInstance(this).enqueueUniqueWork("cleanup", ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CleanupWorker>().build())
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so system bar icons must stay light in every system theme.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        setContent {
            LabTheme { LabNavigation() }
        }
    }
}

class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val container = (applicationContext as LabApp).container
        guarded(container.logger) { container.files.cleanTemp()
            val legacy = container.imports.legacyNotMigrated()
            if (legacy > 0) container.logger.error("$legacy version 1 rows were not migrated; they remain in candles_m1")
            container.imports.recover { id ->
                WorkManager.getInstance(applicationContext).getWorkInfosForUniqueWork(ImportScheduler.name(id))
                    .get().any { !it.state.isFinished }
            } }
            .fold({ Result.success() }, { Result.failure() })
    }
}
