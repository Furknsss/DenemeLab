package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class AtlasSubjectComparisonTest {
    private val atlas = AtlasNet(2026, 123L, 450.0,
        mapOf("TYT Türkçe" to 30.0, "TYT Sosyal" to 15.0,
            "TYT Matematik" to 25.0, "TYT Fen" to 10.0, "YDT Dil" to 60.0))

    @Test fun missingReferenceDoesNotBecomeZeroAndYdtUsesCorrectField() {
        assertEquals(80.0, AtlasSubjectComparison.total(atlas,"TYT")!!, 1e-9)
        assertEquals(60.0, AtlasSubjectComparison.total(atlas,"DİL")!!, 1e-9)
        assertNull(AtlasSubjectComparison.total(atlas.copy(nets = atlas.nets - "TYT Fen"),"TYT"))
        assertNull(AtlasSubjectComparison.total(atlas,"SAY"))
    }

    @Test fun granularTytAggregatesToOfficialFourGroups() {
        val parts = ExamStructure.tytDetailed.map { SubjectScore(it.key,it.title,it.questions,it.questions,0) }
        val exam = ExamRecord(1L,"Deneme","Genel","TYT","",120,0,0,1L,parts=parts)
        val differences = AtlasSubjectComparison.compare(exam,atlas,"TYT")
        assertEquals(4,differences.size)
        assertEquals(40.0,differences.sumOf { it.delta },1e-9)
        assertTrue(AtlasSubjectComparison.compare(exam.copy(correct=119),atlas,"TYT").isEmpty())
        assertTrue(AtlasSubjectComparison.compare(exam,atlas,"SAY").isEmpty())
    }
}
