package com.denemelab.preview

import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class YksYearEstimate(
    val year: Int,
    val label: String,
    val scoreType: String,
    val rawScore: Double,
    val placementScore: Double,
    val obpContribution: Double,
    val minRank: Int,
    val maxRank: Int
) {
    val estimatedRank: Int get() = ((minRank.toLong() + maxRank.toLong()) / 2L).toInt()
}

data class GoalDistance(
    val targetScore: Double?,
    val scoreDelta: Double?,
    val targetRank: Int?,
    val rankStatus: String,
    val tytNetDelta: Double?,
    val aytNetDelta: Double?,
    val targetObp: Double?
)

object YksScoreEngine {
    private const val DEFAULT_DIPLOMA_GRADE = 85.0

    /**
     * Converts a high-school diploma grade (50..100) into OBP (250..500).
     * If input is already in the OBP range (> 100.0), clamps directly to 250.0..500.0.
     * Non-positive or NaN inputs fall back to default diploma 85.0 -> OBP 425.0.
     */
    fun obpFromDiploma(diplomaGrade: Double): Double {
        if (diplomaGrade.isNaN() || diplomaGrade <= 0.0) {
            return DEFAULT_DIPLOMA_GRADE * 5.0
        }
        return if (diplomaGrade > 100.0) {
            diplomaGrade.coerceIn(250.0, 500.0)
        } else {
            diplomaGrade.coerceIn(50.0, 100.0) * 5.0
        }
    }

    /**
     * Computes OBP placement score contribution:
     * - Normal coefficient: 0.12 * OBP (30.0..60.0)
     * - Broken OBP (previous year placement): 0.06 * OBP (15.0..30.0)
     */
    fun obpContribution(diplomaOrObp: Double?, brokenObp: Boolean = false): Double {
        val grade = if (diplomaOrObp == null || diplomaOrObp.isNaN() || diplomaOrObp <= 0.0) {
            DEFAULT_DIPLOMA_GRADE
        } else {
            diplomaOrObp
        }
        val obp = obpFromDiploma(grade)
        val coeff = if (brokenObp) 0.06 else 0.12
        return obp * coeff
    }

    private fun normalizeScoreType(scoreType: String): String {
        val upper = scoreType.trim().uppercase(Locale("tr", "TR"))
        return when (upper) {
            "TYT" -> "TYT"
            "SAY", "SAYISAL" -> "SAY"
            "EA", "EŞİT AĞIRLIK", "ESIT AGIRLIK", "TM" -> "EA"
            "SÖZ", "SOZ", "SÖZEL", "SOZEL", "TS" -> "SÖZ"
            "DİL", "DIL", "YDT" -> "DİL"
            else -> "SAY"
        }
    }

    /**
     * Generates 3 multi-year calibrated YKS score & rank estimates (2024, 2025, 2026)
     * for TYT, SAY, EA, SÖZ, or DİL (YDT).
     */
    fun estimate(
        scoreType: String,
        tytExam: ExamRecord?,
        aytOrYdtExam: ExamRecord?,
        diplomaGrade: Double?,
        brokenObp: Boolean = false
    ): List<YksYearEstimate> {
        val normalizedType = normalizeScoreType(scoreType)
        val obpAdd = obpContribution(diplomaGrade, brokenObp)
        val tytNet = (tytExam?.net ?: 0.0).coerceIn(-30.0, 120.0)
        val secondNet = (aytOrYdtExam?.net ?: 0.0).coerceIn(-20.0, 80.0)

        val tytFraction = (tytNet.coerceAtLeast(0.0) / 120.0).coerceIn(0.0, 1.0)
        val secondFraction = (secondNet.coerceAtLeast(0.0) / 80.0).coerceIn(0.0, 1.0)

        val baseRaw2025 = when (normalizedType) {
            "TYT" -> 100.0 + 400.0 * tytFraction
            else -> 100.0 + 160.0 * tytFraction + 240.0 * secondFraction
        }.coerceIn(100.0, 500.0)

        val yearProfiles = listOf(
            Triple(2024, "2024 YKS (Zor Sınav Referansı)", 1.008),
            Triple(2025, "2025 YKS (Dengeli Referans)", 1.000),
            Triple(2026, "2026 YKS (Güncel Projeksiyon)", 0.994)
        )

        return yearProfiles.map { (year, label, factor) ->
            val raw = (100.0 + (baseRaw2025 - 100.0) * factor).coerceIn(100.0, 500.0)
            val placement = (raw + obpAdd).coerceIn(100.0, 560.0)
            val (minRank, maxRank) = estimateRankInterval(normalizedType, placement, year)
            YksYearEstimate(
                year = year,
                label = label,
                scoreType = normalizedType,
                rawScore = raw,
                placementScore = placement,
                obpContribution = obpAdd,
                minRank = minRank,
                maxRank = maxRank
            )
        }
    }

