package com.denemelab.preview

data class HistoricalScoreBand(
    val lowerScore: Int,
    val upperScore: Int?,
    val candidatesAtLeastLower: Int,
    val candidatesAtLeastUpper: Int?
)

/**
 * Published cumulative placement-score counts, not an estimated ranking model.
 * Source: ÖSYM 2026-YKS Sayısal Bilgiler, p. 13 (placement scores, NOT exam scores).
 * https://dokuman.osym.gov.tr/pdfdokuman/2026/YKS/SB/sayisal_ykdd21072026.pdf
 * No interpolation between thresholds: ties and the within-band distribution are unknown.
 */
object OfficialScoreReference2026 {
    const val YEAR = 2026
    const val SOURCE = "https://dokuman.osym.gov.tr/pdfdokuman/2026/YKS/SB/sayisal_ykdd21072026.pdf"
    private val thresholds = listOf(550,530,510,490,470,450,430,410,390,370,350,330,310,290,270,250,230,210,190,170,150,130,115)
    private val counts = mapOf(
        "TYT" to listOf(112,2045,8638,22600,45313,76021,115071,163211,225038,305570,412011,553526,735519,961261,1219171,1499060,1782951,2033331,2166477,2186977,2187734,2187742,2187743),
        "SAY" to listOf(154,3500,12887,27402,44919,63669,83511,105112,129485,157778,191247,232317,282213,344726,425443,533920,681176,858167,1019046,1117304,1135198,1135713,1135718),
        "SÖZ" to listOf(4,14,69,221,606,1566,4058,10184,22750,45237,82479,140496,223004,333238,474443,642816,814264,953036,1040347,1078859,1085505,1085697,1085698),
        "EA" to listOf(12,98,394,1118,2482,5299,12363,29700,58772,97839,148570,215631,307918,429479,585271,775922,990764,1196809,1347025,1412649,1421093,1421289,1421290),
        "DİL" to listOf(14,231,942,2252,4241,7472,12254,18566,26352,34585,43129,51784,60948,70670,81109,92274,104127,116152,125789,131233,132714,132825,132826)
    )
    fun band(scoreType: String, placementScore: Double): HistoricalScoreBand? {
        if (!placementScore.isFinite() || placementScore !in 115.0..560.0) return null
        val series = counts[scoreType] ?: return null
        val index = thresholds.indexOfFirst { placementScore >= it }
        if (index < 0) return null
        return HistoricalScoreBand(thresholds[index], thresholds.getOrNull(index - 1),
            series[index], series.getOrNull(index - 1))
    }
}
