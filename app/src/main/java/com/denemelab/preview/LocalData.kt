package com.denemelab.preview

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExamRecord(
    val id: Long,
    val name: String,
    val category: String,
    val examType: String,
    val subject: String,
    val correct: Int,
    val wrong: Int,
    val blank: Int,
    val createdAt: Long,
    val track: String = "",
    val parts: List<SubjectScore> = emptyList(),
    val publisher: String = "",
    val examDate: Long = createdAt,
    val mood: String = "Normal",
    val topicIssues: List<ExamTopicIssue> = emptyList(),
    val source: String = "Manuel",
    val topicOutcomes: List<TopicOutcome> = emptyList(),
    val difficulty: String = "Belirtilmedi",
    val durationSeconds: Int = 0,
    val lessonDurationsSec: Map<String, Int> = emptyMap()
) {
    val net: Double get() = ExamRules.net(correct, wrong)
    val hasSubjectDetails: Boolean get() = parts.isNotEmpty()
}

data class QuestionRecord(
    val id: Long,
    val title: String,
    val subject: String,
    val topic: String,
    val source: String,
    val outcome: String,
    val correctStreak: Int,
    val createdAt: Long,
    val questionImageFile: String = "",
    val solutionImageFile: String = "",
    val note: String = "",
    val reviewStage: Int = 0,
    val nextReviewAt: Long = 0L,
    val lastReviewedAt: Long = 0L
) {
    val completed: Boolean get() = correctStreak >= 2
}

data class TargetRecord(
    val university: String = "",
    val department: String = "",
    val targetRank: String = "",
    val schoolGrade: String = "",
    val programCode: Long = 0L,
    val universityType: String = "",
    val language: String = "",
    val scholarship: String = "",
    val scoreType: String = "",
    val brokenObp: Boolean = false
)

data class StudentProfile(
    val firstName: String = "",
    val surname: String = "",
    val grade: String = "Seçilmedi",
    val pictureUri: String = ""
) {
    val displayName: String get() = firstName.ifBlank { "Öğrenci" }
}


object LocalData {
    private const val PREFS = "denemelab_local_v1"
    private fun preferences(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadExams(context: Context): List<ExamRecord> = runCatching {
        ExamJsonCodec.decode(preferences(context).getString("exams", "[]") ?: "[]")
    }.getOrElse { emptyList() }

    /**
     * Synchronous write allows callers to report a storage failure rather
     * than claiming that a record has been saved before disk persistence.
     * Existing v0.3.x preference key remains unchanged (in-place upgrade).
     */
    @Synchronized
    fun saveExams(context: Context, exams: List<ExamRecord>, expected: List<ExamRecord>? = null): Boolean = runCatching {
        val prefs = preferences(context)
        val before = prefs.getString("exams", "[]") ?: return false
        if (!ExamArchiveIntegrity.isComplete(before) || !ExamArchiveIntegrity.canWrite(exams)) return false
        if (expected != null && ExamJsonCodec.decode(before).sortedBy { it.id } != expected.sortedBy { it.id }) return false
        val after = ExamJsonCodec.encode(exams)
        if (before == after) return true
        prefs.edit()
            .putString(ExamArchiveIntegrity.PREVIOUS_ARCHIVE_KEY, before)
            .putString("exams", after)
            .commit()
    }.getOrDefault(false)

    fun loadQuestions(context: Context): List<QuestionRecord> = runCatching {
        QuestionJsonCodec.decode(preferences(context).getString("questions", "[]") ?: "[]")
    }.getOrElse { emptyList() }

    fun saveQuestions(context: Context, questions: List<QuestionRecord>): Boolean =
        preferences(context).edit().putString("questions", QuestionJsonCodec.encode(questions)).commit()

    fun loadTarget(context: Context): TargetRecord {
        val p = preferences(context)
        return TargetRecord(
            university = p.getString("university", "") ?: "",
            department = p.getString("department", "") ?: "",
            targetRank = p.getString("targetRank", "") ?: "",
            schoolGrade = p.getString("schoolGrade", "") ?: "",
            programCode = p.getLong("programCode", 0L),
            universityType = p.getString("universityType", "") ?: "",
            language = p.getString("language", "") ?: "",
            scholarship = p.getString("scholarship", "") ?: "",
            scoreType = p.getString("scoreType", "") ?: "",
            brokenObp = p.getBoolean("brokenObp", false)
        )
    }

    fun saveTarget(context: Context, target: TargetRecord) {
        preferences(context).edit()
            .putString("university", target.university)
            .putString("department", target.department)
            .putString("targetRank", target.targetRank)
            .putString("schoolGrade", target.schoolGrade)
            .putLong("programCode", target.programCode)
            .putString("universityType", target.universityType)
            .putString("language", target.language)
            .putString("scholarship", target.scholarship)
            .putString("scoreType", target.scoreType)
            .putBoolean("brokenObp", target.brokenObp)
            .apply()
    }

    fun loadProfile(context: Context): StudentProfile {
        val p = preferences(context)
        return StudentProfile(
            firstName = p.getString("studentFirstName", "") ?: "",
            surname = p.getString("studentSurname", "") ?: "",
            grade = p.getString("studentGrade", "Seçilmedi") ?: "Seçilmedi",
            pictureUri = p.getString("studentPictureUri", "") ?: ""
        )
    }

    fun saveProfile(context: Context, profile: StudentProfile) {
        preferences(context).edit()
            .putString("studentFirstName", profile.firstName)
            .putString("studentSurname", profile.surname)
            .putString("studentGrade", profile.grade)
            .putString("studentPictureUri", profile.pictureUri)
            .apply()
    }

    fun reduceMotion(context: Context): Boolean =
        preferences(context).getBoolean("reduceMotion", false)

    fun saveReduceMotion(context: Context, value: Boolean) {
        preferences(context).edit().putBoolean("reduceMotion", value).apply()
    }

    fun date(millis: Long): String = SimpleDateFormat("dd MMM yyyy", Locale("tr", "TR"))
        .format(Date(millis))

    fun month(millis: Long): String = SimpleDateFormat("MMM yyyy", Locale("tr", "TR"))
        .format(Date(millis))

    fun monthKey(millis: Long): String = SimpleDateFormat("yyyy-MM", Locale.ROOT)
        .format(Date(millis))

    fun net(value: Double): String = String.format(Locale("tr", "TR"), "%.2f", value)
}
