package com.denemelab.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val TopicChartRamp = DlColors.ChartRamp + listOf(Color(0xFFD8D8D8))

/**
 * Monochrome data-driven topic analytics workspace.
 * Focuses cleanly on:
 * 1. Konu Bazlı Net Simülatörü (interactive scenario slider where BOTH total projected net AND per-subject progress bars react dynamically to recoveryRate — A8 fix)
 * 2. Kronik Açık Haritası (topic loss cards with referenceLossPerExam, wrong/blank breakdown, and "Kumbaraya Ekle" action without duplicating FocusJournal checklist — A14 fix)
 * 3. Doğrulanmış Güçlü Konuların (verified strengths from explicit topic outcomes)
 * 4. Kayıp Nedenleri Dağılımı (monochrome donut chart & legend showing all active reasons and animating sweep progress 0f..1f — A7 fix)
 */
@Composable
fun TopicOpportunityWorkspace(
    exams: List<ExamRecord>,
    scope: AnalysisScope,
    reduceMotion: Boolean,
    onAddExam: () -> Unit,
    onAddTopicToQuestionBank: ((TopicRiskV3) -> Unit)? = null
) {
    val examListSnapshot = exams.toList()
    val data = remember(examListSnapshot, scope) {
        TopicAnalyticsV3.analyze(examListSnapshot, scope)
    }
    var gainPercent by remember(scope) { mutableFloatStateOf(50f) }
    val selectedPercent = gainPercent.roundToInt()
    val scenarioTotalGain = remember(data, selectedPercent) {
        data.scenarioGain(selectedPercent)
    }
    val scenarioBySubject = remember(data, selectedPercent) {
        data.scenarioBySubject(selectedPercent).toMap()
    }
    var selectedLesson by remember(scope) { mutableStateOf("Tümü") }
    val shown = remember(data.risks, selectedLesson) {
        data.risks.filter { selectedLesson == "Tümü" || it.lessonName == selectedLesson }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text(
                text = "Konu bazlı net simülatörü",
                color = DlColors.Ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Hangi konuyu toparlarsan ne kadar net alanı açılabilir?",
                color = DlColors.Muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        if (data.cohortCount == 0 || data.taggedExamCount == 0) {
            V3Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = DlColors.Ink
                    )
                    Spacer(Modifier.width(11.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Konu verisi bekleniyor",
                            color = DlColors.Ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "Deneme eklerken yanlış/boş konularını detaylandır. Karne OCR'dan okunan konu kayıtları da kullanılabilir.",
                            color = DlColors.Muted,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                    }
                }
                Spacer(Modifier.height(15.dp))
                V3Action("Konu detaylı deneme ekle", onAddExam)
            }
            return@Column
        }

        V3Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "SENARYO • SON ${data.cohortCount} DENEME",
                        color = DlColors.Muted,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Kayıpların ne kadarı kapanırsa?",
                        color = DlColors.Body,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "%$selectedPercent",
                        color = DlColors.Ink,
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                GainRingV3(
                    gain = scenarioTotalGain,
                    maximum = data.theoreticalTaggedGain,
                    fraction = gainPercent / 100f,
                    reduceMotion = reduceMotion
                )
            }
            Slider(
                value = gainPercent,
                onValueChange = { gainPercent = (it / 25f).roundToInt() * 25f },
                valueRange = 0f..100f,
                steps = 3,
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
                listOf(0, 25, 50, 75, 100).forEach { stepPct ->
                    Text(
                        text = "%$stepPct",
                        fontSize = 10.sp,
                        fontWeight = if (selectedPercent == stepPct) FontWeight.Bold else FontWeight.Normal,
                        color = if (selectedPercent == stepPct) DlColors.Ink else DlColors.Muted
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Surface(
                color = DlColors.Subtle,
                shape = RoundedCornerShape(15.dp),
                border = BorderStroke(1.dp, DlColors.Border)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(13.dp)
                ) {
                    Text(
                        text = "Varsayımsal artış: +${LocalData.net(scenarioTotalGain)} net",
                        color = DlColors.Ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (data.referenceNet != null) {
                        Spacer(Modifier.height(3.dp))
                        val projectedTotal = (data.referenceNet + scenarioTotalGain)
                            .coerceAtMost(data.examLimit.toDouble().coerceAtLeast(data.referenceNet))
                        Text(
                            text = "Referans ortalama ${LocalData.net(data.referenceNet)} net → Senaryo karşılığı ${LocalData.net(projectedTotal)} net",
                            color = DlColors.InkSoft,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "Önceki ${data.cohortCount} denemede kaydedilen konu yanlış ve boşlarının ortalaması esas alındı. Garanti veya puan tahmini değildir.",
                        color = DlColors.Body,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
            }
            Spacer(Modifier.height(11.dp))
            Text(
                text = "Konu etiketli ${data.taggedExamCount}/${data.cohortCount} deneme • Eksik etiketler için kazanç uydurulmadı.",
                color = DlColors.Muted,
                fontSize = 10.sp,
                lineHeight = 15.sp
            )
        }

        if (data.subjects.isNotEmpty()) {
            V3Card {
                Text(
                    text = "Ders ders açılabilecek net alanı",
                    color = DlColors.Ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "Seçtiğin %$selectedPercent kurtarma senaryosuna göre ders bazlı potansiyel ve toplam kayıp tavanı",
                    color = DlColors.Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(15.dp))
                val highest = data.subjects.maxOf { it.theoreticalRoomPerExam }.coerceAtLeast(0.001)
                data.subjects.forEachIndexed { index, subject ->
                    val scenarioPart = scenarioBySubject[subject.name] ?: 0.0
                    val maxRoomFraction = (subject.theoreticalRoomPerExam / highest).toFloat().coerceIn(0f, 1f)
                    val activeFraction = (scenarioPart / highest).toFloat().coerceIn(0f, 1f)
                    val animatedActive by animateFloatAsState(
                        targetValue = activeFraction,
                        animationSpec = tween(if (reduceMotion) 0 else 280),
                        label = "ScenarioSubjectBar_${subject.name}"
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = subject.name,
                                fontSize = 13.sp,
                                color = DlColors.Ink,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Öncelik: ${subject.focusTopic} · Tavan +${LocalData.net(subject.theoreticalRoomPerExam)} net",
                                fontSize = 10.sp,
                                color = DlColors.Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "+${LocalData.net(scenarioPart)}",
                            color = DlColors.Ink,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(DlColors.Subtle)
                    ) {
                        // Subtle ghost bar showing 100% theoretical ceiling for this subject
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(maxRoomFraction)
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(DlColors.Track)
                        )
                        // Active bar reacting dynamically to the scenario slider (A8 fix)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(animatedActive)
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(DlColors.Ink)
                        )
                    }
                    if (index != data.subjects.lastIndex) Spacer(Modifier.height(15.dp))
                }
            }
        }

        Column {
            Text(
                text = "Kronik açık haritası",
                fontSize = 20.sp,
                color = DlColors.Ink,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Etiketlenen konu hatalarının deneme başına net kaybı ve tekrar sıklığı.",
                color = DlColors.Muted,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                (listOf("Tümü") + data.subjects.map { it.name }.distinct()).forEach { label ->
                    DlPill(
                        label = label,
                        selected = selectedLesson == label,
                        onClick = { selectedLesson = label }
                    )
                }
            }
        }

        if (shown.isEmpty()) {
            V3Card {
                Text(
                    text = "Bu derste etiketlenmiş konu açığı bulunmuyor.",
                    color = DlColors.Ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Bu, konunun tamamen öğrenildiğini kanıtlamaz.",
                    color = DlColors.Muted,
                    fontSize = 11.sp
                )
            }
        } else {
            shown.take(9).forEachIndexed { index, risk ->
                val isHighFrequency = risk.seenInExams >= 3 || risk.consecutiveTaggedExams >= 2
                V3Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isHighFrequency) DlColors.Ink else DlColors.Subtle,
                            border = if (isHighFrequency) null else BorderStroke(1.dp, DlColors.Border)
                        ) {
                            Text(
                                text = "${index + 1}",
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                                color = if (isHighFrequency) Color.White else DlColors.Ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = risk.topic,
                                color = DlColors.Ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = risk.lessonName,
                                color = DlColors.Muted,
                                fontSize = 11.sp
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "-${LocalData.net(risk.referenceLossPerExam)} net",
                                color = DlColors.Ink,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "sınav başı kayıp",
                                color = DlColors.Muted,
                                fontSize = 10.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        DlBadge(
                            text = "${risk.seenInExams}/${risk.taggedExamCount} etiketli sınav",
                            containerColor = if (risk.seenInExams >= 3) DlColors.Ink else DlColors.Subtle,
                            contentColor = if (risk.seenInExams >= 3) Color.White else DlColors.Ink
                        )
                        if (risk.consecutiveTaggedExams >= 2) {
                            DlBadge(
                                text = "${risk.consecutiveTaggedExams} kez üst üste",
                                containerColor = DlColors.WarningTint,
                                contentColor = DlColors.Warning
                            )
                        }
                        if (risk.commonReason != "Belirtilmedi") {
                            DlBadge(
                                text = risk.commonReason,
                                containerColor = DlColors.Subtle,
                                contentColor = DlColors.Body
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "${risk.wrong} yanlış · ${risk.blank} boş (Toplam -${LocalData.net(risk.recentLoss)} net)",
                                color = DlColors.Body,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Son görülme: ${LocalData.date(risk.lastDate)}",
                                color = DlColors.Muted,
                                fontSize = 10.sp
                            )
                        }
                        if (onAddTopicToQuestionBank != null) {
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                onClick = { onAddTopicToQuestionBank(risk) },
                                shape = RoundedCornerShape(12.dp),
                                color = DlColors.Subtle,
                                border = BorderStroke(1.dp, DlColors.Border)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.BookmarkAdd,
                                        contentDescription = null,
                                        tint = DlColors.Ink,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Kumbaraya Ekle",
                                        color = DlColors.Ink,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (shown.size > 9) {
            Text(
                text = "+${shown.size - 9} ek konu: ders filtresiyle daha fazlasını gör.",
                fontSize = 11.sp,
                color = DlColors.Muted
            )
        }

        Column {
            Text(
                text = "Doğrulanmış güçlü konuların",
                fontSize = 20.sp,
                color = DlColors.Ink,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Sadece karnede veya konu dağılımında açıkça doğrulanan soru verileriyle belirlenir.",
                fontSize = 11.sp,
                color = DlColors.Muted,
                lineHeight = 16.sp
            )
        }
        V3Card {
            if (data.strengths.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = DlColors.Ink
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Henüz doğrulanmış güçlü konu kanıtı yok",
                        fontWeight = FontWeight.SemiBold,
                        color = DlColors.Ink,
                        fontSize = 13.sp
                    )
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    text = "En az 2 ayrı denemede toplam 5+ soruluk konu bazlı doğru/yanlış dağılımı (OCR karne okuma veya konu kazanım kayıtları) eklendiğinde %85 ve üzeri isabet sağladığın konular burada listelenir. Etiketlenmemiş hata, başarı sayılmaz.",
                    color = DlColors.Muted,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            } else {
                data.strengths.take(6).forEachIndexed { index, strength ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Güçlü konu",
                            tint = DlColors.Ink,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(11.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = strength.topic,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = DlColors.Ink,
                                maxLines = 2
                            )
                            Text(
                                text = "${strength.lessonName} · ${strength.examsSeen} deneme · ${strength.correct} D / ${strength.wrong} Y / ${strength.blank} B",
                                fontSize = 10.sp,
                                color = DlColors.Muted
                            )
                        }
                        DlBadge(
                            text = "%${(strength.accuracy * 100).roundToInt()}",
                            containerColor = DlColors.PositiveTint,
                            contentColor = DlColors.Positive
                        )
                    }
                    if (index < minOf(6, data.strengths.size) - 1) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            color = DlColors.Border
                        )
                    }
                }
            }
        }

        Column {
            Text(
                text = "Kayıp nedenleri dağılımı",
                fontSize = 20.sp,
                color = DlColors.Ink,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Sadece nedeni belirtilmiş, konuya bağlanmış yanlışlar.",
                color = DlColors.Muted,
                fontSize = 11.sp
            )
        }
        V3Card {
            if (data.reasons.isEmpty()) {
                Text(
                    text = "Henüz hata nedeni girilmedi. Bilgi mi, dikkat mi, süre mi? Yanlışları detaylandırınca bu dağılım görünür.",
                    color = DlColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ReasonDonutV3(data.reasons, reduceMotion)
                    Spacer(Modifier.width(15.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val total = data.reasons.sumOf { it.count }.coerceAtLeast(1)
                        // Show ALL active reasons instead of .take(5) (Bug A7 fix)
                        data.reasons.forEachIndexed { index, item ->
                            val shade = TopicChartRamp[index % TopicChartRamp.size]
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .background(shade, CircleShape)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = item.reason,
                                    modifier = Modifier.weight(1f),
                                    color = DlColors.Ink,
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.count} (%${(item.count * 100.0 / total).roundToInt()})",
                                    color = DlColors.Ink,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Bu yüzdeler tüm yanlışların değil, nedeni etiketlenmiş yanlışların dağılımıdır.",
                    color = DlColors.Muted,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }
    }
}

@Composable
private fun V3Card(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = DlColors.Surface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, DlColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(17.dp),
            content = content
        )
    }
}

@Composable
private fun V3Action(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = DlColors.Ink,
        shape = RoundedCornerShape(15.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(14.dp),
            color = Color.White,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun GainRingV3(
    gain: Double,
    maximum: Double,
    fraction: Float,
    reduceMotion: Boolean
) {
    var revealed by remember { mutableStateOf(reduceMotion) }
    LaunchedEffect(Unit) {
        revealed = true
    }
    val pct by animateFloatAsState(
        targetValue = if (revealed) fraction.coerceIn(0f, 1f) else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 540),
        label = "GainScenarioRing"
    )
    Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(10.dp)
                .semantics {
                    contentDescription = "Varsayımsal artış ${LocalData.net(gain)} net, tavan ${LocalData.net(maximum)} net"
                }
        ) {
            val width = 12.dp.toPx()
            drawArc(
                color = DlColors.Subtle,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width, cap = StrokeCap.Round)
            )
            drawArc(
                color = DlColors.Ink,
                startAngle = -90f,
                sweepAngle = 360f * pct,
                useCenter = false,
                style = Stroke(width, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "+${LocalData.net(gain)}",
                color = DlColors.Ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "NET SENARYO",
                color = DlColors.Muted,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ReasonDonutV3(items: List<ReasonShareV3>, reduceMotion: Boolean) {
    var revealed by remember(items) { mutableStateOf(reduceMotion) }
    LaunchedEffect(items) {
        revealed = true
    }
    val complete by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(if (reduceMotion) 0 else 720),
        label = "ReasonDonut"
    )
    val total = items.sumOf { it.count }.coerceAtLeast(1)
    Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(8.dp)
                .semantics {
                    contentDescription = "Hata nedenlerine göre ${items.size} kategori, toplam $total etiketli yanlış"
                }
        ) {
            val stroke = 13.dp.toPx()
            var start = -90f
            items.forEachIndexed { index, item ->
                val sweep = 360f * item.count / total * complete
                val shade = TopicChartRamp[index % TopicChartRamp.size]
                if (sweep > 0f) {
                    drawArc(
                        color = shade,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(stroke, cap = StrokeCap.Butt)
                    )
                }
                start += sweep
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$total",
                color = DlColors.Ink,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
            Text(
                text = "etiketli",
                color = DlColors.Muted,
                fontSize = 10.sp
            )
        }
    }
}
