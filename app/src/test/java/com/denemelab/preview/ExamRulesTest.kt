package com.denemelab.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamRulesTest {
    @Test fun tyTNetCalculation() {
        assertEquals(75.0, ExamRules.net(80, 20), 0.000001)
        assertEquals(-1.25, ExamRules.net(0, 5), 0.000001)
        assertEquals(0.0, ExamRules.net(0, 0), 0.000001)
    }

    @Test fun validGeneralTyT() {
        assertTrue(ExamRules.validCounts("Genel", "TYT", "", 80, 20, 20))
        assertFalse(ExamRules.validCounts("Genel", "TYT", "", 80, 20, 0))
        assertFalse(ExamRules.validCounts("Genel", "TYT", "", -1, 1, 120))
    }

    @Test fun validGeneralAyt() {
        assertTrue(ExamRules.validCounts("Genel", "AYT", "", 55, 15, 10))
        assertFalse(ExamRules.validCounts("Genel", "AYT", "", 55, 15, 50))
        assertFalse(ExamRules.validCounts("Genel", "UNKNOWN", "", 55, 15, 10))
    }

    @Test fun validBranchNeedsSubject() {
        assertTrue(ExamRules.validCounts("Branş", "TYT", "Matematik", 25, 10, 5))
        assertFalse(ExamRules.validCounts("Branş", "TYT", "", 25, 10, 5))
        assertFalse(ExamRules.validCounts("Branş", "TYT", "Fizik", null, 0, 0))
        assertFalse(ExamRules.validCounts("Branş", "TYT", "Fizik", 0, 0, 0))
    }

    @Test fun sameCategoryAndSubjectOnly() {
        val generalTyt = sample("Genel", "TYT", "")
        val generalAyt = sample("Genel", "AYT", "")
        val math = sample("Branş", "TYT", "Matematik")
        val mathCaps = sample("Branş", "TYT", " MATEMATİK ")
        val physics = sample("Branş", "TYT", "Fizik")
        assertTrue(ExamRules.comparable(generalTyt, generalTyt))
        assertFalse(ExamRules.comparable(generalTyt, generalAyt))
        assertFalse(ExamRules.comparable(generalTyt, math))
        assertTrue(ExamRules.comparable(math, mathCaps))
        assertFalse(ExamRules.comparable(math, physics))
    }

    @Test fun twoCorrectRepeatsAndWrongReset() {
        assertEquals(1, ExamRules.nextCorrectStreak(0, true))
        assertEquals(2, ExamRules.nextCorrectStreak(1, true))
        assertEquals(2, ExamRules.nextCorrectStreak(2, true))
        assertEquals(0, ExamRules.nextCorrectStreak(1, false))
        assertEquals(0, ExamRules.nextCorrectStreak(2, false))
    }

    @Test fun validGeneralYdt() {
        assertTrue(ExamRules.validCounts("Genel", "YDT", "", 60, 12, 8))
        assertFalse(ExamRules.validCounts("Genel", "YDT", "", 60, 12, 0))
        assertFalse(ExamRules.validCounts("Genel", "YDT", "", 80, 1, 0))
        assertTrue(ExamRules.validCounts("Branş", "YDT", "İngilizce", 30, 5, 5))
    }

    @Test fun ydtStructureDurationAndValidation() {
        assertEquals(1, ExamStructure.ydt.size)
        assertEquals("ydt_dil", ExamStructure.ydt.first().key)
        assertEquals("Yabancı Dil (YDT)", ExamStructure.ydt.first().title)
        assertEquals(80, ExamStructure.ydt.first().questions)
        assertEquals(ExamStructure.ydt, ExamStructure.subjects("YDT", ""))
        assertEquals(ExamStructure.ydt, ExamStructure.subjectsForEntry("YDT", ""))
        assertEquals("Yabancı Dil (YDT)", ExamStructure.groupName("YDT", "ydt_dil"))
        assertTrue(ExamStructure.subjects("AYT", "DİL").isEmpty())

        assertEquals(165, ExamStructure.officialDurationMinutes("TYT"))
        assertEquals(180, ExamStructure.officialDurationMinutes("AYT"))
        assertEquals(120, ExamStructure.officialDurationMinutes("YDT"))
        assertEquals(40, ExamStructure.officialDurationMinutes("BRANS"))

        val validScore = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 62, 10))
        val invalidOver = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 75, 10))
        assertTrue(ExamStructure.valid(validScore, "YDT", ""))
        assertFalse(ExamStructure.valid(invalidOver, "YDT", ""))

        val ydt1 = sample("Genel", "YDT", "")
        val ydt2 = sample("Genel", "YDT", "")
        val tyt = sample("Genel", "TYT", "")
        val ayt = sample("Genel", "AYT", "")
        assertTrue(ExamRules.comparable(ydt1, ydt2))
        assertFalse(ExamRules.comparable(ydt1, tyt))
        assertFalse(ExamRules.comparable(ydt1, ayt))
    }

    @Test fun ydtTopicsAndValidation() {
        val choices = TopicBreakdown.choices("ydt_dil")
        assertEquals(13, choices.size)
        assertTrue(choices.contains("Kelime bilgisi (Vocabulary)"))
        assertTrue(choices.contains("Okuma parçası (Reading)"))
        assertTrue(choices.contains("Anlam bütünlüğünü bozan cümle"))
        assertEquals("Diğer / özel kazanım", choices.last())

        val parts = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 65, 10))
        val validIssue = ExamTopicIssue(
            lessonKey = "ydt_dil",
            lessonName = "Yabancı Dil (YDT)",
            topic = "Cloze test",
            kind = "Yanlış",
            count = 4,
            reason = "Bilgi eksikliği"
        )
        assertEquals(null, TopicBreakdown.validate(listOf(validIssue), parts))

        val tooManyWrong = validIssue.copy(count = 11)
        assertTrue(TopicBreakdown.validate(listOf(tooManyWrong), parts) != null)
    }

    @Test fun publisherCatalogClearCacheBumpsVersion() {
        val before = PublisherCatalog.cacheVersion
        PublisherCatalog.clearCache()
        assertEquals(before + 1, PublisherCatalog.cacheVersion)
    }

    @Test fun publisherCatalogCacheVersionFlowStaysInSyncOnClearCache() {
        val before = PublisherCatalog.cacheVersion
        assertEquals(before, PublisherCatalog.cacheVersionFlow.value)
        PublisherCatalog.clearCache()
        assertEquals(before + 1, PublisherCatalog.cacheVersion)
        assertEquals(before + 1, PublisherCatalog.cacheVersionFlow.value)
    }

    @Test fun ydtExamWithPartsAndTopicsRoundTripsInExamJsonCodec() {
        val parts = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 64, 10))
        val issue = ExamTopicIssue(
            lessonKey = "ydt_dil",
            lessonName = "Yabancı Dil (YDT)",
            topic = "Okuma parçası (Reading)",
            kind = "Yanlış",
            count = 3,
            reason = "Yorumlama"
        )
        val exam = ExamRecord(
            id = 901L,
            name = "YDT Deneme 1",
            category = "Genel",
            examType = "YDT",
            subject = "",
            correct = 64,
            wrong = 10,
            blank = 6,
            createdAt = 1_700_200_000_000L,
            parts = parts,
            topicIssues = listOf(issue),
            durationSeconds = 7200,
            lessonDurationsSec = mapOf("ydt_dil" to 7200)
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam)))
        assertEquals(1, decoded.size)
        assertEquals(parts, decoded.first().parts)
        assertEquals(listOf(issue), decoded.first().topicIssues)
        assertEquals(7200, decoded.first().durationSeconds)
        assertEquals(mapOf("ydt_dil" to 7200), decoded.first().lessonDurationsSec)
    }

    private fun sample(category: String, type: String, subject: String) =
        ExamRecord(1, "Test", category, type, subject, 20, 10, 10, 0)
}
