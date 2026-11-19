package com.denemelab.preview

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpacedRepetitionTest {
    private val baseTime = 1_775_001_600_000L // fixed reference UTC timestamp

    private fun sampleQuestion(
        id: Long = 100L,
        correctStreak: Int = 0,
        reviewStage: Int = 0,
        nextReviewAt: Long = 0L,
        createdAt: Long = baseTime
    ): QuestionRecord = QuestionRecord(
        id = id,
        title = "Türev ekstremum sorusu",
        subject = "Matematik",
        topic = "Türev",
        source = "3D AYT",
        outcome = "Yanlış",
        correctStreak = correctStreak,
        createdAt = createdAt,
        questionImageFile = "question-images/q_$id.jpg",
        solutionImageFile = "solution-images/s_$id.jpg",
        note = "İşaret tablosu çift katlı kök",
        reviewStage = reviewStage,
        nextReviewAt = nextReviewAt,
        lastReviewedAt = 0L
    )

    @Test
    fun intervalsMatchOneThreeSevenFourteenDays() {
        assertArrayEquals(intArrayOf(1, 3, 7, 14), SpacedRepetition.INTERVALS_DAYS)
        assertEquals(86_400_000L, SpacedRepetition.DAY_MS)
    }

    @Test
    fun scheduleInitialSetsOneDayReviewForNewQuestionAndPreservesExisting() {
        val raw = sampleQuestion(nextReviewAt = 0L)
        val scheduled = SpacedRepetition.scheduleInitial(raw, nowMillis = baseTime)
        assertEquals(baseTime + SpacedRepetition.DAY_MS, scheduled.nextReviewAt)
        assertEquals(0, scheduled.reviewStage)

        // Already scheduled question is untouched
        val customNext = baseTime + 5 * SpacedRepetition.DAY_MS
        val existing = sampleQuestion(nextReviewAt = customNext)
        assertEquals(customNext, SpacedRepetition.scheduleInitial(existing, nowMillis = baseTime).nextReviewAt)

        // Already completed question is untouched
        val completed = sampleQuestion(correctStreak = 2, nextReviewAt = 0L)
        assertEquals(0L, SpacedRepetition.scheduleInitial(completed, nowMillis = baseTime).nextReviewAt)
    }

    @Test
    fun consecutiveCorrectAttemptsAdvanceStagesAndIntervalsAndCompleteAtTwo() {
        var q = sampleQuestion(correctStreak = 0, reviewStage = 0)

        // 1st correct -> streak=1, stage=1 (+1 day), completed=false
        val t1 = baseTime
        q = SpacedRepetition.recordAttempt(q, correct = true, nowMillis = t1)
        assertEquals(1, q.correctStreak)
        assertEquals(1, q.reviewStage)
        assertEquals(t1, q.lastReviewedAt)
        assertEquals(t1 + 1L * SpacedRepetition.DAY_MS, q.nextReviewAt)
        assertFalse(q.completed)
        assertEquals("3. Gün Tekrarı", SpacedRepetition.stageLabel(q))

        // 2nd correct -> streak=2, stage=2 (+3 days), completed=true ("0 Hata")
        val t2 = t1 + 1L * SpacedRepetition.DAY_MS
        q = SpacedRepetition.recordAttempt(q, correct = true, nowMillis = t2)
        assertEquals(2, q.correctStreak)
        assertEquals(2, q.reviewStage)
        assertEquals(t2, q.lastReviewedAt)
        assertEquals(t2 + 3L * SpacedRepetition.DAY_MS, q.nextReviewAt)
        assertTrue(q.completed)
        assertEquals("0 Hata · Tamamlandı", SpacedRepetition.stageLabel(q))

        // 3rd correct -> streak=3, stage=3 (+7 days)
        val t3 = t2 + 3L * SpacedRepetition.DAY_MS
        q = SpacedRepetition.recordAttempt(q, correct = true, nowMillis = t3)
        assertEquals(3, q.correctStreak)
        assertEquals(3, q.reviewStage)
        assertEquals(t3 + 7L * SpacedRepetition.DAY_MS, q.nextReviewAt)
        assertTrue(q.completed)

        // 4th correct -> streak=4, stage=4 (+14 days)
        val t4 = t3 + 7L * SpacedRepetition.DAY_MS
        q = SpacedRepetition.recordAttempt(q, correct = true, nowMillis = t4)
        assertEquals(4, q.correctStreak)
        assertEquals(4, q.reviewStage)
        assertEquals(t4 + 14L * SpacedRepetition.DAY_MS, q.nextReviewAt)

        // 5th correct -> stage caps at 4 (+14 days) without IndexOutOfBoundsException
        val t5 = t4 + 14L * SpacedRepetition.DAY_MS
        q = SpacedRepetition.recordAttempt(q, correct = true, nowMillis = t5)
        assertEquals(5, q.correctStreak)
        assertEquals(4, q.reviewStage)
        assertEquals(t5 + 14L * SpacedRepetition.DAY_MS, q.nextReviewAt)
    }

    @Test
    fun wrongAttemptResetsStreakAndStageAndSchedulesOneDay() {
        val progressed = sampleQuestion(
            correctStreak = 1,
            reviewStage = 2,
            nextReviewAt = baseTime + 7L * SpacedRepetition.DAY_MS
        )
        val afterWrong = SpacedRepetition.recordAttempt(progressed, correct = false, nowMillis = baseTime)

        assertEquals(0, afterWrong.correctStreak)
        assertEquals(0, afterWrong.reviewStage)
        assertEquals(baseTime, afterWrong.lastReviewedAt)
        assertEquals(baseTime + SpacedRepetition.DAY_MS, afterWrong.nextReviewAt)
        assertFalse(afterWrong.completed)
        assertEquals("1. Gün Tekrarı", SpacedRepetition.stageLabel(afterWrong))
    }

    @Test
    fun isDueTodayHandlesBoundariesAndCompletedQuestions() {
        val reviewTime = baseTime + SpacedRepetition.DAY_MS
        val active = sampleQuestion(
            correctStreak = 1,
            reviewStage = 1,
            nextReviewAt = reviewTime
        )

        // 1 ms before due time -> not due
        assertFalse(SpacedRepetition.isDueToday(active, nowMillis = reviewTime - 1L))
        // Exact boundary -> due
        assertTrue(SpacedRepetition.isDueToday(active, nowMillis = reviewTime))
        // Overdue -> due
        assertTrue(SpacedRepetition.isDueToday(active, nowMillis = reviewTime + 60_000L))

        // Unscheduled active question (nextReviewAt == 0L) -> due immediately
        val unscheduled = sampleQuestion(correctStreak = 0, reviewStage = 0, nextReviewAt = 0L)
        assertTrue(SpacedRepetition.isDueToday(unscheduled, nowMillis = baseTime))

        // Completed question (correctStreak >= 2) -> never due
        val completed = sampleQuestion(correctStreak = 2, reviewStage = 2, nextReviewAt = baseTime - 10_000L)
        assertFalse(SpacedRepetition.isDueToday(completed, nowMillis = baseTime))
    }

    @Test
    fun dueQueueFiltersCompletedAndFutureAndSortsByUrgency() {
        val unscheduled = sampleQuestion(
            id = 1L,
            correctStreak = 0,
            reviewStage = 0,
            nextReviewAt = 0L,
            createdAt = baseTime - 50_000L
        )
        val overdueMost = sampleQuestion(
            id = 2L,
            correctStreak = 1,
            reviewStage = 1,
            nextReviewAt = baseTime - 2 * SpacedRepetition.DAY_MS
        )
        val overdueRecentLowerStreak = sampleQuestion(
            id = 3L,
            correctStreak = 0,
            reviewStage = 0,
            nextReviewAt = baseTime - SpacedRepetition.DAY_MS
        )
        val overdueRecentHigherStreak = sampleQuestion(
            id = 4L,
            correctStreak = 1,
            reviewStage = 1,
            nextReviewAt = baseTime - SpacedRepetition.DAY_MS
        )
        val dueFuture = sampleQuestion(
            id = 5L,
            correctStreak = 0,
            reviewStage = 0,
            nextReviewAt = baseTime + SpacedRepetition.DAY_MS
        )
        val completedOverdue = sampleQuestion(
            id = 6L,
            correctStreak = 2,
            reviewStage = 2,
            nextReviewAt = baseTime - 5 * SpacedRepetition.DAY_MS
        )

        val queue = SpacedRepetition.dueQueue(
            listOf(
                dueFuture,
                completedOverdue,
                overdueRecentHigherStreak,
                overdueMost,
                unscheduled,
                overdueRecentLowerStreak
            ),
            nowMillis = baseTime
        )

        assertEquals(listOf(1L, 2L, 3L, 4L), queue.map { it.id })
    }
}
