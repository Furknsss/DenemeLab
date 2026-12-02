package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test
import kotlin.system.measureTimeMillis

/** Reproducible workload; wall time is diagnostic, not a universal device FPS claim. */
class PerformanceLoadTest {
    @Test fun tenThousandRecordsRemainConsistentAcrossScopes() {
        val history = (1..10000).map { n ->
            val type = if (n % 2 == 0) "TYT" else "AYT"
            val count = if (type == "TYT") 120 else 80
            val correct = count / 2
            ExamRecord(n.toLong(), "Deneme $n", "Genel", type, "",
                correct, 0, count - correct, n.toLong(), track = if (type == "AYT") "SAY" else "",
                durationSeconds = count * 60)
        }
        val scope = AnalysisScope("Genel", "TYT")
        val elapsed = measureTimeMillis {
            val full = PerformanceAnalytics.analyze(history, scope)
            assertEquals(5000, full.validCount)
            assertEquals(50.0, full.meanRate!!, 1e-9)
            assertEquals(0.0, full.sampleDeviation!!, 1e-9)
            assertEquals(0.0, full.slopePerExam!!, 1e-9)
            assertNull(full.timeCorrelation)
            assertEquals(10, PerformanceAnalytics.analyze(history, scope, 10).validCount)
        }
        println("DenemeLab workload: 10000 records, JVM analytics ${elapsed}ms (diagnostic)")
    }
}
