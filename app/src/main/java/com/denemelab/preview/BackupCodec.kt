package com.denemelab.preview

import org.json.JSONArray
import org.json.JSONObject

/**
 * Immutable snapshot of all persisted DenemeLab user state for JSON backup & restore.
 */
data class BackupSnapshot(
    val schemaVersion: Int = BackupCodec.CURRENT_SCHEMA_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val appVersion: String = "0.8.0",
    val exams: List<ExamRecord> = emptyList(),
    val questions: List<QuestionRecord> = emptyList(),
    val focusCompletions: List<FocusCompletion> = emptyList(),
    val target: TargetRecord = TargetRecord(),
    val profile: StudentProfile = StudentProfile()
) {
    fun summary(): BackupSummary = BackupSummary(
        schemaVersion = schemaVersion,
        exportedAt = exportedAt,
        examCount = exams.size,
        questionCount = questions.size,
        focusCompletionCount = focusCompletions.size,
        hasTarget = target.university.isNotBlank() || target.department.isNotBlank() || target.programCode > 0L,
        hasProfile = profile.firstName.isNotBlank() || profile.surname.isNotBlank()
    )
}

/**
 * Summary counts returned after exporting or importing a DenemeLab backup.
 */
data class BackupSummary(
    val schemaVersion: Int,
    val exportedAt: Long,
    val examCount: Int,
    val questionCount: Int,
    val focusCompletionCount: Int,
    val hasTarget: Boolean = false,
    val hasProfile: Boolean = false
)

/**
 * Pure-JVM JSON serializer & deserializer for full DenemeLab backups (`BackupSnapshot`).
 *
 * Supports:
 * - Current `v1` schema (`schemaVersion == 1`)
 * - Legacy pre-v1 schema (missing `schemaVersion`, normalized to `schemaVersion = 1`)
 * - Atomic validation: throws [IllegalArgumentException] on blank input, non-object root,
 *   malformed JSON syntax, negative/zero/unsupported `schemaVersion`, or unrecognized payload
 *   missing all known backup sections.
 */
object BackupCodec {
    const val CURRENT_SCHEMA_VERSION: Int = 1
    const val MAX_SUPPORTED_SCHEMA_VERSION: Int = 1

    private val KNOWN_SECTIONS = setOf(
        "schemaVersion",
        "exportedAt",
        "appVersion",
        "exams",
        "questions",
        "focusCompletions",
        "target",
        "profile"
    )

    fun encode(snapshot: BackupSnapshot): String {
        val root = JSONObject()
        root.put("schemaVersion", snapshot.schemaVersion.coerceAtLeast(1))
        root.put("exportedAt", snapshot.exportedAt.coerceAtLeast(0L))
        root.put("appVersion", snapshot.appVersion.ifBlank { "0.8.0" })
        root.put("exams", JSONArray(ExamJsonCodec.encode(snapshot.exams)))
        root.put("questions", JSONArray(QuestionJsonCodec.encode(snapshot.questions)))
        root.put("focusCompletions", JSONArray(FocusJournal.encode(snapshot.focusCompletions)))
        root.put("target", encodeTarget(snapshot.target))
        root.put("profile", encodeProfile(snapshot.profile))
        return root.toString(2)
    }