    private fun estimateRankInterval(
        scoreType: String,
        placementScore: Double,
        year: Int
    ): Pair<Int, Int> {
        // Calibrated multi-year anchor points (placementScore -> approximate rank)
        val anchors: List<Pair<Double, Double>> = when (scoreType) {
            "TYT" -> listOf(
                560.0 to 1.0,
                545.0 to 400.0,
                530.0 to 2_500.0,
                510.0 to 10_000.0,
                480.0 to 35_000.0,
                450.0 to 80_000.0,
                410.0 to 175_000.0,
                360.0 to 360_000.0,
                310.0 to 650_000.0,
                250.0 to 1_150_000.0,
                180.0 to 1_900_000.0,
                100.0 to 2_800_000.0
            )
            "SAY" -> listOf(
                560.0 to 1.0,
                550.0 to 300.0,
                540.0 to 1_150.0,
                530.0 to 3_200.0,
                515.0 to 8_500.0,
                495.0 to 20_000.0,
                470.0 to 42_000.0,
                440.0 to 78_000.0,
                400.0 to 135_000.0,
                350.0 to 225_000.0,
                280.0 to 380_000.0,
                200.0 to 620_000.0,
                100.0 to 950_000.0
            )
            "EA" -> listOf(
                560.0 to 1.0,
                540.0 to 80.0,
                515.0 to 450.0,
                490.0 to 1_600.0,
                475.0 to 3_450.0,
                455.0 to 8_500.0,
                430.0 to 22_000.0,
                400.0 to 52_000.0,
                360.0 to 120_000.0,
                310.0 to 260_000.0,
                240.0 to 520_000.0,
                100.0 to 1_100_000.0
            )
            "SÖZ" -> listOf(
                560.0 to 1.0,
                530.0 to 50.0,
                505.0 to 220.0,
                489.0 to 420.0,
                470.0 to 1_400.0,
                445.0 to 5_000.0,
                415.0 to 16_000.0,
                380.0 to 42_000.0,
                340.0 to 98_000.0,
                280.0 to 240_000.0,
                200.0 to 520_000.0,
                100.0 to 900_000.0
            )
            "DİL" -> listOf(
                560.0 to 1.0,
                535.0 to 200.0,
                515.0 to 750.0,
                504.0 to 1_350.0,
                485.0 to 3_200.0,
                460.0 to 7_500.0,
                430.0 to 15_000.0,
                390.0 to 28_000.0,
                340.0 to 50_000.0,
                260.0 to 85_000.0,
                100.0 to 145_000.0
            )
            else -> listOf(560.0 to 1.0, 100.0 to 1_000_000.0)
        }

        val clamped = placementScore.coerceIn(100.0, 560.0)
        var centerRank = anchors.last().second
        for (i in 0 until anchors.lastIndex) {
            val (hiScore, hiRank) = anchors[i]
            val (loScore, loRank) = anchors[i + 1]
            if (clamped >= loScore && clamped <= hiScore) {
                val t = if (hiScore > loScore) (hiScore - clamped) / (hiScore - loScore) else 0.0
                // Log-linear interpolation produces smooth strictly monotonic rank curves
                val logRank = ln(hiRank) + t * (ln(loRank) - ln(hiRank))
                centerRank = exp(logRank)
                break
            }
        }

        val yearShift = when (year) {
            2024 -> 0.96
            2026 -> 1.03
            else -> 1.00
        }
        val adjustedCenter = (centerRank * yearShift).coerceAtLeast(1.0)
        val bandHalf = max(5.0, adjustedCenter * 0.08)
        val minR = (adjustedCenter - bandHalf).roundToInt().coerceAtLeast(1)
        val maxR = max(minR + 1, (adjustedCenter + bandHalf).roundToInt())
        return minR to maxR
    }

