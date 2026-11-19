package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class AnalysisIntelligenceTest {
    private fun exam(id: Long, correct: Int, wrong: Int = 0, total: Int = 120, category: String = "Genel", subject: String = "") =
        ExamRecord(
            id, "Deneme $id", category, "TYT", subject,
            correct, wrong, (total - correct - wrong).coerceAtLeast(0),
            id, examDate = id
        )

    @Test fun insufficientDataIsNotCalledStable() {
        val s = AnalysisIntelligence.stability(listOf(exam(1, 80), exam(2, 81)))
        assertNull(s.spread)
        assertNull(s.direction)
        assertEquals("Veri birikiyor", s.status)
    }

    @Test fun consistentScoresAreStable() {
        val s = AnalysisIntelligence.stability(listOf(exam(1, 80), exam(2, 81), exam(3, 79)))
        assertEquals("İstikrarlı", s.status)
        assertEquals(80.0, s.average!!, 0.0001)
        assertEquals("Dengeli seyir", s.direction)
        assertTrue(s.progress > 0.8f)
    }

    @Test fun stabilityNormalizesByQuestionLimitForBranchExams_bugA6() {
        // Identical raw spread (~0.8839) across 10q, 20q, and 40q branch exams
        val geo10 = listOf(
            exam(1, 7, 3, total = 10, category = "Branş", subject = "Geometri"),
            exam(2, 8, 2, total = 10, category = "Branş", subject = "Geometri"),
            exam(3, 9, 1, total = 10, category = "Branş", subject = "Geometri"),
            exam(4, 8, 2, total = 10, category = "Branş", subject = "Geometri")
        )
        val fen20 = listOf(
            exam(11, 16, 4, total = 20, category = "Branş", subject = "Fen"),
            exam(12, 17, 3, total = 20, category = "Branş", subject = "Fen"),
            exam(13, 18, 2, total = 20, category = "Branş", subject = "Fen"),
            exam(14, 17, 3, total = 20, category = "Branş", subject = "Fen")
        )
        val mat40 = listOf(
            exam(21, 34, 6, total = 40, category = "Branş", subject = "Matematik"),
            exam(22, 35, 5, total = 40, category = "Branş", subject = "Matematik"),
            exam(23, 36, 4, total = 40, category = "Branş", subject = "Matematik"),
            exam(24, 35, 5, total = 40, category = "Branş", subject = "Matematik")
        )

        val sGeo = AnalysisIntelligence.stability(geo10, questionLimit = 10)
        val sFen = AnalysisIntelligence.stability(fen20, questionLimit = 20)
        val sMat = AnalysisIntelligence.stability(mat40, questionLimit = 40)
        val sTyt = AnalysisIntelligence.stability(mat40, questionLimit = 120)

        assertEquals(sGeo.spread!!, sFen.spread!!, 0.0001)
        assertEquals(sFen.spread!!, sMat.spread!!, 0.0001)
        assertEquals("Yüksek dalgalanma", sGeo.status) // 0.8839 * 12 = 10.606 > 6.0
        assertEquals("Orta dalgalanma", sFen.status)   // 0.8839 * 6 = 5.303 in 2.5..6.0
        assertEquals("Orta dalgalanma", sMat.status)   // 0.8839 * 3 = 2.651 in 2.5..6.0
        assertEquals("İstikrarlı", sTyt.status)        // 0.8839 * 1 <= 2.5
        assertTrue(sGeo.progress < sFen.progress)
        assertTrue(sFen.progress < sMat.progress)
    }

    @Test fun stabilityDetectsUpwardAndDownwardDirections() {
        val rising = AnalysisIntelligence.stability(
            listOf(exam(1, 70), exam(2, 72), exam(3, 80), exam(4, 84)),
            questionLimit = 120
        )
        assertEquals("Yukarı eğilim", rising.direction)

        val falling = AnalysisIntelligence.stability(
            listOf(exam(1, 88), exam(2, 85), exam(3, 74), exam(4, 72)),
            questionLimit = 120
        )
        assertEquals("Aşağı eğilim", falling.direction)
    }

    @Test fun lossRankingUsesTheoreticalPotentialNotFakePrediction() {
        val r = AnalysisIntelligence.lossRanking(listOf(
            SubjectInsight("Türkçe", 40, 35, 5, 0),
            SubjectInsight("Matematik", 40, 10, 0, 30)
        ))
        assertEquals("Matematik", r.first().lesson)
        assertEquals(30.0, r.first().lostPotential, 0.0001)
    }

    @Test fun adviceDiffersByReason() {
        assertNotEquals(
            AnalysisIntelligence.prescription("Dikkat hatası"),
            AnalysisIntelligence.prescription("Bilgi eksikliği")
        )
    }
}
