package com.denemelab.preview.e2e

import com.denemelab.preview.AnalysisEngine
import com.denemelab.preview.AnalysisIntelligence
import com.denemelab.preview.AnalysisScope
import com.denemelab.preview.BackupCodec
import com.denemelab.preview.ExamChronometerLogic
import com.denemelab.preview.ExamEntryLogic
import com.denemelab.preview.ExamJsonCodec
import com.denemelab.preview.ExamRecord
import com.denemelab.preview.ExamReportScanner
import com.denemelab.preview.ExamRules
import com.denemelab.preview.ExamStructure
import com.denemelab.preview.ExamTopicIssue
import com.denemelab.preview.FocusCompletion
import com.denemelab.preview.FocusJournal
import com.denemelab.preview.QuestionJsonCodec
import com.denemelab.preview.QuestionRecord
import com.denemelab.preview.ReportTableParser
import com.denemelab.preview.SpacedRepetition
import com.denemelab.preview.SubjectScore
import com.denemelab.preview.TopicAnalyticsV3
import com.denemelab.preview.TopicBreakdown
import com.denemelab.preview.TopicOutcome
import com.denemelab.preview.YksScoreEngine
import com.denemelab.preview.YokAtlasCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Tier 5 E2E Test Suite: Adversarial & Boundary Hardening tests targeting edge conditions,
 * Turkish diacritic normalization equivalences, negative nets (-10.0 on 40q, -30.0 on 120q),
 * 0/1/4(2+2)/5(3+2) exam windows, broken OBP (0.06 vs 0.12), out-of-range diploma grades
 * (10.0, 150.0, 420.0), path traversal sanitization, and malformed JSON resilience.
 */
class Tier5AdversarialHardeningE2ETest {

    @Test
    fun adversarial01_examWindowProgression_0_1_2_3_4_5_6Exams_exactMovingAndPreviousAverages() {
        val scope = AnalysisScope("Genel", "TYT")
        val nets = listOf(70.0, 74.0, 80.0, 86.0, 92.0, 98.0) // correct = net, wrong = 0
        val records = nets.mapIndexed { idx, net ->
            ExamRecord(
                id = (idx + 1).toLong(),
                name = "TYT-${idx + 1}",
                category = "Genel",
                examType = "TYT",
                subject = "",
                correct = net.toInt(),
                wrong = 0,
                blank = 120 - net.toInt(),
                createdAt = (idx + 1) * 100_000L,
                examDate = (idx + 1) * 100_000L
            )
        }

        // 0 exams
        val s0 = AnalysisEngine.analyze(emptyList(), scope)
        assertNull(s0.average)
        assertNull(s0.previousAverage)
        assertNull(s0.trendDelta)

        // 1 exam
        val s1 = AnalysisEngine.analyze(records.take(1), scope)
        assertEquals(70.0, s1.average!!, 0.0001)
        assertNull(s1.previousAverage)
        assertNull(s1.mostRecentDelta)

        // 2 exams
        val s2 = AnalysisEngine.analyze(records.take(2), scope)
        assertEquals(72.0, s2.average!!, 0.0001)
        assertNull(s2.previousAverage)
        assertEquals(4.0, s2.mostRecentDelta!!, 0.0001)

        // 3 exams
        val s3 = AnalysisEngine.analyze(records.take(3), scope)
        assertEquals((70.0 + 74.0 + 80.0) / 3.0, s3.average!!, 0.0001)
        assertNull(s3.previousAverage)

        // 4 exams (2+2 window: [80, 86] vs [70, 74])
        val s4 = AnalysisEngine.analyze(records.take(4), scope)
        assertEquals(83.0, s4.average!!, 0.0001)
        assertEquals(72.0, s4.previousAverage!!, 0.0001)
        assertEquals(11.0, s4.trendDelta!!, 0.0001)

        // 5 exams (3+2 window: [80, 86, 92] vs [70, 74])
        val s5 = AnalysisEngine.analyze(records.take(5), scope)
        assertEquals(86.0, s5.average!!, 0.0001)
        assertEquals(72.0, s5.previousAverage!!, 0.0001)
        assertEquals(14.0, s5.trendDelta!!, 0.0001)

        // 6 exams (3+3 window: [86, 92, 98] vs [70, 74, 80])
        val s6 = AnalysisEngine.analyze(records.take(6), scope)
        assertEquals(92.0, s6.average!!, 0.0001)
        assertEquals((70.0 + 74.0 + 80.0) / 3.0, s6.previousAverage!!, 0.0001)
    }

