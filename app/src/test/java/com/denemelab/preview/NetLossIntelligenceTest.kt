package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class NetLossIntelligenceTest {
    private val scope=AnalysisScope("Branş","TYT","Matematik")
    private fun exam(id:Long, issues:List<ExamTopicIssue> = emptyList(),
        outcomes:List<TopicOutcome> = emptyList()) =
        ExamRecord(id,"Deneme "+id,"Branş","TYT","Matematik",15,3,2,id,
            topicIssues=issues,topicOutcomes=outcomes)
    private fun wrong(topic:String="Problemler",count:Int=2)=ExamTopicIssue("branch","Matematik",topic,"Yanlış",count)
    private fun blank(topic:String="Problemler",count:Int=1)=ExamTopicIssue("branch","Matematik",topic,"Boş",count)

    @Test fun exactNetLossAndSourceExamNames() {
        val report=NetLossIntelligence.analyze((1L..3L).map { exam(it,listOf(wrong(),blank())) },scope,3)
        val topic=report.topics.single()
        assertEquals(17.25,report.totalLoss,1e-9)
        assertEquals(10.5,topic.loss,1e-9)
        assertEquals(6.75,report.lessons.single().unknownLoss,1e-9)
        assertEquals(3,topic.wrongStreak)
        assertEquals(3,topic.blankStreak)
        assertEquals(listOf("Deneme 1","Deneme 2","Deneme 3"),topic.evidence.map { it.examName })
    }

    @Test fun untaggedLatestExamBreaksConsecutiveClaim() {
        val report=NetLossIntelligence.analyze(listOf(exam(1,listOf(wrong())),exam(2,listOf(wrong())),exam(3)),scope,5)
        assertEquals(2,report.recurring.single().affectedExams)
        assertEquals(0,report.recurring.single().wrongStreak)
    }

    @Test fun outcomesAndIssueRowsAreNotDoubleCounted() {
        val e=exam(1,listOf(wrong(),blank()),listOf(TopicOutcome("branch","Matematik","Problemler",4,2,1)))
        val topic=NetLossIntelligence.analyze(listOf(e),scope,5).topics.single()
        assertEquals(2,topic.wrong)
        assertEquals(1,topic.blank)
        assertEquals(3.5,topic.loss,1e-9)
    }

    @Test fun inconsistentTopicTotalsDoNotInventLessonLoss() {
        val e=exam(1,listOf(wrong("A",3),wrong("B",3)))
        val report=NetLossIntelligence.analyze(listOf(e),scope,5)
        assertTrue(report.topics.isEmpty())
        assertEquals(5.75,report.lessons.single().unknownLoss,1e-9)
    }

    @Test fun strengthsRequireExplicitCorrectAnswersOnMultipleExams() {
        val o=TopicOutcome("branch","Matematik","Kümeler",3,0,0)
        val report=NetLossIntelligence.analyze(listOf(exam(1,outcomes=listOf(o)),exam(2,outcomes=listOf(o))),scope,5)
        assertEquals(6,report.strengths.single().observedCorrect)
        assertTrue(NetLossIntelligence.analyze(listOf(exam(1),exam(2)),scope,5).strengths.isEmpty())
    }
}
