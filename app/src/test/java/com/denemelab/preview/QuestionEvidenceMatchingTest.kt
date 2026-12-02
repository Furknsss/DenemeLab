package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class QuestionEvidenceMatchingTest {
    private val section = EvidenceSection("tyt_matematik","Matematik",5,2,2)

    @Test fun exactAnswerRowsIdentifyActualWrongAndBlankQuestions() {
        val rows = QuestionEvidenceMatching.match(section, 11, "ABCDE", "ABE-D")
        assertEquals(listOf(11,12,13,14,15), rows.map { it.number })
        assertEquals(listOf("Doğru","Doğru","Yanlış","Boş","Yanlış"),rows.map { it.outcome })
    }
    @Test fun mismatchingTotalsAndUnknownMarksAreRejected() {
        assertTrue(runCatching { QuestionEvidenceMatching.match(section,1,"ABCDE","ABCDE") }.isFailure)
        assertTrue(runCatching { QuestionEvidenceMatching.match(section,1,"ABCDE","AB?-D") }.isFailure)
        assertTrue(runCatching { QuestionEvidenceMatching.match(section,1,"ABCD","ABE-D") }.isFailure)
    }
    @Test fun answerRowsRequireExplicitLabelsAndCorrectLength() {
        val raw = "Cevap anahtarı: A B C D E\nÖğrenci cevabı: A B E - D\nABCAA"
        assertEquals(listOf("ABCDE"),QuestionEvidenceMatching.candidates(raw,5,false))
        assertEquals(listOf("ABE-D"),QuestionEvidenceMatching.candidates(raw,5,true))
    }
    @Test fun cropsMustHaveExactOrderedNumbers() {
        assertTrue(BookletCropScanner.numbersAreExact(listOf(11,12,13),11,3))
        assertFalse(BookletCropScanner.numbersAreExact(listOf(11,13,12),11,3))
        assertFalse(BookletCropScanner.numbersAreExact(listOf(11,12,12),11,3))
    }
}