    @Test
    fun adversarial02_negativeNet40qBranchExam_0Correct40WrongEqualsMinus10Net_analyticsAndStability() {
        val branchNeg = ExamRecord(
            id = 401L,
            name = "0D 40Y Matematik Branş",
            category = "Branş",
            examType = "TYT",
            subject = "Matematik",
            correct = 0,
            wrong = 40,
            blank = 0,
            createdAt = 1000L,
            durationSeconds = 2400
        )
        assertEquals(-10.0, branchNeg.net, 0.0001)
        val snap = AnalysisEngine.analyze(listOf(branchNeg), AnalysisScope("Branş", "TYT", "Matematik"))
        assertEquals(-10.0, snap.average!!, 0.0001)
        assertEquals(-10.0, snap.minNet!!, 0.0001)
        assertEquals(-10.0, snap.maxNet!!, 0.0001)
        assertNotNull(snap.paceInsight)
        assertEquals(-10.0 / 40.0, snap.paceInsight!!.netPerMinute, 0.0001)
    }

    @Test
    fun adversarial03_diplomaAndBrokenObpMatrix_10_50_85_100_150_420_750_NaN_negative() {
        // Out of range low diploma: 10.0 -> clamped to 50.0 -> OBP 250.0
        assertEquals(250.0, YksScoreEngine.obpFromDiploma(10.0), 0.0001)
        assertEquals(30.0, YksScoreEngine.obpContribution(10.0, brokenObp = false), 0.0001)
        assertEquals(15.0, YksScoreEngine.obpContribution(10.0, brokenObp = true), 0.0001)

        // Exact lower legal diploma boundary: 50.0 -> OBP 250.0
        assertEquals(250.0, YksScoreEngine.obpFromDiploma(50.0), 0.0001)

        // Exact upper legal diploma boundary: 100.0 -> OBP 500.0 -> 60.0 normal, 30.0 broken
        assertEquals(500.0, YksScoreEngine.obpFromDiploma(100.0), 0.0001)
        assertEquals(60.0, YksScoreEngine.obpContribution(100.0, brokenObp = false), 0.0001)
        assertEquals(30.0, YksScoreEngine.obpContribution(100.0, brokenObp = true), 0.0001)

        // Direct OBP range inputs (> 100.0): 150.0 -> clamped to 250.0; 420.0 -> 420.0
        assertEquals(250.0, YksScoreEngine.obpFromDiploma(150.0), 0.0001)
        assertEquals(420.0, YksScoreEngine.obpFromDiploma(420.0), 0.0001)
        assertEquals(50.4, YksScoreEngine.obpContribution(420.0, brokenObp = false), 0.0001)
        assertEquals(25.2, YksScoreEngine.obpContribution(420.0, brokenObp = true), 0.0001)

        // Null / NaN / non-positive -> default 85.0 -> OBP 425.0 -> 51.0 normal, 25.5 broken
        assertEquals(51.0, YksScoreEngine.obpContribution(null, brokenObp = false), 0.0001)
        assertEquals(25.5, YksScoreEngine.obpContribution(Double.NaN, brokenObp = true), 0.0001)
        assertEquals(51.0, YksScoreEngine.obpContribution(-10.0, brokenObp = false), 0.0001)
    }

    @Test
    fun adversarial04_turkishCharacterNormalization_equivalencesAcrossAllEngines() {
        val variants = listOf(
            "İSLÂMİYET ÖNCESİ TÜRK EDEBİYATI",
            "islamiyet oncesi turk edebiyati",
            "  İslamiyet   Öncesi Türk   Edebiyatı!! ",
            "İSLAMİYET-ÖNCESİ_TÜRK/EDEBİYATI"
        )
        val normReport = variants.map { ReportTableParser.normalize(it) }.distinct()
        val normTopics = variants.map { TopicAnalyticsV3.normalize(it) }.distinct()
        val normAtlas = variants.map { YokAtlasCatalog.normalize(it) }.distinct()

        assertEquals(listOf("islamiyet oncesi turk edebiyati"), normReport)
        assertEquals(listOf("islamiyet oncesi turk edebiyati"), normTopics)
        assertEquals(listOf("islamiyet oncesi turk edebiyati"), normAtlas)

        // Ensure all 12 Turkish diacritics fold deterministically
        val allTr = "İıŞşĞğÜüÖöÇç"
        assertEquals("iissgguuoocc", TopicAnalyticsV3.normalize(allTr))
        assertEquals("iissgguuoocc", ReportTableParser.normalize(allTr))
        assertEquals("iissgguuoocc", YokAtlasCatalog.normalize(allTr))
    }

