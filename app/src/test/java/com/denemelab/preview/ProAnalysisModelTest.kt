package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class ProAnalysisModelTest {
    private fun exam(id:Long,c:Int,w:Int,b:Int,category:String="Genel",publisher:String="3D") =
        ExamRecord(id,"Deneme "+id,category,"TYT",if(category=="Branş")"Matematik" else "",c,w,b,id,publisher=publisher)

    @Test fun branchComparisonUsesNormalizedRate() {
        val a=exam(1,10,2,8,"Branş")
        val b=exam(2,20,4,16,"Branş")
        assertEquals(ProAnalysisModel.value(a),ProAnalysisModel.value(b),.0001)
        assertEquals(0.0,ProAnalysisModel.compare(a,b).first().delta!!,.0001)
        assertNull(ProAnalysisModel.compare(a,b).first{it.label.contains("süre")}.a)
    }
    @Test fun publisherBucketsAreScopedAndDeduplicateCase() {
        val a=exam(1,80,20,20,publisher="3D")
        val b=exam(2,90,10,20,publisher="3d")
        val history=ProAnalysisModel.validHistory(listOf(a,b,a,exam(3,8,2,10,"Branş")),AnalysisScope("Genel","TYT"))
        assertEquals(2,history.size)
        val bucket=ProAnalysisModel.buckets(history){it.publisher}.single()
        assertEquals(2,bucket.count)
        assertEquals((a.net+b.net)/2,bucket.average,.0001)
    }
    @Test fun missingTopicCellsAreNotZeroErrors() {
        val a=exam(1,80,20,20);val b=exam(2,80,20,20)
        val topic=NetLossTopic("tyt_mat","Matematik","Problemler",listOf(TopicExamEvidence(a.id,a.name,a.publisher,a.examDate,2,1,null)),0,0)
        val cells=ProAnalysisModel.heatCells(topic,listOf(a,b))
        assertEquals(3.5,cells.first().loss!!,.0001)
        assertFalse(cells.last().known)
        assertNull(cells.last().loss)
    }
    @Test fun scenarioUsesOnlyTaggedLossAndAverage() {
        val ev=TopicExamEvidence(1,"A","",1,2,1,null)
        val topic=NetLossTopic("mat","Matematik","Problemler",listOf(ev),0,0)
        val lesson=LessonNetLoss("mat","Matematik",2,20,4,6,listOf(topic))
        val report=NetLossReport(2,listOf(lesson),11.0,0.0)
        assertEquals(.875,ProAnalysisModel.scenario(report,50),.0001)
        assertEquals(1.75,ProAnalysisModel.scenario(report,200),.0001)
    }
    @Test fun incompatibleScopesCannotBeCompared() {
        val a=exam(1,80,20,20)
        val b=exam(2,8,2,10,"Branş")
        assertTrue(runCatching{ProAnalysisModel.compare(a,b)}.isFailure)
    }

    @Test fun mixedTytGranularityComparesFourDomains() {
        fun record(id:Long,templates:List<SubjectTemplate>):ExamRecord {
            val parts=templates.map { SubjectScore(it.key,it.title,it.questions,it.questions,0) }
            return exam(id,120,0,0).copy(parts=parts)
        }
        val rows=ProAnalysisModel.compare(record(1,ExamStructure.tyt),record(2,ExamStructure.tytDetailed))
        assertEquals(9,rows.size)
        assertEquals(40.0,rows.first{it.label=="Temel Matematik"}.b!!,.0001)
        assertTrue(rows.drop(5).all{it.a!=null&&it.b!=null&&it.delta==0.0})
    }
}
