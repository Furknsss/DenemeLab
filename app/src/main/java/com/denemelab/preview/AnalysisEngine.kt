package com.denemelab.preview

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Every insight is calculated from recorded exams, never illustrative numbers.
 * An 'exam' here is a comparable TYT, AYT score type, YDT, or exact branch subject.
 */
data class AnalysisScope(
    val category: String,
    val examType: String,
    val detail: String = ""
) {
    val label: String get() = when {
        category == "Branş" -> detail
        examType == "AYT" -> if (detail.isBlank()) "AYT" else "AYT $detail"
        else -> examType
    }

    fun contains(exam: ExamRecord): Boolean {
        if (exam.category != category || exam.examType != examType) return false
        return if (category == "Branş")
            normalize(exam.subject) == normalize(detail)
        else examType != "AYT" || exam.track == detail
    }

    private fun normalize(value: String) = value.trim().lowercase(Locale.forLanguageTag("tr-TR"))
}

data class SubjectInsight(
    val name: String,
    val questions: Int,
    val correct: Int,
    val wrong: Int,
    val blank: Int,
    val previousNet: Double? = null,
    val subSubjects: List<SubjectInsight> = emptyList(),
    val averageSeconds: Int = 0
) {
    val net: Double get() = ExamRules.net(correct, wrong)
    val theoreticalRoom: Double get() = 1.25 * wrong + blank
    val fraction: Float get() = (net / questions.coerceAtLeast(1)).toFloat().coerceIn(0f, 1f)
    val difference: Double? get() = previousNet?.let { net - it }
}

data class TopicPriority(
    val key: String,
    val label: String,
    val lessonKey: String,
    val lessonName: String,
    val wrong: Int,
    val blank: Int,
    val recordedExams: Int,
    val mostRecentExamId: Long,
    val commonReason: String,
    val mostRecentDate: Long
) {
    val total: Int get() = wrong + blank
    val recurring: Boolean get() = recordedExams >= 2
}

data class PaceInsight(
    val timedExamCount: Int,
    val averageDurationSeconds: Int,
    val officialDurationSeconds: Int,
    val netPerMinute: Double,
    val secondsPerQuestion: Double,
    val lessonAverageSeconds: Map<String, Int> = emptyMap()
) {
    val averageSeconds: Int get() = averageDurationSeconds
    val averageMinutes: Double get() = averageDurationSeconds / 60.0
    val officialMinutes: Int get() = officialDurationSeconds / 60
}

data class ContextBucket(
    val label: String,
    val count: Int,
    val averageNet: Double
)

data class ContextInsight(
    val byDifficulty: List<ContextBucket> = emptyList(),
    val byMood: List<ContextBucket> = emptyList()
) {
    val difficultyAverages: Map<String, Double> get() = byDifficulty.associate { it.label to it.averageNet }
    val moodAverages: Map<String, Double> get() = byMood.associate { it.label to it.averageNet }
}

data class AnalysisSnapshot(
    val scope: AnalysisScope,
    val history: List<ExamRecord>, // oldest to newest
    val recent: List<ExamRecord>, // newest first
    val last: ExamRecord?,
    val average: Double?,
    val previousAverage: Double?,
    val minNet: Double?,
    val maxNet: Double?,
    val subjectInsights: List<SubjectInsight>,
    val subjectSource: ExamRecord?,
    val priorities: List<TopicPriority>,
    val coverageExams: Int,
    val latestTaggedExams: Int,
    val paceInsight: PaceInsight? = null,
    val contextInsight: ContextInsight? = null
) {
    val lastFive: List<ExamRecord> get() = history.takeLast(5)
    val trendDelta: Double? get() =
        if (average != null && previousAverage != null) average - previousAverage else null
    val mostRecentDelta: Double? get() =
        if (history.size >= 2) history.last().net - history[history.lastIndex - 1].net else null
    val questionLimit: Int get() =
        if (scope.category == "Genel") {
            if (scope.examType == "TYT") 120 else 80
        } else last?.let { it.correct + it.wrong + it.blank } ?: 0
    val averageSeconds: Int get() = paceInsight?.averageDurationSeconds ?: 0
}

