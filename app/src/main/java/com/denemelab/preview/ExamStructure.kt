package com.denemelab.preview

/**
 * 2026 ÖSYM YKS test structure. AYT is entered as an 80-question
 * score-type subset, NOT falsely described as the entire AYT booklet
 * (which contains 160 questions). Net = correct - wrong/4.
 *
 * Edebiyat-Sosyal 1, Fen and Sosyal 2 are split into actual subtests
 * to make individual weaknesses visible. YDT (80 questions) is modeled as
 * its own examType ("YDT"); unsupported combinations are deliberately not
 * silently scored.
 */
data class SubjectTemplate(
    val key: String,
    val title: String,
    val questions: Int
)

data class SubjectScore(
    val key: String,
    val title: String,
    val questions: Int,
    val correct: Int,
    val wrong: Int
) {
    val blank: Int get() = questions - correct - wrong
    val net: Double get() = ExamRules.net(correct, wrong)
}

object ExamStructure {
    val tyt: List<SubjectTemplate> = listOf(
        SubjectTemplate("tyt_turkce", "Türkçe", 40),
        SubjectTemplate("tyt_sosyal", "Sosyal Bilimler", 20),
        SubjectTemplate("tyt_matematik", "Temel Matematik", 40),
        SubjectTemplate("tyt_fen", "Fen Bilimleri", 20)
    )
    /** Detailed TYT layout used for new entries. Old four-group TYT data
     * remains valid and visible, preventing migration data loss. */
    val tytDetailed = listOf(
        SubjectTemplate("tyt_turkce", "Türkçe", 40),
        SubjectTemplate("tyt_tarih", "Tarih", 5),
        SubjectTemplate("tyt_cografya", "Coğrafya", 5),
        SubjectTemplate("tyt_felsefe", "Felsefe", 5),
        SubjectTemplate("tyt_din", "Din / Ek Felsefe", 5),
        SubjectTemplate("tyt_mat", "Matematik", 30),
        SubjectTemplate("tyt_geo", "Geometri", 10),
        SubjectTemplate("tyt_fizik", "Fizik", 7),
        SubjectTemplate("tyt_kimya", "Kimya", 7),
        SubjectTemplate("tyt_biyoloji", "Biyoloji", 6)
    )
    val ydt: List<SubjectTemplate> = listOf(
        SubjectTemplate("ydt_dil", "Yabancı Dil (YDT)", 80)
    )
    fun subjectsForEntry(examType: String, track: String): List<SubjectTemplate> =
        if (examType == "TYT") tytDetailed else subjects(examType, track)
    fun groupName(examType: String, key: String): String = when {
        examType == "YDT" -> "Yabancı Dil (YDT)"
        examType != "TYT" -> "AYT Alan Dersleri"
        key == "tyt_turkce" -> "Türkçe"
        key in listOf("tyt_sosyal", "tyt_tarih", "tyt_cografya", "tyt_felsefe", "tyt_din") -> "Sosyal Bilimler"
        key in listOf("tyt_matematik", "tyt_mat", "tyt_geo") -> "Matematik"
        else -> "Fen Bilimleri"
    }
    fun officialDurationMinutes(examType: String): Int = when (examType) {
        "TYT" -> 165
        "AYT" -> 180
        "YDT" -> 120
        else -> 40
    }
    private val mat = SubjectTemplate("ayt_mat", "Matematik", 40)
    private val physics = SubjectTemplate("ayt_fiz", "Fizik", 14)
    private val chemistry = SubjectTemplate("ayt_kim", "Kimya", 13)
    private val biology = SubjectTemplate("ayt_biy", "Biyoloji", 13)
    private val literature = SubjectTemplate("ayt_edeb", "Türk Dili ve Edebiyatı", 24)
    private val history1 = SubjectTemplate("ayt_tar1", "Tarih-1", 10)
    private val geography1 = SubjectTemplate("ayt_cog1", "Coğrafya-1", 6)
    private val history2 = SubjectTemplate("ayt_tar2", "Tarih-2", 11)
    private val geography2 = SubjectTemplate("ayt_cog2", "Coğrafya-2", 11)
    private val philosophy = SubjectTemplate("ayt_fels", "Felsefe Grubu", 12)
    private val religion = SubjectTemplate("ayt_din", "Din / Ek Felsefe", 6)

    fun subjects(examType: String, track: String): List<SubjectTemplate> = when (examType) {
        "TYT" -> tyt
        "AYT" -> when (track) {
            "SAY" -> listOf(mat, physics, chemistry, biology)
            "EA" -> listOf(mat, literature, history1, geography1)
            "SÖZ" -> listOf(literature, history1, geography1, history2, geography2, philosophy, religion)
            else -> emptyList()
        }
        "YDT" -> ydt
        else -> emptyList()
    }

    fun valid(scores: List<SubjectScore>, examType: String, track: String): Boolean {
        val standard = subjects(examType, track)
        val detailed = if (examType == "TYT") tytDetailed else emptyList()
        val required = when {
            standard.size == scores.size -> standard
            detailed.size == scores.size -> detailed
            else -> emptyList()
        }
        if (required.isEmpty()) return false
        return required.zip(scores).all { (template, value) ->
            value.key == template.key &&
                value.title == template.title &&
                value.questions == template.questions &&
                value.correct >= 0 && value.wrong >= 0 &&
                value.correct.toLong() + value.wrong.toLong() <= template.questions
        }
    }

    fun correct(scores: List<SubjectScore>): Int = scores.sumOf { it.correct }
    fun wrong(scores: List<SubjectScore>): Int = scores.sumOf { it.wrong }
    fun blank(scores: List<SubjectScore>): Int = scores.sumOf { it.blank }
    fun net(scores: List<SubjectScore>): Double = scores.sumOf { it.net }

    fun comparable(first: ExamRecord, second: ExamRecord): Boolean {
        if (first.category != second.category || first.examType != second.examType) return false
        if (first.category == "Branş")
            return first.subject.trim().equals(second.subject.trim(), ignoreCase = true)
        return first.examType != "AYT" || first.track == second.track
    }
}
