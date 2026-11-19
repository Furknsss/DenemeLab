package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class AnalysisEngineTest {
    private fun exam(
        id: Long, date: Long,
        category: String = "Genel", type: String = "TYT",
        track: String = "", subject: String = "",
        correct: Int = 80, wrong: Int = 20, blank: Int = 20,
        parts: List<SubjectScore> = emptyList(),
        issues: List<ExamTopicIssue> = emptyList(),
        difficulty: String = "Belirtilmedi",
        mood: String = "Normal",
        durationSeconds: Int = 0,
        lessonDurationsSec: Map<String, Int> = emptyMap()
    ) = ExamRecord(
        id, "Deneme $id", category, type, subject,
        correct, wrong, blank, date,
        track = track, parts = parts,
        examDate = date, mood = mood, topicIssues = issues,
        difficulty = difficulty, durationSeconds = durationSeconds,
        lessonDurationsSec = lessonDurationsSec
    )

    @Test fun tytNeverMixesWithAytAndAytTracksNeverMix() {
        val all = listOf(
            exam(1, 1000),
            exam(2, 2000, type = "AYT", track = "SAY"),
            exam(3, 3000, type = "AYT", track = "EA"),
            exam(4, 4000, type = "AYT", track = "SAY"),
            exam(5, 5000, type = "AYT", track = "")
        )
        val tyt = AnalysisEngine.analyze(all, AnalysisScope("Genel", "TYT"))
        assertEquals(listOf(1L), tyt.history.map { it.id })
        val say = AnalysisEngine.analyze(all, AnalysisScope("Genel", "AYT", "SAY"))
        assertEquals(listOf(2L, 4L), say.history.map { it.id })
        assertEquals(1, AnalysisEngine.analyze(all, AnalysisScope("Genel", "AYT", "EA")).history.size)
        assertEquals(1, AnalysisEngine.analyze(all, AnalysisScope("Genel", "AYT", "")).history.size)
    }

    @Test fun branchedSubjectsAreIsolatedByNameAndType() {
        val items = listOf(
            exam(1, 1000, "Branş", "TYT", subject = "Matematik"),
            exam(2, 2000, "Branş", "TYT", subject = "Türkçe"),
            exam(3, 3000, "Branş", "AYT", subject = "Matematik"),
            exam(4, 4000, "Branş", "TYT", subject = "matematik")
        )
        assertEquals(listOf(1L, 4L), AnalysisEngine.analyze(items,
            AnalysisScope("Branş", "TYT", "Matematik")).history.map { it.id })
        assertEquals(3, AnalysisEngine.scopes(items, "Branş").size)
        assertEquals(1, AnalysisEngine.analyze(items,
            AnalysisScope("Branş", "AYT", "Matematik")).history.size)
    }

    @Test fun noFabricatedTrendFromOnlyOneTwoOrThreeExams() {
        val one = AnalysisEngine.analyze(listOf(exam(1, 1000)), AnalysisScope("Genel", "TYT"))
        assertEquals(1, one.history.size)
        assertNull(one.previousAverage)
        assertNull(one.mostRecentDelta)
        assertTrue(one.priorities.isEmpty())
        assertTrue(one.subjectInsights.isEmpty())
        val two = AnalysisEngine.analyze(listOf(exam(1, 1000), exam(2, 2000, correct = 90)),
            AnalysisScope("Genel", "TYT"))
        assertEquals(10.0, two.mostRecentDelta!!, 0.00001)
        assertNull(two.trendDelta)
        val three = AnalysisEngine.analyze(
            listOf(exam(1, 1000, correct = 70), exam(2, 2000, correct = 75), exam(3, 3000, correct = 80)),
            AnalysisScope("Genel", "TYT")
        )
        assertNull(three.previousAverage)
        assertNull(three.trendDelta)
    }

    @Test fun fourExamsUseDisjointTwoPlusTwoWindow_bugA9() {
        val four = listOf(
            exam(1, 1000, correct = 60, wrong = 0, blank = 60),
            exam(2, 2000, correct = 70, wrong = 0, blank = 50),
            exam(3, 3000, correct = 80, wrong = 0, blank = 40),
            exam(4, 4000, correct = 90, wrong = 0, blank = 30)
        )
        val snap = AnalysisEngine.analyze(four, AnalysisScope("Genel", "TYT"))
        assertEquals(85.0, snap.average!!, 0.00001) // (80+90)/2
        assertEquals(65.0, snap.previousAverage!!, 0.00001) // (60+70)/2
        assertEquals(20.0, snap.trendDelta!!, 0.00001)
    }

    @Test fun movingAveragesUseDisjointThreeAndTwoWindows() {
        val all = (1..5).map { number ->
            exam(number.toLong(), number.toLong() * 1000, correct = 60 + number * 5, wrong = 0, blank = 0)
        }
        val snap = AnalysisEngine.analyze(all, AnalysisScope("Genel", "TYT"))
        assertEquals(80.0, snap.average!!, 0.00001) // 75,80,85
        assertEquals(67.5, snap.previousAverage!!, 0.00001) // 65,70
        assertEquals(12.5, snap.trendDelta!!, 0.00001)
        assertEquals(65.0, snap.minNet!!, 0.00001)
        assertEquals(85.0, snap.maxNet!!, 0.00001)
    }

    @Test fun tytOldFourAndNewTenSubjectsReconcileExactlyAndPopulateSubSubjects_bugA10() {
        val oldParts = ExamStructure.tyt.map {
            SubjectScore(it.key, it.title, it.questions, it.questions / 2, 0)
        }
        val newParts = ExamStructure.tytDetailed.map {
            SubjectScore(it.key, it.title, it.questions, it.questions / 2, 0)
        }
        val old = exam(1, 1000, correct = oldParts.sumOf { it.correct },
            wrong = 0, blank = 120 - oldParts.sumOf { it.correct }, parts = oldParts)
        val new = exam(2, 2000, correct = newParts.sumOf { it.correct },
            wrong = 0, blank = 120 - newParts.sumOf { it.correct }, parts = newParts)
        val snap = AnalysisEngine.analyze(listOf(new, old), AnalysisScope("Genel", "TYT"))
        assertEquals(4, snap.subjectInsights.size)
        assertEquals(120, snap.subjectInsights.sumOf { it.questions })
        assertEquals(listOf("Türkçe", "Sosyal Bilimler", "Matematik", "Fen Bilimleri"),
            snap.subjectInsights.map { it.name })
        assertTrue(snap.subjectInsights.all { it.previousNet != null })

        // Granular sub-lessons populated under Sosyal, Matematik, Fen
        val sosyal = snap.subjectInsights.first { it.name == "Sosyal Bilimler" }
        assertEquals(listOf("Tarih", "Coğrafya", "Felsefe", "Din / Ek Felsefe"),
            sosyal.subSubjects.map { it.name })
        val mat = snap.subjectInsights.first { it.name == "Matematik" }
        assertEquals(listOf("Matematik", "Geometri"), mat.subSubjects.map { it.name })
        val fen = snap.subjectInsights.first { it.name == "Fen Bilimleri" }
        assertEquals(listOf("Fizik", "Kimya", "Biyoloji"), fen.subSubjects.map { it.name })
    }

    @Test fun aytSubjectsPreserveOfficialOsymOrderNotAlphabetical_bugA10() {
        val sayParts = ExamStructure.subjects("AYT", "SAY").map {
            SubjectScore(it.key, it.title, it.questions, it.questions / 2, 0)
        }
        val sayExam = exam(10, 1000, type = "AYT", track = "SAY",
            correct = sayParts.sumOf { it.correct }, wrong = 0,
            blank = 80 - sayParts.sumOf { it.correct }, parts = sayParts)
        val saySnap = AnalysisEngine.analyze(listOf(sayExam), AnalysisScope("Genel", "AYT", "SAY"))
        assertEquals(listOf("Matematik", "Fizik", "Kimya", "Biyoloji"),
            saySnap.subjectInsights.map { it.name })

        val eaParts = ExamStructure.subjects("AYT", "EA").map {
            SubjectScore(it.key, it.title, it.questions, it.questions / 2, 0)
        }
        val eaExam = exam(11, 2000, type = "AYT", track = "EA",
            correct = eaParts.sumOf { it.correct }, wrong = 0,
            blank = 80 - eaParts.sumOf { it.correct }, parts = eaParts)
        val eaSnap = AnalysisEngine.analyze(listOf(eaExam), AnalysisScope("Genel", "AYT", "EA"))
        assertEquals(listOf("Matematik", "Türk Dili ve Edebiyatı", "Tarih-1", "Coğrafya-1"),
            eaSnap.subjectInsights.map { it.name })
    }

    @Test fun ydtScopeAndPaceAndContextInsightsAreCalculated() {
        val scopes = AnalysisEngine.scopes(emptyList(), "Genel")
        assertTrue(scopes.any { it.examType == "YDT" })

        val ydtParts = ExamStructure.ydt.map {
            SubjectScore(it.key, it.title, it.questions, 72, 4)
        }
        val e1 = exam(1, 1000, type = "YDT", correct = 68, wrong = 8, blank = 4,
            parts = ydtParts, difficulty = "Orta", mood = "Normal",
            durationSeconds = 6600, lessonDurationsSec = mapOf("ydt_dil" to 6600))
        val e2 = exam(2, 2000, type = "YDT", correct = 72, wrong = 4, blank = 4,
            parts = ydtParts, difficulty = "Zor", mood = "Odaklı",
            durationSeconds = 6000, lessonDurationsSec = mapOf("ydt_dil" to 6000))
        val snap = AnalysisEngine.analyze(listOf(e1, e2), AnalysisScope("Genel", "YDT"))
        assertEquals(80, snap.questionLimit)
        assertEquals(6300, snap.averageSeconds)
        assertNotNull(snap.paceInsight)
        assertEquals(6300, snap.paceInsight!!.averageDurationSeconds)
        assertEquals(6300, snap.subjectInsights.single().averageSeconds)
        assertNotNull(snap.contextInsight)
        assertEquals(2, snap.contextInsight!!.byDifficulty.size)
        assertEquals(2, snap.contextInsight!!.byMood.size)
    }

    @Test fun unknownLegacySubjectDataIsNotInvented() {
        val old = exam(1, 1000)
        val snap = AnalysisEngine.analyze(listOf(old), AnalysisScope("Genel", "TYT"))
        assertTrue(snap.subjectInsights.isEmpty())
        assertNull(snap.subjectSource)
        assertEquals(0, snap.coverageExams)
    }

    @Test fun repeatedTopicHasPriorityOverOneOffLargeMistake() {
        val a = ExamTopicIssue("tyt_mat", "Matematik", "Problemler", "Yanlış", 2, "Bilgi eksikliği")
        val b = ExamTopicIssue("tyt_mat", "Matematik", "problemler", "Boş", 1)
        val big = ExamTopicIssue("tyt_fizik", "Fizik", "Basınç", "Yanlış", 5)
        val items = listOf(exam(3, 3000, issues = listOf(b, big)),
            exam(2, 2000, issues = listOf(a)), exam(1, 1000))
        val snap = AnalysisEngine.analyze(items, AnalysisScope("Genel", "TYT"))
        assertEquals("tyt_mat", snap.priorities.first().lessonKey)
        assertEquals(2, snap.priorities.first().recordedExams)
        assertEquals(2, snap.priorities.first().wrong)
        assertEquals(1, snap.priorities.first().blank)
        assertEquals(2, snap.latestTaggedExams)
    }

    @Test fun prioritiesOnlyReadFiveMostRecentComparableExams() {
        val issues = listOf(ExamTopicIssue("tyt_turkce", "Türkçe", "Paragraf", "Yanlış", 1))
        val six = (1..6).map { i ->
            exam(i.toLong(), (i * 1000).toLong(), issues = if (i == 1 || i == 6) issues else emptyList())
        }
        val result = AnalysisEngine.analyze(six, AnalysisScope("Genel", "TYT"))
        assertEquals(1, result.priorities.single().recordedExams)
        assertEquals(5, result.recent.size)
    }

    @Test fun lostScoreUpperBoundUsesCorrectPenaltyMath() {
        val subject = SubjectInsight("Fen", 20, 10, 8, 2)
        assertEquals(8.0, subject.net, 0.00001)
        assertEquals(12.0, subject.theoreticalRoom, 0.00001) // 8*1.25 + 2
        assertEquals(0.4, subject.fraction.toDouble(), 0.00001)
    }

    @Test fun focusJournalRoundTripAndPostStudyCheckIsObservedNotForecast() {
        val scope = AnalysisScope("Genel", "TYT")
        val priority = TopicPriority("tyt_mat|problemler", "Problemler", "tyt_mat", "Matematik",
            3, 1, 2, 1, "Bilgi eksikliği", 1000)
        val rec = FocusCompletion(FocusJournal.focusId(scope, priority),
            "Problemler", "Matematik", 1500, 1000, 75.0, 1)
        assertEquals(rec, FocusJournal.decode(FocusJournal.encode(listOf(rec))).single())
        val snap = AnalysisEngine.analyze(listOf(
            exam(1, 1000, correct = 80, wrong = 20),
            exam(2, 2000, correct = 82, wrong = 20)
        ), scope)
        assertEquals(2L, FocusJournal.nextExamAfter(rec, snap)?.id)
        assertEquals(77.0, FocusJournal.nextExamAfter(rec, snap)!!.net, 0.00001)
        assertEquals(3, FocusJournal.plan("Bilgi eksikliği").size)
    }

    @Test fun focusJournalMatchesSameDayPostStudyExamWithMidnightExamDate_bugA1() {
        val scope = AnalysisScope("Genel", "TYT")
        // Baseline on April 5, study on April 10 at 14:30 UTC, same-day exam 102 with examDate=April 10 00:00 UTC and createdAt=19:00 UTC
        val baseline = ExamRecord(
            id = 101, name = "Baz TYT", category = "Genel", examType = "TYT", subject = "",
            correct = 89, wrong = 18, blank = 13, createdAt = 1775404800000L, examDate = 1775347200000L
        )
        val beforeStudySameDay = ExamRecord(
            id = 103, name = "Sabah TYT", category = "Genel", examType = "TYT", subject = "",
            correct = 86, wrong = 19, blank = 15, createdAt = 1775815200000L, examDate = 1775779200000L
        )
        val afterStudySameDay = ExamRecord(
            id = 102, name = "Akşam TYT", category = "Genel", examType = "TYT", subject = "",
            correct = 97, wrong = 11, blank = 12, createdAt = 1775847600000L, examDate = 1775779200000L
        )
        val completion = FocusCompletion(
            id = "Genel|TYT||tyt_mat|problemler",
            topicName = "Problemler",
            lessonName = "Matematik",
            completedAt = 1775831400000L,
            baselineExamDate = 1775347200000L,
            baselineExamNet = 84.5,
            baselineExamId = 101L
        )
        val snap = AnalysisEngine.analyze(listOf(baseline, beforeStudySameDay, afterStudySameDay), scope)
        val matched = FocusJournal.nextExamAfter(completion, snap)
        assertNotNull(matched)
        assertEquals(102L, matched!!.id)
        assertEquals(94.25, matched.net, 0.00001)
    }

    @Test fun noPostStudyExamIsNotPretended() {
        val scope = AnalysisScope("Genel", "TYT")
        val rec = FocusCompletion("id", "Konu", "Ders", 3000, 1000, 75.0, 1)
        val snap = AnalysisEngine.analyze(listOf(exam(1, 1000), exam(2, 2000)), scope)
        assertNull(FocusJournal.nextExamAfter(rec, snap))
    }
}