    @Test
    fun adversarial05_ocrDigitConfusionAndExifNegativeModuloRotations_handledCleanly() {
        // Test negative and >360 rotation degrees in ExamReportScanner.uprightWidth
        assertEquals(1200, ExamReportScanner.uprightWidth(1600, 1200, -90))
        assertEquals(1200, ExamReportScanner.uprightWidth(1600, 1200, -270))
        assertEquals(1200, ExamReportScanner.uprightWidth(1600, 1200, 450))
        assertEquals(1600, ExamReportScanner.uprightWidth(1600, 1200, 180))
        assertEquals(1, ExamReportScanner.uprightWidth(-10, -20, 90))

        // OCR digit confusion: '4O' -> '40', 'l4' or '1O' -> '10'
        val ocrConfused = """
            3D YAYINLARI TYT DENEME SONUÇ BELGESİ
            Türkçe 4O 3O 5
            Matematik 1 3O 2O 4
            Geometri 1O 8 1
        """.trimIndent()
        val parsed = ReportTableParser.parse(ocrConfused)
        assertEquals(30 to 5, parsed.counts["tyt_turkce"])
        assertEquals(20 to 4, parsed.counts["tyt_mat"])
        assertEquals(8 to 1, parsed.counts["tyt_geo"])
    }

    @Test
    fun adversarial06_pathTraversalAndNullByteSanitization_inQuestionAndBackupCodecs() {
        val maliciousQuestion = QuestionRecord(
            id = 666L,
            title = "Traversal Test",
            subject = "Matematik",
            topic = "Fonksiyonlar",
            source = "Test",
            outcome = "Yanlış",
            correctStreak = 0,
            createdAt = 1000L,
            questionImageFile = "/data/data/com.denemelab.preview/shared_prefs/denemelab_local_v1.xml",
            solutionImageFile = "..\\..\\secret.jpg"
        )
        val encodedQ = QuestionJsonCodec.encode(listOf(maliciousQuestion))
        val decodedQ = QuestionJsonCodec.decode(encodedQ).single()
        assertEquals("", decodedQ.questionImageFile)
        assertEquals("", decodedQ.solutionImageFile)

        // Null byte injection in backup profile pictureUri
        val rawBackup = """
            {
              "schemaVersion": 1,
              "profile": {
                "firstName": "Test",
                "surname": "User",
                "grade": "12. Sınıf",
                "pictureUri": "profile-avatars/pic.jpg\u0000.png"
              }
            }
        """.trimIndent()
        val snap = BackupCodec.decode(rawBackup)
        assertEquals("", snap.profile.pictureUri)
    }

    @Test
    fun adversarial07_malformedJsonResilienceAcrossAllCodecs() {
        // QuestionJsonCodec & FocusJournal return emptyList() on corrupt JSON
        assertTrue(QuestionJsonCodec.decode("").isEmpty())
        assertTrue(QuestionJsonCodec.decode("{not an array}").isEmpty())
        assertTrue(FocusJournal.decode("").isEmpty())
        assertTrue(FocusJournal.decode("{corrupt").isEmpty())

        // BackupCodec throws IllegalArgumentException when sections are wrong type or root has no known keys
        val unrecognizedRoot = """{"randomKey": 123, "anotherKey": "abc"}"""
        try {
            BackupCodec.decode(unrecognizedRoot)
            fail("Expected IllegalArgumentException for unrecognized JSON object")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("tanınan DenemeLab verisi bulunamadı"))
        }

