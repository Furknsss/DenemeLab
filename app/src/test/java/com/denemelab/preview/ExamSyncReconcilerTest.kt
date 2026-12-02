package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class ExamSyncReconcilerTest {
    private fun record(id: Long, name: String = "Deneme $id") =
        ExamRecord(id, name, "Genel", "TYT", "", 80, 20, 20, id)

    @Test fun independentAdditionsArePreserved() {
        val result = ExamSyncReconciler.merge(emptyList(), listOf(record(1)), listOf(record(2)))
        assertTrue(result.safeToCommit)
        assertEquals(setOf(1L,2L), result.records.map { it.id }.toSet())
    }
    @Test fun identicalAndUnilateralEditsAreSafe() {
        val original = record(1)
        val updated = original.copy(name = "Yeni")
        assertEquals(listOf(updated), ExamSyncReconciler.merge(listOf(original), listOf(original), listOf(updated)).records)
        assertTrue(ExamSyncReconciler.merge(listOf(original), listOf(updated), listOf(updated)).safeToCommit)
    }
    @Test fun deletionDoesNotResurrectAnUnchangedRecord() {
        val original = record(1)
        val result = ExamSyncReconciler.merge(listOf(original), emptyList(), listOf(original))
        assertTrue(result.safeToCommit)
        assertTrue(result.records.isEmpty())
    }
    @Test fun editDeleteAndConcurrentEditsAreConflicts() {
        val original = record(1)
        val left = original.copy(name = "Yerel")
        val right = original.copy(name = "Uzak")
        assertFalse(ExamSyncReconciler.merge(listOf(original), listOf(left), listOf(right)).safeToCommit)
        val result = ExamSyncReconciler.merge(listOf(original), emptyList(), listOf(right))
        assertFalse(result.safeToCommit)
        assertEquals(right, result.conflicts.single().remote)
        assertNull(result.conflicts.single().local)
    }
    @Test fun sameIdIndependentAddsAreNotSilentlyOverwritten() {
        assertFalse(ExamSyncReconciler.merge(emptyList(), listOf(record(1)), listOf(record(1, "Başka"))).safeToCommit)
    }
}
