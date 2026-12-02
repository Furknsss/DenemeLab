package com.denemelab.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Monochrome YKS Score & Multi-Year Rank Estimator UI (F20 / P0-3).
 *
 * Features:
 * - Score type selector pills: "SAY", "EA", "SÖZ", "DİL", "TYT" (auto-defaulting to target.scoreType or latest AYT/YDT track)
 * - Interactive OBP & Kırık OBP bar: Diploma Notu (50..100) / OBP (250..500) + "Kırık OBP (Geçen yıl yerleştim · ×0.06)" toggle
 * - Dark Monochrome Hero Card (DlHeroCard) showing primary estimated placement score, raw score, OBP contribution,
 *   and 2024 / 2025 / 2026 Çok Yıllı Tahmini Sıralama Aralığı table
 * - YÖK Atlas Hedef Mesafe Kartı (YksScoreEngine.goalDistance): remaining score delta, TYT net delta, AYT/YDT net delta, and target status badge
 */
@Composable
fun YksScoreSection(
    exams: List<ExamRecord>,
    target: TargetRecord,
    onUpdateTarget: (TargetRecord) -> Unit,
    onShareProgress: (() -> Unit)? = null,
    program: AtlasProgram? = null,
    latestAtlasNet: AtlasNet? = null,
    onPickTargetProgram: (() -> Unit)? = null
) {
    val examListSnapshot = exams.toList()
    val scoreTypes = remember { listOf("SAY", "EA", "SÖZ", "DİL", "TYT") }

    val defaultScoreType = remember(target.scoreType, examListSnapshot) {
        val fromTarget = target.scoreType.trim().uppercase(Locale("tr", "TR"))
        when {
            fromTarget in scoreTypes -> fromTarget
            examListSnapshot.any { it.category == "Genel" && it.examType == "YDT" } -> "DİL"
            else -> {
                val latestAytTrack = examListSnapshot
                    .filter { it.category == "Genel" && it.examType == "AYT" && it.track in listOf("SAY", "EA", "SÖZ") }
                    .maxByOrNull { it.examDate }
                    ?.track
                if (latestAytTrack != null) latestAytTrack
                else if (examListSnapshot.any { it.category == "Genel" && it.examType == "TYT" }) "TYT"
                else "SAY"
            }
        }
    }

    var selectedScoreType by remember(defaultScoreType) { mutableStateOf(defaultScoreType) }

    val parsedInitialDiploma = remember(target.schoolGrade) {
        val raw = target.schoolGrade.replace(',', '.').toDoubleOrNull()
        when {
            raw == null || raw <= 0.0 -> 85f
            raw > 100.0 -> (raw / 5.0).toFloat().coerceIn(50f, 100f)
            else -> raw.toFloat().coerceIn(50f, 100f)
        }
    }
    var diplomaSliderValue by remember(parsedInitialDiploma) { mutableFloatStateOf(parsedInitialDiploma) }
    var useObpScale by remember { mutableStateOf(false) }

    val latestTytExam = remember(examListSnapshot) {
        examListSnapshot
            .filter { it.category == "Genel" && it.examType == "TYT" }
            .maxWithOrNull(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt })
    }

    val latestSecondExam = remember(examListSnapshot, selectedScoreType) {
        when (selectedScoreType) {
            "TYT" -> null
            "DİL" -> examListSnapshot
                .filter { it.category == "Genel" && it.examType == "YDT" }
                .maxWithOrNull(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt })
            else -> examListSnapshot
                .filter {
                    it.category == "Genel" &&
                        it.examType == "AYT" &&
                        it.track.equals(selectedScoreType, ignoreCase = true)
                }
                .maxWithOrNull(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt })
        }
    }

    val diplomaDouble = diplomaSliderValue.toDouble()
    val obpValue = remember(diplomaDouble) { YksScoreEngine.obpFromDiploma(diplomaDouble) }
    val obpContribution = remember(diplomaDouble, target.brokenObp) {
        YksScoreEngine.obpContribution(diplomaDouble, target.brokenObp)
    }

    val loadedProgram by rememberLoadedProgram(target.programCode, program)
    val loadedAtlasNet by rememberLoadedAtlasNet(loadedProgram, latestAtlasNet)

    val manualRankInt = remember(target.targetRank) {
        target.targetRank.filter { it.isDigit() }.toIntOrNull()
    }

    // No modeled rank is shown until a year-specific score model has been independently calibrated.
    val matchingTarget = target.scoreType.trim().uppercase(Locale("tr", "TR")) == selectedScoreType
    val validTyt = latestTytExam?.takeIf { it.correct >= 0 && it.wrong >= 0 && it.blank >= 0 && it.correct + it.wrong + it.blank == 120 }
    val validSecond = latestSecondExam?.takeIf { it.correct >= 0 && it.wrong >= 0 && it.blank >= 0 && it.correct + it.wrong + it.blank == 80 }
    val reference = loadedAtlasNet?.takeIf { matchingTarget && it.programCode == target.programCode }
    val tytReference = AtlasSubjectComparison.total(reference, "TYT")
    val secondReference = if (selectedScoreType == "TYT") null else AtlasSubjectComparison.total(reference, selectedScoreType)
    val subjectDifferences = remember(validTyt, validSecond, reference, selectedScoreType) {
        AtlasSubjectComparison.compare(validTyt, reference, "TYT") +
            (if (selectedScoreType == "TYT") emptyList() else AtlasSubjectComparison.compare(validSecond, reference, selectedScoreType))
    }
    val goalDistance = GoalDistance(
        targetScore = loadedProgram?.current?.baseScore?.takeIf { matchingTarget },
        scoreDelta = null,
        targetRank = loadedProgram?.current?.lastRank?.takeIf { matchingTarget } ?: manualRankInt?.takeIf { matchingTarget && it > 0 },
        rankStatus = "Geçmiş yerleşme verisi · tahmin değil",
        tytNetDelta = tytReference?.let { ref -> validTyt?.net?.minus(ref) },
        aytNetDelta = secondReference?.let { ref -> validSecond?.net?.minus(ref) },
        targetObp = loadedAtlasNet?.obp
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DlSectionHeader(
            title = "YKS Hedef Analizi",
            subtitle = "Ölçülen netler, OBP ve geçmiş yerleşme verileri",
            trailing = if (onShareProgress != null) {
                {
                    Surface(
                        onClick = onShareProgress,
                        shape = CircleShape,
                        color = DlColors.Ink,
                        contentColor = Color.White
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Gelişim Kartını Paylaş",
                                modifier = Modifier.size(14.dp),
                                tint = Color.White
                            )
                            Text(
                                text = "Kartı Paylaş",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            } else null
        )

        // Score type selector pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            scoreTypes.forEach { type ->
                val label = when (type) {
                    "SAY" -> "SAY (Sayısal)"
                    "EA" -> "EA (Eşit Ağırlık)"
                    "SÖZ" -> "SÖZ (Sözel)"
                    "DİL" -> "DİL (YDT)"
                    else -> "TYT"
                }
                DlPill(
                    label = label,
                    selected = selectedScoreType == type,
                    onClick = { selectedScoreType = type }
                )
            }
        }

        DlHeroCard(modifier = Modifier.fillMaxWidth()) {
            Text("ÖLÇÜLEN NETLER · $selectedScoreType", fontSize = 11.sp,
                letterSpacing = 1.1.sp, color = Color(0xFFBDBDBD), fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(validTyt?.let { LocalData.net(it.net) } ?: "—",
                fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text("TYT · "+(validTyt?.name ?: "Geçerli kayıt yok"),
                fontSize = 12.sp, color = Color(0xFFD4D4D4))
            if (selectedScoreType != "TYT") {
                Spacer(Modifier.height(14.dp))
                Text(validSecond?.let { LocalData.net(it.net) } ?: "—",
                    fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text((if (selectedScoreType == "DİL") "YDT" else "AYT $selectedScoreType")+" · "+(validSecond?.name ?: "Geçerli kayıt yok"),
                    fontSize = 12.sp, color = Color(0xFFD4D4D4))
            }
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = Color(0xFF2E2E2E))
            Spacer(Modifier.height(12.dp))
            Text("Puan ve sıralama tahmini doğrulanmış yıllık model hazır olana kadar gösterilmiyor.",
                fontSize = 12.sp, color = Color(0xFFD4D4D4), lineHeight = 18.sp)
            Text("Eksik deneme sıfır net kabul edilmez; alanlar birbirine karıştırılmaz.",
                fontSize = 11.sp, color = Color(0xFFB0B0B0), lineHeight = 16.sp)
        }

        OfficialHistoricalScoreCard(selectedScoreType)

        // Interactive OBP & Kırık OBP Bar
        DlCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "OBP & Diploma Notu Ayarı",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = DlColors.Ink
                    )
                    Text(
                        text = "Diploma: ${String.format(Locale("tr", "TR"), "%.1f", diplomaDouble)} / 100  ·  OBP: ${String.format(Locale("tr", "TR"), "%.1f", obpValue)} / 500",
                        fontSize = 12.sp,
                        color = DlColors.Muted
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DlPill(
                        label = "Diploma (50-100)",
                        selected = !useObpScale,
                        onClick = { useObpScale = false }
                    )
                    DlPill(
                        label = "OBP (250-500)",
                        selected = useObpScale,
                        onClick = { useObpScale = true }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (useObpScale) {
                        "OBP: ${obpValue.roundToInt()} puan"
                    } else {
                        "Diploma Notu: ${String.format(Locale("tr", "TR"), "%.1f", diplomaDouble)}"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = DlColors.Ink
                )
                DlBadge(
                    text = "+${String.format(Locale("tr", "TR"), "%.1f", obpContribution)} yerleştirme puanı",
                    containerColor = DlColors.Subtle,
                    contentColor = DlColors.Ink
                )
            }

            Slider(
                value = diplomaSliderValue,
                onValueChange = { newVal ->
                    val rounded = (newVal * 2f).roundToInt() / 2f
                    diplomaSliderValue = rounded.coerceIn(50f, 100f)
                },
                onValueChangeFinished = {
                    val formatted = if (diplomaSliderValue % 1f == 0f) {
                        diplomaSliderValue.roundToInt().toString()
                    } else {
                        String.format(Locale.ROOT, "%.1f", diplomaSliderValue)
                    }
                    onUpdateTarget(target.copy(schoolGrade = formatted))
                },
                valueRange = 50f..100f,
                colors = SliderDefaults.colors(
                    thumbColor = DlColors.Ink,
                    activeTrackColor = DlColors.Ink,
                    inactiveTrackColor = DlColors.Track
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (useObpScale) "250 OBP" else "50 Diploma",
                    fontSize = 10.sp,
                    color = DlColors.Muted
                )
                Text(
                    text = if (useObpScale) "375 OBP" else "75 Diploma",
                    fontSize = 10.sp,
                    color = DlColors.Muted
                )
                Text(
                    text = if (useObpScale) "500 OBP" else "100 Diploma",
                    fontSize = 10.sp,
                    color = DlColors.Muted
                )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = DlColors.Border)
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Kırık OBP (Geçen yıl yerleştim · ×0.06)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DlColors.Ink
                    )
                    Text(
                        text = "Önceki yıl bir programa yerleştiysen OBP katsayısı 0.12 yerine 0.06 uygulanır.",
                        fontSize = 11.sp,
                        color = DlColors.Muted
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = target.brokenObp,
                    onCheckedChange = { checked ->
                        onUpdateTarget(target.copy(brokenObp = checked))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = DlColors.Ink,
                        uncheckedThumbColor = DlColors.Ink,
                        uncheckedTrackColor = DlColors.Subtle,
                        uncheckedBorderColor = DlColors.Border
                    )
                )
            }
        }

        // YÖK Atlas Hedef Mesafe Kartı
        DlCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = DlColors.Subtle,
                        border = BorderStroke(1.dp, DlColors.Border),
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.School,
                                contentDescription = null,
                                tint = DlColors.Ink,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "YÖK Atlas Hedef Mesafe Kartı",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = DlColors.Ink
                        )
                        Text(
                            text = if (target.university.isNotBlank() || target.department.isNotBlank()) {
                                listOf(target.university, target.department).filter { it.isNotBlank() }.joinToString(" · ")
                            } else if (manualRankInt != null) {
                                "Kişisel hedef sıralama: #${formatRank(manualRankInt)}"
                            } else {
                                "Henüz bir hedef bölüm veya sıralama seçilmedi"
                            },
                            fontSize = 12.sp,
                            color = DlColors.Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            val isInsideGoal = goalDistance.rankStatus.contains("içinde") ||
                (goalDistance.scoreDelta != null && goalDistance.scoreDelta >= 0.0)
            val isBandGoal = goalDistance.rankStatus.contains("bandında")

            DlBadge(
                text = goalDistance.rankStatus,
                icon = Icons.Rounded.TrendingUp,
                containerColor = when {
                    isInsideGoal -> DlColors.PositiveTint
                    isBandGoal -> DlColors.WarningTint
                    else -> DlColors.Subtle
                },
                contentColor = when {
                    isInsideGoal -> DlColors.Positive
                    isBandGoal -> DlColors.Warning
                    else -> DlColors.Ink
                }
            )

            if (goalDistance.targetRank != null || goalDistance.targetScore != null ||
                goalDistance.tytNetDelta != null || goalDistance.aytNetDelta != null
            ) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = DlColors.Border)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (goalDistance.targetRank != null) {
                        GoalMetricBox(
                            label = "Hedef Sıralama",
                            value = "#${formatRank(goalDistance.targetRank)}",
                            sub = "Geçmiş hedef verisi",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (goalDistance.targetScore != null) {
                        GoalMetricBox(
                            label = "Geçmiş Taban Puanı",
                            value = formatScore(goalDistance.targetScore),
                            sub = "Yerleşme referansı",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (goalDistance.tytNetDelta != null || goalDistance.aytNetDelta != null) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (goalDistance.tytNetDelta != null) {
                            val d = goalDistance.tytNetDelta
                            val text = if (d >= 0) "+${LocalData.net(d)} net önde" else "${LocalData.net(-d)} net kaldı"
                            GoalMetricBox(
                                label = "TYT Net Mesafesi",
                                value = text,
                                sub = tytReference
                                    ?.let { "Son yerleşen: ${LocalData.net(it)} net" }
                                    ?: "Eksik referans",
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (goalDistance.aytNetDelta != null && selectedScoreType != "TYT") {
                            val d = goalDistance.aytNetDelta
                            val secondLabel = if (selectedScoreType == "DİL") "YDT" else "AYT"
                            val text = if (d >= 0) "+${LocalData.net(d)} net önde" else "${LocalData.net(-d)} net kaldı"
                            GoalMetricBox(
                                label = "$secondLabel Net Mesafesi",
                                value = text,
                                sub = secondReference
                                    ?.let { "Son yerleşen: ${LocalData.net(it)} net" }
                                    ?: "Puan tabanlı eşik",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else if (onPickTargetProgram != null) {
                Spacer(Modifier.height(12.dp))
                DlSecondaryButton(
                    text = "YÖK Atlas'tan Hedef Bölüm Seç",
                    onClick = onPickTargetProgram,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        if (reference != null && subjectDifferences.isNotEmpty()) {
            DlCard(modifier = Modifier.fillMaxWidth()) {
                Text("Ders bazlı hedef mesafesi", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DlColors.Ink)
                Text("${reference.year} YÖK Atlas · Son yerleşen adayın kayıtlı netleri. Eksik dersler için değer üretilmez.",
                    fontSize = 11.sp, color = DlColors.Muted, lineHeight = 16.sp)
                Spacer(Modifier.height(12.dp))
                subjectDifferences.forEach { item ->
                    HorizontalDivider(color = DlColors.Border)
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(item.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = DlColors.Ink)
                            Text("Sen: ${LocalData.net(item.actual)} · Referans: ${LocalData.net(item.reference)}",
                                fontSize = 11.sp, color = DlColors.Muted)
                        }
                        Text((if (item.delta > 0) "+" else "") + LocalData.net(item.delta),
                            fontSize = 16.sp, fontWeight = FontWeight.Bold,
                            color = if (item.delta >= 0) DlColors.Positive else DlColors.Ink)
                    }
                }
                Text("Geçmiş net farkı bir yerleşme garantisi veya gelecek sıralama tahmini değildir.",
                    fontSize = 10.sp, color = DlColors.Muted, lineHeight = 15.sp)
            }
        }
    }
}

@Composable
private fun OfficialHistoricalScoreCard(scoreType: String) {
    var referenceScore by remember(scoreType) { mutableFloatStateOf(450f) }
    val band = remember(scoreType, referenceScore) { OfficialScoreReference2026.band(scoreType, referenceScore.toDouble()) }
    DlCard(modifier = Modifier.fillMaxWidth()) {
        Text("2026 ÖSYM · Yerleştirme dağılımı", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = DlColors.Ink)
        Text("Geçmiş puan eşiklerini incele. Bu değer denemelerinden hesaplanmaz ve gelecekteki sıralama tahmini değildir.",
            fontSize = 11.sp, color = DlColors.Muted, lineHeight = 16.sp)
        Spacer(Modifier.height(12.dp))
        Text(formatScore(referenceScore.toDouble()), fontSize = 32.sp, fontWeight = FontWeight.Bold, color = DlColors.Ink)
        Slider(value = referenceScore, onValueChange = { referenceScore = it.roundToInt().toFloat() },
            valueRange = 115f..560f)
        if (band != null) {
            Text("${band.lowerScore} ve üstü: ${formatRank(band.candidatesAtLeastLower)} aday",
                color = DlColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            if (band.upperScore != null && band.candidatesAtLeastUpper != null) {
                Text("${band.upperScore} ve üstü: ${formatRank(band.candidatesAtLeastUpper)} aday",
                    color = DlColors.Ink, fontSize = 12.sp)
            }
            Text("Kaynak: ÖSYM 2026-YKS Sayısal Bilgiler, sayfa 13. Eşikler arasında sıralama uydurulmaz.",
                fontSize = 10.sp, color = DlColors.Muted, lineHeight = 15.sp)
        }
    }
}

@Composable
private fun GoalMetricBox(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = DlColors.Subtle,
        border = BorderStroke(1.dp, DlColors.Border)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                color = DlColors.Muted,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = DlColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = sub,
                fontSize = 10.sp,
                color = DlColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun rememberLoadedProgram(
    programCode: Long,
    providedProgram: AtlasProgram?
): androidx.compose.runtime.State<AtlasProgram?> {
    val state = remember(programCode, providedProgram) { mutableStateOf(providedProgram) }
    LaunchedEffect(programCode, providedProgram) {
        if (providedProgram != null) {
            state.value = providedProgram
        } else if (programCode > 0L) {
            state.value = runCatching { YokAtlasCatalog.programByCode(programCode) }.getOrNull()
        } else {
            state.value = null
        }
    }
    return state
}

@Composable
private fun rememberLoadedAtlasNet(
    program: AtlasProgram?,
    providedNet: AtlasNet?
): androidx.compose.runtime.State<AtlasNet?> {
    val state = remember(program?.code, providedNet) { mutableStateOf(providedNet) }
    LaunchedEffect(program?.code, providedNet) {
        if (providedNet != null) {
            state.value = providedNet
        } else if (program != null) {
            state.value = runCatching { YokAtlasCatalog.lastPlacedNets(program).firstOrNull() }.getOrNull()
        } else {
            state.value = null
        }
    }
    return state
}

private fun formatScore(score: Double): String =
    String.format(Locale("tr", "TR"), "%.2f", score)

private fun formatRank(rank: Int): String =
    String.format(Locale("tr", "TR"), "%,d", rank)
