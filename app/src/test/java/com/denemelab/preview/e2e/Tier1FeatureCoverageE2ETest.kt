package com.denemelab.preview.e2e

import com.denemelab.preview.AnalysisEngine
import com.denemelab.preview.AnalysisIntelligence
import com.denemelab.preview.AnalysisScope
import com.denemelab.preview.BackupCodec
import com.denemelab.preview.ExamChronometerLogic
import com.denemelab.preview.ExamJsonCodec
import com.denemelab.preview.ExamRecord
import com.denemelab.preview.ExamReportScanner
import com.denemelab.preview.ExamRules
import com.denemelab.preview.ExamStructure
import com.denemelab.preview.ExamTopicIssue
import com.denemelab.preview.FocusCompletion
import com.denemelab.preview.FocusJournal
import com.denemelab.preview.QuestionJsonCodec
import com.denemelab.preview.QuestionRecord
import com.denemelab.preview.ReportTableParser
import com.denemelab.preview.SpacedRepetition
import com.denemelab.preview.SubjectScore
import com.denemelab.preview.TopicAnalyticsV3
import com.denemelab.preview.TopicBreakdown
import com.denemelab.preview.TopicOutcome
import com.denemelab.preview.TopicPriority
import com.denemelab.preview.YksScoreEngine
import com.denemelab.preview.YokAtlasCatalog
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 1 E2E Test Suite: Isolated happy-path feature coverage across all 10 feature areas
 * (>= 5 tests per feature area, 50 tests total).
 */
class Tier1FeatureCoverageE2ETest {

    // =========================================================================
    // Area 1: Schema & Codecs (ExamJsonCodec, QuestionJsonCodec)
    // =========================================================================

