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
import com.denemelab.preview.ExamStructure
import com.denemelab.preview.ExamTopicIssue
import com.denemelab.preview.FocusCompletion
import com.denemelab.preview.FocusJournal
import com.denemelab.preview.QuestionJsonCodec
import com.denemelab.preview.QuestionRecord
import com.denemelab.preview.ReportTableParser
import com.denemelab.preview.SpacedRepetition
import com.denemelab.preview.StudentProfile
import com.denemelab.preview.SubjectScore
import com.denemelab.preview.TargetRecord
import com.denemelab.preview.TopicAnalyticsV3
import com.denemelab.preview.TopicBreakdown
import com.denemelab.preview.YksScoreEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tier 3 E2E Test Suite: Pairwise combinatorial pipelines chaining 2–4 subsystems together
 * (20 tests across 8 multi-module pipelines).
 */
class Tier3CrossFeatureE2ETest {

    // =========================================================================
    // Pipeline 1: OCR -> ExamRecord -> ExamJsonCodec -> AnalysisEngine -> TopicAnalyticsV3
    // =========================================================================

    @Test
    fun pipeline01_test1_ocr3dTytToExamJsonCodecToAnalysisEngine_preserves10SubtestsAndSubSubjects() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_3d_tyt_10subtest_2col.json")
        val ocr = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        val templates = ExamStructure.subjectsForEntry(ocr.detectedExamType, ocr.detectedTrack)
        val parts = templates.map { t ->
            val (c, w) = ocr.counts[t.key] ?: (0 to 0)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }
        val exam = ExamRecord(
            id = 5001L,
            name = ocr.title,
            category = "Genel",
            examType = ocr.detectedExamType,
            subject = "",
            correct = parts.sumOf { it.correct },
            wrong = parts.sumOf { it.wrong },
            blank = parts.sumOf { it.blank },
            createdAt = 1_775_000_000_000L,
            parts = parts,
            publisher = ocr.detectedPublisher,
            source = "Belge OCR",
            topicIssues = ocr.topics,
            topicOutcomes = ocr.outcomes
        )

        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam)))
        val snap = AnalysisEngine.analyze(decoded, AnalysisScope("Genel", "TYT"))
        assertEquals(93.5, snap.last!!.net, 0.0001)
        assertEquals(4, snap.subjectInsights.size)
        val matGroup = snap.subjectInsights.first { it.name == "Matematik" }
        assertEquals(2, matGroup.subSubjects.size)
        assertEquals(23.0, matGroup.subSubjects.first { it.name == "Matematik" }.net, 0.0001)
        assertEquals(6.5, matGroup.subSubjects.first { it.name == "Geometri" }.net, 0.0001)
    }

    @Test
    fun pipeline01_test2_ocrOzdebir4GroupExpandedToDetailed_passesExamJsonCodecAndAnalysisEngine() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_ozdebir_tyt_4group_1col.json")
        val ocr = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)
        val expanded = ReportTableParser.expandTytFourGroupToDetailed(ocr.counts)
        val parts = ExamStructure.tytDetailed.map { t ->
            val (c, w) = expanded.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }
        val exam = ExamRecord(
            id = 5002L,
            name = ocr.title,
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = parts.sumOf { it.correct },
            wrong = parts.sumOf { it.wrong },
            blank = parts.sumOf { it.blank },
            createdAt = 1_775_100_000_000L,
            parts = parts,
            publisher = ocr.detectedPublisher,
            source = "Belge OCR"
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam)))
        val snap = AnalysisEngine.analyze(decoded, AnalysisScope("Genel", "TYT"))
        assertEquals(91.25, snap.last!!.net, 0.0001)
        assertEquals(16, snap.subjectInsights.first { it.name == "Sosyal Bilimler" }.correct)
    }

    @Test
    fun pipeline01_test3_ocrBilgiSarmalAytSayToTopicAnalyticsV3_tracksTopicIssuesAndScenarioGain() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_bilgisarmal_ayt_say_2col.json")
        val ocr = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)
        val parts = ExamStructure.subjects("AYT", "SAY").map { t ->
            val (c, w) = ocr.counts.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }
        val exam = ExamRecord(
            id = 5003L,
            name = ocr.title,
            category = "Genel",
            examType = "AYT",
            subject = "",
            correct = parts.sumOf { it.correct },
            wrong = parts.sumOf { it.wrong },
            blank = parts.sumOf { it.blank },
            createdAt = 1_775_200_000_000L,
            track = "SAY",
            parts = parts,
            publisher = ocr.detectedPublisher,
            topicIssues = ocr.topics,
            topicOutcomes = ocr.outcomes
        )
        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam)))
        val topicAnalysis = TopicAnalyticsV3.analyze(decoded, AnalysisScope("Genel", "AYT", "SAY"))
        assertEquals(1, topicAnalysis.taggedExamCount)
        assertEquals(4, topicAnalysis.risks.size)
        assertTrue(topicAnalysis.theoreticalTaggedGain > 0.0)
    }

    // =========================================================================
    // Pipeline 2: OCR -> Single-Lesson Edit -> TopicOutcomes Preservation -> Codec
    // =========================================================================

    @Test
    fun pipeline02_test1_ocr3dTytSingleLessonEditOnTurkce_preservesMatGeoAndFizikOutcomes() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_3d_tyt_10subtest_2col.json")
        val ocr = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)
        assertEquals(6, ocr.outcomes.size)

        // Mutate tyt_turkce from 34D/4Y to 36D/2Y (so Paragrafta Anlam 18D/3Y + Yazım 3D/1Y = 4Y > 2Y becomes invalid for tyt_turkce)
        val editedCounts = ocr.counts.toMutableMap()
        editedCounts["tyt_turkce"] = 36 to 2

        val editedParts = ExamStructure.tytDetailed.map { t ->
            val (c, w) = editedCounts.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }

        val preserved = ExamEntryLogic.filterValidTopicOutcomesPerLesson(ocr.outcomes, editedParts)
        assertEquals(4, preserved.size)
        assertTrue(preserved.none { it.lessonKey == "tyt_turkce" })
        assertEquals(setOf("tyt_mat", "tyt_geo", "tyt_fizik"), preserved.map { it.lessonKey }.toSet())
        assertTrue(TopicAnalyticsV3.validOutcomes(preserved, editedParts))
    }

    @Test
    fun pipeline02_test2_ocrSingleLessonEditAndTrackSwitch_prunesStaleIssuesAndOutcomesCleanly() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_3d_tyt_10subtest_2col.json")
        val ocr = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)

        // Switching from TYT to AYT SAY must prune all TYT lessonKeys
        val prunedIssues = ExamEntryLogic.pruneStaleIssues(ocr.topics, "Genel", "AYT", "SAY")
        val prunedOutcomes = ExamEntryLogic.pruneStaleOutcomes(ocr.outcomes, "Genel", "AYT", "SAY")
        assertTrue(prunedIssues.isEmpty())
        assertTrue(prunedOutcomes.isEmpty())
    }

    // =========================================================================
    // Pipeline 3: Exam -> AnalysisEngine -> YksScoreEngine -> YokAtlas GoalDistance
    // =========================================================================

    @Test
    fun pipeline03_test1_sayExamsToYksScoreEngineAndItuBilgisayarGoalDistance() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_01_say_student.json")
        val programs = E2eFixtureLoader.loadYokAtlasPrograms()
        val itu = programs.getValue("itu_bilgisayar")

        val tytSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))
        val aytSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "AYT", "SAY"))

        val estimates = YksScoreEngine.estimate(
            scoreType = "SAY",
            tytExam = tytSnap.last,
            aytOrYdtExam = aytSnap.last,
            diplomaGrade = scenario.target.schoolGrade.toDouble(),
            brokenObp = scenario.target.brokenObp
        )
        val est2025 = estimates.first { it.year == 2025 }
        val dist = YksScoreEngine.goalDistance(est2025, itu.program, itu.atlasNet, null, tytSnap.last, aytSnap.last)

        assertEquals(56.4, est2025.obpContribution, 0.0001)
        assertEquals(540.42, dist.targetScore!!, 0.01)
        assertEquals(105.25 - 110.5, dist.tytNetDelta!!, 0.001)
        assertEquals(70.75 - 75.75, dist.aytNetDelta!!, 0.001)
    }

    @Test
    fun pipeline03_test2_sozExamsToYksScoreEngineAndBogaziciTarihGoalDistance() {
        val sozScenario = E2eFixtureLoader.loadScenario("scenarios/scenario_03_soz_progression_topic_loss.json")
        val programs = E2eFixtureLoader.loadYokAtlasPrograms()
        val bounTarih = programs.getValue("bogazici_tarih")

        val aytSnap = AnalysisEngine.analyze(sozScenario.exams, AnalysisScope("Genel", "AYT", "SÖZ"))
        val tytExam = ExamRecord(99L, "TYT", "Genel", "TYT", "", 95, 12, 13, 1_774_400_000_000L) // 92.0 net
        val est2025 = YksScoreEngine.estimate("SÖZ", tytExam, aytSnap.last, 92.0, brokenObp = false).first { it.year == 2025 }
        val dist = YksScoreEngine.goalDistance(est2025, bounTarih.program, bounTarih.atlasNet, null, tytExam, aytSnap.last)

        assertEquals(489.30, dist.targetScore!!, 0.01)
        assertEquals(420, dist.targetRank)
        assertEquals(92.0 - 91.0, dist.tytNetDelta!!, 0.001)
    }

    @Test
    fun pipeline03_test3_dilYdtExamsToYksScoreEngineAndBogaziciIngilizceGoalDistance() {
        val dilScenario = E2eFixtureLoader.loadScenario("scenarios/scenario_04_dil_ydt_chronometer.json")
        val programs = E2eFixtureLoader.loadYokAtlasPrograms()
        val bounDil = programs.getValue("bogazici_ingilizce_ogretmenligi")

        val tytSnap = AnalysisEngine.analyze(dilScenario.exams, AnalysisScope("Genel", "TYT"))
        val ydtSnap = AnalysisEngine.analyze(dilScenario.exams, AnalysisScope("Genel", "YDT"))
        val est2025 = YksScoreEngine.estimate("DİL", tytSnap.last, ydtSnap.last, 93.0, brokenObp = false).first { it.year == 2025 }
        val dist = YksScoreEngine.goalDistance(est2025, bounDil.program, bounDil.atlasNet, null, tytSnap.last, ydtSnap.last)

        assertEquals("DİL", est2025.scoreType)
        assertEquals(503.65, dist.targetScore!!, 0.01)
        assertEquals(1350, dist.targetRank)
        assertEquals(74.25 - 76.25, dist.aytNetDelta!!, 0.001)
    }

    // =========================================================================
    // Pipeline 4: Chronometer -> ExamRecord -> BackupCodec -> AnalysisEngine
    // =========================================================================

    @Test
    fun pipeline04_test1_chronometerYdtToExamRecordToBackupCodecToAnalysisEngine_preservesPace() {
        var chrono = ExamChronometerLogic.initialState("Genel", "YDT")
        chrono = ExamChronometerLogic.startOrResume(chrono, 1_000_000L)
        chrono = ExamChronometerLogic.pause(chrono, 4_000_000L) // 3000s
        chrono = ExamChronometerLogic.startOrResume(chrono, 5_000_000L)
        val result = ExamChronometerLogic.finish(chrono, 8_200_000L) // +3200s = 6200s

        val exam = ExamRecord(
            id = 6001L,
            name = "Chrono YDT",
            category = result.category,
            examType = result.examType,
            subject = "",
            correct = 74,
            wrong = 4,
            blank = 2,
            createdAt = 1_775_000_000_000L,
            parts = listOf(SubjectScore("ydt_dil", "Yabancı Dil (YDT)", 80, 74, 4)),
            durationSeconds = result.totalSeconds,
            lessonDurationsSec = result.lessonDurationsSec
        )
        val restored = BackupCodec.decode(BackupCodec.encode(BackupSnapshot(exams = listOf(exam))))
        val snap = AnalysisEngine.analyze(restored.exams, AnalysisScope("Genel", "YDT"))
        assertEquals(6200, snap.averageSeconds)
        assertEquals(6200, snap.subjectInsights.single().averageSeconds)
    }

    @Test
    fun pipeline04_test2_chronometerTytMultiLessonLapsToBackupToSubjectInsights_preservesGroupAndSubTimings() {
        var chrono = ExamChronometerLogic.initialState("Genel", "TYT")
        chrono = ExamChronometerLogic.startOrResume(chrono, 0L)
        chrono = ExamChronometerLogic.switchLesson(chrono, "tyt_mat", 2_400_000L) // 2400s turkce
        chrono = ExamChronometerLogic.switchLesson(chrono, "tyt_geo", 5_400_000L) // 3000s mat
        val result = ExamChronometerLogic.finish(chrono, 6_300_000L) // 900s geo

        val parts = ExamStructure.tytDetailed.map { SubjectScore(it.key, it.title, it.questions, it.questions - 1, 1) }
        val exam = ExamRecord(
            id = 6002L,
            name = "Chrono TYT",
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = parts.sumOf { it.correct },
            wrong = parts.sumOf { it.wrong },
            blank = parts.sumOf { it.blank },
            createdAt = 1_775_000_000_000L,
            parts = parts,
            durationSeconds = result.totalSeconds,
            lessonDurationsSec = result.lessonDurationsSec
        )
        val restored = BackupCodec.decode(BackupCodec.encode(BackupSnapshot(exams = listOf(exam))))
        val snap = AnalysisEngine.analyze(restored.exams, AnalysisScope("Genel", "TYT"))
        assertEquals(6300, snap.averageSeconds)
        val matGroup = snap.subjectInsights.first { it.name == "Matematik" }
        assertEquals(3900, matGroup.averageSeconds) // 3000 + 900
        assertEquals(3000, matGroup.subSubjects.first { it.name == "Matematik" }.averageSeconds)
        assertEquals(900, matGroup.subSubjects.first { it.name == "Geometri" }.averageSeconds)
    }

    // =========================================================================
    // Pipeline 5: QuestionBank -> SpacedRepetition -> QuestionJsonCodec -> BackupCodec
    // =========================================================================

    @Test
    fun pipeline05_test1_full1_3_7_14DaySpacedRepetitionLifecycle_survivesQuestionAndBackupCodecs() {
        val t0 = 1_775_000_000_000L
        val initial = SpacedRepetition.scheduleInitial(
            QuestionRecord(
                id = 7001L,
                title = "Logaritma Özellikleri",
                subject = "Matematik",
                topic = "Logaritma",
                source = "3D AYT",
                outcome = "Yanlış",
                correctStreak = 0,
                createdAt = t0,
                questionImageFile = "question-images/log_q.jpg",
                solutionImageFile = "question-images/log_s.jpg",
                note = "Taban değiştirme kuralı"
            ),
            nowMillis = t0
        )
        assertEquals(t0 + 1 * SpacedRepetition.DAY_MS, initial.nextReviewAt)

        // Day +1: 1st correct -> streak=1, stage=1 (+1d)
        val t1 = t0 + 1 * SpacedRepetition.DAY_MS
        assertTrue(SpacedRepetition.isDueToday(initial, t1))
        val after1 = SpacedRepetition.recordAttempt(initial, correct = true, nowMillis = t1)
        assertEquals(1, after1.correctStreak)
        assertEquals(1, after1.reviewStage)
        assertEquals(t1 + 1 * SpacedRepetition.DAY_MS, after1.nextReviewAt)
        assertFalse(after1.completed)

        // Day +2: Wrong attempt -> resets to streak=0, stage=0 (+1d)
        val t2 = t1 + 1 * SpacedRepetition.DAY_MS
        val afterWrong = SpacedRepetition.recordAttempt(after1, correct = false, nowMillis = t2)
        assertEquals(0, afterWrong.correctStreak)
        assertEquals(0, afterWrong.reviewStage)
        assertEquals(t2 + 1 * SpacedRepetition.DAY_MS, afterWrong.nextReviewAt)

        // Re-attempt sequence to stage 4 (1d -> 3d -> 7d -> 14d)
        val t3 = t2 + 1 * SpacedRepetition.DAY_MS
        val s1 = SpacedRepetition.recordAttempt(afterWrong, correct = true, nowMillis = t3) // stage=1, +1d
        val t4 = t3 + 1 * SpacedRepetition.DAY_MS
        val s2 = SpacedRepetition.recordAttempt(s1, correct = true, nowMillis = t4) // stage=2, +3d, completed=true
        assertEquals(t4 + 3 * SpacedRepetition.DAY_MS, s2.nextReviewAt)
        assertTrue(s2.completed)

        val t7 = t4 + 3 * SpacedRepetition.DAY_MS
        val s3 = SpacedRepetition.recordAttempt(s2, correct = true, nowMillis = t7) // stage=3, +7d
        assertEquals(t7 + 7 * SpacedRepetition.DAY_MS, s3.nextReviewAt)

        val t14 = t7 + 7 * SpacedRepetition.DAY_MS
        val s4 = SpacedRepetition.recordAttempt(s3, correct = true, nowMillis = t14) // stage=4, +14d
        assertEquals(4, s4.reviewStage)
        assertEquals(t14 + 14 * SpacedRepetition.DAY_MS, s4.nextReviewAt)

        val restored = BackupCodec.decode(BackupCodec.encode(BackupSnapshot(questions = listOf(s4)))).questions.single()
        assertEquals(s4, restored)
    }

    @Test
    fun pipeline05_test2_dueQueueOrdering_matchesBeforeAndAfterBackupRestore() {
        val raw = E2eFixtureLoader.loadText("backups/backup_v1_full.json")
        val snapshot = BackupCodec.decode(raw)
        val evalTime = 1_775_000_000_000L

        val queueBefore = SpacedRepetition.dueQueue(snapshot.questions, evalTime)
        val restored = BackupCodec.decode(BackupCodec.encode(snapshot))
        val queueAfter = SpacedRepetition.dueQueue(restored.questions, evalTime)

        assertEquals(queueBefore.map { it.id }, queueAfter.map { it.id })
        // Only 2001 (streak=0) and 2002 (streak=1) are incomplete; 2003 (streak=2) and 2004 (streak=3) are completed
        assertEquals(listOf(2001L, 2002L), queueAfter.map { it.id })
    }

    // =========================================================================
    // Pipeline 6: FocusJournal -> Same-Day Exam -> AnalysisEngine -> BackupCodec
    // =========================================================================

    @Test
    fun pipeline06_test1_focusCompletionAndSameDayExam_surviveBackupAndMatchNextExamAfter() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_08_focus_journal_same_day.json")
        val snapshot = BackupSnapshot(
            exams = scenario.exams,
            focusCompletions = scenario.focusCompletions
        )
        val restored = BackupCodec.decode(BackupCodec.encode(snapshot))
        val analysis = AnalysisEngine.analyze(restored.exams, AnalysisScope("Genel", "TYT"))
        val matched = FocusJournal.nextExamAfter(restored.focusCompletions.single(), analysis)
        assertNotNull(matched)
        assertEquals(102L, matched!!.id)
    }

    @Test
    fun pipeline06_test2_focusIdGeneratedFromAnalysisSnapshotPriority_matchesAfterNextExam() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_01_say_student.json")
        val scope = AnalysisScope("Genel", "TYT")
        val earlySnap = AnalysisEngine.analyze(scenario.exams.filter { it.id <= 102L }, scope)
        val topPriority = earlySnap.priorities.first()
        val generatedId = FocusJournal.focusId(scope, topPriority)

        assertEquals(scenario.focusCompletions.single().id, generatedId)
        val fullSnap = AnalysisEngine.analyze(scenario.exams, scope)
        val nextExam = FocusJournal.nextExamAfter(scenario.focusCompletions.single(), fullSnap)
        assertNotNull(nextExam)
        assertEquals(103L, nextExam!!.id)
    }

    // =========================================================================
    // Pipeline 7: Branş Exam -> TopicBreakdown -> AnalysisEngine -> AnalysisIntelligence
    // =========================================================================

    @Test
    fun pipeline07_test1_branchExamsWithBranchLessonKeyIssues_validateAndRankInTopicAnalytics() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_05_branch_only_normalized_stability.json")
        val geoScope = AnalysisScope("Branş", "TYT", "Geometri")
        val geoSnap = AnalysisEngine.analyze(scenario.exams, geoScope)
        val geoTopics = TopicAnalyticsV3.analyze(scenario.exams, geoScope)

        assertEquals(4, geoSnap.history.size)
        assertEquals(10, geoSnap.questionLimit)
        assertEquals(4, geoTopics.taggedExamCount)
        assertEquals("Üçgende benzerlik", geoTopics.risks.first().topic)
        assertEquals(2, geoTopics.risks.first().seenInExams)
    }

    @Test
    fun pipeline07_test2_branchOnlyStudent_discovers3DistinctBranchScopesAndNormalizedStabilities() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_05_branch_only_normalized_stability.json")
        val branchScopes = AnalysisEngine.scopes(scenario.exams, "Branş")
        assertEquals(3, branchScopes.size)

        val geoStab = AnalysisIntelligence.stability(
            AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Geometri")).history,
            questionLimit = 10
        )
        val fenStab = AnalysisIntelligence.stability(
            AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Fen Bilimleri")).history,
            questionLimit = 20
        )
        val matStab = AnalysisIntelligence.stability(
            AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Matematik")).history,
            questionLimit = 40
        )

        assertTrue(geoStab.normalizedSpread!! > fenStab.normalizedSpread!!)
        assertTrue(fenStab.normalizedSpread!! > matStab.normalizedSpread!!)
    }

    // =========================================================================
    // Pipeline 8: Broken OBP + Multi-Track YKS + Backup Restoration
    // =========================================================================

    @Test
    fun pipeline08_test1_brokenObpTargetPersistsThroughBackupCodecIntoYksScoreEngine() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_02_ea_broken_obp.json")
        val backup = BackupSnapshot(
            exams = scenario.exams,
            target = scenario.target,
            profile = StudentProfile("Mert", "Demir", "Mezun")
        )
        val restored = BackupCodec.decode(BackupCodec.encode(backup))
        assertTrue(restored.target.brokenObp)

        val tyt = restored.exams.filter { it.examType == "TYT" }.maxByOrNull { it.examDate }
        val ayt = restored.exams.filter { it.examType == "AYT" }.maxByOrNull { it.examDate }
        val est2025 = YksScoreEngine.estimate(
            restored.target.scoreType,
            tyt,
            ayt,
            restored.target.schoolGrade.toDouble(),
            brokenObp = restored.target.brokenObp
        ).first { it.year == 2025 }

        assertEquals(26.4, est2025.obpContribution, 0.0001)
    }

    @Test
    fun pipeline08_test2_ankaraHukukGoalDistance_reflectsBrokenObpPenaltyInScoreDeltaAndRankGap() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_02_ea_broken_obp.json")
        val hukuk = E2eFixtureLoader.loadYokAtlasPrograms().getValue("ankara_hukuk")
        val tyt = scenario.exams.filter { it.examType == "TYT" }.maxByOrNull { it.examDate }
        val ayt = scenario.exams.filter { it.examType == "AYT" }.maxByOrNull { it.examDate }

        val normalEst = YksScoreEngine.estimate("EA", tyt, ayt, 88.0, brokenObp = false).first { it.year == 2025 }
        val brokenEst = YksScoreEngine.estimate("EA", tyt, ayt, 88.0, brokenObp = true).first { it.year == 2025 }

        val normalDist = YksScoreEngine.goalDistance(normalEst, hukuk.program, hukuk.atlasNet, null, tyt, ayt)
        val brokenDist = YksScoreEngine.goalDistance(brokenEst, hukuk.program, hukuk.atlasNet, null, tyt, ayt)

        assertEquals(26.4, normalDist.scoreDelta!! - brokenDist.scoreDelta!!, 0.0001)
    }

    @Test
    fun pipeline08_test3_RotatedOcrToExamRecordToBackupToAnalytics_endToEnd() {
        val fixture = E2eFixtureLoader.loadOcrFixture("ocr/ocr_rotated_90deg_upright_coords.json")
        val width = ExamReportScanner.uprightWidth(fixture.bufferWidth, fixture.bufferHeight, fixture.rotationDegrees)
        val ocr = ReportTableParser.parse(fixture.rawText, fixture.words, width)

        val parts = ExamStructure.tytDetailed.map { t ->
            val (c, w) = ocr.counts.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }
        val exam = ExamRecord(
            id = 8801L,
            name = ocr.title,
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = parts.sumOf { it.correct },
            wrong = parts.sumOf { it.wrong },
            blank = parts.sumOf { it.blank },
            createdAt = 1_775_500_000_000L,
            parts = parts,
            publisher = ocr.detectedPublisher,
            topicIssues = ocr.topics,
            topicOutcomes = ocr.outcomes
        )
        val restored = BackupCodec.decode(BackupCodec.encode(BackupSnapshot(exams = listOf(exam))))
        assertEquals(84.75, restored.exams.single().net, 0.0001)
        assertEquals(3, restored.exams.single().topicOutcomes.size)
    }

    @Test
    fun pipeline08_test4_editingExistingExamRecord_replacesInPlaceWithoutDuplicatingId() {
        val raw = E2eFixtureLoader.loadText("backups/backup_v1_full.json")
        val snapshot = BackupCodec.decode(raw)
        val original = snapshot.exams.first { it.id == 1001L }
        val edited = original.copy(
            name = "3D TYT TG-1 (Düzenlendi)",
            difficulty = "Zor",
            mood = "Odaklı",
            durationSeconds = 9450
        )
        val updatedList = snapshot.exams.map { if (it.id == edited.id) edited else it }
        val reDecoded = ExamJsonCodec.decode(ExamJsonCodec.encode(updatedList))

        assertEquals(snapshot.exams.size, reDecoded.size)
        val reloaded = reDecoded.first { it.id == 1001L }
        assertEquals("3D TYT TG-1 (Düzenlendi)", reloaded.name)
        assertEquals("Zor", reloaded.difficulty)
        assertEquals("Odaklı", reloaded.mood)
        assertEquals(9450, reloaded.durationSeconds)
    }
}
