package com.denemelab.preview

/** Net deficit against all available questions being correct, not a prediction. */
data class TopicExamEvidence(val examId: Long, val examName: String, val publisher: String,
    val date: Long, val wrong: Int, val blank: Int, val correct: Int?)
data class NetLossTopic(val key: String, val lesson: String, val topic: String,
    val evidence: List<TopicExamEvidence>, val wrongStreak: Int, val blankStreak: Int) {
    val wrong get() = evidence.sumOf { it.wrong }
    val blank get() = evidence.sumOf { it.blank }
    val loss get() = wrong * 1.25 + blank
    val affectedExams get() = evidence.count { it.wrong + it.blank > 0 }
    val observedCorrect get() = evidence.sumOf { it.correct ?: 0 }
    val observedQuestions get() = evidence.filter { it.correct != null }.sumOf { it.correct!! + it.wrong + it.blank }
    val observedExams get() = evidence.count { it.correct != null }
    val wrongExams get() = evidence.count { it.wrong > 0 }
    val blankExams get() = evidence.count { it.blank > 0 }
    val strong get() = observedExams >= 2 && observedQuestions >= 5 &&
        evidence.all { it.wrong + it.blank == 0 }
}
data class LessonNetLoss(val key: String, val title: String, val exams: Int, val correct: Int,
    val wrong: Int, val blank: Int, val topics: List<NetLossTopic>) {
    val loss get() = wrong * 1.25 + blank
    val taggedLoss get() = topics.sumOf { it.loss }
    val unknownLoss get() = (loss - taggedLoss).coerceAtLeast(0.0)
}
data class NetLossReport(val examCount: Int, val lessons: List<LessonNetLoss>,
    val totalLoss: Double, val unknownLessonLoss: Double) {
    val topics get() = lessons.flatMap { it.topics }.sortedWith(compareByDescending<NetLossTopic> { it.loss }
        .thenByDescending { it.affectedExams }.thenBy { it.topic })
    val recurring get() = topics.filter { it.affectedExams >= 2 }.sortedWith(
        compareByDescending<NetLossTopic> { maxOf(it.wrongStreak,it.blankStreak) }
            .thenByDescending { it.affectedExams }.thenByDescending { it.loss })
    val strengths get() = topics.filter { it.strong }.sortedByDescending { it.observedQuestions }
}

object NetLossIntelligence {
    private data class LessonEvidence(val exam: ExamRecord, val part: SubjectScore,
        val topics: List<Pair<String,TopicExamEvidence>>)
    fun analyze(history: List<ExamRecord>, scope: AnalysisScope, limit: Int): NetLossReport {
        require(limit > 0)
        val recent=history.filter { scope.contains(it) &&
            ExamRules.validCounts(it.category,it.examType,it.subject,it.correct,it.wrong,it.blank) }
            .distinctBy { it.id }.sortedWith(compareBy<ExamRecord>{it.examDate}.thenBy{it.createdAt}.thenBy{it.id})
            .takeLast(limit)
        val evidence=recent.flatMap { exam ->
            val parts=if(exam.category=="Branş") listOf(SubjectScore("branch",exam.subject,
                exam.correct+exam.wrong+exam.blank,exam.correct,exam.wrong))
            else if(ExamStructure.valid(exam.parts,exam.examType,exam.track) &&
                ExamStructure.correct(exam.parts)==exam.correct && ExamStructure.wrong(exam.parts)==exam.wrong &&
                ExamStructure.blank(exam.parts)==exam.blank) exam.parts else emptyList()
            parts.map { part -> LessonEvidence(exam,part,topicEvidence(exam,part)) }
        }
        val lessons=evidence.groupBy { it.part.key }.map { (key,rows) ->
            val topics=rows.flatMap { it.topics }.groupBy { TopicAnalyticsV3.normalize(it.first) }.map { (_,items) ->
                val observations=items.map { it.second }.sortedWith(compareBy<TopicExamEvidence>{it.date}.thenBy{it.examId})
                val byExam=observations.associateBy { it.examId }
                // A missing/unlabelled exam breaks the verified consecutive streak.
                fun streak(wrong:Boolean)=recent.asReversed().takeWhile { e ->
                    byExam[e.id]?.let { if(wrong) it.wrong>0 else it.blank>0 } == true
                }.size
                NetLossTopic(key,rows.last().part.title,items.last().first,observations,streak(true),streak(false))
            }.sortedByDescending { it.loss }
            LessonNetLoss(key,rows.last().part.title,rows.size,rows.sumOf { it.part.correct },
                rows.sumOf { it.part.wrong },rows.sumOf { it.part.blank },topics)
        }.sortedByDescending { it.loss }
        val total=recent.sumOf { it.wrong*1.25+it.blank }
        return NetLossReport(recent.size,lessons,total,(total-lessons.sumOf { it.loss }).coerceAtLeast(0.0))
    }

    /** Do not add issue counts on top of outcomes: these are two views of the same questions. */
    private fun topicEvidence(exam:ExamRecord,part:SubjectScore):List<Pair<String,TopicExamEvidence>> {
        val issues=exam.topicIssues.filter { it.lessonKey==part.key && it.topic.isNotBlank() &&
            it.kind in listOf("Yanlış","Boş") && it.count>0 }.groupBy { TopicAnalyticsV3.normalize(it.topic) }
        val outcomes=exam.topicOutcomes.filter { it.lessonKey==part.key && it.topic.isNotBlank() &&
            it.correct>=0 && it.wrong>=0 && it.blank>=0 && it.questions>0 }.groupBy { TopicAnalyticsV3.normalize(it.topic) }
        val result=(issues.keys+outcomes.keys).mapNotNull { key ->
            val error=issues[key].orEmpty()
            val observed=outcomes[key].orEmpty().distinctBy { Triple(it.correct,it.wrong,it.blank) }
            if(observed.size>1) return@mapNotNull null
            val outcome=observed.singleOrNull()
            val wrong=error.filter { it.kind=="Yanlış" }.sumOf { it.count }
            val blank=error.filter { it.kind=="Boş" }.sumOf { it.count }
            if(outcome!=null && error.isNotEmpty() &&
                ((wrong>0 && wrong!=outcome.wrong)||(blank>0 && blank!=outcome.blank))) return@mapNotNull null
            val title=outcome?.topic ?: error.first().topic
            title to TopicExamEvidence(exam.id,exam.name,exam.publisher,exam.examDate,
                outcome?.wrong ?: wrong,outcome?.blank ?: blank,outcome?.correct)
        }
        if(result.sumOf { it.second.wrong }>part.wrong || result.sumOf { it.second.blank }>part.blank ||
            result.sumOf { it.second.correct ?: 0 }>part.correct) return emptyList()
        return result
    }
}
