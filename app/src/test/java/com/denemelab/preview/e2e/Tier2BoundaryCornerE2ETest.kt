package com.denemelab.preview.e2e

import com.denemelab.preview.AnalysisEngine
import com.denemelab.preview.AnalysisIntelligence
import com.denemelab.preview.AnalysisScope
import com.denemelab.preview.BackupCodec
import com.denemelab.preview.BackupSnapshot
import com.denemelab.preview.ExamChronometerLogic
import com.denemelab.preview.ExamEntryLogic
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
import com.denemelab.preview.YksScoreEngine
import com.denemelab.preview.YokAtlasCatalog
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Tier 2 E2E Test Suite: Boundary Value Analysis, negative inputs, malformed data,
 * overflow/underflow, and regression guards across all 10 feature areas (>= 5 tests per area, 50+ total).
 */
class Tier2BoundaryCornerE2ETest {

    // =========================================================================
    // Area 1: Schema & Codecs (Boundary / Negative / Regression)
    // =========================================================================

    @Test
    fun area01_test1_legacyJsonMissingOptionalV1Fields_decodesWithSafeDefaults() {
        val raw = """
            [{"id": 91, "name": "Legacy TYT", "correct": 80, "wrong": 16, "blank": 24, "createdAt": 1700000000000}]
        """.trimIndent()
        val exam = ExamJsonCodec.decode(raw).single()
        assertEquals("Genel", exam.category)
        assertEquals("TYT", exam.examType)
        assertEquals("Normal", exam.mood)
        assertEquals("Belirtilmedi", exam.difficulty)
        assertEquals(0, exam.durationSeconds)
        assertTrue(exam.lessonDurationsSec.isEmpty())
        assertEquals(1_700_000_000_000L, exam.examDate)
    }

