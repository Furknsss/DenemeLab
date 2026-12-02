package com.denemelab.preview

import kotlin.math.sqrt

/** Descriptive statistics only; never an exam forecast or a causal diagnosis. */
data class TimedObservation(val examId: Long, val label: String, val secondsPerQuestion: Double, val netRate: Double)

data class PerformanceProfile(
    val recordedCount: Int,
    val validCount: Int,
    val meanRate: Double?,
    val medianRate: Double?,
    val sampleDeviation: Double?,
    val slopePerExam: Double?,
    val timedCount: Int,
    val timeCorrelation: Double?,
    val correct: Long,
    val wrong: Long,
    val blank: Long,
    val timedObservations: List<TimedObservation> = emptyList(),
    val lowerQuartile: Double? = null,
    val upperQuartile: Double? = null,
    val attemptRate: Double? = null
) {
    val accuracy: Double? get() = (correct + wrong).takeIf { it > 0 }?.let { 100.0 * correct / it }
    val theoreticalLoss: Double get() = 1.25 * wrong + blank
}

object PerformanceAnalytics {
    private data class Observation(val exam: ExamRecord, val rate: Double)
    private fun observation(exam: ExamRecord, scope: AnalysisScope): Observation? {
        if (!ExamRules.validCounts(exam.category, exam.examType, exam.subject, exam.correct, exam.wrong, exam.blank)) return null
        val total = exam.correct.toLong() + exam.wrong + exam.blank
        if (total <= 0 || total > 200) return null
        if (scope.category == "Genel") {
            val expected = when (scope.examType) {
                "TYT" -> 120L
                "AYT", "YDT" -> 80L
                else -> return null
            }
            if (total != expected) return null
        }
        return Observation(exam, 100.0 * exam.net / total)
    }

    fun analyze(exams: List<ExamRecord>, scope: AnalysisScope, limit: Int? = null): PerformanceProfile {
        require(limit == null || limit > 0)
        val sorted = exams.filter(scope::contains)
            .sortedWith(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt }.thenBy { it.id })
        val history = if (limit == null) sorted else sorted.takeLast(limit)
        val observations = history.mapNotNull { observation(it, scope) }
        val rates = observations.map { it.rate }
        val mean = rates.takeIf { it.isNotEmpty() }?.average()
        val ordered = rates.sorted()
        val median = if (ordered.isEmpty()) null else {
            val mid = ordered.size / 2
            if (ordered.size % 2 == 1) ordered[mid] else (ordered[mid - 1] + ordered[mid]) / 2.0
        }
        val deviation = if (rates.size >= 3 && mean != null)
            sqrt(rates.sumOf { (it - mean) * (it - mean) } / (rates.size - 1)) else null
        val slope = if (rates.size >= 5 && mean != null) {
            val center = (rates.size - 1) / 2.0
            val numerator = rates.indices.sumOf { i -> (i - center) * (rates[i] - mean) }
            val denominator = rates.indices.sumOf { i -> (i - center) * (i - center) }
            numerator / denominator
        } else null
        // Seconds per available question makes different branch lengths comparable.
        val timed = observations.filter { it.exam.durationSeconds > 0 }
        val x = timed.map {
            it.exam.durationSeconds.toDouble() / (it.exam.correct + it.exam.wrong + it.exam.blank)
        }
        val y = timed.map { it.rate }
        val correlation = if (timed.size >= 8) pearson(x, y) else null
        return PerformanceProfile(
            history.size, observations.size, mean, median, deviation, slope, timed.size, correlation,
            observations.sumOf { it.exam.correct.toLong() },
            observations.sumOf { it.exam.wrong.toLong() },
            observations.sumOf { it.exam.blank.toLong() },
            timed.mapIndexed { index, item -> TimedObservation(item.exam.id, item.exam.name, x[index], item.rate) },
            if (ordered.size >= 4) quantile(ordered, 0.25) else null,
            if (ordered.size >= 4) quantile(ordered, 0.75) else null,
            observations.takeIf { it.isNotEmpty() }?.map { item ->
                val exam = item.exam
                100.0 * (exam.correct + exam.wrong) / (exam.correct + exam.wrong + exam.blank)
            }?.average()
        )
    }

    /** Linear interpolation between ranked values (type 7 quantile). */
    private fun quantile(ordered: List<Double>, p: Double): Double {
        val index = p * (ordered.size - 1)
        val lower = index.toInt()
        val upper = (lower + 1).coerceAtMost(ordered.lastIndex)
        return ordered[lower] + (ordered[upper] - ordered[lower]) * (index - lower)
    }

    private fun pearson(x: List<Double>, y: List<Double>): Double? {
        val mx = x.average()
        val my = y.average()
        val xx = x.sumOf { (it - mx) * (it - mx) }
        val yy = y.sumOf { (it - my) * (it - my) }
        if (xx <= 1e-12 || yy <= 1e-12) return null
        return (x.indices.sumOf { i -> (x[i] - mx) * (y[i] - my) } / sqrt(xx * yy))
            .coerceIn(-1.0, 1.0)
    }
}
