package com.forexlab.data

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class DurabilityTest {
    @Test fun writeConnectionUsesWalAndFullSync() {
        val database = LabDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext)
        val db = database.openHelper.writableDatabase
        db.beginTransaction() // pins the write connection
        try {
            fun pragma(name: String) = db.query("PRAGMA $name").use { it.moveToFirst(); it.getString(0) }
            assertEquals("wal", pragma("journal_mode").lowercase())
            assertEquals("2", pragma("synchronous"))
        } finally {
            db.endTransaction()
            database.close()
        }
    }
}
