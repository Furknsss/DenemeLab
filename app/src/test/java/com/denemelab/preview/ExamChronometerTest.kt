package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class ExamChronometerTest {

    @Test
    fun officialDurationsMatchOsymStandards() {
        assertEquals(165, ExamChronometerLogic.defaultDurationMinutes("Genel", "TYT"))
        assertEquals(180, ExamChronometerLogic.defaultDurationMinutes("Genel", "AYT"))
        assertEquals(120, ExamChronometerLogic.defaultDurationMinutes("Genel", "YDT"))
        assertEquals(40, ExamChronometerLogic.defaultDurationMinutes("Branş", "TYT"))
    }

    @Test
    fun lessonOptionsCoverTytAytYdtAndBranch() {
        val tyt = ExamChronometerLogic.lessonOptions("Genel", "TYT", "")
        assertEquals(10, tyt.size)
        assertEquals("tyt_turkce", tyt.first().key)

        val aytSay = ExamChronometerLogic.lessonOptions("Genel", "AYT", "SAY")
        assertEquals(listOf("ayt_mat", "ayt_fiz", "ayt_kim", "ayt_biy"), aytSay.map { it.key })

        val aytEa = ExamChronometerLogic.lessonOptions("Genel", "AYT", "EA")
        assertEquals(listOf("ayt_mat", "ayt_edeb", "ayt_tar1", "ayt_cog1"), aytEa.map { it.key })

        val ydt = ExamChronometerLogic.lessonOptions("Genel", "YDT", "")
        assertEquals(listOf("ydt_dil"), ydt.map { it.key })

        val branch = ExamChronometerLogic.lessonOptions("Branş", "TYT", "", "Geometri")
        assertEquals(1, branch.size)
        assertEquals("branch", branch.single().key)
        assertEquals("Geometri", branch.single().title)
    }

    @Test
    fun startPauseResumeAndLapSwitchingAccumulateWallClockAccurately() {
        var state = ExamChronometerLogic.initialState(category = "Genel", examType = "TYT")
        assertEquals("tyt_turkce", state.activeLessonKey)

        // Start at t = 1_000_000
        state = ExamChronometerLogic.startOrResume(state, 1_000_000L)
        assertTrue(state.isRunning)

        // Spend 45 minutes (2700s) on Türkçe, then switch to Matematik
        val t1 = 1_000_000L + 2_700_000L
        state = ExamChronometerLogic.switchLesson(state, "tyt_mat", t1)
        assertEquals("tyt_mat", state.activeLessonKey)
        assertEquals(2700, ExamChronometerLogic.elapsedTotalSeconds(state, t1))
        assertEquals(2700, ExamChronometerLogic.elapsedLessonSeconds(state, t1)["tyt_turkce"])

        // Spend 60 minutes (3600s) on Matematik, then pause
        val t2 = t1 + 3_600_000L
        state = ExamChronometerLogic.pause(state, t2)
        assertFalse(state.isRunning)
        assertEquals(6300, ExamChronometerLogic.elapsedTotalSeconds(state, t2))

        // Wait 10 minutes while paused — elapsed time must not advance
        val t3 = t2 + 600_000L
        assertEquals(6300, ExamChronometerLogic.elapsedTotalSeconds(state, t3))

        // Switch to Fizik while paused, then resume for 15 minutes (900s)
        state = ExamChronometerLogic.switchLesson(state, "tyt_fizik", t3)
        state = ExamChronometerLogic.startOrResume(state, t3)
        val t4 = t3 + 900_000L

        val result = ExamChronometerLogic.finish(state, t4)
        assertEquals("TYT", result.examType)
        assertEquals("Genel", result.category)
        assertEquals(7200, result.totalSeconds)
        assertEquals(2700, result.lessonDurationsSec["tyt_turkce"])
        assertEquals(3600, result.lessonDurationsSec["tyt_mat"])
        assertEquals(900, result.lessonDurationsSec["tyt_fizik"])
        assertEquals(7200, result.lessonDurationsSec.values.sum())
    }

    @Test
    fun remainingAndOvertimeFormattingWorkCorrectly() {
        var state = ExamChronometerLogic.initialState(
            category = "Genel",
            examType = "YDT",
            customMinutes = 120
        )
        state = ExamChronometerLogic.startOrResume(state, 0L)

        // At 100 minutes elapsed: 20 minutes remaining
        val t100m = 100 * 60 * 1000L
        assertEquals(1200, ExamChronometerLogic.remainingSeconds(state, t100m))
        assertFalse(ExamChronometerLogic.isOvertime(state, t100m))
        assertEquals("20:00", ExamChronometerLogic.formatDurationClock(1200))

        // At 125 minutes elapsed: 5 minutes overtime (-300s remaining)
        val t125m = 125 * 60 * 1000L
        assertEquals(-300, ExamChronometerLogic.remainingSeconds(state, t125m))
        assertTrue(ExamChronometerLogic.isOvertime(state, t125m))
        assertEquals("+05:00", ExamChronometerLogic.formatDurationClock(-300))
    }

    @Test
    fun resetClearsAccumulatedTimesAndPreservesConfiguration() {
        var state = ExamChronometerLogic.initialState(
            category = "Genel",
            examType = "AYT",
            track = "EA",
            customMinutes = 180
        )
        state = ExamChronometerLogic.startOrResume(state, 1000L)
        state = ExamChronometerLogic.pause(state, 601_000L)
        assertEquals(600, ExamChronometerLogic.elapsedTotalSeconds(state, 601_000L))

        val resetState = ExamChronometerLogic.reset(state)
        assertFalse(resetState.isRunning)
        assertEquals("AYT", resetState.examType)
        assertEquals("EA", resetState.track)
        assertEquals(180, resetState.targetMinutes)
        assertEquals(0, ExamChronometerLogic.elapsedTotalSeconds(resetState, 700_000L))
        assertTrue(ExamChronometerLogic.elapsedLessonSeconds(resetState, 700_000L).isEmpty())
    }
}
