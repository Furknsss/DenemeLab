package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class PerformanceAnalyticsTest {
    private fun exam(id: Int, correct: Int, wrong: Int = 0, total: Int = 120,
                     category: String = "Genel", type: String = "TYT",
                     track: String = "", duration: Int = 0) = ExamRecord(
        id.toLong(), "Deneme $id", category, type, "Matematik", correct, wrong,
        total - correct - wrong, id.toLong(), track = track, durationSeconds = duration
    )

    @Test fun normalizesDifferentBranchLengths() {
        val scope = AnalysisScope("Branş", "TYT", "Matematik")
        val p = PerformanceAnalytics.analyze(listOf(
            exam(1, 10, total = 20, category = "Branş"),
            exam(2, 20, total = 40, category = "Branş")
        ), scope)
        assertEquals(50.0, p.meanRate!!, 1e-9)
        assertEquals(50.0, p.medianRate!!, 1e-9)
        assertNull(p.sampleDeviation)
    }

    @Test fun distinguishesInvalidAndUnrelatedRecords() {
        val p = PerformanceAnalytics.analyze(listOf(
            exam(1, 80, wrong = 20),
            exam(2, 30, total = 40),
            exam(3, 20, total = 80, type = "AYT", track = "SAY")
        ), AnalysisScope("Genel", "TYT"))
        assertEquals(2, p.recordedCount)
        assertEquals(1, p.validCount)
        assertEquals(62.5, p.meanRate!!, 1e-9)
        assertEquals(80.0, p.accuracy!!, 1e-9)
        assertEquals(45.0, p.theoreticalLoss, 1e-9)
        assertNull(p.slopePerExam)
        assertNull(p.timeCorrelation)
    }

    @Test fun sampleStatisticsAndSlopeAreExact() {
        val p = PerformanceAnalytics.analyze((1..5).map { exam(it, it * 12) },
            AnalysisScope("Genel", "TYT"))
        assertEquals(30.0, p.meanRate!!, 1e-9)
        assertEquals(30.0, p.medianRate!!, 1e-9)
        assertEquals(kotlin.math.sqrt(250.0), p.sampleDeviation!!, 1e-9)
        assertEquals(10.0, p.slopePerExam!!, 1e-9)
    }

    @Test fun correlationRequiresEightPairedNonconstantObservations() {
        val items = (1..8).map { exam(it, it * 12, duration = it * 120) }
        val scope = AnalysisScope("Genel", "TYT")
        assertNull(PerformanceAnalytics.analyze(items.take(7), scope).timeCorrelation)
        assertEquals(1.0, PerformanceAnalytics.analyze(items, scope).timeCorrelation!!, 1e-9)
        assertNull(PerformanceAnalytics.analyze(items.map { it.copy(durationSeconds = 600) }, scope).timeCorrelation)
    }

    @Test fun periodUsesChronologicalRecordsAndEmptyIsUnknown() {
        val scope = AnalysisScope("Genel", "TYT")
        val items = (1..10).map { exam(it, it * 12) }.reversed()
        val p = PerformanceAnalytics.analyze(items, scope, 5)
        assertEquals(5, p.validCount)
        assertEquals(80.0, p.meanRate!!, 1e-9)
        val empty = PerformanceAnalytics.analyze(emptyList(), scope)
        assertNull(empty.meanRate)
        assertNull(empty.accuracy)
    }
    @Test fun quartilesAttemptRateAndTimingPointsUseRecordedData() {
        val scope = AnalysisScope("Genel", "TYT")
        val items = (1..5).map { exam(it, it * 12, duration = 120 * it) }
        val p = PerformanceAnalytics.analyze(items, scope)
        assertEquals(20.0, p.lowerQuartile!!, 1e-9)
        assertEquals(40.0, p.upperQuartile!!, 1e-9)
        assertEquals(30.0, p.attemptRate!!, 1e-9)
        assertEquals(5, p.timedObservations.size)
        assertEquals(1.0, p.timedObservations.first().secondsPerQuestion, 1e-9)
        assertEquals(10.0, p.timedObservations.first().netRate, 1e-9)
    }
}
