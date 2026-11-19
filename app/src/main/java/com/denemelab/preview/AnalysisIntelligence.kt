package com.denemelab.preview

import kotlin.math.sqrt

/** Honest analytics: no forecast or inferred untagged topic. */
data class StabilityInsight(
    val count: Int,
    val average: Double?,
    val spread: Double?,
    val direction: String?,
    val status: String,
    val explanation: String,
    val normalizedSpread: Double? = null,
    val directionDelta: Double? = null,
    val progress: Float = 0f,
    val questionLimit: Int = 120
) {
    val score: Float get() = progress
    val ringProgress: Float get() = progress
}

data class LessonRisk(
    val lesson: String,
    val lostPotential: Double,
    val wrong: Int,
    val blank: Int,
    val action: String
)

object AnalysisIntelligence {
    fun stability(history: List<ExamRecord>, questionLimit: Int = 120): StabilityInsight {
        val recent = history.takeLast(5)
        val effectiveLimit = when {
            questionLimit > 0 -> questionLimit
            else -> inferQuestionLimit(recent)
        }.coerceAtLeast(1)
        val scores = recent.map { it.net }
        if (scores.size < 3) {
            return StabilityInsight(
                count = scores.size,
                average = if (scores.isEmpty()) null else scores.average(),
                spread = null,
                direction = null,
                status = "Veri birikiyor",
                explanation = "İstikrar değerlendirmesi için aynı türden en az 3 deneme gerekiyor.",
                normalizedSpread = null,
                directionDelta = null,
                progress = 0f,
                questionLimit = effectiveLimit
            )
        }
        val avg = scores.average()
        val deviation = sqrt(scores.sumOf { (it - avg) * (it - avg) } / scores.size)
        val scaleTo120 = 120.0 / effectiveLimit.toDouble()
        val normalizedSpread = deviation * scaleTo120

        val half = scores.size / 2
        val directionDelta = if (half >= 1) {
            scores.takeLast(half).average() - scores.take(half).average()
        } else 0.0
        val normalizedDelta = directionDelta * scaleTo120
        val directionLabel = when {
            normalizedDelta >= 1.5 -> "Yukarı eğilim"
            normalizedDelta <= -1.5 -> "Aşağı eğilim"
            else -> "Dengeli seyir"
        }

        val label = when {
            normalizedSpread <= 2.5 -> "İstikrarlı"
            normalizedSpread <= 6.0 -> "Orta dalgalanma"
            else -> "Yüksek dalgalanma"
        }
        val progress = (1.0 - normalizedSpread / 12.0).toFloat().coerceIn(0f, 1f)

        return StabilityInsight(
            count = scores.size,
            average = avg,
            spread = deviation,
            direction = directionLabel,
            status = label,
            explanation = "Son ${scores.size} denemenin netleri ($effectiveLimit soru ölçeğine göre) kullanıldı. Farklı yayın zorlukları karşılaştırmayı etkileyebilir.",
            normalizedSpread = normalizedSpread,
            directionDelta = directionDelta,
            progress = progress,
            questionLimit = effectiveLimit
        )
    }

    private fun inferQuestionLimit(exams: List<ExamRecord>): Int {
        val last = exams.lastOrNull() ?: return 120
        if (last.category == "Genel") {
            return when (last.examType) {
                "TYT" -> 120
                "AYT", "YDT" -> 80
                else -> (last.correct + last.wrong + last.blank).takeIf { it > 0 } ?: 120
            }
        }
        val total = last.correct + last.wrong + last.blank
        return if (total > 0) total else 120
    }

    fun lossRanking(insights: List<SubjectInsight>): List<LessonRisk> =
        insights.map {
            val reason = when {
                it.blank > it.wrong -> "Boşların nedenini incele; süre mi, bilgi mi?"
                it.wrong > 0 -> "Yanlışları konu ve hata nedeni ile etiketle."
                else -> "Koruma tekrarı yap."
            }
            LessonRisk(it.name, it.theoreticalRoom, it.wrong, it.blank, reason)
        }.sortedByDescending { it.lostPotential }

    fun prescription(reason: String): String = when (reason) {
        "Bilgi eksikliği" -> "15 dk konu özeti + 15 hedefli soru; ertesi gün mini tekrar"
        "İşlem hatası" -> "5 çözümlü örnek + 12 benzer işlem sorusu"
        "Dikkat hatası" -> "10 soruluk kontrollü set; soru köklerini işaretle"
        "Yorumlama" -> "8 farklı soru tipi + her yanlışın gerekçesini yaz"
        "Süre yetersizliği" -> "15 soruluk süreli set; çözüm başına zamanı kaydet"
        else -> "Yanlışın nedenini belirle; ardından hedefli tekrar yap"
    }
}
