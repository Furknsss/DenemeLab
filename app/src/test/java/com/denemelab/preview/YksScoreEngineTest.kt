package com.denemelab.preview

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class YksScoreEngineTest {
    private fun tytExam(correct: Int, wrong: Int = 0): ExamRecord = ExamRecord(
        id = 1L, name = "TYT", category = "Genel", examType = "TYT", subject = "",
        correct = correct, wrong = wrong, blank = (120 - correct - wrong).coerceAtLeast(0),
        createdAt = 1000L
    )

    private fun aytExam(track: String, correct: Int, wrong: Int = 0): ExamRecord = ExamRecord(
        id = 2L, name = "AYT $track", category = "Genel", examType = "AYT", subject = "",
        correct = correct, wrong = wrong, blank = (80 - correct - wrong).coerceAtLeast(0),
        createdAt = 2000L, track = track
    )

    private fun ydtExam(correct: Int, wrong: Int = 0): ExamRecord = ExamRecord(
        id = 3L, name = "YDT", category = "Genel", examType = "YDT", subject = "",
        correct = correct, wrong = wrong, blank = (80 - correct - wrong).coerceAtLeast(0),
        createdAt = 3000L
    )

    @Test fun obpFromDiplomaClampsAndConvertsProperly() {
        assertEquals(470.0, YksScoreEngine.obpFromDiploma(94.0), 0.0001)
        assertEquals(440.0, YksScoreEngine.obpFromDiploma(88.0), 0.0001)
        assertEquals(250.0, YksScoreEngine.obpFromDiploma(50.0), 0.0001)
        assertEquals(250.0, YksScoreEngine.obpFromDiploma(35.0), 0.0001)
        assertEquals(500.0, YksScoreEngine.obpFromDiploma(100.0), 0.0001)
        // Direct OBP value in 250..500 preserved
        assertEquals(470.0, YksScoreEngine.obpFromDiploma(470.0), 0.0001)
        assertEquals(500.0, YksScoreEngine.obpFromDiploma(550.0), 0.0001)
        // Non-positive falls back to default 85.0 -> 425.0
        assertEquals(425.0, YksScoreEngine.obpFromDiploma(0.0), 0.0001)
    }

    @Test fun normalAndBrokenObpContributionAreExact() {
        assertEquals(56.4, YksScoreEngine.obpContribution(94.0, brokenObp = false), 0.0001)
        assertEquals(28.2, YksScoreEngine.obpContribution(94.0, brokenObp = true), 0.0001)
        assertEquals(52.8, YksScoreEngine.obpContribution(88.0, brokenObp = false), 0.0001)
        assertEquals(26.4, YksScoreEngine.obpContribution(88.0, brokenObp = true), 0.0001)
        // Null diploma falls back to 85.0 -> OBP 425.0 -> 51.0 normal / 25.5 broken
        assertEquals(51.0, YksScoreEngine.obpContribution(null, brokenObp = false), 0.0001)
        assertEquals(25.5, YksScoreEngine.obpContribution(null, brokenObp = true), 0.0001)
    }

    @Test fun estimateReturns2024To2026AcrossAllScoreTypesWithMonotonicRanks() {
        val tyt = tytExam(107, 7) // 105.25 net
        val aytSay = aytExam("SAY", 72, 5) // 70.75 net
        val sayEstimates = YksScoreEngine.estimate("SAY", tyt, aytSay, diplomaGrade = 94.0, brokenObp = false)
        assertEquals(listOf(2024, 2025, 2026), sayEstimates.map { it.year })
        sayEstimates.forEach { est ->
            assertEquals("SAY", est.scoreType)
            assertEquals(56.4, est.obpContribution, 0.0001)
            assertTrue(est.rawScore in 100.0..500.0)
            assertTrue(est.placementScore in 100.0..560.0)
            assertEquals(est.rawScore + est.obpContribution, est.placementScore, 0.0001)
            assertTrue(est.minRank >= 1)
            assertTrue(est.minRank < est.maxRank)
        }

        // Higher net must produce strictly higher placementScore and better (smaller) rank
        val lowerSay = YksScoreEngine.estimate("SAY", tytExam(80, 20), aytExam("SAY", 50, 10), 94.0, false)
        val est2025High = sayEstimates.first { it.year == 2025 }
        val est2025Low = lowerSay.first { it.year == 2025 }
        assertTrue(est2025High.placementScore > est2025Low.placementScore)
        assertTrue(est2025High.minRank < est2025Low.minRank)
        assertTrue(est2025High.maxRank < est2025Low.maxRank)

        // Broken OBP reduces placementScore by exact half of OBP contribution
        val normalEa = YksScoreEngine.estimate("EA", tytExam(99, 12), aytExam("EA", 68, 6), 88.0, brokenObp = false)
        val brokenEa = YksScoreEngine.estimate("EA", tytExam(99, 12), aytExam("EA", 68, 6), 88.0, brokenObp = true)
        val ea2025Normal = normalEa.first { it.year == 2025 }
        val ea2025Broken = brokenEa.first { it.year == 2025 }
        assertEquals(26.4, ea2025Normal.placementScore - ea2025Broken.placementScore, 0.0001)
        assertTrue(ea2025Normal.minRank < ea2025Broken.minRank)
    }

    @Test fun dilAndYdtAliasAndExtremeBoundariesBehaveCleanly() {
        val tyt = tytExam(91, 11)
        val ydt = ydtExam(75, 3)
        val dil = YksScoreEngine.estimate("DİL", tyt, ydt, 93.0, false)
        val ydtAlias = YksScoreEngine.estimate("YDT", tyt, ydt, 93.0, false)
        assertEquals(dil.map { it.placementScore }, ydtAlias.map { it.placementScore })

        // Extreme low (-30 net) and extreme high (120/80 net)
        val allWrong = YksScoreEngine.estimate("TYT", tytExam(0, 120), null, 50.0, true).first()
        assertEquals(100.0, allWrong.rawScore, 0.0001)
        assertEquals(115.0, allWrong.placementScore, 0.0001)
        assertTrue(allWrong.minRank >= 1 && allWrong.minRank < allWrong.maxRank)

        val allCorrect = YksScoreEngine.estimate("SAY", tytExam(120, 0), aytExam("SAY", 80, 0), 100.0, false).first()
        assertEquals(500.0, allCorrect.rawScore, 0.0001)
        assertEquals(560.0, allCorrect.placementScore, 0.0001)
        assertEquals(1, allCorrect.minRank)
    }

    @Test fun goalDistanceComputesExactDeltasAgainstYokAtlasProgram() {
        val rawItu = JSONObject()
            .put("kilavuzKodu", "105510597")
            .put("yil", "2025")
            .put("universiteId", 1055)
            .put("universiteAdi", "İSTANBUL TEKNİK ÜNİVERSİTESİ")
            .put("birimGrupId", 10219)
            .put("birimAdi", "Bilgisayar Mühendisliği (İngilizce)")
            .put("puanTuru", "SAY")
            .put("basariSirasi", "1.150")
            .put("minPuan", "540,42")
        val program = YokAtlasCatalog.parseProgramRecord(rawItu)!!
        val atlasNet = AtlasNet(
            year = 2025,
            programCode = 105510597L,
            obp = 476.5,
            nets = mapOf(
                "TYT Türkçe" to 36.25,
                "TYT Sosyal" to 17.5,
                "TYT Matematik" to 38.0,
                "TYT Fen" to 18.75,
                "AYT Matematik" to 38.5,
                "AYT Fizik" to 13.0,
                "AYT Kimya" to 12.25,
                "AYT Biyoloji" to 12.0
            )
        )
        val tyt = tytExam(107, 7) // 105.25 net
        val ayt = aytExam("SAY", 72, 5) // 70.75 net
        val est2025 = YksScoreEngine.estimate("SAY", tyt, ayt, 94.0, false).first { it.year == 2025 }
        val dist = YksScoreEngine.goalDistance(est2025, program, atlasNet, 1150, tyt, ayt)

        assertEquals(540.42, dist.targetScore!!, 0.0001)
        assertEquals(est2025.placementScore - 540.42, dist.scoreDelta!!, 0.0001)
        assertEquals(1150, dist.targetRank)
        assertEquals(105.25 - 110.5, dist.tytNetDelta!!, 0.0001)
        assertEquals(70.75 - 75.75, dist.aytNetDelta!!, 0.0001)
        assertEquals(476.5, dist.targetObp!!, 0.0001)
        assertTrue(dist.rankStatus.isNotBlank())
    }
}
