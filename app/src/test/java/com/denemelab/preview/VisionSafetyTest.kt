package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class VisionSafetyTest {
    @Test fun boundsRasterForExtremeAspectRatios() {
        listOf(595 to 842, 1 to Int.MAX_VALUE, Int.MAX_VALUE to 1, 0 to 0, 3000 to 30000).forEach { (w, h) ->
            val (rw, rh) = ExamReportScanner.pdfRenderSize(w, h)
            assertTrue(rw in 1..2400)
            assertTrue(rh in 1..4096)
            assertTrue(rw.toLong() * rh <= 6_000_000L)
        }
    }

    private fun report(counts: Map<String, Pair<Int, Int>>, publisher: String = "3D", type: String = "TYT") =
        ReportResult(counts, emptyList(), "", emptyList(), "", detectedExamType = type, detectedPublisher = publisher)

    @Test fun conflictingPagesNeverBecomeOneExam() {
        val a = report(mapOf("mat" to (20 to 4)))
        val b = report(mapOf("mat" to (21 to 3)))
        val combined = report(mapOf("mat" to (21 to 3), "fen" to (18 to 2)))
        val result = ExamReportScanner.selectPdfCandidate(listOf(a,b), combined, false)
        assertEquals(1, result.foundCount)
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test fun warnsWhenPageLimitReached() {
        val a = report(mapOf("mat" to (20 to 4)))
        assertTrue(ExamReportScanner.selectPdfCandidate(listOf(a), a, true).warnings.isNotEmpty())
    }
}