    @Test
    fun area01_test2_brokenPartsSumMismatch_stripsPartsIssuesAndOutcomesWithoutCrashing() {
        val parts = ExamStructure.tyt.map { SubjectScore(it.key, it.title, it.questions, 10, 0) } // sum=40 != 90
        val broken = ExamRecord(
            id = 92L,
            name = "Mismatched",
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = 90,
            wrong = 10,
            blank = 20,
            createdAt = 1000L,
            parts = parts,
            topicIssues = listOf(ExamTopicIssue("tyt_turkce", "Türkçe", "Paragrafta anlam", "Yanlış", 1)),
            topicOutcomes = listOf(TopicOutcome("tyt_turkce", "Türkçe", "Paragrafta anlam", 5, 0, 0))
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(broken))).single()
        assertEquals(90, decoded.correct)
        assertTrue(decoded.parts.isEmpty())
        assertTrue(decoded.topicIssues.isEmpty())
        assertTrue(decoded.topicOutcomes.isEmpty())
    }

    @Test
    fun area01_test3_malformedEntryInQuestionAndExamArray_skipsCorruptItemAndKeepsValid() {
        val rawQuestions = """
            [
              {"id": 1, "title": "Valid Q", "subject": "Matematik", "topic": "Türev", "source": "3D", "outcome": "Yanlış", "correctStreak": 0, "createdAt": 1000},
              {"title": "Missing ID and createdAt"},
              {"id": 2, "title": "Valid Q2", "subject": "Fizik", "topic": "Optik", "source": "3D", "outcome": "Boş", "correctStreak": -5, "createdAt": 2000, "questionImageFile": "../../etc/passwd"}
            ]
        """.trimIndent()
        val decoded = QuestionJsonCodec.decode(rawQuestions)
        assertEquals(2, decoded.size)
        val q2 = decoded.first { it.id == 2L }
        assertEquals(0, q2.correctStreak)
        assertEquals("", q2.questionImageFile)
    }

    @Test
    fun area01_test4_negativeDurationSecondsAndNullExamDate_clampedAndFallbackToCreatedAt() {
        val raw = """
            [{"id": 94, "name": "Neg Dur", "correct": 90, "wrong": 10, "blank": 20, "createdAt": 1750000000000, "examDate": null, "durationSeconds": -500, "lessonDurationsSec": {"tyt_turkce": -20, "tyt_mat": 1800}}]
        """.trimIndent()
        val decoded = ExamJsonCodec.decode(raw).single()
        assertEquals(0, decoded.durationSeconds)
        assertEquals(1_750_000_000_000L, decoded.examDate)
        assertEquals(mapOf("tyt_mat" to 1800), decoded.lessonDurationsSec)
    }

    @Test
    fun area01_test5_duplicateOrOverflowTopicOutcomes_strippedOnExamJsonDecode() {
        val parts = ExamStructure.tyt.map {
            val c = (it.questions * 2) / 3
            val w = it.questions - c
            SubjectScore(it.key, it.title, it.questions, c, w)
        }
        val duplicateOutcomes = listOf(
            TopicOutcome("tyt_turkce", "Türkçe", "Paragrafta Anlam", 5, 1, 0),
            TopicOutcome("tyt_turkce", "Türkçe", "paragrafta anlam", 5, 1, 0)
        )
        val exam = ExamRecord(
            id = 95L,
            name = "Dup Outcomes",
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = parts.sumOf { it.correct },
            wrong = parts.sumOf { it.wrong },
            blank = parts.sumOf { it.blank },
            createdAt = 1000L,
            parts = parts,
            topicOutcomes = duplicateOutcomes
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam))).single()
        assertEquals(4, decoded.parts.size)
        assertTrue(decoded.topicOutcomes.isEmpty())
    }

    // =========================================================================
    // Area 2: ExamStructure, ExamRules & YDT (Boundary / Negative)
    // =========================================================================

    @Test
    fun area02_test1_wrongTotalQuestionCounts_rejectedByExamRules() {
        assertFalse(ExamRules.validCounts("Genel", "TYT", "", 100, 10, 9))  // 119
        assertFalse(ExamRules.validCounts("Genel", "TYT", "", 100, 10, 11)) // 121
        assertFalse(ExamRules.validCounts("Genel", "AYT", "", 60, 10, 9))   // 79
        assertFalse(ExamRules.validCounts("Genel", "AYT", "", 60, 10, 11))  // 81
        assertFalse(ExamRules.validCounts("Genel", "YDT", "", 70, 5, 4))    // 79
        assertFalse(ExamRules.validCounts("Genel", "YDT", "", 70, 5, 6))    // 81
    }

    @Test
    fun area02_test2_correctPlusWrongExceedingSubjectQuestions_rejectedByExamStructure() {
        val invalidYdt = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 75, 6)) // 81 > 80
        assertFalse(ExamStructure.valid(invalidYdt, "YDT", ""))
    }

    @Test
    fun area02_test3_negativeCorrectWrongOrBlank_rejectedByExamRulesAndStructure() {
        assertFalse(ExamRules.validCounts("Genel", "TYT", "", -1, 10, 111))
        assertFalse(ExamRules.validCounts("Genel", "TYT", "", 100, -1, 21))
        assertFalse(ExamRules.validCounts("Genel", "TYT", "", 100, 21, -1))
        val negScore = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, -1, 5))
        assertFalse(ExamStructure.valid(negScore, "YDT", ""))
    }

    @Test
    fun area02_test4_extremeAllWrongAllCorrectAllBlankNets_computedWithoutRoundingDrift() {
        assertEquals(-30.0, ExamRules.net(0, 120), 0.0)
        assertEquals(120.0, ExamRules.net(120, 0), 0.0)
        assertEquals(0.0, ExamRules.net(0, 0), 0.0)
        assertEquals(-20.0, ExamRules.net(0, 80), 0.0)
        assertEquals(80.0, ExamRules.net(80, 0), 0.0)
    }

    @Test
    fun area02_test5_unknownExamTypeOrTrack_returnsEmptySubjectsAndFailsValid() {
        assertTrue(ExamStructure.subjects("UNKNOWN", "").isEmpty())
        assertTrue(ExamStructure.subjects("AYT", "INVALID_TRACK").isEmpty())
        assertFalse(ExamStructure.valid(emptyList(), "TYT", ""))
        assertFalse(ExamRules.validCounts("Genel", "KPSS", "", 100, 10, 10))
    }

    // =========================================================================
    // Area 3: OCR & ReportTableParser (Boundary / Negative / Regression)
    // =========================================================================

    @Test
    fun area03_test1_rotated90And270ExifUprightWidth_parses2ColCleanlyVsRawBufferWidth() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_rotated_90deg_upright_coords.json")
        val upright90 = ExamReportScanner.uprightWidth(fixture.bufferWidth, fixture.bufferHeight, 90)
        val upright270 = ExamReportScanner.uprightWidth(fixture.bufferWidth, fixture.bufferHeight, 270)
        val upright0 = ExamReportScanner.uprightWidth(fixture.bufferWidth, fixture.bufferHeight, 0)

        assertEquals(1200, upright90)
        assertEquals(1200, upright270)
        assertEquals(1600, upright0)

        val goodResult = ReportTableParser.parse(fixture.rawText, fixture.words, upright90)
        assertEquals(10, goodResult.counts.size)
        assertEquals(3, goodResult.outcomes.size)

        // When raw unrotated bufferWidth=1600 is passed, splitX=808 slices right through right-column words (x=655..765)
        val badResult = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.bufferWidth)
        assertTrue(badResult.outcomes.size < goodResult.outcomes.size)
    }

    @Test
    fun area03_test2_noisyOcrDuplicateNormalizedTopics_deduplicatedToSingleEntry() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_noisy_overflow_duplicate_topics.json")
        val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        val usluOutcomes = result.outcomes.filter {
            TopicAnalyticsV3.identity(it.lessonKey, it.topic) == "tyt_mat|uslu sayilar"
        }
        assertEquals(1, usluOutcomes.size)

        val usluIssues = result.topics.filter {
            TopicAnalyticsV3.identity(it.lessonKey, it.topic) == "tyt_mat|uslu sayilar"
        }
        assertEquals(1, usluIssues.size)
    }

    @Test
    fun area03_test3_noisyOcrOverflowingTopicCounts_cappedToLessonWrongAndBlankTotalsWithWarning() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_noisy_overflow_duplicate_topics.json")
        val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        // Physics has 7 questions, 6 correct, 1 wrong, 0 blank.
        // Fixture has Optik (0D 2Y) and Dalgalar (0D 1Y) -> Optik exceeds wrongLimit=1, Dalgalar fits wrongLimit=1
        val physWrongSum = result.topics.filter { it.lessonKey == "tyt_fizik" && it.kind == "Yanlış" }.sumOf { it.count }
        val physBlankSum = result.topics.filter { it.lessonKey == "tyt_fizik" && it.kind == "Boş" }.sumOf { it.count }
        assertTrue(physWrongSum <= 1)
        assertEquals(0, physBlankSum)
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun area03_test4_secmeliFelsefeAndSummaryRows_ignoredWithoutPollutingCounts() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_noisy_overflow_duplicate_topics.json")
        val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        // Felsefe is 5 4 1, Felsefe Seçmeli is 5 3 2 -> must keep 4 to 1 and ignore Seçmeli Felsefe Mantık topic
        assertEquals(4 to 1, result.counts["tyt_felsefe"])
        assertTrue(result.topics.none { it.topic.equals("Mantık", ignoreCase = true) })
        assertTrue(result.outcomes.none { it.topic.equals("Mantık", ignoreCase = true) })
    }

    @Test
    fun area03_test5_emptyBlankRawTextAndEmptyWords_emitsWarningWithoutCrashing() {
        val result = ReportTableParser.parse("   ", emptyList(), 0)
        assertTrue(result.counts.isEmpty())
        assertTrue(result.topics.isEmpty())
        assertTrue(result.outcomes.isEmpty())
        assertTrue(result.warnings.any { it.contains("Belgeden yazı okunamadı") })
    }

    // =========================================================================
    // Area 4: TopicBreakdown & TopicAnalyticsV3 (Boundary / Negative)
    // =========================================================================

    @Test
    fun area04_test1_unknownLessonKey_rejectedByTopicBreakdownValidate() {
        val parts = ExamStructure.tyt.map { SubjectScore(it.key, it.title, it.questions, 30, 5) }
        val badIssue = listOf(ExamTopicIssue("unknown_key", "Bilinmeyen", "Konu", "Yanlış", 1))
        val err = TopicBreakdown.validate(badIssue, parts)
        assertNotNull(err)
        assertTrue(err!!.contains("bilinmeyen ders", ignoreCase = true))
    }

    @Test
    fun area04_test2_zeroOrNegativeCountAndBlankTopic_rejectedByTopicBreakdownValidate() {
        val parts = ExamStructure.tyt.map { SubjectScore(it.key, it.title, it.questions, 30, 5) }
        val zeroCount = listOf(ExamTopicIssue("tyt_turkce", "Türkçe", "Paragrafta anlam", "Yanlış", 0))
        val blankTopic = listOf(ExamTopicIssue("tyt_turkce", "Türkçe", "   ", "Yanlış", 1))
        assertNotNull(TopicBreakdown.validate(zeroCount, parts))
        assertNotNull(TopicBreakdown.validate(blankTopic, parts))
    }

    @Test
    fun area04_test3_wrongOrBlankIssueSumExceedingSubjectTotals_rejectedByValidate() {
        val parts = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 75, 3)) // wrong=3, blank=2
        val tooManyWrong = listOf(
            ExamTopicIssue("ydt_dil", "Yabancı Dil (YDT)", "Cloze test", "Yanlış", 2),
            ExamTopicIssue("ydt_dil", "Yabancı Dil (YDT)", "Kelime bilgisi (Vocabulary)", "Yanlış", 2)
        )
        val tooManyBlank = listOf(
            ExamTopicIssue("ydt_dil", "Yabancı Dil (YDT)", "Cloze test", "Boş", 3)
        )
        assertNotNull(TopicBreakdown.validate(tooManyWrong, parts))
        assertNotNull(TopicBreakdown.validate(tooManyBlank, parts))
    }

    @Test
    fun area04_test4_invalidReasonOrInvalidKind_rejectedByTopicBreakdownValidate() {
        val parts = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 70, 5))
        val badKind = listOf(ExamTopicIssue("ydt_dil", "Yabancı Dil (YDT)", "Cloze test", "Doğru", 1))
        val badReason = listOf(ExamTopicIssue("ydt_dil", "Yabancı Dil (YDT)", "Cloze test", "Yanlış", 1, "Uydurma Neden"))
        assertNotNull(TopicBreakdown.validate(badKind, parts))
        assertNotNull(TopicBreakdown.validate(badReason, parts))
    }

    @Test
    fun area04_test5_singleExam100PercentOutcome_notPromotedToStrongTopicV3() {
        val parts = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 75, 5))
        val singleExam = ExamRecord(
            id = 1L,
            name = "YDT-1",
            category = "Genel",
            examType = "YDT",
            subject = "",
            correct = 75,
            wrong = 5,
            blank = 0,
            createdAt = 1000L,
            parts = parts,
            topicOutcomes = listOf(TopicOutcome("ydt_dil", "Yabancı Dil (YDT)", "Reading", 15, 0, 0))
        )
        val analysis = TopicAnalyticsV3.analyze(listOf(singleExam), AnalysisScope("Genel", "YDT"))
        assertTrue(analysis.strengths.isEmpty())
    }

    // =========================================================================
    // Area 5: FocusJournal (Boundary / Negative / Regression)
    // =========================================================================

    @Test
    fun area05_test1_sameDayExamCreatedBeforeCompletedAt_notMatched() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_08_focus_journal_same_day.json")
        val controlExamJson = scenario.root.getJSONObject("beforeStudyControlExam")
        val controlExam = ExamJsonCodec.decode("[$controlExamJson]").single()
        val examsWithControlOnly = scenario.exams.filter { it.id != 102L } + controlExam
        val snapshot = AnalysisEngine.analyze(examsWithControlOnly, AnalysisScope("Genel", "TYT"))
        val completion = scenario.focusCompletions.single()

        assertNull(FocusJournal.nextExamAfter(completion, snapshot))
    }

    @Test
    fun area05_test2_examWithBaselineExamId_neverMatchedEvenIfSameDay() {
        val baseline = ExamRecord(101L, "Baseline", "Genel", "TYT", "", 85, 20, 15, 1_775_850_000_000L, examDate = 1_775_779_200_000L)
        val snapshot = AnalysisEngine.analyze(listOf(baseline), AnalysisScope("Genel", "TYT"))
        val completion = FocusCompletion("id1", "Problemler", "Matematik", 1_775_831_400_000L, 1_775_779_200_000L, 80.0, 101L)
        assertNull(FocusJournal.nextExamAfter(completion, snapshot))
    }

    @Test
    fun area05_test3_earlierDateExam_neverMatched() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_08_focus_journal_same_day.json")
        val earlyOnly = scenario.exams.filter { it.id != 102L }
        val snapshot = AnalysisEngine.analyze(earlyOnly, AnalysisScope("Genel", "TYT"))
        assertNull(FocusJournal.nextExamAfter(scenario.focusCompletions.single(), snapshot))
    }

    @Test
    fun area05_test4_corruptJsonBlankIdOrNonPositiveTimestamp_filteredSafely() {
        assertTrue(FocusJournal.decode("not_json").isEmpty())
        val raw = """
            [
              {"id": "", "topicName": "T", "lessonName": "L", "completedAt": 1000, "baselineExamDate": 900, "baselineExamNet": 50.0, "baselineExamId": 1},
              {"id": "valid_id", "topicName": "T", "lessonName": "L", "completedAt": 0, "baselineExamDate": 900, "baselineExamNet": 50.0, "baselineExamId": 1},
              {"id": "keep_me", "topicName": "T", "lessonName": "L", "completedAt": 2500, "baselineExamDate": 900, "baselineExamNet": 70.0, "baselineExamId": 1}
            ]
        """.trimIndent()
        val decoded = FocusJournal.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals("keep_me", decoded.single().id)
    }

    @Test
    fun area05_test5_duplicateFocusId_deduplicatedOnDecode() {
        val c1 = FocusCompletion("dup", "Problemler", "Matematik", 2000L, 1000L, 80.0, 1L)
        val c2 = FocusCompletion("dup", "Problemler", "Matematik", 3000L, 1000L, 82.0, 1L)
        val decoded = FocusJournal.decode(FocusJournal.encode(listOf(c1, c2)))
        assertEquals(1, decoded.size)
    }

    // =========================================================================
    // Area 6: AnalysisEngine & AnalysisIntelligence (Boundary / Negative)
    // =========================================================================

    @Test
    fun area06_test1_emptyExamList_producesSafeNullAveragesAndEmptyInsights() {
        val snap = AnalysisEngine.analyze(emptyList(), AnalysisScope("Genel", "TYT"))
        assertTrue(snap.history.isEmpty())
        assertNull(snap.last)
        assertNull(snap.average)
        assertNull(snap.previousAverage)
        assertNull(snap.trendDelta)
        assertTrue(snap.subjectInsights.isEmpty())
        assertNull(snap.paceInsight)
        assertNull(snap.contextInsight)
    }

    @Test
    fun area06_test2_oneToThreeExams_previousAverageIsNullWithoutFabricatedTrend() {
        val exams = listOf(
            ExamRecord(1, "E1", "Genel", "TYT", "", 80, 20, 20, 1000L, examDate = 1000L),
            ExamRecord(2, "E2", "Genel", "TYT", "", 85, 20, 15, 2000L, examDate = 2000L),
            ExamRecord(3, "E3", "Genel", "TYT", "", 90, 20, 10, 3000L, examDate = 3000L)
        )
        for (count in 1..3) {
            val sub = exams.take(count)
            val snap = AnalysisEngine.analyze(sub, AnalysisScope("Genel", "TYT"))
            assertNotNull(snap.average)
            assertNull("Expected previousAverage == null for count=$count", snap.previousAverage)
            assertNull(snap.trendDelta)
        }
    }

    @Test
    fun area06_test3_questionLimitNormalizedStability_10qVs40qWithEqualRawSpreadYieldsDifferentTiers() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_05_branch_only_normalized_stability.json")
        val geoSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Geometri"))
        val matSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Matematik"))

        val geoStab = AnalysisIntelligence.stability(geoSnap.history, geoSnap.questionLimit)
        val matStab = AnalysisIntelligence.stability(matSnap.history, matSnap.questionLimit)

        // Raw spread is identical (0.88388), but normalizedSpread is 12x for 10q (10.606) vs 3x for 40q (2.651)
        assertEquals(geoStab.spread!!, matStab.spread!!, 0.0001)
        assertTrue(geoStab.normalizedSpread!! > matStab.normalizedSpread!!)
        assertEquals("Yüksek dalgalanma", geoStab.status)
        assertEquals("Orta dalgalanma", matStab.status)
    }

    @Test
    fun area06_test4_mixedTyt4GroupAnd10SubtestHistory_comparesTotalsAndAggregatesDifficultyMood() {
        val legacyRaw = E2eFixtureLoader.loadText("backups/backup_legacy_pre_v1.json")
        val legacyExams = BackupCodec.decode(legacyRaw).exams
        val v1Raw = E2eFixtureLoader.loadText("backups/backup_v1_full.json")
        val v1TytExams = BackupCodec.decode(v1Raw).exams.filter { it.examType == "TYT" && it.category == "Genel" }

        val combined = legacyExams + v1TytExams
        val snap = AnalysisEngine.analyze(combined, AnalysisScope("Genel", "TYT"))
        assertEquals(4, snap.history.size)
        assertNotNull(snap.average)
        assertNotNull(snap.previousAverage)
        assertNotNull(snap.contextInsight)
        assertTrue(snap.contextInsight!!.byMood.isNotEmpty())
        assertTrue(snap.contextInsight!!.byDifficulty.isNotEmpty())
    }

    @Test
    fun area06_test5_zeroDurationExams_doNotCorruptAverageSecondsOrDivideByZero() {
        val untimed1 = ExamRecord(1, "T1", "Genel", "TYT", "", 90, 10, 20, 1000L, durationSeconds = 0)
        val untimed2 = ExamRecord(2, "T2", "Genel", "TYT", "", 95, 10, 15, 2000L, durationSeconds = 0)
        val snap = AnalysisEngine.analyze(listOf(untimed1, untimed2), AnalysisScope("Genel", "TYT"))
        assertEquals(0, snap.averageSeconds)
        assertNull(snap.paceInsight)
    }

    // =========================================================================
    // Area 7: YksScoreEngine & YokAtlasCatalog (Boundary / Negative)
    // =========================================================================

    @Test
    fun area07_test1_brokenObpTrue_halvesObpContributionAndDropsPlacementScoreByExactDelta() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_02_ea_broken_obp.json")
        val tyt = scenario.exams.filter { it.examType == "TYT" }.maxByOrNull { it.examDate }
        val ayt = scenario.exams.filter { it.examType == "AYT" }.maxByOrNull { it.examDate }

        val normalEst = YksScoreEngine.estimate("EA", tyt, ayt, 88.0, brokenObp = false).first { it.year == 2025 }
        val brokenEst = YksScoreEngine.estimate("EA", tyt, ayt, 88.0, brokenObp = true).first { it.year == 2025 }

        assertEquals(52.8, normalEst.obpContribution, 0.0001)
        assertEquals(26.4, brokenEst.obpContribution, 0.0001)
        assertEquals(26.4, normalEst.placementScore - brokenEst.placementScore, 0.0001)
        assertTrue(brokenEst.estimatedRank > normalEst.estimatedRank)
    }

    @Test
    fun area07_test2_missingTytOrAytExam_handledGracefullyWithoutNaNOrCrash() {
        val estimates = YksScoreEngine.estimate("SAY", tytExam = null, aytOrYdtExam = null, diplomaGrade = null)
        assertEquals(3, estimates.size)
        assertTrue(estimates.all { !it.rawScore.isNaN() && !it.placementScore.isNaN() })
        assertTrue(estimates.all { it.rawScore == 100.0 })
    }

    @Test
    fun area07_test3_extremeNegativeZeroAndPerfectNets_produceBoundedScoresAndValidRankIntervals() {
        val negTyt = ExamRecord(1, "Neg", "Genel", "TYT", "", 0, 120, 0, 1000L) // -30.0
        val maxTyt = ExamRecord(2, "Max", "Genel", "TYT", "", 120, 0, 0, 2000L) // 120.0
        val negAyt = ExamRecord(3, "NegA", "Genel", "AYT", "", 0, 80, 0, 3000L, track = "SAY") // -20.0
        val maxAyt = ExamRecord(4, "MaxA", "Genel", "AYT", "", 80, 0, 0, 4000L, track = "SAY") // 80.0

        val minEst = YksScoreEngine.estimate("SAY", negTyt, negAyt, 50.0, brokenObp = true)
        val maxEst = YksScoreEngine.estimate("SAY", maxTyt, maxAyt, 100.0, brokenObp = false)

        assertTrue(minEst.all { it.rawScore == 100.0 && it.minRank >= 1 && it.minRank < it.maxRank })
        assertTrue(maxEst.all { it.rawScore in 497.0..500.0 && it.placementScore in 557.0..560.0 && it.minRank in 1..20 })
        val max2025 = maxEst.first { it.year == 2025 }
        assertEquals(500.0, max2025.rawScore, 0.0001)
        assertEquals(560.0, max2025.placementScore, 0.0001)
    }

    @Test
    fun area07_test4_outOfRangeDiplomaGrades_clampedToLegalObpRange250To500() {
        // < 50 diploma grade clamped to 50 -> 250 OBP
        assertEquals(250.0, YksScoreEngine.obpFromDiploma(10.0), 0.0001)
        // > 100 treated as direct OBP and clamped to 250..500
        assertEquals(250.0, YksScoreEngine.obpFromDiploma(150.0), 0.0001)
        assertEquals(420.0, YksScoreEngine.obpFromDiploma(420.0), 0.0001)
        assertEquals(500.0, YksScoreEngine.obpFromDiploma(750.0), 0.0001)
        // NaN or <= 0 falls back to default 85.0 * 5 = 425.0
        assertEquals(425.0, YksScoreEngine.obpFromDiploma(0.0), 0.0001)
        assertEquals(425.0, YksScoreEngine.obpFromDiploma(-20.0), 0.0001)
        assertEquals(425.0, YksScoreEngine.obpFromDiploma(Double.NaN), 0.0001)
    }

    @Test
    fun area07_test5_parseProgramRecordWithMissingCodeReturnsNull_andTurkishCommaDecimalsParsed() {
        assertNull(YokAtlasCatalog.parseProgramRecord(JSONObject("""{"universiteAdi": "Test"}""")))
        val validJson = JSONObject(
            """
            {
              "kilavuzKodu": "105510597",
              "yil": "2025",
              "universiteAdi": "İTÜ",
              "birimAdi": "Bilgisayar",
              "puanTuru": "SAY",
              "basariSirasi": "1.150",
              "minPuan": "540,42"
            }
            """.trimIndent()
        )
        val parsed = YokAtlasCatalog.parseProgramRecord(validJson)
        assertNotNull(parsed)
        assertEquals(1150, parsed!!.current?.lastRank)
        assertEquals(540.42, parsed.current?.baseScore!!, 0.001)
    }

    // =========================================================================
    // Area 8: SpacedRepetition & Question Bank (Boundary / Negative)
    // =========================================================================

    @Test
    fun area08_test1_wrongAttempt_resetsStreakAndStageToZeroAndSchedulesPlus1Day() {
        val now = 1_775_000_000_000L
        val q = QuestionRecord(1L, "Q", "Matematik", "Türev", "3D", "Yanlış", 1, now - 500_000L, reviewStage = 2)
        val afterWrong = SpacedRepetition.recordAttempt(q, correct = false, nowMillis = now)
        assertEquals(0, afterWrong.correctStreak)
        assertEquals(0, afterWrong.reviewStage)
        assertEquals(now + SpacedRepetition.DAY_MS, afterWrong.nextReviewAt)
        assertFalse(afterWrong.completed)
    }

    @Test
    fun area08_test2_reviewStage_capsAtMaxIntervalIndexWithoutOutOfBounds() {
        val now = 1_775_000_000_000L
        var q = QuestionRecord(1L, "Q", "Matematik", "Türev", "3D", "Yanlış", 0, now)
        for (step in 1..7) {
            q = SpacedRepetition.recordAttempt(q, correct = true, nowMillis = now + step * SpacedRepetition.DAY_MS)
        }
        assertEquals(7, q.correctStreak)
        assertEquals(4, q.reviewStage)
        assertEquals(
            now + 7 * SpacedRepetition.DAY_MS + 14 * SpacedRepetition.DAY_MS,
            q.nextReviewAt
        )
    }

    @Test
    fun area08_test3_newlyAddedQuestionWithZeroNextReviewAt_isDueAndScheduleInitialSets1Day() {
        val created = 1_775_000_000_000L
        val rawQ = QuestionRecord(1L, "Q", "Fizik", "Optik", "3D", "Yanlış", 0, created, nextReviewAt = 0L)
        assertTrue(SpacedRepetition.isDueToday(rawQ, created))
        val scheduled = SpacedRepetition.scheduleInitial(rawQ, created)
        assertEquals(created + SpacedRepetition.DAY_MS, scheduled.nextReviewAt)
    }

    @Test
    fun area08_test4_exactTimestampBoundary_nowEqualsNextReviewAtVsMinus1Millisecond() {
        val targetTime = 1_775_500_000_000L
        val q = QuestionRecord(1L, "Q", "Kimya", "Gazlar", "3D", "Yanlış", 1, targetTime - 86_400_000L, reviewStage = 1, nextReviewAt = targetTime)
        assertFalse(SpacedRepetition.isDueToday(q, targetTime - 1L))
        assertTrue(SpacedRepetition.isDueToday(q, targetTime))
    }

    @Test
    fun area08_test5_completedQuestions_alwaysExcludedFromIsDueTodayAndDueQueue() {
        val now = 1_775_000_000_000L
        val done = QuestionRecord(1L, "Q", "Biyoloji", "Hücre", "3D", "Yanlış", 2, now - 500_000L, reviewStage = 2, nextReviewAt = now - 100_000L)
        assertTrue(done.completed)
        assertFalse(SpacedRepetition.isDueToday(done, now))
        assertTrue(SpacedRepetition.dueQueue(listOf(done), now).isEmpty())
    }

    // =========================================================================
    // Area 9: BackupCodec (Boundary / Negative / Corrupt)
    // =========================================================================

    @Test
    fun area09_test1_backupCorruptMalformedFixture_throwsIllegalArgumentExceptionAtomically() {
        val corruptRaw = E2eFixtureLoader.loadText("backups/backup_corrupt_malformed.json")
        try {
            BackupCodec.decode(corruptRaw)
            fail("Expected IllegalArgumentException for corrupt malformed backup JSON")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().isNotBlank())
        }
    }

    @Test
    fun area09_test2_emptyStringAndNonObjectJsonArray_rejectedByBackupCodec() {
        for (bad in listOf("", "   ", "[]", "[1, 2, 3]", "\"string\"")) {
            try {
                BackupCodec.decode(bad)
                fail("Expected IllegalArgumentException for input: $bad")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().isNotBlank())
            }
        }
    }

    @Test
    fun area09_test3_unsupportedFutureOrNonPositiveSchemaVersion_rejectedByBackupCodec() {
        for (badVersion in listOf(0, -1, 2, 99)) {
            val json = """{"schemaVersion": $badVersion, "exams": []}"""
            try {
                BackupCodec.decode(json)
                fail("Expected IllegalArgumentException for schemaVersion=$badVersion")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().contains(badVersion.toString()))
            }
        }
    }

    @Test
    fun area09_test4_embeddedCorruptExamInsideBackup_skipsCorruptEntryAndPreservesValidExams() {
        val json = """
            {
              "schemaVersion": 1,
              "exams": [
                {"id": 1, "name": "Valid TYT", "correct": 90, "wrong": 10, "blank": 20, "createdAt": 1000},
                {"name": "Corrupt Missing ID and Counts"},
                {"id": 2, "name": "Valid YDT", "category": "Genel", "examType": "YDT", "correct": 70, "wrong": 5, "blank": 5, "createdAt": 2000}
              ]
            }
        """.trimIndent()
        val snapshot = BackupCodec.decode(json)
        assertEquals(2, snapshot.exams.size)
        assertEquals(listOf(2L, 1L), snapshot.exams.map { it.id })
    }

    @Test
    fun area09_test5_long2KbNoteAndEscapedCharacters_surviveBackupRoundTrip() {
        val specialNote = "Özel Not (\"tırnak\", \\ters eğik çizgi\\, \n yeni satır, \t sekme): " +
            "İıŞşĞğÜüÖöÇç ".repeat(160)
        val q = QuestionRecord(
            id = 9001L,
            title = "Uzun Notlu Soru",
            subject = "Matematik",
            topic = "Türev",
            source = "3D",
            outcome = "Yanlış",
            correctStreak = 1,
            createdAt = 1_775_000_000_000L,
            note = specialNote
        )
        val snapshot = BackupSnapshot(questions = listOf(q))
        val restored = BackupCodec.decode(BackupCodec.encode(snapshot))
        assertEquals(specialNote, restored.questions.single().note)
        assertTrue(restored.questions.single().note.length > 2000)
    }

    // =========================================================================
    // Area 10: Chronometer, Time & ExamEntryLogic (Boundary / Negative)
    // =========================================================================

    @Test
    fun area10_test1_zeroTotalDuration_producesZeroElapsedAndZeroAverageSeconds() {
        val state = ExamChronometerLogic.initialState("Genel", "TYT")
        val result = ExamChronometerLogic.finish(state, 1_000_000L)
        assertEquals(0, result.totalSeconds)
        assertTrue(result.lessonDurationsSec.isEmpty())
    }

    @Test
    fun area10_test2_overtimeExamExceeding165Minutes_persistedWithoutClampingLoss() {
        var state = ExamChronometerLogic.initialState("Genel", "TYT")
        state = ExamChronometerLogic.startOrResume(state, 0L)
        // 190 minutes = 11_400 seconds (25 minutes overtime)
        val endMillis = 11_400_000L
        assertTrue(ExamChronometerLogic.isOvertime(state, endMillis))
        assertEquals(-1500, ExamChronometerLogic.remainingSeconds(state, endMillis))
        val result = ExamChronometerLogic.finish(state, endMillis)
        assertEquals(11_400, result.totalSeconds)
    }

    @Test
    fun area10_test3_partialLessonDurationsWithZeroSecondLessons_omitsZeroEntriesCleanly() {
        var state = ExamChronometerLogic.initialState("Genel", "AYT", "SAY")
        state = ExamChronometerLogic.startOrResume(state, 1_000L)
        // Switch immediately at same timestamp (0s spent in ayt_mat)
        state = ExamChronometerLogic.switchLesson(state, "ayt_fiz", 1_000L)
        val result = ExamChronometerLogic.finish(state, 1_201_000L) // 1200s in ayt_fiz
        assertEquals(1200, result.totalSeconds)
        assertFalse("ayt_mat" in result.lessonDurationsSec)
        assertEquals(1200, result.lessonDurationsSec["ayt_fiz"])
    }

    @Test
    fun area10_test4_singleLessonBranchTimedExamAndBranchScoreClamping_preserveInvariants() {
        var state = ExamChronometerLogic.initialState("Branş", "TYT", branchSubject = "Fizik", customMinutes = 25)
        state = ExamChronometerLogic.startOrResume(state, 0L)
        val result = ExamChronometerLogic.finish(state, 1_320_000L) // 22 min = 1320s
        assertEquals("Branş", result.category)
        assertEquals("Fizik", result.branchSubject)
        assertEquals(1320, result.totalSeconds)
        assertEquals(mapOf("branch" to 1320), result.lessonDurationsSec)

        // F09 clampBranchScores when branchCount shrinks from 40 to 14
        val (clampedC, clampedW) = ExamEntryLogic.clampBranchScores(newCount = 14, currentCorrect = 28, currentWrong = 8)
        assertEquals(14, clampedC)
        assertEquals(0, clampedW)
        val (clampedC2, clampedW2) = ExamEntryLogic.clampBranchScores(newCount = 20, currentCorrect = 15, currentWrong = 9)
        assertEquals(15, clampedC2)
        assertEquals(5, clampedW2)
    }

    @Test
    fun area10_test5_statusGuidanceMessage_neverReturnsMisleadingAiDisabledMessage() {
        val msgNoDoc = ExamEntryLogic.statusGuidanceMessage(
            saveEnabled = false,
            correct = 0,
            wrong = 0,
            blanks = 120,
            selectedMethod = "Fotoğraf ile Ekle",
            hasDocument = false,
            readingReport = false,
            reportError = null,
            hasReportResult = false,
            examNameBlank = true,
            publisherNameBlank = true,
            scoresValid = false,
            unverifiedLessonCount = 0,
            reviewedReport = false,
            issueError = null
        )
        assertFalse(msgNoDoc.contains("AI belge okuma henüz etkin değil"))
        assertEquals("Fotoğraf/PDF seçin veya kamerayla çekin", msgNoDoc)

        val msgUnreviewed = ExamEntryLogic.statusGuidanceMessage(
            saveEnabled = false,
            correct = 95,
            wrong = 15,
            blanks = 10,
            selectedMethod = "Fotoğraf ile Ekle",
            hasDocument = true,
            readingReport = false,
            reportError = null,
            hasReportResult = true,
            examNameBlank = false,
            publisherNameBlank = false,
            scoresValid = true,
            unverifiedLessonCount = 0,
            reviewedReport = false,
            issueError = null
        )
        assertEquals("Kontrol kutusunu onaylayın", msgUnreviewed)
    }
}
