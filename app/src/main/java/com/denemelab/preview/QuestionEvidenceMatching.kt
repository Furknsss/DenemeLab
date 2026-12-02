package com.denemelab.preview

data class EvidenceSection(val key: String, val title: String, val count: Int, val correct: Int, val wrong: Int)
data class EvidenceAnswer(val number: Int, val key: Char, val marked: Char) {
    val outcome: String get() = if (marked == '-') "Boş" else if (key == marked) "Doğru" else "Yanlış"
}

object QuestionEvidenceMatching {
    fun sections(exam: ExamRecord): List<EvidenceSection> {
        if (exam.category == "Branş") return listOf(EvidenceSection("branch", exam.subject,
            exam.correct + exam.wrong + exam.blank, exam.correct, exam.wrong))
        // Only use complete, internally consistent recorded lesson totals.
        if (!ExamStructure.valid(exam.parts, exam.examType, exam.track) ||
            ExamStructure.correct(exam.parts) != exam.correct || ExamStructure.wrong(exam.parts) != exam.wrong ||
            ExamStructure.blank(exam.parts) != exam.blank) return emptyList()
        if (exam.examType == "TYT") {
            return ExamStructure.tyt.map { template ->
                val keys = when(template.key) {
                    "tyt_turkce" -> listOf("tyt_turkce")
                    "tyt_sosyal" -> listOf("tyt_sosyal","tyt_tarih","tyt_cografya","tyt_felsefe","tyt_din")
                    "tyt_matematik" -> listOf("tyt_matematik","tyt_mat","tyt_geo")
                    else -> listOf("tyt_fen","tyt_fizik","tyt_kimya","tyt_biyoloji")
                }
                val parts = exam.parts.filter { it.key in keys }
                EvidenceSection(template.key, template.title, template.questions, parts.sumOf { it.correct }, parts.sumOf { it.wrong })
            }
        }
        return exam.parts.map { EvidenceSection(it.key,it.title,it.questions,it.correct,it.wrong) }
    }

    fun normalizeAnswers(raw: String, allowBlank: Boolean): String? {
        val value = raw.uppercase(java.util.Locale.ROOT).filterNot { it.isWhitespace() || it == ',' || it == '|' }
        if (value.any { it !in "ABCDE" && !(allowBlank && it == '-') }) return null
        return value
    }

    fun match(section: EvidenceSection, first: Int, keyRaw: String, markedRaw: String): List<EvidenceAnswer> {
        require(first in 1..160 && section.count in 1..120 && first + section.count <= 161) { "Soru numarası aralığı geçersiz." }
        val key = requireNotNull(normalizeAnswers(keyRaw,false)) { "Cevap anahtarında yalnızca A–E kullanılabilir." }
        val marked = requireNotNull(normalizeAnswers(markedRaw,true)) { "Öğrenci cevaplarında A–E ve boş için - kullan." }
        require(key.length == section.count && marked.length == section.count) { "Cevap sayısı dersin soru sayısıyla aynı olmalı." }
        val rows = key.indices.map { EvidenceAnswer(first + it,key[it],marked[it]) }
        require(rows.count { it.outcome == "Doğru" } == section.correct &&
            rows.count { it.outcome == "Yanlış" } == section.wrong) {
            "Soru bazlı sonuçlar kayıtlı karne toplamıyla uyuşmuyor; eşleştirme durduruldu."
        }
        return rows
    }

    /** Suggestions only: literal curriculum labels found in the crop text. */
    fun topicCandidates(section: EvidenceSection, text: String): List<String> {
        val keys = when(section.key) {
            "tyt_matematik" -> listOf("tyt_mat","tyt_geo")
            "tyt_sosyal" -> listOf("tyt_tarih","tyt_cografya","tyt_felsefe","tyt_din")
            "tyt_fen" -> listOf("tyt_fizik","tyt_kimya","tyt_biyoloji")
            else -> listOf(section.key)
        }
        val normalized = " " + ReportTableParser.normalize(text) + " "
        return keys.flatMap(TopicBreakdown::choices).distinct()
            .filter { it != "Diğer / özel kazanım" && normalized.contains(" " + ReportTableParser.normalize(it) + " ") }
    }

    /** OCR text may contain several sections. Never infer which belongs to the requested lesson. */
    fun candidates(raw: String, count: Int, student: Boolean): List<String> {
        val lines = raw.lines()
        val labels = if(student) listOf("ogrenci cevabi","ogrenci cevaplari","isaretlenen","cevabiniz","cevaplariniz")
            else listOf("cevap anahtari","dogru cevaplar","dogru cevap")
        return lines.flatMapIndexed { i, line ->
            val label = ReportTableParser.normalize(line)
            if (labels.none { label.startsWith(it) }) emptyList() else {
                val after = line.substringAfter(':',"")
                val inline = normalizeAnswers(after, student)?.takeIf { it.length == count }
                if (inline != null) listOf(inline) else if (after.isBlank()) {
                    listOfNotNull(normalizeAnswers(lines.getOrNull(i+1).orEmpty(), student)?.takeIf { it.length == count })
                } else emptyList()
            }
        }.distinct()
    }
}
