package com.denemelab.preview

/**
 * Pure-JVM 1-3-7-14 day Spaced Repetition engine for DenemeLab's Question Bank.
 *
 * Integrates seamlessly with the 2-consecutive-correct ("0 Hata") completion rule
 * (`QuestionRecord.completed == (correctStreak >= 2)`):
 * - Intervals: 1 day, 3 days, 7 days, 14 days (`INTERVALS_DAYS = intArrayOf(1, 3, 7, 14)`).
 * - Correct attempt: increments `correctStreak`, advances `reviewStage` up to `INTERVALS_DAYS.size` (4),
 *   and schedules `nextReviewAt = nowMillis + INTERVALS_DAYS[stageIndex] * DAY_MS`.
 * - Wrong attempt: resets `correctStreak = 0` and `reviewStage = 0`, and schedules
 *   `nextReviewAt = nowMillis + INTERVALS_DAYS[0] * DAY_MS` (+1 day).
 * - Due queue (`dueQueue`): filters questions where `isDueToday(q, nowMillis)` is true and sorts by
 *   urgency (most overdue / earliest `nextReviewAt` first, then lowest `correctStreak`, then lowest `reviewStage`).
 */
object SpacedRepetition {
    const val DAY_MS: Long = 86_400_000L
    val INTERVALS_DAYS: IntArray = intArrayOf(1, 3, 7, 14)

    /**
     * Schedules an initial 1-day review for a newly created incomplete question
     * if `nextReviewAt` has not been set yet (`<= 0L`).
     */
    fun scheduleInitial(
        question: QuestionRecord,
        nowMillis: Long = question.createdAt
    ): QuestionRecord {
        if (question.completed || question.nextReviewAt > 0L) return question
        val base = if (nowMillis > 0L) nowMillis else question.createdAt.coerceAtLeast(0L)
        return question.copy(
            reviewStage = question.reviewStage.coerceIn(0, INTERVALS_DAYS.size),
            nextReviewAt = base + INTERVALS_DAYS[0] * DAY_MS
        )
    }

    /**
     * Records a student self-test attempt on a question and computes the updated
     * streak, spaced-repetition stage, and next review timestamp.
     */
    fun recordAttempt(
        question: QuestionRecord,
        correct: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): QuestionRecord {
        val safeNow = nowMillis.coerceAtLeast(0L)
        return if (correct) {
            val currentStreak = question.correctStreak.coerceAtLeast(0)
            val currentStage = question.reviewStage.coerceIn(0, INTERVALS_DAYS.size)
            val newStreak = currentStreak + 1
            val newStage = (currentStage + 1).coerceAtMost(INTERVALS_DAYS.size)
            val intervalIndex = (newStage - 1).coerceIn(0, INTERVALS_DAYS.lastIndex)
            val intervalDays = INTERVALS_DAYS[intervalIndex]
            question.copy(
                correctStreak = newStreak,
                reviewStage = newStage,
                nextReviewAt = safeNow + intervalDays * DAY_MS,
                lastReviewedAt = safeNow
            )
        } else {
            question.copy(
                correctStreak = 0,
                reviewStage = 0,
                nextReviewAt = safeNow + INTERVALS_DAYS[0] * DAY_MS,
                lastReviewedAt = safeNow
            )
        }
    }

    /**
     * Returns `true` if the question is still active (`!question.completed`) and due
     * at or before `nowMillis` (including newly added questions with `nextReviewAt <= 0L`).
     */
    fun isDueToday(
        question: QuestionRecord,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (question.completed) return false
        if (question.nextReviewAt <= 0L) return true
        return question.nextReviewAt <= nowMillis
    }

    /**
     * Returns all active questions due at or before `nowMillis`, ordered by urgency:
     * 1) Most overdue first (`nextReviewAt` ascending, with `<= 0L` treated as `0L`)
     * 2) Lowest `correctStreak` first
     * 3) Lowest `reviewStage` first
     * 4) Oldest `createdAt` first, then `id` ascending for deterministic tie-breaking.
     */
    fun dueQueue(
        questions: List<QuestionRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<QuestionRecord> = questions
        .filter { isDueToday(it, nowMillis) }
        .sortedWith(
            compareBy<QuestionRecord> { it.nextReviewAt.coerceAtLeast(0L) }
                .thenBy { it.correctStreak }
                .thenBy { it.reviewStage }
                .thenBy { it.createdAt }
                .thenBy { it.id }
        )

    /**
     * Human-readable Turkish label for the question's current spaced-repetition stage.
     */
    fun stageLabel(question: QuestionRecord): String {
        if (question.completed) return "0 Hata · Tamamlandı"
        return when (question.reviewStage.coerceIn(0, INTERVALS_DAYS.size)) {
            0 -> "1. Gün Tekrarı"
            1 -> "3. Gün Tekrarı"
            2 -> "7. Gün Tekrarı"
            3 -> "14. Gün Tekrarı"
            else -> "0 Hata · Tamamlandı"
        }
    }

    /**
     * Short badge text for compact pill display (`"1 Gün"`, `"3 Gün"`, `"7 Gün"`, `"14 Gün"`, `"0 Hata"`).
     */
    fun shortStageBadge(question: QuestionRecord): String {
        if (question.completed) return "0 Hata"
        val idx = question.reviewStage.coerceIn(0, INTERVALS_DAYS.lastIndex)
        return "${INTERVALS_DAYS[idx]} Gün"
    }
}
