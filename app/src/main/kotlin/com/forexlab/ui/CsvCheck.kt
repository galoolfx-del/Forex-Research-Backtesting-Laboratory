package com.forexlab.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.forexlab.importer.*
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.*

/** Validates a chosen Dukascopy CSV without saving anything. */
@Composable
fun CsvCheck() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            result = try {
                withContext(Dispatchers.IO) {
                    val stream = requireNotNull(context.contentResolver.openInputStream(uri))
                    val r = stream.bufferedReader().use { CsvImporter(Profiles.dukascopy).check(it) }
                    "Valid rows: ${r.valid}\nRejected: ${r.rejected.ifEmpty { "none" }}\n" +
                        "Duplicate or out of order: ${r.notIncreasing}\n" +
                        "Gaps: ${r.gaps}, missing session minutes: ${r.missingSessionMinutes}\nNothing was saved."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Could not check the file: ${e.message}"
            } finally {
                busy = false
            }
        }
    }
    Column(Modifier.padding(Spacing.medium)) {
        Button(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy) {
            Text(if (busy) "Checking…" else "Check a CSV file")
        }
        if (result.isNotEmpty()) Text(result, style = MaterialTheme.typography.bodyMedium)
    }
}
