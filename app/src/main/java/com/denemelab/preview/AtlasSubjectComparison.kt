package com.denemelab.preview

data class AtlasSubjectDifference(val label: String, val actual: Double, val reference: Double) {
    val delta: Double get() = actual - reference
}

object AtlasSubjectComparison {
    private data class Group(val label: String, val keys: List<String>, val max: Int)
    private val tyt = listOf(
        Group("TYT Türkçe", listOf("tyt_turkce"), 40),
        Group("TYT Sosyal", listOf("tyt_sosyal","tyt_tarih","tyt_cografya","tyt_felsefe","tyt_din"), 20),
        Group("TYT Matematik", listOf("tyt_matematik","tyt_mat","tyt_geo"), 40),
        Group("TYT Fen", listOf("tyt_fen","tyt_fizik","tyt_kimya","tyt_biyoloji"), 20)
    )
    private val mat = Group("AYT Matematik", listOf("ayt_mat"), 40)
    private val verbal1 = listOf(
        Group("AYT Edebiyat", listOf("ayt_edeb"), 24),
        Group("AYT Tarih 1", listOf("ayt_tar1"), 10),
        Group("AYT Coğrafya 1", listOf("ayt_cog1"), 6)
    )
    private fun groups(type: String): List<Group> = when (type) {
        "TYT" -> tyt
        "SAY" -> listOf(mat, Group("AYT Fizik", listOf("ayt_fiz"), 14),
            Group("AYT Kimya", listOf("ayt_kim"), 13), Group("AYT Biyoloji", listOf("ayt_biy"), 13))
        "EA" -> listOf(mat) + verbal1
        "SÖZ" -> verbal1 + listOf(Group("AYT Tarih 2", listOf("ayt_tar2"), 11),
            Group("AYT Coğrafya 2", listOf("ayt_cog2"), 11),
            Group("AYT Felsefe", listOf("ayt_fels"), 12), Group("AYT Din", listOf("ayt_din"), 6))
        "DİL" -> listOf(Group("YDT Dil", listOf("ydt_dil"), 80))
        else -> emptyList()
    }
    private fun reference(group: Group, atlas: AtlasNet): Double? =
        atlas.nets[group.label]?.takeIf { it.isFinite() && it in -group.max / 4.0..group.max.toDouble() }

    fun total(atlas: AtlasNet?, type: String): Double? {
        if (atlas == null || atlas.year <= 0) return null
        val required = groups(type)
        if (required.isEmpty()) return null
        val values = required.map { reference(it, atlas) ?: return null }
        return values.sum()
    }

    fun compare(exam: ExamRecord?, atlas: AtlasNet?, type: String): List<AtlasSubjectDifference> {
        if (exam == null || atlas == null || atlas.year <= 0) return emptyList()
        val expectedExam = when(type) { "TYT" -> "TYT"; "DİL" -> "YDT"; else -> "AYT" }
        if (exam.category != "Genel" || exam.examType != expectedExam ||
            (expectedExam == "AYT" && exam.track != type)) return emptyList()
        if (!ExamStructure.valid(exam.parts, exam.examType, exam.track) ||
            ExamStructure.correct(exam.parts) != exam.correct ||
            ExamStructure.wrong(exam.parts) != exam.wrong ||
            ExamStructure.blank(exam.parts) != exam.blank) return emptyList()
        return groups(type).mapNotNull { group ->
            val ref = reference(group, atlas) ?: return@mapNotNull null
            val observed = exam.parts.filter { it.key in group.keys }
            if (observed.sumOf { it.questions } != group.max) return@mapNotNull null
            AtlasSubjectDifference(group.label, observed.sumOf { it.net }, ref)
        }
    }
}