object AnalysisEngine {
    fun scopes(exams: List<ExamRecord>, category: String): List<AnalysisScope> {
        val within = exams.filter { it.category == category }
        if (category == "Branş") {
            return within.filter { it.subject.isNotBlank() }
                .sortedWith(compareByDescending<ExamRecord> { it.examDate }.thenByDescending { it.createdAt })
                .distinctBy { it.examType + "|" + it.subject.trim().lowercase(Locale.forLanguageTag("tr-TR")) }
                .map { AnalysisScope(category, it.examType, it.subject) }
        }
        val choices = listOf(AnalysisScope(category, "TYT")) +
            listOf("SAY", "EA", "SÖZ").map { AnalysisScope(category, "AYT", it) } +
            listOf(AnalysisScope(category, "YDT"))
        val extraTracks = within.filter { it.examType == "AYT" }
            .map { it.track }.distinct()
            .filter { it !in listOf("SAY", "EA", "SÖZ") }
            .map { AnalysisScope(category, "AYT", it) }
        return choices + extraTracks
    }

    fun availableScopes(exams: List<ExamRecord>, category: String): List<AnalysisScope> =
        scopes(exams, category)

    fun analyze(exams: List<ExamRecord>, scope: AnalysisScope): AnalysisSnapshot {
        val history = exams.filter(scope::contains)
            .sortedWith(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt }.thenBy { it.id })
        val recent = history.asReversed().take(5)
        val last = history.lastOrNull()
        // Use two non-overlapping windows.
        // For 4 exams (A9 fix): 2+2 window. For >=5 exams: last 3 vs prior 2..3.
        val (newerWindow, olderWindow) = if (history.size == 4) {
            history.takeLast(2) to history.dropLast(2).takeLast(2)
        } else {
            history.takeLast(3) to history.dropLast(3).takeLast(3)
        }
        val movingAverage = if (newerWindow.isNotEmpty()) newerWindow.map { it.net }.average() else null
        val oldAverage = if (newerWindow.size >= 2 && olderWindow.size >= 2)
            olderWindow.map { it.net }.average() else null

        val lessonAvgSec = computeLessonAverageSeconds(history, scope.examType)
        val lastWithParts = history.lastOrNull { it.parts.isNotEmpty() }
        val priorWithParts = if (lastWithParts != null)
            history.dropLastWhile { it.id != lastWithParts.id }.dropLast(1)
                .lastOrNull { it.parts.isNotEmpty() } else null
        val subjects = lastWithParts?.let {
            buildSubjectInsights(it, priorWithParts, lessonAvgSec)
        }.orEmpty()

        val coverage = recent.count { it.parts.isNotEmpty() }
        val topicsExams = recent.count { it.topicIssues.isNotEmpty() }
        val priorities = buildPriorities(recent)
        val questionLimit = if (scope.category == "Genel") {
            if (scope.examType == "TYT") 120 else 80
        } else last?.let { it.correct + it.wrong + it.blank } ?: 0
        val pace = buildPaceInsight(history, scope, questionLimit, lessonAvgSec)
        val context = buildContextInsight(history)