    @Throws(IllegalArgumentException::class)
    fun decode(json: String): BackupSnapshot {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("Yedek dosyası boş.")
        }
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) {
            throw IllegalArgumentException("Geçersiz yedek formatı: JSON nesnesi bekleniyordu.")
        }

        val root = try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            throw IllegalArgumentException("Yedek dosyası bozuk veya okunamıyor: ${e.message}", e)
        }

        val hasKnownSection = KNOWN_SECTIONS.any { root.has(it) }
        if (!hasKnownSection) {
            throw IllegalArgumentException("Yedek dosyasında tanınan DenemeLab verisi bulunamadı.")
        }

        val schemaVersion = if (root.has("schemaVersion") && !root.isNull("schemaVersion")) {
            val rawVersion = root.optInt("schemaVersion", -1)
            if (rawVersion <= 0) {
                throw IllegalArgumentException("Geçersiz yedek şema sürümü: $rawVersion")
            }
            if (rawVersion > MAX_SUPPORTED_SCHEMA_VERSION) {
                throw IllegalArgumentException("Desteklenmeyen yedek şema sürümü: $rawVersion")
            }
            rawVersion
        } else {
            CURRENT_SCHEMA_VERSION
        }

        val exportedAt = if (root.has("exportedAt") && !root.isNull("exportedAt")) {
            root.optLong("exportedAt", 0L).coerceAtLeast(0L)
        } else 0L

        val appVersion = root.safeString("appVersion", "0.8.0").ifBlank { "0.8.0" }

        val exams = decodeExamsSection(root)
        val questions = decodeQuestionsSection(root)
        val focusCompletions = decodeFocusSection(root)
        val target = decodeTarget(root.optJSONObject("target"))
        val profile = decodeProfile(root.optJSONObject("profile"))

        return BackupSnapshot(
            schemaVersion = schemaVersion,
            exportedAt = exportedAt,
            appVersion = appVersion,
            exams = exams,
            questions = questions,
            focusCompletions = focusCompletions,
            target = target,
            profile = profile
        )
    }

    private fun decodeExamsSection(root: JSONObject): List<ExamRecord> {
        if (!root.has("exams") || root.isNull("exams")) return emptyList()
        val arr = root.optJSONArray("exams")
            ?: throw IllegalArgumentException("Yedek dosyasındaki 'exams' alanı geçerli bir liste değil.")
        return ExamJsonCodec.decode(arr.toString())
    }

    private fun decodeQuestionsSection(root: JSONObject): List<QuestionRecord> {
        if (!root.has("questions") || root.isNull("questions")) return emptyList()
        val arr = root.optJSONArray("questions")
            ?: throw IllegalArgumentException("Yedek dosyasındaki 'questions' alanı geçerli bir liste değil.")
        return QuestionJsonCodec.decode(arr.toString())
    }

    private fun decodeFocusSection(root: JSONObject): List<FocusCompletion> {
        if (!root.has("focusCompletions") || root.isNull("focusCompletions")) return emptyList()
        val arr = root.optJSONArray("focusCompletions")
            ?: throw IllegalArgumentException("Yedek dosyasındaki 'focusCompletions' alanı geçerli bir liste değil.")
        return FocusJournal.decode(arr.toString())
    }

    private fun encodeTarget(target: TargetRecord): JSONObject = JSONObject()
        .put("university", target.university)
        .put("department", target.department)
        .put("targetRank", target.targetRank)
        .put("schoolGrade", target.schoolGrade)
        .put("programCode", target.programCode.coerceAtLeast(0L))
        .put("universityType", target.universityType)
        .put("language", target.language)
        .put("scholarship", target.scholarship)
        .put("scoreType", target.scoreType)
        .put("brokenObp", target.brokenObp)

    private fun decodeTarget(obj: JSONObject?): TargetRecord {
        if (obj == null) return TargetRecord()
        return TargetRecord(
            university = obj.safeString("university"),
            department = obj.safeString("department"),
            targetRank = obj.safeString("targetRank"),
            schoolGrade = obj.safeString("schoolGrade"),
            programCode = obj.safeLong("programCode", 0L).coerceAtLeast(0L),
            universityType = obj.safeString("universityType"),
            language = obj.safeString("language"),
            scholarship = obj.safeString("scholarship"),
            scoreType = obj.safeString("scoreType"),
            brokenObp = obj.safeBoolean("brokenObp", false)
        )
    }

    private fun encodeProfile(profile: StudentProfile): JSONObject = JSONObject()
        .put("firstName", profile.firstName)
        .put("surname", profile.surname)
        .put("grade", profile.grade.ifBlank { "Seçilmedi" })
        .put("pictureUri", safePictureUri(profile.pictureUri))

    private fun decodeProfile(obj: JSONObject?): StudentProfile {
        if (obj == null) return StudentProfile()
        return StudentProfile(
            firstName = obj.safeString("firstName"),
            surname = obj.safeString("surname"),
            grade = obj.safeString("grade", "Seçilmedi").ifBlank { "Seçilmedi" },
            pictureUri = safePictureUri(obj.safeString("pictureUri"))
        )
    }

    private fun JSONObject.safeString(key: String, default: String = ""): String =
        if (!has(key) || isNull(key)) default else optString(key, default)

    private fun JSONObject.safeLong(key: String, default: Long): Long =
        if (!has(key) || isNull(key)) default else optLong(key, default)

    private fun JSONObject.safeBoolean(key: String, default: Boolean): Boolean =
        if (!has(key) || isNull(key)) default else optBoolean(key, default)

    private fun safePictureUri(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.contains("..") || trimmed.contains("\\") || trimmed.contains('\u0000')) return ""
        return trimmed
    }
}
