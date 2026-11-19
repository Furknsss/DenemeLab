package com.denemelab.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionJsonCodecTest {
    @Test
    fun fullQuestionRecordRoundTripsAllFieldsAndCompletedRule() {
        val active = QuestionRecord(
            id = 101L,
            title = "Parabol tepe noktası",
            subject = "Matematik",
            topic = "Parabol",
            source = "3D AYT",
            outcome = "Yanlış",
            correctStreak = 1,
            createdAt = 1_700_000_000_000L,
            questionImageFile = "question-images/q101.jpg",
            solutionImageFile = "question-images/s101.jpg",
            note = "Diskriminant işaretine dikkat et",
            reviewStage = 2,
            nextReviewAt = 1_700_259_200_000L,
            lastReviewedAt = 1_700_086_400_000L
        )
        val completed = active.copy(
            id = 102L,
            correctStreak = 2,
            createdAt = 1_700_000_500_000L
        )

        assertFalse(active.completed)
        assertTrue(completed.completed)

        val encoded = QuestionJsonCodec.encode(listOf(active, completed))
        val decoded = QuestionJsonCodec.decode(encoded)

        assertEquals(2, decoded.size)
        // Sorted descending by createdAt
        assertEquals(completed, decoded[0])
        assertEquals(active, decoded[1])
        assertTrue(decoded[0].completed)
        assertFalse(decoded[1].completed)
    }

    @Test
    fun legacyJsonWithoutNewFieldsDecodesWithDefaults() {
        val legacyJson = """
            [
              {
                "id": 42,
                "title": "Üslü sayılar sorusu",
                "subject": "Matematik",
                "topic": "Üslü sayılar",
                "source": "Bilgi Sarmal",
                "outcome": "Boş",
                "correctStreak": 1,
                "createdAt": 1700000100000
              }
            ]
        """.trimIndent()

        val decoded = QuestionJsonCodec.decode(legacyJson)
        assertEquals(1, decoded.size)
        val q = decoded.first()
        assertEquals(42L, q.id)
        assertEquals("Üslü sayılar sorusu", q.title)
        assertEquals("Matematik", q.subject)
        assertEquals("Üslü sayılar", q.topic)
        assertEquals("Bilgi Sarmal", q.source)
        assertEquals("Boş", q.outcome)
        assertEquals(1, q.correctStreak)
        assertEquals(1700000100000L, q.createdAt)
        assertEquals("", q.questionImageFile)
        assertEquals("", q.solutionImageFile)
        assertEquals("", q.note)
        assertEquals(0, q.reviewStage)
        assertEquals(0L, q.nextReviewAt)
        assertEquals(0L, q.lastReviewedAt)
        assertFalse(q.completed)
    }

    @Test
    fun malformedEntryDoesNotDropValidQuestionsAndSortsDescending() {
        val mixedJson = """
            [
              {"id": 1, "title": "İlk", "subject": "Fizik", "topic": "Optik", "source": "Özdebir", "outcome": "Yanlış", "correctStreak": 0, "createdAt": 1000},
              {"title": "Eksik id ve createdAt"},
              "corrupt-primitive",
              {"id": 2, "title": "İkinci", "subject": "Kimya", "topic": "Mol", "source": "Apotemi", "outcome": "Boş", "correctStreak": 2, "createdAt": 3000}
            ]
        """.trimIndent()

        val decoded = QuestionJsonCodec.decode(mixedJson)
        assertEquals(2, decoded.size)
        assertEquals(2L, decoded[0].id)
        assertEquals(1L, decoded[1].id)
    }

    @Test
    fun negativeCountsNullValuesAndTraversalPathsAreSanitized() {
        val dirtyJson = """
            [
              {
                "id": 9,
                "title": null,
                "subject": null,
                "topic": null,
                "source": null,
                "outcome": null,
                "correctStreak": -3,
                "createdAt": 5000,
                "questionImageFile": "../secret/photo.jpg",
                "solutionImageFile": "/etc/passwd",
                "note": null,
                "reviewStage": -2,
                "nextReviewAt": -100,
                "lastReviewedAt": -50
              }
            ]
        """.trimIndent()

        val decoded = QuestionJsonCodec.decode(dirtyJson)
        assertEquals(1, decoded.size)
        val q = decoded.first()
        assertEquals("", q.title)
        assertEquals("", q.subject)
        assertEquals("", q.topic)
        assertEquals("", q.source)
        assertEquals("Yanlış", q.outcome)
        assertEquals(0, q.correctStreak)
        assertEquals("", q.questionImageFile)
        assertEquals("", q.solutionImageFile)
        assertEquals("", q.note)
        assertEquals(0, q.reviewStage)
        assertEquals(0L, q.nextReviewAt)
        assertEquals(0L, q.lastReviewedAt)
    }

    @Test
    fun blankOrCorruptTopLevelJsonReturnsEmptyList() {
        assertTrue(QuestionJsonCodec.decode("").isEmpty())
        assertTrue(QuestionJsonCodec.decode("   ").isEmpty())
        assertTrue(QuestionJsonCodec.decode("not-json").isEmpty())
        assertTrue(QuestionJsonCodec.decode("{}").isEmpty())
        assertTrue(QuestionJsonCodec.decode("[]").isEmpty())
    }

    @Test
    fun examJsonCodecDurationAndLessonDurationsRoundTrip() {
        val exam = ExamRecord(
            id = 500L,
            name = "TYT Genel #5",
            category = "Genel",
            examType = "TYT",
            subject = "",
            correct = 85,
            wrong = 15,
            blank = 20,
            createdAt = 1_700_100_000_000L,
            durationSeconds = 9900,
            lessonDurationsSec = mapOf(
                "tyt_turkce" to 2400,
                "tyt_mat" to 3600,
                "tyt_sosyal" to 0
            )
        )

        val decoded = ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam)))
        assertEquals(1, decoded.size)
        assertEquals(9900, decoded.first().durationSeconds)
        assertEquals(
            mapOf("tyt_turkce" to 2400, "tyt_mat" to 3600, "tyt_sosyal" to 0),
            decoded.first().lessonDurationsSec
        )
    }

    @Test
    fun legacyExamJsonWithoutDurationDefaultsToZeroAndEmptyMap() {
        val legacyExamJson = """
            [
              {
                "id": 77,
                "name": "Eski TYT",
                "category": "Genel",
                "examType": "TYT",
                "subject": "",
                "correct": 70,
                "wrong": 20,
                "blank": 30,
                "createdAt": 1700000000000
              }
            ]
        """.trimIndent()

        val decoded = ExamJsonCodec.decode(legacyExamJson)
        assertEquals(1, decoded.size)
        assertEquals(0, decoded.first().durationSeconds)
        assertTrue(decoded.first().lessonDurationsSec.isEmpty())
    }

    @Test
    fun corruptOrNegativeExamDurationFieldsAreSafelySanitized() {
        val corruptJson = """
            [
              {
                "id": 88,
                "name": "Bozuk Süre 1",
                "category": "Genel",
                "examType": "TYT",
                "subject": "",
                "correct": 70,
                "wrong": 20,
                "blank": 30,
                "createdAt": 2000,
                "durationSeconds": -120,
                "lessonDurationsSec": {
                  "tyt_turkce": 1800,
                  "tyt_mat": -50,
                  "tyt_fen": "abc",
                  "tyt_sosyal": null,
                  "   ": 900
                }
              },
              {
                "id": 89,
                "name": "Bozuk Süre 2",
                "category": "Genel",
                "examType": "TYT",
                "subject": "",
                "correct": 70,
                "wrong": 20,
                "blank": 30,
                "createdAt": 1000,
                "durationSeconds": "not-a-number",
                "lessonDurationsSec": [1, 2, 3]
              }
            ]
        """.trimIndent()

        val decoded = ExamJsonCodec.decode(corruptJson)
        assertEquals(2, decoded.size)
        assertEquals(0, decoded[0].durationSeconds)
        assertEquals(mapOf("tyt_turkce" to 1800), decoded[0].lessonDurationsSec)
        assertEquals(0, decoded[1].durationSeconds)
        assertTrue(decoded[1].lessonDurationsSec.isEmpty())
    }
}
