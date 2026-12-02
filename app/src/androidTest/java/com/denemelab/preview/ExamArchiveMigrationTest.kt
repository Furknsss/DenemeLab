package com.denemelab.preview

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Run on a clean disposable emulator, never on an existing user archive. */
@RunWith(AndroidJUnit4::class)
class ExamArchiveMigrationTest {
    @Test fun migratesLegacyArchiveAndRetainsPreviousVersionAndSyncBaseline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = context.getSharedPreferences("denemelab_local_v1", Context.MODE_PRIVATE)
        check(!context.getDatabasePath("denemelab_archive.db").exists() && !prefs.contains("exams")) {
            "Migration test requires a fresh disposable installation."
        }
        val records = (1..250).map { id ->
            ExamRecord(id.toLong(), "Deneme $id " + "Öğrenci📊".repeat(25),
                "Genel", "TYT", "", 80, 20, 20, id.toLong())
        }
        val legacy = ExamJsonCodec.encode(records)
        assertTrue(prefs.edit().putString("exams", legacy).commit())
        assertEquals(legacy, ExamArchiveStore.current(context))
        assertEquals(records.sortedBy { it.id }, LocalData.loadExams(context).sortedBy { it.id })
        val updated = records.map { if (it.id == 1L) it.copy(name = "Düzenlendi") else it }
        assertTrue(LocalData.saveExams(context, updated, expected = records))
        assertEquals(legacy, ExamArchiveStore.previous(context))
        assertEquals(legacy, prefs.getString("exams", null))
        assertFalse(LocalData.saveExams(context, emptyList(), expected = records))
        assertEquals(updated.sortedBy { it.id }, LocalData.loadExams(context).sortedBy { it.id })
        val raw = ExamArchiveStore.current(context)
        ExamArchiveStore.bindOwner(context, "test-project/test-user")
        ExamArchiveStore.replace(context, raw, raw, syncBaseline = raw)
        assertEquals(raw, ExamArchiveStore.baseline(context))
        assertEquals("test-project/test-user", ExamArchiveStore.owner(context))
        assertTrue(runCatching { ExamArchiveStore.bindOwner(context, "other-user") }.isFailure)
        assertTrue(runCatching { ExamArchiveStore.replace(context, raw, "[broken") }.isFailure)
        assertEquals(raw, ExamArchiveStore.current(context))
        assertEquals(legacy, ExamArchiveStore.previous(context))
    }
}