    @Test
    fun area01_test1_tyt10SubtestWithDurations_roundTripsLosslessly() {
        val parts = listOf(
            SubjectScore("tyt_turkce", "Türkçe", 40, 34, 4),
            SubjectScore("tyt_tarih", "Tarih", 5, 4, 1),
            SubjectScore("tyt_cografya", "Coğrafya", 5, 4, 0),
            SubjectScore("tyt_felsefe", "Felsefe", 5, 4, 1),
            SubjectScore("tyt_din", "Din / Ek Felsefe", 5, 5, 0),
            SubjectScore("tyt_mat", "Matematik", 30, 24, 4),
            SubjectScore("tyt_geo", "Geometri", 10, 7, 2),
            SubjectScore("tyt_fizik", "Fizik", 7, 5, 1),
            SubjectScore("tyt_kimya", "Kimya", 7, 6, 1),
            SubjectScore("tyt_biyoloji", "Biyoloji", 6, 5, 0)
        )
        val durations = mapOf(
            "tyt_turkce" to 2400,
            "tyt_tarih" to 350,
            "tyt_cografya" to 350,
            "tyt_felsefe" to 350,
            "tyt_din" to 300,
            "tyt_mat" to 2850,
            "tyt_geo" to 950,
            "tyt_fizik" to 650,
            "tyt_kimya" to 600,
            "tyt_biyoloji" to 550
        )
        val exam = ExamRecord(
            id = 101L,
            name = "3D TYT TG-4",
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = 98,
            wrong = 14,
            blank = 8,
            createdAt = 1_775_000_000_000L,
            parts = parts,
            publisher = "3D Yayınları",
            examDate = 1_774_950_000_000L,
            mood = "İyi",
            difficulty = "Orta-Zor",
            durationSeconds = 9350,
            lessonDurationsSec = durations
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam)))
        assertEquals(1, decoded.size)
        val actual = decoded.first()
        assertEquals(98, actual.correct)
        assertEquals(14, actual.wrong)
        assertEquals(8, actual.blank)
        assertEquals(94.5, actual.net, 0.0001)
        assertEquals(9350, actual.durationSeconds)
        assertEquals(durations, actual.lessonDurationsSec)
        assertEquals(10, actual.parts.size)
    }

    @Test
    fun area01_test2_aytSayEaSozAndYdt_roundTripWithExactParts() {
        val sayExam = ExamRecord(
            id = 102L,
            name = "Bilgi Sarmal AYT SAY",
            category = "Genel",
            examType = "AYT",
            subject = "",
            correct = 65,
            wrong = 8,
            blank = 7,
            createdAt = 1_775_001_000_000L,
            track = "SAY",
            parts = listOf(
                SubjectScore("ayt_mat", "Matematik", 40, 33, 4),
                SubjectScore("ayt_fiz", "Fizik", 14, 11, 2),
                SubjectScore("ayt_kim", "Kimya", 13, 11, 1),
                SubjectScore("ayt_biy", "Biyoloji", 13, 10, 1)
            )
        )
        val ydtExam = ExamRecord(
            id = 103L,
            name = "345 YDT Deneme",
            category = "Genel",
            examType = "YDT",
            subject = "",
            correct = 71,
            wrong = 6,
            blank = 3,
            createdAt = 1_775_002_000_000L,
            track = "",
            parts = listOf(
                SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 71, 6)
            )
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(sayExam, ydtExam)))
        assertEquals(2, decoded.size)
        val decYdt = decoded.first { it.id == 103L }
        val decSay = decoded.first { it.id == 102L }
        assertEquals("YDT", decYdt.examType)
        assertEquals(69.5, decYdt.net, 0.0001)
        assertEquals(1, decYdt.parts.size)
        assertEquals("ydt_dil", decYdt.parts.first().key)
        assertEquals("SAY", decSay.track)
        assertEquals(63.0, decSay.net, 0.0001)
        assertEquals(4, decSay.parts.size)
    }

    @Test
    fun area01_test3_branchExamWithBranchLessonKeyIssues_roundTripsIntact() {
        val branchExam = ExamRecord(
            id = 104L,
            name = "Apotemi Matematik Branş",
            category = "Branş",
            examType = "TYT",
            subject = "Matematik",
            correct = 32,
            wrong = 4,
            blank = 4,
            createdAt = 1_775_003_000_000L,
            durationSeconds = 2700,
            lessonDurationsSec = mapOf("branch" to 2700),
            topicIssues = listOf(
                ExamTopicIssue("branch", "Matematik", "Problemler", "Yanlış", 2, "Süre yetersizliği", "Manuel"),
                ExamTopicIssue("branch", "Matematik", "Olasılık", "Boş", 2, "Bilgi eksikliği", "Manuel")
            )
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(branchExam))).single()
        assertEquals("Branş", decoded.category)
        assertEquals(31.0, decoded.net, 0.0001)
        assertEquals(2, decoded.topicIssues.size)
        assertEquals("branch", decoded.topicIssues.first().lessonKey)
        assertEquals(2700, decoded.lessonDurationsSec["branch"])
    }

    @Test
    fun area01_test4_questionRecordWithPhotosNoteAndSpacedRepetitionFields_roundTrips() {
        val q = QuestionRecord(
            id = 501L,
            title = "İntegral Alan Hesabı",
            subject = "Matematik",
            topic = "İntegral uygulamaları",
            source = "3D AYT",
            outcome = "Yanlış",
            correctStreak = 1,
            createdAt = 1_775_100_000_000L,
            questionImageFile = "question-images/q_501.jpg",
            solutionImageFile = "question-images/q_501_sol.jpg",
            note = "Riemann toplamı sınırlarına dikkat et.",
            reviewStage = 2,
            nextReviewAt = 1_775_704_800_000L,
            lastReviewedAt = 1_775_100_000_000L
        )
        val decoded = QuestionJsonCodec.decode(QuestionJsonCodec.encode(listOf(q))).single()
        assertEquals(q, decoded)
        assertFalse(decoded.completed)
    }

    @Test
    fun area01_test5_turkishDiacriticsInExamAndQuestionCodecs_preservedVerbatim() {
        val diacriticString = "İıŞşĞğÜüÖöÇç — Çağdaş Türk ve Dünya Tarihi / Çözünürlük Dengesi"
        val q = QuestionRecord(
            id = 502L,
            title = diacriticString,
            subject = "Kimya & Tarih",
            topic = "Çözünürlük dengesi (Kçç)",
            source = "Özdebir Yayınları",
            outcome = "Boş",
            correctStreak = 2,
            createdAt = 1_775_200_000_000L,
            note = "ÖSYM'nin ölçtüğü özel öncüllü soru: İıŞşĞğÜüÖöÇç"
        )
        val decodedQ = QuestionJsonCodec.decode(QuestionJsonCodec.encode(listOf(q))).single()
        assertEquals(diacriticString, decodedQ.title)
        assertEquals("Çözünürlük dengesi (Kçç)", decodedQ.topic)
        assertEquals("ÖSYM'nin ölçtüğü özel öncüllü soru: İıŞşĞğÜüÖöÇç", decodedQ.note)
        assertTrue(decodedQ.completed)
    }

    // =========================================================================
    // Area 2: ExamStructure, ExamRules & YDT
    // =========================================================================

    @Test
    fun area02_test1_tyt4GroupAnd10Subtest_bothPassStructureValidation() {
        val fourGroup = ExamStructure.tyt.map { SubjectScore(it.key, it.title, it.questions, it.questions - 5, 4) }
        val detailed = ExamStructure.tytDetailed.map { SubjectScore(it.key, it.title, it.questions, it.questions - 1, 1) }
        assertEquals(4, fourGroup.size)
        assertEquals(120, fourGroup.sumOf { it.questions })
        assertTrue(ExamStructure.valid(fourGroup, "TYT", ""))
        assertEquals(10, detailed.size)
        assertEquals(120, detailed.sumOf { it.questions })
        assertTrue(ExamStructure.valid(detailed, "TYT", ""))
    }

    @Test
    fun area02_test2_aytSayEaSozTemplates_matchOsym80QuestionDistribution() {
        val say = ExamStructure.subjects("AYT", "SAY")
        val ea = ExamStructure.subjects("AYT", "EA")
        val soz = ExamStructure.subjects("AYT", "SÖZ")
        assertEquals(listOf("ayt_mat", "ayt_fiz", "ayt_kim", "ayt_biy"), say.map { it.key })
        assertEquals(80, say.sumOf { it.questions })
        assertEquals(listOf("ayt_mat", "ayt_edeb", "ayt_tar1", "ayt_cog1"), ea.map { it.key })
        assertEquals(80, ea.sumOf { it.questions })
        assertEquals(
            listOf("ayt_edeb", "ayt_tar1", "ayt_cog1", "ayt_tar2", "ayt_cog2", "ayt_fels", "ayt_din"),
            soz.map { it.key }
        )
        assertEquals(80, soz.sumOf { it.questions })
    }

    @Test
    fun area02_test3_ydt80QuestionTemplateAndOfficialDuration_configuredCorrectly() {
        val ydtTemplates = ExamStructure.subjects("YDT", "")
        assertEquals(1, ydtTemplates.size)
        assertEquals("ydt_dil", ydtTemplates.single().key)
        assertEquals("Yabancı Dil (YDT)", ydtTemplates.single().title)
        assertEquals(80, ydtTemplates.single().questions)
        assertEquals(120, ExamStructure.officialDurationMinutes("YDT"))
        assertEquals(165, ExamStructure.officialDurationMinutes("TYT"))
        assertEquals(180, ExamStructure.officialDurationMinutes("AYT"))
        assertTrue(ExamRules.validCounts("Genel", "YDT", "", 70, 8, 2))
    }

    @Test
    fun area02_test4_examRulesNet_calculatesExactQuarterPointDeduction() {
        assertEquals(93.5, ExamRules.net(97, 14), 0.0001)
        assertEquals(71.25, ExamRules.net(73, 7), 0.0001)
        assertEquals(0.0, ExamRules.net(20, 80), 0.0001)
        assertEquals(-10.0, ExamRules.net(0, 40), 0.0001)
    }

    @Test
    fun area02_test5_examStructureComparable_distinguishesTracksAndBranches() {
        val tyt1 = ExamRecord(1, "T1", "Genel", "TYT", "", 90, 10, 20, 1000L)
        val tyt2 = ExamRecord(2, "T2", "Genel", "TYT", "", 95, 10, 15, 2000L)
        val aytSay = ExamRecord(3, "A1", "Genel", "AYT", "", 60, 10, 10, 3000L, track = "SAY")
        val aytEa = ExamRecord(4, "A2", "Genel", "AYT", "", 60, 10, 10, 4000L, track = "EA")
        val brMat1 = ExamRecord(5, "B1", "Branş", "TYT", "Matematik", 30, 5, 5, 5000L)
        val brMat2 = ExamRecord(6, "B2", "Branş", "TYT", " matematik ", 32, 4, 4, 6000L)
        val brFen = ExamRecord(7, "B3", "Branş", "TYT", "Fen Bilimleri", 15, 3, 2, 7000L)

        assertTrue(ExamStructure.comparable(tyt1, tyt2))
        assertFalse(ExamStructure.comparable(aytSay, aytEa))
        assertTrue(ExamStructure.comparable(brMat1, brMat2))
        assertFalse(ExamStructure.comparable(brMat1, brFen))
    }

    // =========================================================================
    // Area 3: OCR & ReportTableParser
    // =========================================================================

    @Test
    fun area03_test1_ocr3dTyt10Subtest2Col_parsesAll10SubtestsAnd22qParagraf() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_3d_tyt_10subtest_2col.json")
        val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        assertEquals("TYT", result.detectedExamType)
        assertEquals("", result.detectedTrack)
        assertEquals("3D Yayınları", result.detectedPublisher)
        assertEquals(10, result.counts.size)
        assertEquals(34 to 4, result.counts["tyt_turkce"])
        assertEquals(24 to 4, result.counts["tyt_mat"])
        assertEquals(6, result.outcomes.size)
        val paragraf = result.outcomes.firstOrNull { it.topic.contains("Paragrafta", ignoreCase = true) }
        assertNotNull(paragraf)
        assertEquals(22, paragraf!!.questions)
        assertEquals(18, paragraf.correct)
        assertEquals(3, paragraf.wrong)
    }

    @Test
    fun area03_test2_ocrOzdebirTyt4Group1Col_parses4GroupsAndExpandsTo10Subtests() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_ozdebir_tyt_4group_1col.json")
        val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        assertEquals("TYT", result.detectedExamType)
        assertEquals("Özdebir", result.detectedPublisher)
        assertEquals(4, result.counts.size)
        assertEquals(33 to 5, result.counts["tyt_turkce"])
        assertEquals(16 to 2, result.counts["tyt_sosyal"])
        assertEquals(31 to 5, result.counts["tyt_matematik"])
        assertEquals(15 to 3, result.counts["tyt_fen"])

        val expanded = ReportTableParser.expandTytFourGroupToDetailed(result.counts)
        assertEquals(10, expanded.size)
        assertEquals(95, expanded.values.sumOf { it.first })
        assertEquals(15, expanded.values.sumOf { it.second })
    }

    @Test
    fun area03_test3_ocrBilgiSarmalAytSay2Col_parsesSayTrackAndTopics() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_bilgisarmal_ayt_say_2col.json")
        val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        assertEquals("AYT", result.detectedExamType)
        assertEquals("SAY", result.detectedTrack)
        assertEquals("Bilgi Sarmal", result.detectedPublisher)
        assertEquals(4, result.counts.size)
        assertEquals(33 to 4, result.counts["ayt_mat"])
        assertEquals(11 to 2, result.counts["ayt_fiz"])
        assertEquals(11 to 1, result.counts["ayt_kim"])
        assertEquals(10 to 2, result.counts["ayt_biy"])
        assertEquals(4, result.outcomes.size)
    }

    @Test
    fun area03_test4_ocrLimitAytEaAndApotemiAytSoz_parseTracksAndCountsAccurately() {
        val eaFixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_limit_ayt_ea_1col.json")
        val eaResult = ReportTableParser.parse(eaFixture.rawText, eaFixture.words, eaFixture.imageWidth)
        assertEquals("AYT", eaResult.detectedExamType)
        assertEquals("EA", eaResult.detectedTrack)
        assertEquals("Limit Yayınları", eaResult.detectedPublisher)
        assertEquals(4, eaResult.counts.size)
        assertEquals(61, eaResult.counts.values.sumOf { it.first })
        assertEquals(11, eaResult.counts.values.sumOf { it.second })

        val sozFixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_apotemi_ayt_soz_1col.json")
        val sozResult = ReportTableParser.parse(sozFixture.rawText, sozFixture.words, sozFixture.imageWidth)
        assertEquals("AYT", sozResult.detectedExamType)
        assertEquals("SÖZ", sozResult.detectedTrack)
        assertEquals("Apotemi", sozResult.detectedPublisher)
        assertEquals(7, sozResult.counts.size)
        assertEquals(67, sozResult.counts.values.sumOf { it.first })
        assertEquals(9, sozResult.counts.values.sumOf { it.second })
    }

    @Test
    fun area03_test5_ocr345Ydt80q1Col_parsesYdtExamTypeAnd80qCounts() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_345_ydt_80q_1col.json")
        val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        assertEquals("YDT", result.detectedExamType)
        assertEquals("", result.detectedTrack)
        assertEquals("345 Yayınları", result.detectedPublisher)
        assertEquals(1, result.counts.size)
        assertEquals(71 to 6, result.counts["ydt_dil"])
    }

    // =========================================================================
    // Area 4: TopicBreakdown & TopicAnalyticsV3
    // =========================================================================

    @Test
    fun area04_test1_validTopicIssuesAndOutcomes_passValidators() {
        val parts = listOf(
            SubjectScore("ayt_mat", "Matematik", 40, 32, 5),
            SubjectScore("ayt_fiz", "Fizik", 14, 10, 2),
            SubjectScore("ayt_kim", "Kimya", 13, 11, 1),
            SubjectScore("ayt_biy", "Biyoloji", 13, 10, 1)
        )
        val issues = listOf(
            ExamTopicIssue("ayt_mat", "Matematik", "Türev", "Yanlış", 3, "İşlem hatası"),
            ExamTopicIssue("ayt_mat", "Matematik", "İntegral", "Boş", 2, "Süre yetersizliği")
        )
        val outcomes = listOf(
            TopicOutcome("ayt_mat", "Matematik", "Türev", 5, 3, 0),
            TopicOutcome("ayt_mat", "Matematik", "İntegral", 4, 0, 2)
        )
        assertNull(TopicBreakdown.validate(issues, parts))
        assertTrue(TopicAnalyticsV3.validOutcomes(outcomes, parts))
    }

    @Test
    fun area04_test2_referenceLossPerExam_dividesByTaggedExamCountNotCohortSize() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_03_soz_progression_topic_loss.json")
        val analysis = TopicAnalyticsV3.analyze(scenario.exams, AnalysisScope("Genel", "AYT", "SÖZ"))

        assertEquals(5, analysis.cohortCount)
        assertEquals(3, analysis.taggedExamCount)
        val divan = analysis.risks.first { it.topic.contains("Divan", ignoreCase = true) }
        assertEquals(7.25, divan.recentLoss, 0.0001)
        assertEquals(7.25 / 3.0, divan.referenceLossPerExam, 0.0001)
    }

    @Test
    fun area04_test3_strongTopicV3_promotedWhenAtLeast2Exams5QuestionsAnd85PercentAccuracy() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_03_soz_progression_topic_loss.json")
        val analysis = TopicAnalyticsV3.analyze(scenario.exams, AnalysisScope("Genel", "AYT", "SÖZ"))

        assertEquals(1, analysis.strengths.size)
        val strong = analysis.strengths.single()
        assertEquals("Şiir bilgisi", strong.topic)
        assertTrue(strong.examsSeen >= 2)
        assertTrue(strong.correct + strong.wrong + strong.blank >= 5)
        assertTrue(strong.accuracy >= 0.85)
    }

    @Test
    fun area04_test4_reasonShareV3_excludesBelirtilmediFromDenominator() {
        val exam = ExamRecord(
            id = 1L,
            name = "TYT-1",
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = 90,
            wrong = 15,
            blank = 15,
            createdAt = 1000L,
            topicIssues = listOf(
                ExamTopicIssue("tyt_mat", "Matematik", "Problemler", "Yanlış", 4, "Süre yetersizliği"),
                ExamTopicIssue("tyt_mat", "Matematik", "Fonksiyonlar", "Yanlış", 2, "Bilgi eksikliği"),
                ExamTopicIssue("tyt_turkce", "Türkçe", "Paragrafta anlam", "Yanlış", 5, "Belirtilmedi")
            )
        )
        val analysis = TopicAnalyticsV3.analyze(listOf(exam), AnalysisScope("Genel", "TYT"))
        assertEquals(2, analysis.reasons.size)
        assertTrue(analysis.reasons.none { it.reason == "Belirtilmedi" })
        assertEquals("Süre yetersizliği", analysis.reasons[0].reason)
        assertEquals(4, analysis.reasons[0].count)
        assertEquals("Bilgi eksikliği", analysis.reasons[1].reason)
        assertEquals(2, analysis.reasons[1].count)
    }

    @Test
    fun area04_test5_scenarioGain_scalesLinearlyAndCapsAtExamLimitMinusReferenceNet() {
        val exam = ExamRecord(
            id = 1L,
            name = "TYT-1",
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = 100,
            wrong = 16,
            blank = 4,
            createdAt = 1000L,
            topicIssues = listOf(
                ExamTopicIssue("tyt_mat", "Matematik", "Problemler", "Yanlış", 8, "Süre yetersizliği")
            )
        )
        val analysis = TopicAnalyticsV3.analyze(listOf(exam), AnalysisScope("Genel", "TYT"))
        // 8 wrong -> theoreticalRoom = 8 * 1.25 = 10.0
        assertEquals(10.0, analysis.theoreticalTaggedGain, 0.0001)
        assertEquals(5.0, analysis.scenarioGain(50), 0.0001)
        assertEquals(10.0, analysis.scenarioGain(100), 0.0001)
    }

    // =========================================================================
    // Area 5: FocusJournal
    // =========================================================================

    @Test
    fun area05_test1_focusId_isDeterministicAcrossScopes() {
        val scope = AnalysisScope("Genel", "AYT", "SAY")
        val priority = TopicPriority(
            key = "ayt_mat|integral",
            label = "İntegral",
            lessonKey = "ayt_mat",
            lessonName = "Matematik",
            wrong = 3,
            blank = 1,
            recordedExams = 2,
            mostRecentExamId = 10L,
            commonReason = "İşlem hatası",
            mostRecentDate = 1000L
        )
        assertEquals("Genel|AYT|SAY|ayt_mat|integral", FocusJournal.focusId(scope, priority))
    }

    @Test
    fun area05_test2_encodeDecode_roundTripsAndSortsNewestFirst() {
        val older = FocusCompletion("id1", "Problemler", "Matematik", 1_000_000L, 900_000L, 85.0, 1L)
        val newer = FocusCompletion("id2", "Türev", "Matematik", 2_000_000L, 1_500_000L, 62.5, 2L)
        val decoded = FocusJournal.decode(FocusJournal.encode(listOf(older, newer)))
        assertEquals(listOf("id2", "id1"), decoded.map { it.id })
        assertEquals(62.5, decoded.first().baselineExamNet, 0.0001)
    }

    @Test
    fun area05_test3_nextExamAfter_matchesLaterDateExam() {
        val e1 = ExamRecord(1L, "TYT-1", "Genel", "TYT", "", 85, 20, 15, 1_000_000L, examDate = 1_000_000L)
        val e2 = ExamRecord(2L, "TYT-2", "Genel", "TYT", "", 93, 12, 15, 3_000_000L, examDate = 3_000_000L)
        val snapshot = AnalysisEngine.analyze(listOf(e1, e2), AnalysisScope("Genel", "TYT"))
        val completion = FocusCompletion("Genel|TYT||tyt_mat|problemler", "Problemler", "Matematik", 2_000_000L, 1_000_000L, e1.net, 1L)
        val matched = FocusJournal.nextExamAfter(completion, snapshot)
        assertNotNull(matched)
        assertEquals(2L, matched!!.id)
    }

    @Test
    fun area05_test4_nextExamAfter_matchesSameDayMidnightExamCreatedAfterStudy() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_08_focus_journal_same_day.json")
        val snapshot = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))
        val completion = scenario.focusCompletions.single()
        val matched = FocusJournal.nextExamAfter(completion, snapshot)
        assertNotNull(matched)
        assertEquals(102L, matched!!.id)
        assertEquals(9.75, matched.net - completion.baselineExamNet, 0.0001)
    }

    @Test
    fun area05_test5_plan_returns3ActionableStepsForEveryKnownReason() {
        for (reason in TopicBreakdown.reasons) {
            val steps = FocusJournal.plan(reason)
            assertEquals("Expected 3 steps for reason=$reason", 3, steps.size)
            assertTrue(steps.all { it.isNotBlank() })
        }
    }

    // =========================================================================
    // Area 6: AnalysisEngine & AnalysisIntelligence
    // =========================================================================

    @Test
    fun area06_test1_fourExam2Plus2Window_computesAverageAndPreviousAverage() {
        val exams = listOf(
            ExamRecord(1, "E1", "Genel", "AYT", "", 60, 8, 12, 1000L, track = "SAY", examDate = 1000L), // 58.0
            ExamRecord(2, "E2", "Genel", "AYT", "", 62, 8, 10, 2000L, track = "SAY", examDate = 2000L), // 60.0 -> older avg = 59.0
            ExamRecord(3, "E3", "Genel", "AYT", "", 66, 8, 6, 3000L, track = "SAY", examDate = 3000L),  // 64.0
            ExamRecord(4, "E4", "Genel", "AYT", "", 70, 8, 2, 4000L, track = "SAY", examDate = 4000L)   // 68.0 -> newer avg = 66.0
        )
        val snap = AnalysisEngine.analyze(exams, AnalysisScope("Genel", "AYT", "SAY"))
        assertNotNull(snap.average)
        assertNotNull(snap.previousAverage)
        assertEquals(66.0, snap.average!!, 0.0001)
        assertEquals(59.0, snap.previousAverage!!, 0.0001)
        assertEquals(7.0, snap.trendDelta!!, 0.0001)
    }

    @Test
    fun area06_test2_fiveExamWindow_usesLast3VsPrior2() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_01_say_student.json")
        val snap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))
        assertEquals(5, snap.history.size)
        val expectedNewer = snap.history.takeLast(3).map { it.net }.average()
        val expectedOlder = snap.history.take(2).map { it.net }.average()
        assertEquals(expectedNewer, snap.average!!, 0.0001)
        assertEquals(expectedOlder, snap.previousAverage!!, 0.0001)
    }

    @Test
    fun area06_test3_tyt10Subtest_populates4GroupsWithSubSubjectsDrillDown() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_01_say_student.json")
        val snap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))
        assertEquals(listOf("Türkçe", "Sosyal Bilimler", "Matematik", "Fen Bilimleri"), snap.subjectInsights.map { it.name })
        val sosyal = snap.subjectInsights.first { it.name == "Sosyal Bilimler" }
        val mat = snap.subjectInsights.first { it.name == "Matematik" }
        val fen = snap.subjectInsights.first { it.name == "Fen Bilimleri" }
        assertEquals(listOf("Tarih", "Coğrafya", "Felsefe", "Din / Ek Felsefe"), sosyal.subSubjects.map { it.name })
        assertEquals(listOf("Matematik", "Geometri"), mat.subSubjects.map { it.name })
        assertEquals(listOf("Fizik", "Kimya", "Biyoloji"), fen.subSubjects.map { it.name })
    }

    @Test
    fun area06_test4_aytSubjectInsights_preserveOsymOrderInsteadOfAlphabetical() {
        val sayScenario = E2eFixtureLoader.loadScenario("scenarios/scenario_01_say_student.json")
        val saySnap = AnalysisEngine.analyze(sayScenario.exams, AnalysisScope("Genel", "AYT", "SAY"))
        assertEquals(listOf("Matematik", "Fizik", "Kimya", "Biyoloji"), saySnap.subjectInsights.map { it.name })

        val eaScenario = E2eFixtureLoader.loadScenario("scenarios/scenario_02_ea_broken_obp.json")
        val eaSnap = AnalysisEngine.analyze(eaScenario.exams, AnalysisScope("Genel", "AYT", "EA"))
        assertEquals(listOf("Matematik", "Türk Dili ve Edebiyatı", "Tarih-1", "Coğrafya-1"), eaSnap.subjectInsights.map { it.name })
    }

    @Test
    fun area06_test5_ydtAndBranchScopesDiscovered_andStabilityAndContextComputed() {
        val ydtScenario = E2eFixtureLoader.loadScenario("scenarios/scenario_04_dil_ydt_chronometer.json")
        val genelScopes = AnalysisEngine.scopes(ydtScenario.exams, "Genel")
        assertTrue(genelScopes.any { it.examType == "YDT" })
        val ydtSnap = AnalysisEngine.analyze(ydtScenario.exams, AnalysisScope("Genel", "YDT"))
        assertEquals(4, ydtSnap.history.size)
        assertNotNull(ydtSnap.contextInsight)

        val stability = AnalysisIntelligence.stability(ydtSnap.history, questionLimit = ydtSnap.questionLimit)
        assertEquals(80, stability.questionLimit)
        assertEquals("Yukarı eğilim", stability.direction)
    }

    // =========================================================================
    // Area 7: YksScoreEngine & YokAtlasCatalog
    // =========================================================================

    @Test
    fun area07_test1_obpFromDiplomaAndContribution_matchOsymFormula() {
        assertEquals(470.0, YksScoreEngine.obpFromDiploma(94.0), 0.0001)
        assertEquals(56.4, YksScoreEngine.obpContribution(94.0, brokenObp = false), 0.0001)
        assertEquals(28.2, YksScoreEngine.obpContribution(94.0, brokenObp = true), 0.0001)
    }

    @Test
    fun area07_test2_estimate_returns2024_2025_2026ForAll5ScoreTypes() {
        val tyt = ExamRecord(1, "T", "Genel", "TYT", "", 96, 12, 12, 1000L)
        val second = ExamRecord(2, "A", "Genel", "AYT", "", 66, 8, 6, 2000L, track = "SAY")
        for (scoreType in listOf("TYT", "SAY", "EA", "SÖZ", "DİL")) {
            val estimates = YksScoreEngine.estimate(scoreType, tyt, second, 90.0, brokenObp = false)
            assertEquals(listOf(2024, 2025, 2026), estimates.map { it.year })
            assertTrue(estimates.all { it.scoreType == scoreType })
            assertTrue(estimates.all { it.placementScore > it.rawScore })
            assertTrue(estimates.all { it.minRank in 1..it.maxRank })
        }
    }

    @Test
    fun area07_test3_higherNet_yieldsStrictlyHigherScoreAndLowerRank() {
        val lowTyt = ExamRecord(1, "T1", "Genel", "TYT", "", 70, 20, 30, 1000L)
        val highTyt = ExamRecord(2, "T2", "Genel", "TYT", "", 105, 8, 7, 2000L)
        val lowAyt = ExamRecord(3, "A1", "Genel", "AYT", "", 45, 12, 23, 3000L, track = "SAY")
        val highAyt = ExamRecord(4, "A2", "Genel", "AYT", "", 72, 4, 4, 4000L, track = "SAY")

        val lowEst = YksScoreEngine.estimate("SAY", lowTyt, lowAyt, 90.0).first { it.year == 2025 }
        val highEst = YksScoreEngine.estimate("SAY", highTyt, highAyt, 90.0).first { it.year == 2025 }

        assertTrue(highEst.placementScore > lowEst.placementScore)
        assertTrue(highEst.estimatedRank < lowEst.estimatedRank)
    }

    @Test
    fun area07_test4_yokAtlasParseProgramRecord_parsesAll5SamplePrograms() {
        val programs = E2eFixtureLoader.loadYokAtlasPrograms()
        assertEquals(5, programs.size)
        val itu = programs.getValue("itu_bilgisayar").program
        assertEquals(105510597L, itu.code)
        assertEquals("SAY", itu.scoreType)
        assertEquals(4, itu.years.size)
        assertEquals(2025, itu.current?.year)
        assertEquals(1150, itu.current?.lastRank)
        assertEquals(540.42, itu.current?.baseScore!!, 0.01)
    }

    @Test
    fun area07_test5_goalDistance_computesScoreRankAndNetDeltasAgainstYokAtlasProgram() {
        val programs = E2eFixtureLoader.loadYokAtlasPrograms()
        val itu = programs.getValue("itu_bilgisayar")
        val tyt = ExamRecord(1, "T", "Genel", "TYT", "", 106, 7, 7, 1000L) // 104.25 net
        val ayt = ExamRecord(2, "A", "Genel", "AYT", "", 72, 4, 4, 2000L, track = "SAY") // 71.0 net
        val est2025 = YksScoreEngine.estimate("SAY", tyt, ayt, 94.0, brokenObp = false).first { it.year == 2025 }
        val distance = YksScoreEngine.goalDistance(est2025, itu.program, itu.atlasNet, null, tyt, ayt)

        assertEquals(540.42, distance.targetScore!!, 0.01)
        assertEquals(1150, distance.targetRank)
        assertEquals(tyt.net - itu.atlasNet.tytTotal, distance.tytNetDelta!!, 0.001)
        assertEquals(ayt.net - itu.atlasNet.aytTotal, distance.aytNetDelta!!, 0.001)
        assertEquals(476.5, distance.targetObp!!, 0.01)
    }

    // =========================================================================
    // Area 8: SpacedRepetition & Question Bank
    // =========================================================================

    @Test
    fun area08_test1_intervalsDays_equals1_3_7_14() {
        assertArrayEquals(intArrayOf(1, 3, 7, 14), SpacedRepetition.INTERVALS_DAYS)
    }

    @Test
    fun area08_test2_correctAttempt_advancesReviewStageAndIncrementsStreak() {
        val now = 1_775_000_000_000L
        val q0 = QuestionRecord(1L, "Q", "Matematik", "Türev", "3D", "Yanlış", 0, now)
        val q1 = SpacedRepetition.recordAttempt(q0, correct = true, nowMillis = now)
        assertEquals(1, q1.correctStreak)
        assertEquals(1, q1.reviewStage)
        assertEquals(now + 1 * SpacedRepetition.DAY_MS, q1.nextReviewAt)
        assertFalse(q1.completed)

        val day1 = now + 1 * SpacedRepetition.DAY_MS
        val q2 = SpacedRepetition.recordAttempt(q1, correct = true, nowMillis = day1)
        assertEquals(2, q2.correctStreak)
        assertEquals(2, q2.reviewStage)
        assertEquals(day1 + 3 * SpacedRepetition.DAY_MS, q2.nextReviewAt)
        assertTrue(q2.completed)
    }

    @Test
    fun area08_test3_completedFlag_isTrueWhenCorrectStreakAtLeast2() {
        val base = QuestionRecord(1L, "Q", "Fizik", "Optik", "3D", "Yanlış", 0, 1000L)
        assertFalse(base.completed)
        assertFalse(base.copy(correctStreak = 1).completed)
        assertTrue(base.copy(correctStreak = 2).completed)
        assertTrue(base.copy(correctStreak = 3).completed)
    }

    @Test
    fun area08_test4_isDueToday_returnsTrueWhenNextReviewAtAtOrBeforeNow() {
        val now = 1_775_000_000_000L
        val qDue = QuestionRecord(1L, "Q1", "Matematik", "Türev", "3D", "Yanlış", 1, now - 100_000L, reviewStage = 1, nextReviewAt = now)
        val qFuture = qDue.copy(id = 2L, nextReviewAt = now + 60_000L)
        assertTrue(SpacedRepetition.isDueToday(qDue, now))
        assertFalse(SpacedRepetition.isDueToday(qFuture, now))
    }

    @Test
    fun area08_test5_dueQueue_returnsOnlyDueIncompleteQuestionsSortedByUrgency() {
        val now = 1_775_000_000_000L
        val overdue = QuestionRecord(1L, "Overdue", "Matematik", "Türev", "3D", "Yanlış", 0, now - 200_000L, reviewStage = 1, nextReviewAt = now - 86_400_000L)
        val dueToday = QuestionRecord(2L, "DueToday", "Fizik", "Optik", "3D", "Yanlış", 1, now - 100_000L, reviewStage = 1, nextReviewAt = now - 1_000L)
        val completed = QuestionRecord(3L, "Done", "Kimya", "Gazlar", "3D", "Yanlış", 2, now - 300_000L, reviewStage = 2, nextReviewAt = now - 90_000_000L)
        val future = QuestionRecord(4L, "Future", "Biyoloji", "Hücre", "3D", "Yanlış", 0, now, reviewStage = 1, nextReviewAt = now + 86_400_000L)

        val queue = SpacedRepetition.dueQueue(listOf(dueToday, completed, future, overdue), now)
        assertEquals(listOf(1L, 2L), queue.map { it.id })
    }

    // =========================================================================
    // Area 9: BackupCodec (JSON Backup/Restore)
    // =========================================================================

    @Test
    fun area09_test1_backupV1Full_decodesAllExamsQuestionsFocusTargetAndProfile() {
        val raw = E2eFixtureLoader.loadText("backups/backup_v1_full.json")
        val snapshot = BackupCodec.decode(raw)
        assertEquals(1, snapshot.schemaVersion)
        assertEquals(6, snapshot.exams.size)
        assertEquals(4, snapshot.questions.size)
        assertEquals(2, snapshot.focusCompletions.size)
        assertEquals("İSTANBUL TEKNİK ÜNİVERSİTESİ", snapshot.target.university)
        assertEquals(105510597L, snapshot.target.programCode)
        assertFalse(snapshot.target.brokenObp)
        assertEquals("Elif", snapshot.profile.firstName)
        assertEquals("profile-avatars/elif.jpg", snapshot.profile.pictureUri)
    }

    @Test
    fun area09_test2_backupV1Full_encodeDecodeRoundTripIsLossless() {
        val raw = E2eFixtureLoader.loadText("backups/backup_v1_full.json")
        val first = BackupCodec.decode(raw)
        val encoded = BackupCodec.encode(first)
        val second = BackupCodec.decode(encoded)
        assertEquals(first, second)
        assertEquals(first.summary(), second.summary())
    }

    @Test
    fun area09_test3_backupLegacyPreV1_migratesCleanlyWithSafeDefaults() {
        val raw = E2eFixtureLoader.loadText("backups/backup_legacy_pre_v1.json")
        val snapshot = BackupCodec.decode(raw)
        assertEquals(1, snapshot.schemaVersion)
        assertEquals(2, snapshot.exams.size)
        assertEquals(1, snapshot.questions.size)
        val q = snapshot.questions.single()
        assertEquals("", q.questionImageFile)
        assertEquals(0, q.reviewStage)
        assertFalse(snapshot.target.brokenObp)
        assertEquals("Deniz", snapshot.profile.firstName)
    }

    @Test
    fun area09_test4_backupMinimalEmpty_decodesToEmptyListsAndDefaultRecords() {
        val raw = E2eFixtureLoader.loadText("backups/backup_minimal_empty.json")
        val snapshot = BackupCodec.decode(raw)
        assertTrue(snapshot.exams.isEmpty())
        assertTrue(snapshot.questions.isEmpty())
        assertTrue(snapshot.focusCompletions.isEmpty())
        assertEquals("", snapshot.target.university)
        assertEquals("Öğrenci", snapshot.profile.displayName)
    }

    @Test
    fun area09_test5_backupBoundaryOversized_roundTrips30ExamsAnd40QuestionsIntact() {
        val raw = E2eFixtureLoader.loadText("backups/backup_boundary_oversized.json")
        val snapshot = BackupCodec.decode(raw)
        assertEquals(30, snapshot.exams.size)
        assertEquals(40, snapshot.questions.size)
        val reDecoded = BackupCodec.decode(BackupCodec.encode(snapshot))
        assertEquals(30, reDecoded.exams.size)
        assertEquals(40, reDecoded.questions.size)
        assertEquals(snapshot.target, reDecoded.target)
        assertEquals(snapshot.profile, reDecoded.profile)
    }

    // =========================================================================
    // Area 10: Chronometer & Time Analytics
    // =========================================================================

    @Test
    fun area10_test1_officialDurationMinutes_matchesOsymStandards() {
        assertEquals(165, ExamChronometerLogic.defaultDurationMinutes("Genel", "TYT"))
        assertEquals(180, ExamChronometerLogic.defaultDurationMinutes("Genel", "AYT"))
        assertEquals(120, ExamChronometerLogic.defaultDurationMinutes("Genel", "YDT"))
        assertEquals(40, ExamChronometerLogic.defaultDurationMinutes("Branş", "TYT"))
    }

    @Test
    fun area10_test2_chronometerResult_transfersIntoExamRecord() {
        var state = ExamChronometerLogic.initialState(category = "Genel", examType = "TYT")
        state = ExamChronometerLogic.startOrResume(state, 1_000_000L)
        state = ExamChronometerLogic.switchLesson(state, "tyt_mat", 3_400_000L) // 2400s in tyt_turkce
        val result = ExamChronometerLogic.finish(state, 6_400_000L) // 3000s in tyt_mat

        assertEquals(5400, result.totalSeconds)
        assertEquals(2400, result.lessonDurationsSec["tyt_turkce"])
        assertEquals(3000, result.lessonDurationsSec["tyt_mat"])
    }

    @Test
    fun area10_test3_perLessonDurations_sumToTotalDurationAcrossMultipleLaps() {
        var state = ExamChronometerLogic.initialState(category = "Genel", examType = "AYT", track = "SAY")
        state = ExamChronometerLogic.startOrResume(state, 0L)
        state = ExamChronometerLogic.switchLesson(state, "ayt_fiz", 3_600_000L) // 3600s mat
        state = ExamChronometerLogic.switchLesson(state, "ayt_kim", 5_400_000L) // 1800s fiz
        state = ExamChronometerLogic.switchLesson(state, "ayt_biy", 6_900_000L) // 1500s kim
        val result = ExamChronometerLogic.finish(state, 8_400_000L) // 1500s biy

        assertEquals(8400, result.totalSeconds)
        assertEquals(result.totalSeconds, result.lessonDurationsSec.values.sum())
    }

    @Test
    fun area10_test4_analysisEngine_computesAverageSecondsAcrossTimedExams() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_04_dil_ydt_chronometer.json")
        val snap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "YDT"))
        assertNotNull(snap.paceInsight)
        assertEquals(4, snap.paceInsight!!.timedExamCount)
        assertEquals(6150, snap.averageSeconds)
        assertEquals(7200, snap.paceInsight!!.officialDurationSeconds)
    }

    @Test
    fun area10_test5_untimedExams_excludedFromPaceAverageWithoutSkewingTimedExams() {
        val timed1 = ExamRecord(1, "T1", "Genel", "TYT", "", 90, 10, 20, 1000L, durationSeconds = 9000)
        val untimed = ExamRecord(2, "T2", "Genel", "TYT", "", 92, 10, 18, 2000L, durationSeconds = 0)
        val timed2 = ExamRecord(3, "T3", "Genel", "TYT", "", 96, 8, 16, 3000L, durationSeconds = 9600)
        val snap = AnalysisEngine.analyze(listOf(timed1, untimed, timed2), AnalysisScope("Genel", "TYT"))
        assertNotNull(snap.paceInsight)
        assertEquals(2, snap.paceInsight!!.timedExamCount)
        assertEquals(9300, snap.averageSeconds)
    }
}
