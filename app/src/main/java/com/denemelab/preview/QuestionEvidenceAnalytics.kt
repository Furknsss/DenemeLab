package com.denemelab.preview

import android.content.Context

/** Verified complete question labels replace, never add to, a lesson's existing topic counts. */
object QuestionEvidenceAnalytics {
    fun outcomesFor(exam:ExamRecord, section:EvidenceSection, evidence:QuestionEvidence):List<TopicOutcome> {
        val rows=evidence.rows
        if(rows.size!=section.count || rows.any { it.crop.topic.isBlank() }) return emptyList()
        val part=if(exam.category=="Branş") SubjectScore("branch",exam.subject,section.count,section.correct,section.wrong)
            else exam.parts.firstOrNull { it.key==section.key }
        val groupedParts=if(part!=null) listOf(part) else if(exam.examType=="TYT")
            exam.parts.filter { p-> when(section.key) {
                "tyt_matematik" -> p.key in listOf("tyt_mat","tyt_geo")
                "tyt_sosyal" -> p.key in listOf("tyt_tarih","tyt_cografya","tyt_felsefe","tyt_din")
                "tyt_fen" -> p.key in listOf("tyt_fizik","tyt_kimya","tyt_biyoloji")
                else -> false
            }} else emptyList()
        if(groupedParts.isEmpty()) return emptyList()
        val assigned=rows.map { row ->
            val candidates=if(groupedParts.size==1) groupedParts else groupedParts.filter { p->
                TopicBreakdown.choices(p.key).any { TopicAnalyticsV3.normalize(it)==TopicAnalyticsV3.normalize(row.crop.topic) }
            }
            val p=candidates.singleOrNull() ?: return emptyList()
            p to row
        }
        for(p in groupedParts) {
            val mine=assigned.filter { it.first.key==p.key }.map { it.second }
            if(mine.size!=p.questions || mine.count { it.answer.outcome=="Doğru" }!=p.correct ||
                mine.count { it.answer.outcome=="Yanlış" }!=p.wrong) return emptyList()
        }
        return assigned.groupBy { (p,row)->p.key to TopicAnalyticsV3.normalize(row.crop.topic) }.values.map { group ->
            val p=group.first().first
            val questions=group.map { it.second }
            TopicOutcome(p.key,p.title,questions.first().crop.topic,
                questions.count { it.answer.outcome=="Doğru" },
                questions.count { it.answer.outcome=="Yanlış" },
                questions.count { it.answer.outcome=="Boş" },"Doğrulanmış soru eşleşmesi")
        }
    }

    fun enrich(context:Context, exam:ExamRecord):ExamRecord {
        val observed=QuestionEvidenceMatching.sections(exam).flatMap { section->
            runCatching { QuestionEvidenceStore.load(context,exam,section)?.let { outcomesFor(exam,section,it) }.orEmpty() }
                .getOrDefault(emptyList())
        }
        if(observed.isEmpty()) return exam
        val keys=observed.map { it.lessonKey }.toSet()
        val issues=observed.flatMap { o->buildList {
            if(o.wrong>0) add(ExamTopicIssue(o.lessonKey,o.lessonName,o.topic,"Yanlış",o.wrong,provenance=o.provenance))
            if(o.blank>0) add(ExamTopicIssue(o.lessonKey,o.lessonName,o.topic,"Boş",o.blank,provenance=o.provenance))
        } }
        return exam.copy(topicOutcomes=exam.topicOutcomes.filterNot { it.lessonKey in keys }+observed,
            topicIssues=exam.topicIssues.filterNot { it.lessonKey in keys }+issues)
    }
}