    /**
     * Computes remaining score, rank, and TYT/AYT(YDT) net distance between the student's
     * current YksYearEstimate and a target YÖK Atlas program (or manual target rank).
     */
    fun goalDistance(
        estimate: YksYearEstimate,
        program: AtlasProgram?,
        latestAtlasNet: AtlasNet?,
        manualTargetRank: Int?,
        tytExam: ExamRecord?,
        aytOrYdtExam: ExamRecord?
    ): GoalDistance {
        val matchedYear = program?.years?.firstOrNull { it.year == estimate.year }
            ?: program?.current
        val targetScore = matchedYear?.baseScore
        val scoreDelta = targetScore?.let { estimate.placementScore - it }

        val targetRank = matchedYear?.lastRank ?: manualTargetRank?.takeIf { it > 0 }
        val rankStatus = when {
            targetRank == null -> "Hedef sıralama seçilmedi"
            estimate.maxRank <= targetRank -> "Hedef sıralamanın içinde (${estimate.minRank}–${estimate.maxRank})"
            estimate.minRank <= targetRank -> "Hedef sıralama bandında (${estimate.minRank}–${estimate.maxRank})"
            else -> {
                val gap = estimate.minRank - targetRank
                "Hedefe yaklaşık $gap sıralama kaldı"
            }
        }

        val targetTytNet = latestAtlasNet?.tytTotal?.takeIf { it > 0.0 }
        val tytNetDelta = if (targetTytNet != null && tytExam != null) {
            tytExam.net - targetTytNet
        } else if (targetScore != null && estimate.scoreType == "TYT") {
            val neededRaw = (targetScore - estimate.obpContribution).coerceIn(100.0, 500.0)
            val neededNet = ((neededRaw - 100.0) / 400.0) * 120.0
            (tytExam?.net ?: 0.0) - neededNet
        } else null

        val targetSecondNet = latestAtlasNet?.let { atlas ->
            val aytSum = atlas.aytTotal
            if (aytSum > 0.0) aytSum
            else atlas.nets.filterKeys { it.startsWith("YDT") || it.contains("Dil", ignoreCase = true) }
                .values.sum().takeIf { it > 0.0 }
        }
        val aytNetDelta = if (targetSecondNet != null && aytOrYdtExam != null) {
            aytOrYdtExam.net - targetSecondNet
        } else if (targetScore != null && estimate.scoreType != "TYT") {
            val currentTytPart = 160.0 * ((tytExam?.net ?: 0.0).coerceAtLeast(0.0) / 120.0)
            val neededAytPart = (targetScore - estimate.obpContribution - 100.0 - currentTytPart)
                .coerceIn(0.0, 240.0)
            val neededAytNet = (neededAytPart / 240.0) * 80.0
            (aytOrYdtExam?.net ?: 0.0) - neededAytNet
        } else null

        return GoalDistance(
            targetScore = targetScore,
            scoreDelta = scoreDelta,
            targetRank = targetRank,
            rankStatus = rankStatus,
            tytNetDelta = tytNetDelta,
            aytNetDelta = aytNetDelta,
            targetObp = latestAtlasNet?.obp
        )
    }
}
