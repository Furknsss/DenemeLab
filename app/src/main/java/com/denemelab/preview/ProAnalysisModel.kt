package com.denemelab.preview

import java.util.Locale

/** All comparisons are scoped to the same exam type and track. Branches use a normalized net rate. */
object ProAnalysisModel {
    fun validHistory(exams:List<ExamRecord>, scope:AnalysisScope):List<ExamRecord> =
        exams.filter { scope.contains(it) && ExamRules.validCounts(it.category,it.examType,it.subject,it.correct,it.wrong,it.blank)
            && (it.correct.toLong()+it.wrong+it.blank) in 1L..200L }
            .distinctBy { it.id }.sortedWith(compareBy<ExamRecord>{it.examDate}.thenBy{it.createdAt}.thenBy{it.id})
    fun value(e:ExamRecord):Double = if(e.category=="Branş") 100.0*e.net/(e.correct+e.wrong+e.blank).coerceAtLeast(1) else e.net
    data class Bucket(val label:String,val count:Int,val average:Double,val low:Double,val high:Double)
    fun buckets(history:List<ExamRecord>, selector:(ExamRecord)->String):List<Bucket> =
        history.mapNotNull { e->selector(e).trim().takeIf { it.isNotBlank() && it!="Belirtilmedi" }?.let { it to e } }
            .groupBy { it.first.lowercase(Locale.forLanguageTag("tr-TR")) }
            .values.map { group->
                val values=group.map { value(it.second) }
                Bucket(group.last().first,values.size,values.average(),values.min(),values.max())
            }.sortedWith(compareByDescending<Bucket>{it.count}.thenBy{it.label})
    data class Comparison(val label:String,val a:Double?,val b:Double?) { val delta get()=if(a!=null&&b!=null)b-a else null }
    fun compare(a:ExamRecord,b:ExamRecord):List<Comparison> {
        require(a.id!=b.id && a.category==b.category && a.examType==b.examType)
        require(AnalysisScope(a.category,a.examType,if(a.category=="Branş")a.subject else a.track).contains(b))
        val branch=a.category=="Branş"
        fun rate(e:ExamRecord,n:Int)=if(branch)100.0*n/(e.correct+e.wrong+e.blank).coerceAtLeast(1) else n.toDouble()
        val rows=mutableListOf(Comparison(if(branch)"Net oranı (%)" else "Net",value(a),value(b)),
            Comparison(if(branch)"Doğru oranı (%)" else "Doğru",rate(a,a.correct),rate(b,b.correct)),
            Comparison(if(branch)"Yanlış oranı (%)" else "Yanlış",rate(a,a.wrong),rate(b,b.wrong)),
            Comparison(if(branch)"Boş oranı (%)" else "Boş",rate(a,a.blank),rate(b,b.blank)),
            Comparison("Soru başı süre (sn)",a.durationSeconds.takeIf{it>0}?.toDouble()?.div(a.correct+a.wrong+a.blank),
                b.durationSeconds.takeIf{it>0}?.toDouble()?.div(b.correct+b.wrong+b.blank)))
        if(!branch) {
            fun validParts(e:ExamRecord)=if(ExamStructure.valid(e.parts,e.examType,e.track) &&
                ExamStructure.correct(e.parts)==e.correct && ExamStructure.wrong(e.parts)==e.wrong && ExamStructure.blank(e.parts)==e.blank) e.parts else emptyList()
            val ap=validParts(a); val bp=validParts(b)
            // Four-domain and granular TYT records compare at a shared granularity.
            fun grouped(parts:List<SubjectScore>):List<SubjectScore> {
                if(parts.isEmpty() || parts.size==4)return parts
                return ExamStructure.tyt.mapNotNull { template ->
                    val matching=parts.filter { part -> when(template.key) {
                        "tyt_turkce" -> part.key=="tyt_turkce"
                        "tyt_sosyal" -> part.key in listOf("tyt_tarih","tyt_cografya","tyt_felsefe","tyt_din")
                        "tyt_matematik" -> part.key in listOf("tyt_mat","tyt_geo")
                        "tyt_fen" -> part.key in listOf("tyt_fizik","tyt_kimya","tyt_biyoloji")
                        else -> false
                    } }
                    if(matching.sumOf{it.questions}!=template.questions)null else SubjectScore(template.key,template.title,template.questions,matching.sumOf{it.correct},matching.sumOf{it.wrong})
                }
            }
            val useGroups=a.examType=="TYT" && (ap.size==4 || bp.size==4)
            val x=(if(useGroups)grouped(ap) else ap).associateBy { it.key }
            val y=(if(useGroups)grouped(bp) else bp).associateBy { it.key }
            for(k in x.keys+y.keys) rows.add(Comparison((y[k]?:x[k])!!.title,x[k]?.net,y[k]?.net))
        }
        return rows
    }
    data class HeatCell(val examId:Long,val wrong:Int?,val blank:Int?,val correct:Int?) {
        val known get()=wrong!=null && blank!=null
        val loss get()=if(known)wrong!!*1.25+blank!! else null
    }
    fun heatCells(topic:NetLossTopic,exams:List<ExamRecord>):List<HeatCell> {
        val evidence=topic.evidence.associateBy{it.examId}
        return exams.map { e->val row=evidence[e.id];HeatCell(e.id,row?.wrong,row?.blank,row?.correct) }
    }
    fun taggedLoss(report:NetLossReport):Double=report.lessons.sumOf{it.taggedLoss}.coerceIn(0.0,report.totalLoss)
    fun scenario(report:NetLossReport,percent:Int):Double=if(report.examCount==0)0.0 else taggedLoss(report)/report.examCount*percent.coerceIn(0,100)/100.0
}
