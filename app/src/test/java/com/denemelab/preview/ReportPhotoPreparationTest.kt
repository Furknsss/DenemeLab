package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class ReportPhotoPreparationTest {
    @Test fun darkBackgroundBrightPaperHasConservativeCorners() {
        val w=100; val h=100
        val pixels=IntArray(w*h) { i -> if (i%w in 15..84 && i/w in 10..89) 235 else 40 }
        val q=ReportPhotoPreparation.inspectLuma(pixels,w,h,1200,1600)
        assertNotNull(q.paper)
        assertEquals(4,q.paper!!.corners.size)
    }
    @Test fun whiteEdgeToEdgeDocumentIsNotCropped() {
        val q=ReportPhotoPreparation.inspectLuma(IntArray(10000){255},100,100,1000,1000)
        assertNull(q.paper)
        assertTrue(q.warnings.isNotEmpty())
    }
    @Test fun dimSmallImageGetsAdvisoryWarnings() {
        val q=ReportPhotoPreparation.inspectLuma(IntArray(10000){40},100,100,500,400)
        assertTrue(q.warnings.any { it.contains("karanlık") })
        assertTrue(q.warnings.any { it.contains("çözünürlüğü") })
    }
    @Test fun disjointPdfScorePagesAreNeverJoined() {
        val a=ReportResult(mapOf("tyt_turkce" to (30 to 4)),emptyList(),"A",emptyList(),"")
        val b=ReportResult(mapOf("tyt_fizik" to (5 to 1)),emptyList(),"B",emptyList(),"")
        val combined=a.copy(counts=a.counts+b.counts)
        val r=ExamReportScanner.selectPdfCandidate(listOf(a,b),combined,false)
        assertEquals(1,r.foundCount)
        assertTrue(r.warnings.any { it.contains("birleştirilmedi") })
    }
}
