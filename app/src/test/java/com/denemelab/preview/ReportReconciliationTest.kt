package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class ReportReconciliationTest {
    private fun report(counts: Map<String, Pair<Int,Int>>, outcomes: List<TopicOutcome> = emptyList()) =
        ReportResult(counts,emptyList(),"Deneme",emptyList(),"",outcomes=outcomes)

    @Test fun missingRowsRecoveredButConflictsNeverVerified() {
        val first=report(mapOf("tyt_turkce" to (28 to 9),"tyt_mat" to (16 to 4)))
        val second=report(mapOf("tyt_turkce" to (28 to 9),"tyt_mat" to (18 to 2),"tyt_geo" to (3 to 1)))
        val merged=ExamReportScanner.reconcilePasses(first,second)
        assertEquals(28 to 9,merged.counts["tyt_turkce"])
        assertEquals(3 to 1,merged.counts["tyt_geo"])
        assertFalse(merged.counts.containsKey("tyt_mat"))
        assertTrue(merged.warnings.any { it.contains("Çelişen") })
    }
    @Test fun topicCountsStayWithinObservedSubjectTotals() {
        val counts=mapOf("tyt_mat" to (16 to 4))
        val row=TopicOutcome("tyt_mat","Matematik","Problemler",2,1,1)
        val r=ExamReportScanner.reconcilePasses(report(counts,listOf(row)),report(counts,listOf(row)))
        assertEquals(listOf(row),r.outcomes)
        assertEquals(1,r.topics.filter { it.kind=="Yanlış" }.sumOf { it.count })
        assertEquals(1,r.topics.filter { it.kind=="Boş" }.sumOf { it.count })
        assertTrue(r.warnings.any { it.contains("Konu etiketi eksik") })
    }
}