        val nonArrayExams = """{"schemaVersion": 1, "exams": {"not": "an array"}}"""
        try {
            BackupCodec.decode(nonArrayExams)
            fail("Expected IllegalArgumentException when 'exams' is not a JSONArray")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("exams"))
        }
    }

    @Test
    fun adversarial08_stabilityDirectionAndSpreadBoundaries_risingFallingAndFlatSeries() {
        fun makeSeries(nets: List<Double>): List<ExamRecord> = nets.mapIndexed { idx, n ->
            ExamRecord(
                id = (idx + 1).toLong(),
                name = "E$idx",
                category = "Genel",
                examType = "TYT",
                subject = "",
                correct = n.toInt(),
                wrong = 0,
                blank = 120 - n.toInt(),
                createdAt = (idx + 1) * 1000L,
                examDate = (idx + 1) * 1000L
            )
        }

        val flat = AnalysisIntelligence.stability(makeSeries(listOf(90.0, 90.0, 90.0, 90.0)), questionLimit = 120)
        assertEquals(0.0, flat.spread!!, 0.0001)
        assertEquals("İstikrarlı", flat.status)
        assertEquals("Dengeli seyir", flat.direction)
        assertEquals(1.0f, flat.progress, 0.0001f)

        val rising = AnalysisIntelligence.stability(makeSeries(listOf(80.0, 82.0, 88.0, 92.0)), questionLimit = 120)
        assertEquals("Yukarı eğilim", rising.direction)

        val falling = AnalysisIntelligence.stability(makeSeries(listOf(95.0, 93.0, 84.0, 80.0)), questionLimit = 120)
        assertEquals("Aşağı eğilim", falling.direction)
    }

    @Test
    fun adversarial09_chronometerPauseResumeSwitchAndClockFormatting_edgeCases() {
        assertEquals("00:00", ExamChronometerLogic.formatDurationClock(0))
        assertEquals("01:05", ExamChronometerLogic.formatDurationClock(65))
        assertEquals("01:01:01", ExamChronometerLogic.formatDurationClock(3661))
        assertEquals("+00:30", ExamChronometerLogic.formatDurationClock(-30))
        assertEquals("0 dk", ExamChronometerLogic.formatShortDuration(0))
        assertEquals("45 sn", ExamChronometerLogic.formatShortDuration(45))
        assertEquals("2 dk", ExamChronometerLogic.formatShortDuration(120))
        assertEquals("2 dk 15 sn", ExamChronometerLogic.formatShortDuration(135))

        // Invalid lesson switch key is ignored safely
        var state = ExamChronometerLogic.initialState("Genel", "YDT")
        state = ExamChronometerLogic.startOrResume(state, 1000L)
        val afterInvalidSwitch = ExamChronometerLogic.switchLesson(state, "non_existent_lesson", 2000L)
        assertEquals("ydt_dil", afterInvalidSwitch.activeLessonKey)
    }

    @Test
    fun adversarial10_all22FixturesIntegrityCheck_zeroCorruptValidFixtures() {
        val ocrFiles = listOf(
            "ocr/ocr_3d_tyt_10subtest_2col.json",
            "ocr/ocr_ozdebir_tyt_4group_1col.json",
            "ocr/ocr_bilgisarmal_ayt_say_2col.json",
            "ocr/ocr_limit_ayt_ea_1col.json",
            "ocr/ocr_apotemi_ayt_soz_1col.json",
            "ocr/ocr_345_ydt_80q_1col.json",
            "ocr/ocr_rotated_90deg_upright_coords.json",
            "ocr/ocr_noisy_overflow_duplicate_topics.json"
        )
        for (path in ocrFiles) {
            val f = E2eFixtureLoader.loadOcrFixture(path)
            val res = ReportTableParser.parse(f.rawText, f.words, f.uprightWidth)
            assertTrue("OCR fixture $path produced empty counts", res.counts.isNotEmpty())
        }

        val validBackups = listOf(
            "backups/backup_v1_full.json",
            "backups/backup_legacy_pre_v1.json",
            "backups/backup_minimal_empty.json",
            "backups/backup_boundary_oversized.json"
        )
        for (path in validBackups) {
            val snap = BackupCodec.decode(E2eFixtureLoader.loadText(path))
            assertEquals(1, snap.schemaVersion)
        }

        val scenarios = listOf(
            "scenarios/scenario_01_say_student.json",
            "scenarios/scenario_02_ea_broken_obp.json",
            "scenarios/scenario_03_soz_progression_topic_loss.json",
            "scenarios/scenario_04_dil_ydt_chronometer.json",
            "scenarios/scenario_05_branch_only_normalized_stability.json",
            "scenarios/scenario_06_multi_publisher_ocr_and_edit.json",
            "scenarios/scenario_07_backup_disaster_recovery.json",
            "scenarios/scenario_08_focus_journal_same_day.json"
        )
        for (path in scenarios) {
            val sc = E2eFixtureLoader.loadScenario(path)
            assertTrue("Scenario $path has blank description", sc.description.isNotBlank())
        }

        val programs = E2eFixtureLoader.loadYokAtlasPrograms()
        assertEquals(5, programs.size)
    }
}
