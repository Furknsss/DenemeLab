package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class OcrHardeningRegressionTest {
    @Test fun contradictorySubjectRowsAreNotSilentlyAccepted() {
        val r = ReportTableParser.parse("TYT Deneme\nTürkçe 40 30 5\nTürkçe 40 31 4\nTürkçe 40 30 5\nFizik 7 4 1")
        assertFalse(r.counts.containsKey("tyt_turkce"))
        assertTrue("tyt_turkce" in r.conflictingSubjectKeys)
        assertEquals(4 to 1, r.counts["tyt_fizik"])
    }

    @Test fun identicalRepeatedSubjectRowsAreSafe() {
        val r = ReportTableParser.parse("TYT Deneme\nTürkçe 40 30 5\nTürkçe 40 30 5")
        assertEquals(30 to 5, r.counts["tyt_turkce"])
        assertTrue(r.conflictingSubjectKeys.isEmpty())
    }

    @Test fun contrastPassCannotResurrectConflictingRow() {
        val first = ReportTableParser.parse("TYT Deneme\nTürkçe 40 30 5\nTürkçe 40 31 4")
        val second = ReportTableParser.parse("TYT Deneme\nTürkçe 40 30 5")
        val result = ExamReportScanner.reconcilePasses(first, second)
        assertFalse(result.counts.containsKey("tyt_turkce"))
        assertTrue("tyt_turkce" in result.conflictingSubjectKeys)
    }

    @Test fun contradictoryTopicIsExcludedFromBothEvidenceLists() {
        val r = ReportTableParser.parse("TYT Deneme\nTürkçe 40 30 5\nTürkçe\nParagraf 4 2 1 50\nParagraf 4 1 2 25")
        assertTrue(r.outcomes.none { it.topic == "Paragraf" })
        assertTrue(r.topics.none { it.topic == "Paragraf" })
    }
}
