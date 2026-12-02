package com.denemelab.preview

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private val Black = DlColors.Ink
private val Grey = DlColors.Muted
private val Pale = DlColors.Subtle
private val Border = DlColors.Border
private val Off = DlColors.Track
private val White = DlColors.Surface

@Composable
fun AnalysisDashboard(
    exams: List<ExamRecord>,
    category: String,
    onCategory: (String) -> Unit,
    onAdd: () -> Unit,
    reduceMotion: Boolean,
    onAddTopicToQuestionBank: ((TopicRiskV3) -> Unit)? = null
) {
    val examListSnapshot = exams.toList()
    val scopes = remember(examListSnapshot, category) {
        AnalysisEngine.scopes(examListSnapshot, category)
    }
    // A12: Auto-select the first scope in availableScopes that actually has exams
    val defaultScopeKey = remember(examListSnapshot, scopes, category) {
        val firstNonEmpty = scopes.firstOrNull { scope -> examListSnapshot.any(scope::contains) }
            ?: scopes.firstOrNull()
        firstNonEmpty?.let { "${it.examType}|${it.detail}" }.orEmpty()
    }
    var selectedScope by remember(category, defaultScopeKey) { mutableStateOf(defaultScopeKey) }
    var plotCount by remember { mutableIntStateOf(5) }

    val current = remember(scopes, selectedScope, examListSnapshot, category) {
        scopes.firstOrNull { "${it.examType}|${it.detail}" == selectedScope }
            ?: scopes.firstOrNull { scope -> examListSnapshot.any(scope::contains) }
            ?: scopes.firstOrNull()
            ?: AnalysisScope(category, "TYT")
    }
    // A15: Memoize heavy analysis computations
    val validScoped = remember(examListSnapshot, current) {
        examListSnapshot.filter { current.contains(it) &&
            ExamRules.validCounts(it.category, it.examType, it.subject, it.correct, it.wrong, it.blank) }
            .sortedWith(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt }.thenBy { it.id })
    }
    // Raw-net statistics must use equal-length branch tests; the normalized
    // laboratory and trend graph can still include all valid branch lengths.
    val snapshot = remember(validScoped, current) {
        val last = validScoped.lastOrNull()
        val length = last?.let { it.correct + it.wrong + it.blank }
        val comparable = if (current.category == "Branş" && length != null)
            validScoped.filter { it.correct + it.wrong + it.blank == length } else validScoped
        AnalysisEngine.analyze(comparable, current)
    }
    val stable = remember(snapshot.history, snapshot.questionLimit) {
        AnalysisIntelligence.stability(snapshot.history, snapshot.questionLimit)
    }
    val lossRanking = remember(snapshot.subjectInsights) {
        AnalysisIntelligence.lossRanking(snapshot.subjectInsights)
    }
    val latest = snapshot.last

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 122.dp)
    ) {
        Text("Analiz", color = Black, fontWeight = FontWeight.Bold, fontSize = 30.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Net, süre, konu ve hata verilerini profesyonel ölçekte incele.",
            color = Grey,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(23.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AnalysisPill("Genel denemeler", category == "Genel", Modifier.weight(1f)) {
                onCategory("Genel")
            }
            AnalysisPill("Branş denemeleri", category == "Branş", Modifier.weight(1f)) {
                onCategory("Branş")
            }
        }
        Spacer(Modifier.height(13.dp))
        if (scopes.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                scopes.forEach { scope ->
                    val key = "${scope.examType}|${scope.detail}"
                    val countInScope = remember(examListSnapshot, scope) {
                        examListSnapshot.count(scope::contains)
                    }
                    val baseLabel = when {
                        scope.category == "Branş" -> "${scope.examType} · ${scope.detail}"
                        scope.examType == "AYT" && scope.detail.isBlank() -> "AYT · Belirsiz"
                        else -> scope.label
                    }
                    val label = if (countInScope > 0) "$baseLabel ($countInScope)" else baseLabel
                    AnalysisPill(label, scope == current, Modifier) {
                        selectedScope = key
                    }
                }
            }
            Spacer(Modifier.height(21.dp))
        }

        if (latest == null) {
            DashboardCard {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Henüz karşılaştırılabilir deneme yok",
                    color = Black,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Bu sınav türünden bir deneme eklediğinde net pusulan, konu haritan ve gelişim grafiğin açılır.",
                    color = Grey,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(18.dp))
                DarkAction("İlk denemeni ekle", onAdd)
            }
            return@Column
        }

        DashboardCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "NET PUSULASI",
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Bold,
                    color = Grey,
                    modifier = Modifier.weight(1f)
                )
                Text("${snapshot.history.size} deneme", color = Grey, fontSize = 11.sp)
            }
            Spacer(Modifier.height(1.dp))
            SpeedGauge(latest.net, snapshot.questionLimit, reduceMotion)
            HorizontalDivider(color = Border)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricLabel(
                    label = "Son 3 ort.",
                    value = snapshot.average?.let { LocalData.net(it) } ?: "—",
                    modifier = Modifier.weight(1f)
                )
                MetricLabel(
                    label = "Son 5 aralık",
                    value = if (snapshot.recent.size < 2) "—" else
                        "${LocalData.net(snapshot.minNet ?: 0.0)}–${LocalData.net(snapshot.maxNet ?: 0.0)}",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(15.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                DistributionDonut(latest.correct, latest.wrong, latest.blank, reduceMotion)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Bu denemedeki kayıp alanı",
                        fontSize = 13.sp,
                        color = Black,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = "${latest.wrong} yanlış · ${latest.blank} boş",
                        color = Grey,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    val possible = latest.wrong * 1.25 + latest.blank
                    Text(
                        text = "Tamamı doğru olsa +${LocalData.net(possible)} net",
                        fontSize = 11.sp,
                        color = Black,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Teorik üst sınır; net artışı garantisi değildir.",
                        fontSize = 10.sp,
                        color = Grey,
                        lineHeight = 14.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(23.dp))

        SectionHeader("Performans laboratuvarı", "Gerçek kayıtlar · İstatistiksel ölçümler")
        PerformanceLaboratory(examListSnapshot, current, reduceMotion)
        Spacer(Modifier.height(23.dp))

        if (current.category == "Branş" && validScoped.size != snapshot.history.size) {
            Text("Ham net ve süre kartları son denemeyle aynı soru sayısındaki kayıtları kullanır. Normalize grafik ve laboratuvar tüm geçerli soru sayılarını kapsar.", color = Grey, fontSize = 11.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(14.dp))
        }
        // A11: Interactive Trend Chart with Y-axis, values, and tap-to-inspect tooltip
        SectionHeader("Net ritmin", if (current.category == "Branş") "Soru sayısına göre normalize edilmiş net oranı" else "Aynı sınav türünde ölçülen gerçek netlerin")
        DashboardCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Gelişim çizgisi",
                        fontWeight = FontWeight.SemiBold,
                        color = Black,
                        fontSize = 14.sp
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Yayın zorluğu değişebilir; tek denemeye göre karar verme.",
                        color = Grey,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5, 10, 30).forEach { count ->
                    AnalysisPill("Son $count", plotCount == count, Modifier.weight(1f)) { plotCount = count }
                }
            }
            Spacer(Modifier.height(12.dp))
            val plotted = remember(validScoped, plotCount) {
                validScoped.takeLast(plotCount)
            }
            val trendPoints = remember(plotted, current) {
                plotted.map { exam ->
                    val subtitleParts = buildList {
                        if (exam.publisher.isNotBlank()) add(exam.publisher)
                        if (exam.name.isNotBlank()) add(exam.name)
                        if (exam.durationSeconds > 0) add(ExamChronometerLogic.formatShortDuration(exam.durationSeconds))
                    }
                    DlTrendPoint(
                        value = if (current.category == "Branş") 100.0 * exam.net / (exam.correct + exam.wrong + exam.blank) else exam.net,
                        label = LocalData.date(exam.examDate),
                        subtitle = subtitleParts.joinToString(" · "),
                        badge = exam.difficulty.takeIf { it.isNotBlank() && it != "Belirtilmedi" }.orEmpty()
                    )
                }
            }
            DlInteractiveTrendChart(
                points = trendPoints,
                reduceMotion = reduceMotion,
                valueUnit = if (current.category == "Branş") "% net oranı" else "net"
            )
            if (snapshot.previousAverage != null && snapshot.trendDelta != null) {
                Spacer(Modifier.height(13.dp))
                val windowSize = if (snapshot.history.size == 4) 2 else minOf(3, snapshot.history.size)
                Text(
                    text = "Son $windowSize deneme ortalaması, önceki döneme göre ${signedNet(snapshot.trendDelta!!)} net",
                    color = Black,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            } else {
                Spacer(Modifier.height(9.dp))
                // A9 fix: Updated copy to match 2+2 window in AnalysisEngine
                Text(
                    text = "Dönem karşılaştırması için en az 4 karşılaştırılabilir deneme gerekir.",
                    color = Grey,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
        Spacer(Modifier.height(23.dp))

        // A6: Normalized StabilityRing & direction pill
        SectionHeader("Net istikrarı", "Bir kerelik sıçrama mı, kalıcı performans mı?")
        DashboardCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stable.status,
                            color = Black,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (!stable.direction.isNullOrBlank()) {
                            DlBadge(
                                text = stable.direction,
                                containerColor = DlColors.Subtle,
                                contentColor = DlColors.Ink
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stable.explanation,
                        color = Grey,
                        fontSize = 11.sp,
                        lineHeight = 16.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                StabilityRing(
                    spread = stable.spread,
                    progressFraction = stable.progress,
                    reduceMotion = reduceMotion
                )
            }
            Spacer(Modifier.height(12.dp))
            HorizontalDivider(color = Border)
            Spacer(Modifier.height(11.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                MetricLabel(
                    label = "Son 5 ortalama",
                    value = stable.average?.let { LocalData.net(it) } ?: "—",
                    modifier = Modifier.weight(1f)
                )
                MetricLabel(
                    label = "Net sapması",
                    value = stable.spread?.let { LocalData.net(it) } ?: "—",
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Sapma küçüldükçe netlerin birbirine yaklaşır; yüksek ortalama ile birlikte değerlendirilmelidir.",
                color = Grey,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }
        Spacer(Modifier.height(23.dp))

        // A10: TYT 10 Sub-Lesson Drill-Down & AYT ÖSYM Order in "Ders röntgeni"
        SectionHeader("Ders röntgeni", "Net kaybının hangi derste ve alt derste biriktiğini gör")
        if (snapshot.subjectInsights.isEmpty()) {
            DashboardCard {
                Text(
                    text = "Ders kırılımı yok",
                    fontSize = 15.sp,
                    color = Black,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(7.dp))
                Text(
                    text = "Bu denemenin yalnızca toplam neti kaydedilmiş. Ders bazlı kayıt eklediğinde burası otomatik dolacak.",
                    color = Grey,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(13.dp))
                ThinAction("Ders sonuçlu deneme ekle", onAdd)
            }
        } else {
            DashboardCard {
                if (snapshot.subjectSource?.id != latest.id) {
                    Text(
                        text = "Ders ayrıntıları ${LocalData.date(snapshot.subjectSource?.examDate ?: 0)} tarihli son ayrıntılı kayıttan alındı.",
                        color = Grey,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(Modifier.height(12.dp))
                }
                snapshot.subjectInsights.forEachIndexed { index, subject ->
                    SubjectLossLine(subject, reduceMotion)
                    if (index != snapshot.subjectInsights.lastIndex) {
                        HorizontalDivider(
                            color = Border,
                            modifier = Modifier.padding(vertical = 13.dp)
                        )
                    }
                }
                Spacer(Modifier.height(13.dp))
                Text(
                    text = "Daireler ders netinin soru sayısına oranını gösterir. Net değişimi yalnızca önceki ders kaydı varsa hesaplanır.",
                    color = Grey,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
        }
        Spacer(Modifier.height(23.dp))

        // A13: Difficulty, Mood & Pace/Time Context Cards
        val pace = snapshot.paceInsight
        if (pace != null) {
            SectionHeader(
                title = "Süre & hız röntgeni",
                subtitle = "Kronometre veya süre kaydı girilen ${pace.timedExamCount} denemenin zaman verimliliği"
            )
            PaceInsightCard(pace = pace, examType = current.examType)
            Spacer(Modifier.height(23.dp))
        }

        val contextInsight = snapshot.contextInsight
        if (contextInsight != null) {
            SectionHeader(
                title = "Zorluk & ruh hali karşılaştırması",
                subtitle = "Farklı sınav zorluklarında ve sınav modlarında ortalama net performansın"
            )
            ContextInsightCard(contextInsight = contextInsight)
            Spacer(Modifier.height(23.dp))
        }

        // TopicOpportunityWorkspace (Simulator, Chronic Risk Map, Verified Strengths, Reason Breakdown)
        TopicOpportunityWorkspace(
            exams = validScoped,
            scope = current,
            reduceMotion = reduceMotion,
            onAddExam = onAdd,
            onAddTopicToQuestionBank = null
        )
        Spacer(Modifier.height(23.dp))


    }
}

@Composable
private fun PerformanceLaboratory(history: List<ExamRecord>, scope: AnalysisScope, reduceMotion: Boolean) {
    var window by remember(scope) { mutableIntStateOf(10) }
    val profile = remember(history, scope, window) {
        PerformanceAnalytics.analyze(history, scope, if (window == 0) null else window)
    }
    fun format(value: Double?): String = value?.let { LocalData.net(it) } ?: "—"
    DashboardCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf(5 to "Son 5", 10 to "Son 10", 0 to "Tümü").forEach { (value, label) ->
                AnalysisPill(label, window == value, Modifier.weight(1f)) { window = value }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("NORMALİZE NET ORANI", fontSize = 10.sp, letterSpacing = 1.3.sp,
            fontWeight = FontWeight.Bold, color = Grey)
        Text(
            profile.meanRate?.let { "%"+LocalData.net(it) } ?: "—",
            fontSize = 34.sp, color = Black, fontWeight = FontWeight.Bold
        )
        Text("${profile.validCount} / ${profile.recordedCount} geçerli deneme · Denemeler eşit ağırlıklı",
            fontSize = 11.sp, color = Grey)
        if (profile.validCount != profile.recordedCount) {
            Text("Soru toplamı geçersiz kayıtlar bu panelin hesaplamasına alınmadı; arşiv korunuyor.",
                fontSize = 11.sp, color = Grey, lineHeight = 16.sp)
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = Border)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricLabel("Medyan (%)", format(profile.medianRate), Modifier.weight(1f))
            MetricLabel("Sapma (yp)", format(profile.sampleDeviation), Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricLabel("Eğim (yp/deneme)", format(profile.slopePerExam), Modifier.weight(1f))
            MetricLabel("İşaretleme doğruluğu (%)", format(profile.accuracy), Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricLabel("Orta %50 aralığı",
                if (profile.lowerQuartile != null && profile.upperQuartile != null)
                    "${format(profile.lowerQuartile)}–${format(profile.upperQuartile)}" else "—",
                Modifier.weight(1f))
            MetricLabel("İşaretleme oranı (%)", format(profile.attemptRate), Modifier.weight(1f))
        }
        Spacer(Modifier.height(18.dp))
        val total = profile.correct + profile.wrong + profile.blank
        if (total > 0L) {
            val targetCorrect = profile.correct.toFloat() / total.toFloat()
            val targetWrong = profile.wrong.toFloat() / total.toFloat()
            val correctFraction by animateFloatAsState(targetCorrect, tween(if (reduceMotion) 0 else 450), label = "correct")
            val wrongFraction by animateFloatAsState(targetWrong, tween(if (reduceMotion) 0 else 450), label = "wrong")
            Canvas(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))
                .semantics { contentDescription = "Doğru ${profile.correct}, yanlış ${profile.wrong}, boş ${profile.blank}" }) {
                drawRect(Off)
                val correctWidth = size.width * correctFraction.coerceIn(0f, 1f)
                val wrongWidth = size.width * wrongFraction.coerceIn(0f, 1f)
                drawRect(Color(0xFF15803D), size = Size(correctWidth, size.height))
                drawRect(Color(0xFFDC2626), topLeft = Offset(correctWidth, 0f),
                    size = Size(wrongWidth.coerceAtMost(size.width - correctWidth), size.height))
            }
            Spacer(Modifier.height(7.dp))
            Text("D ${profile.correct}   ·   Y ${profile.wrong}   ·   B ${profile.blank}",
                color = Grey, fontSize = 12.sp)
        }
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = Border)
        Spacer(Modifier.height(14.dp))
        Text("SÜRE / NET KORELASYONU", fontSize = 10.sp, letterSpacing = 1.1.sp,
            fontWeight = FontWeight.Bold, color = Grey)
        Spacer(Modifier.height(4.dp))
        Text(profile.timeCorrelation?.let { "r = "+LocalData.net(it) } ?: "Yeterli değişken veri yok",
            fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Black)
        Text("${profile.timedCount} süreli deneme · En az 8 eşleşmiş ve değişken gözlem gerekir.",
            fontSize = 11.sp, color = Grey, lineHeight = 16.sp)
        if (profile.timedObservations.size >= 2) {
            Spacer(Modifier.height(12.dp))
            TimingScatterPlot(profile.timedObservations, reduceMotion)
        }
        Spacer(Modifier.height(7.dp))
        Text("yp: yüzde puan. Sapma için en az 3, eğim için en az 5 deneme gerekir. Eğim bir gelecek tahmini değildir; korelasyon nedensellik göstermez.",
            fontSize = 10.sp, color = Grey, lineHeight = 15.sp)
    }
}

@Composable
private fun TimingScatterPlot(points: List<TimedObservation>, reduceMotion: Boolean) {
    var selected by remember(points) { mutableStateOf<Long?>(null) }
    var revealed by remember(points, reduceMotion) { mutableStateOf(reduceMotion) }
    LaunchedEffect(points, reduceMotion) { revealed = true }
    val alpha by animateFloatAsState(if (revealed) 1f else 0f, tween(if (reduceMotion) 0 else 360), label = "scatter")
    val minX = points.minOf { it.secondsPerQuestion }
    val maxX = points.maxOf { it.secondsPerQuestion }
    val minY = points.minOf { it.netRate }
    val maxY = points.maxOf { it.netRate }
    val xPad = ((maxX - minX) * 0.1).coerceAtLeast(1.0)
    val yPad = ((maxY - minY) * 0.1).coerceAtLeast(1.0)
    fun coordinate(point: TimedObservation, width: Float, height: Float, padding: Float): Offset {
        val x = ((point.secondsPerQuestion - minX + xPad) / (maxX - minX + 2 * xPad)).toFloat()
        val y = ((point.netRate - minY + yPad) / (maxY - minY + 2 * yPad)).toFloat()
        return Offset(padding + x * (width - 2 * padding).coerceAtLeast(1f),
            height - padding - y * (height - 2 * padding).coerceAtLeast(1f))
    }
    Text("NET ORANI (%)", color = Grey, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    Canvas(Modifier.fillMaxWidth().height(164.dp)
        .semantics { contentDescription = "Süre ve net dağılımı, ${points.size} deneme" }
        .pointerInput(points) {
            detectTapGestures { tap ->
                val nearest = points.minByOrNull {
                    val c = coordinate(it, size.width.toFloat(), size.height.toFloat(), 14.dp.toPx())
                    (tap.x - c.x) * (tap.x - c.x) + (tap.y - c.y) * (tap.y - c.y)
                }
                selected = nearest?.examId
            }
        }) {
        val pad = 14.dp.toPx()
        for (i in 0..4) {
            val y = pad + (size.height - 2 * pad).coerceAtLeast(1f) * i / 4f
            drawLine(Border, Offset(pad, y), Offset(size.width - pad, y), strokeWidth = 1.dp.toPx())
        }
        points.forEach { point ->
            val center = coordinate(point, size.width, size.height, pad)
            val active = selected == point.examId
            if (active) drawCircle(Black.copy(alpha = 0.13f * alpha), 10.dp.toPx(), center)
            drawCircle(if (active) Black else Grey, if (active) 5.dp.toPx() else 3.5.dp.toPx(), center, alpha = alpha)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("${LocalData.net(minX)} sn/soru", fontSize = 10.sp, color = Grey)
        Text("${LocalData.net(maxX)} sn/soru", fontSize = 10.sp, color = Grey)
    }
    val active = points.firstOrNull { it.examId == selected }
    Spacer(Modifier.height(8.dp))
    Text(
        active?.let { "${it.label} · ${LocalData.net(it.secondsPerQuestion)} sn/soru · %${LocalData.net(it.netRate)} net oranı" }
            ?: "Noktalara dokunarak deneme değerlerini incele.",
        color = Black, fontSize = 11.sp, lineHeight = 16.sp
    )
}

@Composable
private fun PaceInsightCard(pace: PaceInsight, examType: String) {
    DashboardCard {
        val avgMin = (pace.averageDurationSeconds / 60.0).roundToInt()
        val officialMin = pace.officialMinutes
        val deltaMin = avgMin - officialMin
        val statusText = when {
            deltaMin <= -10 -> "Resmî süreden ${-deltaMin} dk erken"
            deltaMin <= 0 -> "Resmî süre içinde ($avgMin / $officialMin dk)"
            else -> "Resmî süreyi +$deltaMin dk aşıyor"
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = ExamChronometerLogic.formatShortDuration(pace.averageDurationSeconds),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Black
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "Ortalama tamamlama süresi (Resmî ÖSYM: $officialMin dk)",
                    fontSize = 11.sp,
                    color = Grey
                )
            }
            DlBadge(
                text = statusText,
                icon = Icons.Rounded.Timer,
                containerColor = if (deltaMin <= 0) DlColors.Subtle else DlColors.WarningTint,
                contentColor = if (deltaMin <= 0) DlColors.Ink else DlColors.Warning
            )
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = Border)
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricLabel(
                label = "Dakika başı net",
                value = "${LocalData.net(pace.netPerMinute)} net/dk",
                modifier = Modifier.weight(1f)
            )
            MetricLabel(
                label = "Soru başı süre",
                value = "${pace.secondsPerQuestion.roundToInt()} sn/soru",
                modifier = Modifier.weight(1f)
            )
            MetricLabel(
                label = "Süreli deneme",
                value = "${pace.timedExamCount} kayıt",
                modifier = Modifier.weight(1f)
            )
        }

        if (pace.lessonAverageSeconds.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = Border)
            Spacer(Modifier.height(11.dp))
            Text(
                text = "Ders / tur başına ortalama süre",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Black
            )
            Spacer(Modifier.height(8.dp))
            val totalLessonSec = pace.lessonAverageSeconds.values.sum().coerceAtLeast(1)
            val templatesByKey = remember(examType) {
                (ExamStructure.subjectsForEntry(examType, "SAY") +
                    ExamStructure.subjectsForEntry(examType, "EA") +
                    ExamStructure.subjectsForEntry(examType, "SÖZ") +
                    ExamStructure.subjects(examType, ""))
                    .associate { it.key to it.title }
            }
            pace.lessonAverageSeconds.entries.forEach { (key, sec) ->
                val title = templatesByKey[key]
                    ?: if (key == "branch") "Branş" else ExamStructure.groupName(examType, key)
                val share = (sec.toFloat() / totalLessonSec).coerceIn(0f, 1f)
                Column(Modifier.padding(bottom = 8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = title,
                            fontSize = 12.sp,
                            color = DlColors.Body,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = ExamChronometerLogic.formatShortDuration(sec),
                            fontSize = 12.sp,
                            color = Black,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(Pale)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(share)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(Black)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextInsightCard(contextInsight: ContextInsight) {
    DashboardCard {
        if (contextInsight.byDifficulty.isNotEmpty()) {
            Text(
                text = "Algılanan zorluğa göre ortalama net",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Black
            )
            Spacer(Modifier.height(10.dp))
            val maxDiffNet = contextInsight.byDifficulty.maxOf { it.averageNet }.coerceAtLeast(1.0)
            contextInsight.byDifficulty.forEach { bucket ->
                val ratio = (bucket.averageNet / maxDiffNet).toFloat().coerceIn(0f, 1f)
                Column(Modifier.padding(bottom = 9.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            DifficultyMiniBadge(bucket.label)
                            Text(
                                text = "${bucket.count} deneme",
                                fontSize = 11.sp,
                                color = Grey
                            )
                        }
                        Text(
                            text = "${LocalData.net(bucket.averageNet)} net",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Black
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Pale)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ratio)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(Black)
                        )
                    }
                }
            }
        }

        if (contextInsight.byDifficulty.isNotEmpty() && contextInsight.byMood.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = Border)
            Spacer(Modifier.height(12.dp))
        }

        if (contextInsight.byMood.isNotEmpty()) {
            Text(
                text = "Sınav anı ruh haline göre ortalama net",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = Black
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                contextInsight.byMood.forEach { bucket ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Pale,
                        border = BorderStroke(1.dp, Border)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = bucket.label,
                                fontSize = 11.sp,
                                color = Grey,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "${LocalData.net(bucket.averageNet)} net",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = Black
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${bucket.count} deneme",
                                fontSize = 10.sp,
                                color = Grey
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalysisPill(
    label: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier,
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) Black else Pale,
        border = if (selected) null else BorderStroke(1.dp, Border)
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else Grey,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

@Composable
private fun DashboardCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = White,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            content = content
        )
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Text(title, color = Black, fontSize = 19.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Text(subtitle, color = Grey, fontSize = 12.sp, lineHeight = 17.sp)
    Spacer(Modifier.height(13.dp))
}

@Composable
private fun MetricLabel(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, color = Grey, fontSize = 11.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            color = Black,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpeedGauge(net: Double, limit: Int, reduceMotion: Boolean) {
    val maxValue = limit.coerceAtLeast(1)
    val progress = if (net <= 0.0) 0f else (net / maxValue).toFloat().coerceIn(0f, 1f)
    var revealed by remember(net, maxValue) { mutableFloatStateOf(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(net, maxValue) { revealed = 1f }
    val animated by animateFloatAsState(
        targetValue = progress * revealed,
        animationSpec = tween(if (reduceMotion) 0 else 880),
        label = "NetPusula"
    )
    // A11 fix: when net <= 0.0, activeTicks is 0 so zero net lights up ZERO ticks
    val activeTicks = if (net <= 0.0 || animated <= 0f) 0 else ((animated * 12f).roundToInt() + 1).coerceIn(1, 13)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(209.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            Modifier
                .size(208.dp)
                .semantics {
                    contentDescription = "${LocalData.net(net)} net, $maxValue soruda"
                }
        ) {
            val sw = 15.dp.toPx()
            val inset = sw / 2 + 7.dp.toPx()
            val rectSize = Size(size.width - inset * 2, size.height - inset * 2)
            val centerOffset = Offset(inset, inset)
            drawArc(
                color = Pale,
                startAngle = 150f,
                sweepAngle = 240f,
                useCenter = false,
                topLeft = centerOffset,
                size = rectSize,
                style = Stroke(sw, cap = StrokeCap.Round)
            )
            if (animated > 0f) {
                drawArc(
                    color = Black,
                    startAngle = 150f,
                    sweepAngle = 240f * animated,
                    useCenter = false,
                    topLeft = centerOffset,
                    size = rectSize,
                    style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
            val radius = (size.width / 2) - 34.dp.toPx()
            for (i in 0..12) {
                val rad = Math.toRadians(150.0 + i * 20.0)
                val c = Offset(size.width / 2f, size.height / 2f)
                val r1 = radius - 5.dp.toPx()
                val r2 = radius
                val isLit = i < activeTicks
                drawLine(
                    color = if (isLit) Black else Off,
                    start = Offset(c.x + cos(rad).toFloat() * r1, c.y + sin(rad).toFloat() * r1),
                    end = Offset(c.x + cos(rad).toFloat() * r2, c.y + sin(rad).toFloat() * r2),
                    strokeWidth = 1.35.dp.toPx()
                )
            }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 24.dp)
        ) {
            Text(LocalData.net(net), fontSize = 37.sp, fontWeight = FontWeight.Bold, color = Black)
            Spacer(Modifier.height(3.dp))
            Text(
                text = "SON DENEME NETİ",
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.0.sp,
                color = Grey
            )
            Spacer(Modifier.height(7.dp))
            Text("$maxValue soru", fontSize = 11.sp, color = Grey)
        }
    }
}

@Composable
private fun DistributionDonut(correct: Int, wrong: Int, blank: Int, reduceMotion: Boolean) {
    val total = max(1, correct + wrong + blank)
    var revealed by remember(correct, wrong, blank) { mutableFloatStateOf(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(correct, wrong, blank) { revealed = 1f }
    val completion by animateFloatAsState(
        targetValue = revealed,
        animationSpec = tween(if (reduceMotion) 0 else 540),
        label = "Distribution"
    )
    Box(Modifier.size(79.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .padding(7.dp)
                .semantics {
                    contentDescription = "$correct doğru, $wrong yanlış, $blank boş"
                }
        ) {
            val sw = 8.dp.toPx()
            var start = -90f
            listOf(correct to Black, wrong to Grey, blank to Off).forEach { (v, c) ->
                val sweep = 360f * v / total * completion
                if (sweep > 0f) {
                    drawArc(
                        color = c,
                        startAngle = start,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = Stroke(sw, cap = StrokeCap.Butt)
                    )
                }
                start += sweep
            }
        }
        Text("$correct", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Black)
    }
}

@Composable
private fun SubjectLossLine(subject: SubjectInsight, reduceMotion: Boolean) {
    var showSubSubjects by remember(subject.name) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TinySubjectRing(subject.fraction, reduceMotion)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = subject.name,
                        color = Black,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                    if (subject.averageSeconds > 0) {
                        DlBadge(
                            text = ExamChronometerLogic.formatShortDuration(subject.averageSeconds),
                            containerColor = Pale,
                            contentColor = DlColors.Body
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${subject.correct} D · ${subject.wrong} Y · ${subject.blank} B",
                    color = Grey,
                    fontSize = 11.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Tüm kayıp sorular doğru olursa en fazla +${LocalData.net(subject.theoreticalRoom)} net",
                    color = Grey,
                    fontSize = 10.sp,
                    lineHeight = 13.sp
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = LocalData.net(subject.net),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Black
                )
                Text("/ ${subject.questions}", color = Grey, fontSize = 10.sp)
                subject.difference?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = signedNet(it),
                        fontSize = 10.sp,
                        color = Black,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // A10: Expandable TYT 10 sub-lesson drill-down when subSubjects is non-empty
        if (subject.subSubjects.isNotEmpty()) {
            Spacer(Modifier.height(9.dp))
            Surface(
                onClick = { showSubSubjects = !showSubSubjects },
                shape = RoundedCornerShape(12.dp),
                color = Pale,
                border = BorderStroke(1.dp, Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (showSubSubjects) "Alt dersleri gizle (${subject.subSubjects.size})"
                        else "Alt dersleri gör (${subject.subSubjects.size})",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Black
                    )
                    Icon(
                        imageVector = if (showSubSubjects) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = Black,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            AnimatedVisibility(visible = showSubSubjects) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subject.subSubjects.forEach { sub ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Pale,
                            border = BorderStroke(1.dp, Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(11.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sub.name,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Black
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (sub.averageSeconds > 0) {
                                            Text(
                                                text = ExamChronometerLogic.formatShortDuration(sub.averageSeconds),
                                                fontSize = 10.sp,
                                                color = Grey
                                            )
                                        }
                                        Text(
                                            text = "${LocalData.net(sub.net)} / ${sub.questions} net",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Black
                                        )
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape)
                                        .background(Border)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(sub.fraction)
                                            .height(5.dp)
                                            .clip(CircleShape)
                                            .background(Black)
                                    )
                                }
                                Spacer(Modifier.height(5.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${sub.correct} D · ${sub.wrong} Y · ${sub.blank} B",
                                        fontSize = 10.sp,
                                        color = Grey
                                    )
                                    sub.difference?.let { diff ->
                                        Text(
                                            text = "Öncekine göre ${signedNet(diff)}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = Black
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TinySubjectRing(progress: Float, reduceMotion: Boolean) {
    var revealed by remember(progress) { mutableFloatStateOf(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(progress) { revealed = 1f }
    val value by animateFloatAsState(
        targetValue = progress * revealed,
        animationSpec = tween(if (reduceMotion) 0 else 500),
        label = "SubjectGauge"
    )
    Canvas(Modifier.size(57.dp).padding(5.dp)) {
        val sw = 5.5.dp.toPx()
        drawArc(Pale, -90f, 360f, false, style = Stroke(sw, cap = StrokeCap.Round))
        if (value > 0f) {
            drawArc(Black, -90f, value * 360f, false, style = Stroke(sw, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun FocusPriorityCard(
    index: Int,
    topic: TopicPriority,
    isPrimary: Boolean,
    expand: Boolean,
    completion: FocusCompletion?,
    snapshot: AnalysisSnapshot,
    onExpand: () -> Unit,
    onComplete: () -> Unit
) {
    val actionPlan = remember(topic.commonReason) {
        FocusJournal.plan(topic.commonReason)
    }
    val laterExam = remember(completion, snapshot) {
        completion?.let { FocusJournal.nextExamAfter(it, snapshot) }
    }

    DashboardCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isPrimary) "1. ÖNCELİKLİ ODAK KONUN" else "${index + 1}. ODAK KONUN",
                fontSize = 10.sp,
                letterSpacing = 1.0.sp,
                fontWeight = FontWeight.Bold,
                color = Grey
            )
            if (completion != null) {
                DlBadge(
                    text = if (laterExam != null) {
                        val delta = laterExam.net - completion.baselineExamNet
                        "Sonraki deneme ${signedNet(delta)} net"
                    } else {
                        "Çalışıldı · Doğrulama bekleniyor"
                    },
                    containerColor = if (laterExam != null) DlColors.PositiveTint else Pale,
                    contentColor = if (laterExam != null) DlColors.Positive else Black
                )
            } else if (topic.recurring) {
                DlBadge(
                    text = "Tekrarlayan açık",
                    containerColor = DlColors.WarningTint,
                    contentColor = DlColors.Warning
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.Top) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isPrimary) Black else Pale
            ) {
                Text(
                    text = "${index + 1}",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isPrimary) Color.White else Black
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(topic.lessonName, color = Grey, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = topic.label,
                    color = Black,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    lineHeight = 21.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${topic.recordedExams} denemede · ${topic.wrong} yanlış · ${topic.blank} boş",
                    fontSize = 11.sp,
                    color = Grey
                )
                if (topic.commonReason != "Belirtilmedi") {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Kaydedilen neden: ${topic.commonReason}",
                        fontSize = 11.sp,
                        color = Grey
                    )
                }
            }
        }
        Spacer(Modifier.height(13.dp))
        Surface(
            onClick = onExpand,
            shape = RoundedCornerShape(15.dp),
            color = Pale,
            border = BorderStroke(1.dp, Border)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (completion != null) "Çalışma kaydını ve adımları gör" else "Eksik kapatma adımları",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = Black,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (expand) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = Black,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        AnimatedVisibility(expand) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                actionPlan.forEachIndexed { i, step ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Text(
                            text = "${i + 1}.",
                            fontWeight = FontWeight.Bold,
                            color = Black,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = step,
                            color = Grey,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
                if (completion == null) {
                    DarkAction("Çalıştım · Tamamladım", onComplete)
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = "Bu işlem yalnızca kendi beyanını kaydeder; net artışı iddiası oluşturmaz.",
                        color = Grey,
                        fontSize = 10.sp,
                        lineHeight = 14.sp
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Black,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = "Çalışma kaydı · ${LocalData.date(completion.completedAt)}",
                            color = Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (laterExam == null) {
                            "Bu çalışmadan sonraki karşılaştırılabilir deneme henüz yok."
                        } else {
                            "Sonraki denemede toplam net değişimi: ${signedNet(laterExam.net - completion.baselineExamNet)} net. Konu etkisini tek başına kanıtlamaz."
                        },
                        fontSize = 11.sp,
                        color = Grey,
                        lineHeight = 16.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    ThinAction("Yeniden çalıştım", onComplete)
                }
            }
        }
    }
}

@Composable
private fun DarkAction(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Black,
        shape = RoundedCornerShape(15.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(vertical = 13.dp, horizontal = 10.dp),
            textAlign = TextAlign.Center,
            color = Color.White,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun ThinAction(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = Pale,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
            textAlign = TextAlign.Center,
            color = Black,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp
        )
    }
}

private fun signedNet(value: Double): String =
    (if (value > 0) "+" else "") + LocalData.net(value)

@Composable
private fun StabilityRing(
    spread: Double?,
    progressFraction: Float,
    reduceMotion: Boolean
) {
    val fraction = if (spread == null) 0f else progressFraction.coerceIn(0f, 1f)
    val progress by animateFloatAsState(
        targetValue = fraction,
        animationSpec = tween(if (reduceMotion) 0 else 620),
        label = "StabilityRing"
    )
    Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            drawArc(
                color = Pale,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(9.dp.toPx(), cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = Black,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    style = Stroke(9.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        Text(
            text = if (spread == null) "—" else LocalData.net(spread),
            color = Black,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )
    }
}
