package com.denemelab.preview.e2e

import com.denemelab.preview.AnalysisEngine
import com.denemelab.preview.AnalysisIntelligence
import com.denemelab.preview.AnalysisScope
import com.denemelab.preview.BackupCodec
import com.denemelab.preview.ExamEntryLogic
import com.denemelab.preview.ExamJsonCodec
import com.denemelab.preview.ExamStructure
import com.denemelab.preview.FocusJournal
import com.denemelab.preview.ReportTableParser
import com.denemelab.preview.SpacedRepetition
import com.denemelab.preview.SubjectScore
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
 * Tier 4 E2E Test Suite: 8 complete real-world Turkish YKS student journeys backed by
 * `app/src/test/resources/e2e/scenarios/scenario_01..08.json`.
 */
class Tier4StudentScenariosE2ETest {

    @Test
    fun scenario01_sayStudentElif_5TytAnd4AytSayProgression_obp94_ituAndCerrahpasaGoals() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_01_say_student.json")
        val programs = E2eFixtureLoader.loadYokAtlasPrograms()
        val itu = programs.getValue("itu_bilgisayar")
        val cerrahpasa = programs.getValue(scenario.root.getString("secondaryProgramKey"))

        val tytSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))
        val aytSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "AYT", "SAY"))

        assertEquals(scenario.expected.getInt("tytCount"), tytSnap.history.size)
        assertEquals(scenario.expected.getInt("aytCount"), aytSnap.history.size)
        assertEquals(scenario.expected.getDouble("latestTytNet"), tytSnap.last!!.net, 0.0001)
        assertEquals(scenario.expected.getDouble("latestAytNet"), aytSnap.last!!.net, 0.0001)

        // 5-exam TYT trend (3 vs 2) and 4-exam AYT 2+2 trend (F15 A9 fix)
        assertNotNull(tytSnap.trendDelta)
        assertTrue(tytSnap.trendDelta!! > 0.0)
        assertNotNull(aytSnap.trendDelta)
        assertTrue(aytSnap.trendDelta!! > 0.0)

        // TYT 10-subtest drill-down (F15 A10 fix)
        assertEquals(listOf("Türkçe", "Sosyal Bilimler", "Matematik", "Fen Bilimleri"), tytSnap.subjectInsights.map { it.name })
        assertEquals(4, tytSnap.subjectInsights.first { it.name == "Sosyal Bilimler" }.subSubjects.size)
        assertEquals(2, tytSnap.subjectInsights.first { it.name == "Matematik" }.subSubjects.size)
        assertEquals(3, tytSnap.subjectInsights.first { it.name == "Fen Bilimleri" }.subSubjects.size)

        // AYT ÖSYM order (Matematik, Fizik, Kimya, Biyoloji)
        val expectedOrder = (0 until scenario.expected.getJSONArray("aytSubjectOrder").length()).map {
            scenario.expected.getJSONArray("aytSubjectOrder").getString(it)
        }
        assertEquals(expectedOrder, aytSnap.subjectInsights.map { it.name })

        // OBP & YKS Score / GoalDistance
        val diploma = scenario.target.schoolGrade.toDouble()
        assertEquals(scenario.expected.getDouble("obp"), YksScoreEngine.obpFromDiploma(diploma), 0.0001)
        val est2025 = YksScoreEngine.estimate("SAY", tytSnap.last, aytSnap.last, diploma, scenario.target.brokenObp)
            .first { it.year == 2025 }
        assertEquals(scenario.expected.getDouble("obpContribution"), est2025.obpContribution, 0.0001)

        val ituDist = YksScoreEngine.goalDistance(est2025, itu.program, itu.atlasNet, null, tytSnap.last, aytSnap.last)
        val tipDist = YksScoreEngine.goalDistance(est2025, cerrahpasa.program, cerrahpasa.atlasNet, null, tytSnap.last, aytSnap.last)
        assertEquals(1150, ituDist.targetRank)
        assertEquals(1820, tipDist.targetRank)
        assertTrue(tipDist.scoreDelta!! > ituDist.scoreDelta!!)

        // FocusJournal verification
        val nextAfterStudy = FocusJournal.nextExamAfter(scenario.focusCompletions.single(), tytSnap)
        assertNotNull(nextAfterStudy)
        assertEquals(103L, nextAfterStudy!!.id)
        assertTrue(nextAfterStudy.net > scenario.focusCompletions.single().baselineExamNet)
    }

    @Test
    fun scenario02_eaStudentMert_brokenObpPenalty_4Exam2Plus2Window_ankaraHukukTarget() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_02_ea_broken_obp.json")
        val hukuk = E2eFixtureLoader.loadYokAtlasPrograms().getValue("ankara_hukuk")

        val tytSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))
        val eaSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "AYT", "EA"))

        assertEquals(4, tytSnap.history.size)
        assertEquals(4, eaSnap.history.size)
        assertNotNull(tytSnap.trendDelta)
        assertNotNull(eaSnap.trendDelta)
        assertTrue(tytSnap.trendDelta!! > 0.0)
        assertTrue(eaSnap.trendDelta!! > 0.0)

        // EA ÖSYM order (Matematik, Türk Dili ve Edebiyatı, Tarih-1, Coğrafya-1)
        val expectedOrder = (0 until scenario.expected.getJSONArray("aytSubjectOrder").length()).map {
            scenario.expected.getJSONArray("aytSubjectOrder").getString(it)
        }
        assertEquals(expectedOrder, eaSnap.subjectInsights.map { it.name })

        // Normal vs Broken OBP comparison
        val diploma = scenario.target.schoolGrade.toDouble()
        assertEquals(scenario.expected.getDouble("obp"), YksScoreEngine.obpFromDiploma(diploma), 0.0001)
        val normalEst = YksScoreEngine.estimate("EA", tytSnap.last, eaSnap.last, diploma, brokenObp = false).first { it.year == 2025 }
        val brokenEst = YksScoreEngine.estimate("EA", tytSnap.last, eaSnap.last, diploma, brokenObp = true).first { it.year == 2025 }

        assertEquals(scenario.expected.getDouble("normalObpContribution"), normalEst.obpContribution, 0.0001)
        assertEquals(scenario.expected.getDouble("brokenObpContribution"), brokenEst.obpContribution, 0.0001)
        assertEquals(26.4, normalEst.placementScore - brokenEst.placementScore, 0.0001)

        val dist = YksScoreEngine.goalDistance(brokenEst, hukuk.program, hukuk.atlasNet, null, tytSnap.last, eaSnap.last)
        assertEquals(3450, dist.targetRank)
        assertTrue(brokenEst.minRank > 3450)
        assertTrue(dist.rankStatus.contains("sıralama kaldı"))
    }

    @Test
    fun scenario03_sozStudentZeynep_topicLossDividedByTaggedExamCount_andStrongTopicCriteria() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_03_soz_progression_topic_loss.json")
        val scope = AnalysisScope("Genel", "AYT", "SÖZ")
        val snap = AnalysisEngine.analyze(scenario.exams, scope)
        val topicAnalysis = TopicAnalyticsV3.analyze(scenario.exams, scope)

        assertEquals(7, snap.subjectInsights.size)
        assertEquals(
            listOf("Türk Dili ve Edebiyatı", "Tarih-1", "Coğrafya-1", "Tarih-2", "Coğrafya-2", "Felsefe Grubu", "Din / Ek Felsefe"),
            snap.subjectInsights.map { it.name }
        )

        assertEquals(scenario.expected.getInt("cohortCount"), topicAnalysis.cohortCount)
        assertEquals(scenario.expected.getInt("taggedExamCount"), topicAnalysis.taggedExamCount)
        assertEquals(scenario.expected.getInt("successesExamCount"), topicAnalysis.successesExamCount)

        val divan = topicAnalysis.risks.first { it.topic == "Divan edebiyatı" }
        assertEquals(3, divan.seenInExams)
        assertEquals(3, divan.taggedExamCount)
        // Consecutive tagged streak must be 3 even though untagged exams 502 and 504 sit in between!
        assertEquals(3, divan.consecutiveTaggedExams)
        assertEquals(scenario.expected.getDouble("divanTotalLoss"), divan.recentLoss, 0.0001)
        assertEquals(scenario.expected.getDouble("divanLossPerTaggedExam"), divan.referenceLossPerExam, 0.0001)

        assertEquals(1, topicAnalysis.strengths.size)
        val strong = topicAnalysis.strengths.single()
        assertEquals(scenario.expected.getString("strongTopic"), strong.topic)
        assertEquals(7, strong.correct)
        assertEquals(0, strong.wrong)
        assertEquals(1.0, strong.accuracy, 0.0001)
    }

    @Test
    fun scenario04_dilStudentCan_ydt80qChronometerPace_andBogaziciDilGoalDistance() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_04_dil_ydt_chronometer.json")
        val bounDil = E2eFixtureLoader.loadYokAtlasPrograms().getValue("bogazici_ingilizce_ogretmenligi")

        assertEquals(
            scenario.expected.getInt("ydtOfficialDurationMinutes"),
            ExamStructure.officialDurationMinutes("YDT")
        )

        val ydtSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "YDT"))
        val tytSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))

        assertEquals(4, ydtSnap.history.size)
        assertEquals(80, ydtSnap.questionLimit)
        assertEquals(scenario.expected.getDouble("latestYdtNet"), ydtSnap.last!!.net, 0.0001)
        assertEquals(scenario.expected.getInt("ydtAverageSeconds"), ydtSnap.averageSeconds)
        assertNotNull(ydtSnap.paceInsight)
        assertEquals(6150.0 / 80.0, ydtSnap.paceInsight!!.secondsPerQuestion, 0.0001)

        val est2025 = YksScoreEngine.estimate(
            "DİL",
            tytSnap.last,
            ydtSnap.last,
            scenario.target.schoolGrade.toDouble(),
            scenario.target.brokenObp
        ).first { it.year == 2025 }
        val dist = YksScoreEngine.goalDistance(est2025, bounDil.program, bounDil.atlasNet, null, tytSnap.last, ydtSnap.last)

        assertEquals("DİL", est2025.scoreType)
        assertEquals(1350, dist.targetRank)
        assertNotNull(dist.tytNetDelta)
        assertNotNull(dist.aytNetDelta)
    }

    @Test
    fun scenario05_branchOnlyStudentDefne_zeroGenelExams_normalizedStabilityAcross10q20q40q() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_05_branch_only_normalized_stability.json")

        val genelExams = scenario.exams.filter { it.category == "Genel" }
        assertEquals(scenario.expected.getInt("genelCount"), genelExams.size)

        val branchScopes = AnalysisEngine.scopes(scenario.exams, "Branş")
        assertEquals(scenario.expected.getInt("branchScopeCount"), branchScopes.size)

        // All branch exams have valid lessonKey == "branch" topicIssues
        for (exam in scenario.exams) {
            val branchScore = SubjectScore("branch", exam.subject, exam.correct + exam.wrong + exam.blank, exam.correct, exam.wrong)
            assertNull(TopicBreakdown.validate(exam.topicIssues, emptyList(), branchScore))
        }

        val geoSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Geometri"))
        val fenSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Fen Bilimleri"))
        val matSnap = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Branş", "TYT", "Matematik"))

        assertEquals(scenario.expected.getInt("geoQuestionLimit"), geoSnap.questionLimit)
        assertEquals(scenario.expected.getInt("fenQuestionLimit"), fenSnap.questionLimit)
        assertEquals(scenario.expected.getInt("matQuestionLimit"), matSnap.questionLimit)

        val geoStab = AnalysisIntelligence.stability(geoSnap.history, geoSnap.questionLimit)
        val fenStab = AnalysisIntelligence.stability(fenSnap.history, fenSnap.questionLimit)
        val matStab = AnalysisIntelligence.stability(matSnap.history, matSnap.questionLimit)

        val expectedRawStdDev = scenario.expected.getDouble("rawStdDevEach")
        assertEquals(expectedRawStdDev, geoStab.spread!!, 0.0001)
        assertEquals(expectedRawStdDev, fenStab.spread!!, 0.0001)
        assertEquals(expectedRawStdDev, matStab.spread!!, 0.0001)

        // Normalized spread scales by 120 / questionLimit: 10q -> 12x, 20q -> 6x, 40q -> 3x
        assertEquals(expectedRawStdDev * 12.0, geoStab.normalizedSpread!!, 0.0001)
        assertEquals(expectedRawStdDev * 6.0, fenStab.normalizedSpread!!, 0.0001)
        assertEquals(expectedRawStdDev * 3.0, matStab.normalizedSpread!!, 0.0001)
        assertTrue(geoStab.progress < fenStab.progress)
        assertTrue(fenStab.progress < matStab.progress)
    }

    @Test
    fun scenario06_multiPublisherOcrAndSingleLessonEditKerem_preservesUnaffectedLessonOutcomes() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_06_multi_publisher_ocr_and_edit.json")
        val fixturePaths = scenario.root.getJSONArray("ocrFixtures")
        assertEquals(3, fixturePaths.length())

        for (i in 0 until fixturePaths.length()) {
            val fixture = E2eFixtureLoader.loadOcrFixture(fixturePaths.getString(i))
            val result = ReportTableParser.parse(fixture.rawText, fixture.words, fixture.imageWidth)
            assertEquals(fixture.expected.getString("examType"), result.detectedExamType)
            assertEquals(fixture.expected.getString("track"), result.detectedTrack)
            assertEquals(fixture.expected.getString("publisher"), result.detectedPublisher)
            assertEquals(fixture.expected.getInt("subtestCount"), result.counts.size)
            assertEquals(fixture.expected.getInt("totalCorrect"), result.counts.values.sumOf { it.first })
            assertEquals(fixture.expected.getInt("totalWrong"), result.counts.values.sumOf { it.second })
        }

        // Single-lesson edit mutation on 3D TYT fixture
        val mutation = scenario.root.getJSONObject("singleLessonEditMutation")
        val targetFixture = E2eFixtureLoader.loadOcrFixture(mutation.getString("targetFixture"))
        val parsed3d = ReportTableParser.parse(targetFixture.rawText, targetFixture.words, targetFixture.imageWidth)

        // Confirm 22q Paragrafta Anlam was parsed before edit
        assertTrue(parsed3d.outcomes.any { it.topic.equals("Paragrafta Anlam", ignoreCase = true) && it.questions == 22 })

        val editedKey = mutation.getString("editedLessonKey")
        val newC = mutation.getInt("newCorrect")
        val newW = mutation.getInt("newWrong")
        val mutatedCounts = parsed3d.counts.toMutableMap().apply { put(editedKey, newC to newW) }
        val mutatedParts = ExamStructure.tytDetailed.map { t ->
            val (c, w) = mutatedCounts.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }

        val filteredOutcomes = ExamEntryLogic.filterValidTopicOutcomesPerLesson(parsed3d.outcomes, mutatedParts)
        val preservedKeys = (0 until mutation.getJSONArray("expectedPreservedLessonKeys").length()).map {
            mutation.getJSONArray("expectedPreservedLessonKeys").getString(it)
        }.toSet()
        val invalidatedKeys = (0 until mutation.getJSONArray("expectedInvalidatedLessonKeys").length()).map {
            mutation.getJSONArray("expectedInvalidatedLessonKeys").getString(it)
        }.toSet()

        assertEquals(preservedKeys, filteredOutcomes.map { it.lessonKey }.toSet())
        assertTrue(filteredOutcomes.none { it.lessonKey in invalidatedKeys })
        assertTrue(TopicAnalyticsV3.validOutcomes(filteredOutcomes, mutatedParts))
    }

    @Test
    fun scenario07_backupDisasterRecoverySelin_spacedRepetitionStepsAndFullStateRestoration() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_07_backup_disaster_recovery.json")
        val backupPath = scenario.root.getString("backupFixture")
        val baseTs = scenario.root.getLong("baseTimestampMillis")
        val initialSnapshot = BackupCodec.decode(E2eFixtureLoader.loadText(backupPath))

        val expectedCounts = scenario.root.getJSONObject("expectedCounts")
        assertEquals(expectedCounts.getInt("exams"), initialSnapshot.exams.size)
        assertEquals(expectedCounts.getInt("questions"), initialSnapshot.questions.size)
        assertEquals(expectedCounts.getInt("focusCompletions"), initialSnapshot.focusCompletions.size)

        var questionMap = initialSnapshot.questions.associateBy { it.id }.toMutableMap()
        val steps = scenario.root.getJSONArray("spacedRepetitionSteps")
        for (i in 0 until steps.length()) {
            val step = steps.getJSONObject(i)
            val qId = step.getLong("questionId")
            val offsetDays = step.getLong("offsetDays")
            val correct = step.getBoolean("correct")
            val ts = baseTs + offsetDays * SpacedRepetition.DAY_MS

            val updated = SpacedRepetition.recordAttempt(questionMap.getValue(qId), correct, ts)
            assertEquals(step.getInt("expectedStreak"), updated.correctStreak)
            assertEquals(step.getInt("expectedStage"), updated.reviewStage)
            assertEquals(step.getBoolean("expectedCompleted"), updated.completed)
            questionMap[qId] = updated
        }

        val evolvedSnapshot = initialSnapshot.copy(
            exportedAt = baseTs + 2 * SpacedRepetition.DAY_MS,
            questions = questionMap.values.sortedByDescending { it.createdAt }
        )

        // Export -> Wipe -> Import
        val backupJson = BackupCodec.encode(evolvedSnapshot)
        val restored = BackupCodec.decode(backupJson)

        assertEquals(evolvedSnapshot, restored)
        // At day +1 after step sequence: 2001 is completed (streak=2); 2002 is at stage=1 with nextReviewAt = day+2
        val dueAtDay1 = SpacedRepetition.dueQueue(restored.questions, baseTs + 1 * SpacedRepetition.DAY_MS)
        assertTrue(dueAtDay1.isEmpty())
        val dueAtDay2 = SpacedRepetition.dueQueue(restored.questions, baseTs + 2 * SpacedRepetition.DAY_MS)
        assertEquals(listOf(2002L), dueAtDay2.map { it.id })
    }

    @Test
    fun scenario08_focusJournalSameDayVerificationBurak_selectsPostStudySameDayExamAndComputesDelta() {
        val scenario = E2eFixtureLoader.loadScenario("scenarios/scenario_08_focus_journal_same_day.json")
        val snapshot = AnalysisEngine.analyze(scenario.exams, AnalysisScope("Genel", "TYT"))
        val completion = scenario.focusCompletions.single()

        val matched = FocusJournal.nextExamAfter(completion, snapshot)
        assertNotNull(matched)
        assertEquals(scenario.expected.getLong("matchedExamId"), matched!!.id)
        assertEquals(scenario.expected.getDouble("baselineExamNet"), completion.baselineExamNet, 0.0001)
        assertEquals(scenario.expected.getDouble("matchedExamNet"), matched.net, 0.0001)
        assertEquals(
            scenario.expected.getDouble("expectedNetDelta"),
            matched.net - completion.baselineExamNet,
            0.0001
        )
    }
}