        return AnalysisSnapshot(
            scope = scope,
            history = history,
            recent = recent,
            last = last,
            average = movingAverage,
            previousAverage = oldAverage,
            minNet = recent.minOfOrNull { it.net },
            maxNet = recent.maxOfOrNull { it.net },
            subjectInsights = subjects,
            subjectSource = lastWithParts,
            priorities = priorities,
            coverageExams = coverage,
            latestTaggedExams = topicsExams,
            paceInsight = pace,
            contextInsight = context
        )
    }

    private fun groupId(examType: String, item: SubjectScore): String {
        if (examType == "AYT" || examType == "YDT") return item.key
        return when (item.key) {
            "tyt_turkce" -> "Türkçe"
            "tyt_sosyal", "tyt_tarih", "tyt_cografya", "tyt_cog", "tyt_felsefe", "tyt_fel", "tyt_din" -> "Sosyal"
            "tyt_matematik", "tyt_mat", "tyt_geo" -> "Matematik"
            "tyt_fen", "tyt_fizik", "tyt_fiz", "tyt_kimya", "tyt_kim", "tyt_biyoloji", "tyt_biyo" -> "Fen"
            else -> item.key
        }
    }

    private fun tytSubOrder(key: String): Int = when (key) {
        "tyt_turkce" -> 0
        "tyt_tarih" -> 1
        "tyt_cografya", "tyt_cog" -> 2
        "tyt_felsefe", "tyt_fel" -> 3
        "tyt_din" -> 4
        "tyt_mat" -> 5
        "tyt_geo" -> 6
        "tyt_fizik", "tyt_fiz" -> 7
        "tyt_kimya", "tyt_kim" -> 8
        "tyt_biyoloji", "tyt_biyo" -> 9
        else -> 10
    }

    private fun isGranularTytSubKey(key: String): Boolean = key in setOf(
        "tyt_tarih", "tyt_cografya", "tyt_cog", "tyt_felsefe", "tyt_fel", "tyt_din",
        "tyt_mat", "tyt_geo",
        "tyt_fizik", "tyt_fiz", "tyt_kimya", "tyt_kim", "tyt_biyoloji", "tyt_biyo"
    )

    private fun buildSubjectInsights(
        last: ExamRecord,
        previous: ExamRecord?,
        lessonAvgSec: Map<String, Int>
    ): List<SubjectInsight> {
        val prevByGroup = previous?.parts.orEmpty().groupBy { groupId(last.examType, it) }
            .mapValues { (_, values) -> values.sumOf { it.net } }
        val prevByKey = previous?.parts.orEmpty().associate { it.key to it.net }
        val aytTemplateOrder = if (last.examType == "AYT") {
            ExamStructure.subjects("AYT", last.track).mapIndexed { idx, t -> t.key to idx }.toMap()
        } else emptyMap()

        return last.parts.groupBy { groupId(last.examType, it) }.map { (key, values) ->
            val groupName = if (last.examType == "TYT") when (key) {
                "Sosyal" -> "Sosyal Bilimler"
                "Fen" -> "Fen Bilimleri"
                else -> key
            } else values.first().title

            val subSubjects = if (last.examType == "TYT" && values.any { isGranularTytSubKey(it.key) }) {
                values.sortedBy { tytSubOrder(it.key) }.map { part ->
                    val partSec = lessonAvgSec[part.key]?.takeIf { it > 0 }
                        ?: last.lessonDurationsSec[part.key]?.takeIf { it > 0 }
                        ?: 0
                    SubjectInsight(
                        name = part.title,
                        questions = part.questions,
                        correct = part.correct,
                        wrong = part.wrong,
                        blank = part.blank,
                        previousNet = prevByKey[part.key],
                        subSubjects = emptyList(),
                        averageSeconds = partSec
                    )
                }
            } else emptyList()

            val groupSec = values.sumOf { part ->
                lessonAvgSec[part.key]?.takeIf { it > 0 }
                    ?: last.lessonDurationsSec[part.key]?.takeIf { it > 0 }
                    ?: 0
            }.let { sum ->
                if (sum > 0) sum else lessonAvgSec[key] ?: 0
            }

            SubjectInsight(
                name = groupName,
                questions = values.sumOf { it.questions },
                correct = values.sumOf { it.correct },
                wrong = values.sumOf { it.wrong },
                blank = values.sumOf { it.blank },
                previousNet = prevByGroup[key],
                subSubjects = subSubjects,
                averageSeconds = groupSec
            )
        }.sortedWith(
            if (last.examType == "TYT") {
                compareBy<SubjectInsight> {
                    when (it.name) {
                        "Türkçe" -> 0
                        "Sosyal Bilimler" -> 1
                        "Matematik", "Temel Matematik" -> 2
                        "Fen Bilimleri" -> 3
                        else -> 4
                    }
                }.thenBy { it.name }
            } else if (last.examType == "AYT") {
                val titleOrder = ExamStructure.subjects("AYT", last.track)
                    .mapIndexed { idx, t -> t.title to idx }.toMap()
                compareBy<SubjectInsight> { insight ->
                    titleOrder[insight.name]
                        ?: aytTemplateOrder.entries.firstOrNull { (k, _) ->
                            last.parts.any { it.key == k && it.title == insight.name }
                        }?.value
                        ?: Int.MAX_VALUE
                }
            } else {
                compareBy { 0 }
            }
        )
    }

    private fun computeLessonAverageSeconds(
        history: List<ExamRecord>,
        examType: String
    ): Map<String, Int> {
        val byKey = linkedMapOf<String, MutableList<Int>>()
        history.forEach { exam ->
            exam.lessonDurationsSec.forEach { (key, sec) ->
                if (sec > 0) {
                    byKey.getOrPut(key) { mutableListOf() }.add(sec)
                }
            }
            if (examType == "YDT" && exam.durationSeconds > 0 && "ydt_dil" !in exam.lessonDurationsSec) {
                byKey.getOrPut("ydt_dil") { mutableListOf() }.add(exam.durationSeconds)
            }
        }
        return byKey.mapValues { (_, list) -> list.average().roundToInt() }
    }

    private fun buildPaceInsight(
        history: List<ExamRecord>,
        scope: AnalysisScope,
        questionLimit: Int,
        lessonAvgSec: Map<String, Int>
    ): PaceInsight? {
        val timed = history.filter { it.durationSeconds > 0 }
        if (timed.isEmpty()) return null
        val avgSec = timed.map { it.durationSeconds }.average().roundToInt()
        val avgNet = timed.map { it.net }.average()
        val officialSec = ExamStructure.officialDurationMinutes(scope.examType) * 60
        val netPerMinute = if (avgSec > 0) avgNet / (avgSec / 60.0) else 0.0
        val secPerQ = if (questionLimit > 0) avgSec.toDouble() / questionLimit else 0.0
        return PaceInsight(
            timedExamCount = timed.size,
            averageDurationSeconds = avgSec,
            officialDurationSeconds = officialSec,
            netPerMinute = netPerMinute,
            secondsPerQuestion = secPerQ,
            lessonAverageSeconds = lessonAvgSec
        )
    }

    private fun buildContextInsight(history: List<ExamRecord>): ContextInsight? {
        if (history.isEmpty()) return null
        val difficultyOrder = listOf("Kolay", "Orta-Kolay", "Orta", "Orta-Zor", "Zor")
        val byDiff = history
            .filter { it.difficulty.isNotBlank() && it.difficulty != "Belirtilmedi" }
            .groupBy { it.difficulty }
            .map { (diff, items) ->
                ContextBucket(diff, items.size, items.map { it.net }.average())
            }
            .sortedWith(compareBy<ContextBucket> {
                val idx = difficultyOrder.indexOf(it.label)
                if (idx >= 0) idx else Int.MAX_VALUE
            }.thenBy { it.label })

        val byMood = history
            .filter { it.mood.isNotBlank() }
            .groupBy { it.mood }
            .map { (mood, items) ->
                ContextBucket(mood, items.size, items.map { it.net }.average())
            }
            .sortedByDescending { it.count }

        if (byDiff.isEmpty() && byMood.isEmpty()) return null
        return ContextInsight(byDifficulty = byDiff, byMood = byMood)
    }

    private fun topicKey(issue: ExamTopicIssue): String {
        val norm = Normalizer.normalize(
            issue.topic.trim().lowercase(Locale.forLanguageTag("tr-TR")).replace('ı', 'i'),
            Normalizer.Form.NFD
        ).replace(Regex("[\\u0300-\\u036f]"), "")
            .replace(Regex("[^a-z0-9]+"), " ").trim()
        return issue.lessonKey + "|" + norm
    }

    /**
     * Take at most five comparable recent exams. Sum actual marked wrong/blank
     * counts; don't infer untagged mistakes. Distinct exam IDs decide whether
     * a topic reoccurred. Nothing here estimates a future YKS score or rank.
     */
    fun buildPriorities(newestFirst: List<ExamRecord>): List<TopicPriority> {
        data class Seen(val exam: ExamRecord, val issue: ExamTopicIssue)
        val grouped = mutableMapOf<String, MutableList<Seen>>()
        newestFirst.take(5).forEach { exam ->
            exam.topicIssues.forEach { issue ->
                if (issue.count > 0 && issue.topic.isNotBlank() &&
                    issue.kind in listOf("Yanlış", "Boş")) {
                    grouped.getOrPut(topicKey(issue)) { mutableListOf() }.add(Seen(exam, issue))
                }
            }
        }
        return grouped.map { (key, observations) ->
            val latest = observations.maxWith(
                compareBy<Seen> { it.exam.examDate }.thenBy { it.exam.createdAt }
            )
            val reason = observations.map { it.issue.reason }
                .filter { it != "Belirtilmedi" && it.isNotBlank() }
                .groupingBy { it }.eachCount()
                .maxByOrNull { it.value }?.key ?: "Belirtilmedi"
            TopicPriority(
                key = key, label = latest.issue.topic,
                lessonKey = latest.issue.lessonKey,
                lessonName = latest.issue.lessonName,
                wrong = observations.filter { it.issue.kind == "Yanlış" }.sumOf { it.issue.count },
                blank = observations.filter { it.issue.kind == "Boş" }.sumOf { it.issue.count },
                recordedExams = observations.map { it.exam.id }.distinct().size,
                mostRecentExamId = latest.exam.id,
                commonReason = reason, mostRecentDate = latest.exam.examDate
            )
        }.sortedWith(compareByDescending<TopicPriority> { it.recordedExams }
            .thenByDescending { it.wrong * 1.25 + it.blank }
            .thenByDescending { it.mostRecentDate }
            .thenBy { it.label })
    }
}
