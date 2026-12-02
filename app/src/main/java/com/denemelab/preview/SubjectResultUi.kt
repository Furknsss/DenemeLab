package com.denemelab.preview

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
fun SubjectBreakdownSection(
    parts: List<SubjectScore>,
    reduceMotion: Boolean = false,
    issues: List<ExamTopicIssue> = emptyList(),
    lessonDurationsSec: Map<String, Int> = emptyMap()
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        parts.forEach { score ->
            val normalized = (score.net / score.questions.toDouble()).toFloat().coerceIn(0f, 1f)
            val animated by animateFloatAsState(
                targetValue = normalized,
                animationSpec = tween(if (reduceMotion) 0 else 360),
                label = "SubjectPerformance"
            )
            val spentSec = lessonDurationsSec[score.key] ?: 0
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = score.title,
                        modifier = Modifier.weight(1f),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DlColors.Ink
                    )
                    if (spentSec > 0) {
                        Text(
                            text = "${ExamChronometerLogic.formatShortDuration(spentSec)}  ·  ",
                            color = DlColors.Muted,
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = LocalData.net(score.net) + " net",
                        color = DlColors.Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(7.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(DlColors.Subtle, CircleShape)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(animated)
                            .fillMaxHeight()
                            .background(DlColors.Ink, CircleShape)
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = "${score.correct} doğru  ·  ${score.wrong} yanlış  ·  ${score.blank} boş  ·  ${score.questions} soru",
                    fontSize = 11.sp,
                    color = DlColors.Muted
                )
                issues.filter { it.lessonKey == score.key }.forEach { issue ->
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "• ${issue.topic} · ${issue.count} ${issue.kind.lowercase()} · ${issue.reason}",
                        fontSize = 11.sp,
                        color = DlColors.Muted,
                        lineHeight = 15.sp
                    )
                }
            }
        }
    }
}

@Composable
fun ExamDetailsV2(
    exam: ExamRecord,
    onDismiss: () -> Unit,
    onEdit: ((ExamRecord) -> Unit)? = null,
    onDelete: ((ExamRecord) -> Unit)? = null,
    onShare: ((ExamRecord) -> Unit)? = null
) {
    var confirmDelete by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            color = DlColors.Surface,
            shape = RoundedCornerShape(27.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 21.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = exam.name,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = DlColors.Ink
                    )
                    Spacer(Modifier.height(7.dp))
                    Text(
                        text = listOf(exam.publisher, exam.category, exam.examType, exam.track, exam.subject)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        fontSize = 12.sp,
                        color = DlColors.Muted
                    )

                    val hasDifficulty = exam.difficulty.isNotBlank() && exam.difficulty != "Belirtilmedi"
                    val hasMood = exam.mood.isNotBlank()
                    val hasDuration = exam.durationSeconds > 0
                    if (hasDifficulty || hasMood || hasDuration) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (hasDifficulty) {
                                DifficultyMiniBadge(exam.difficulty)
                            }
                            if (hasMood) {
                                DlBadge(
                                    text = "Mod: ${exam.mood}",
                                    containerColor = DlColors.Subtle,
                                    contentColor = DlColors.Ink
                                )
                            }
                            if (hasDuration) {
                                DlBadge(
                                    text = ExamChronometerLogic.formatShortDuration(exam.durationSeconds),
                                    icon = Icons.Rounded.Timer,
                                    containerColor = DlColors.Subtle,
                                    contentColor = DlColors.Ink
                                )
                            }
                        }
                    }

                    if (onEdit != null || onDelete != null || onShare != null) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (onEdit != null) {
                                Surface(
                                    onClick = { onEdit(exam) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = DlColors.Subtle,
                                    border = BorderStroke(1.dp, DlColors.Border),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = "Düzenle",
                                            modifier = Modifier.size(15.dp),
                                            tint = DlColors.Ink
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Düzenle",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DlColors.Ink
                                        )
                                    }
                                }
                            }
                            if (onShare != null) {
                                Surface(
                                    onClick = { onShare(exam) },
                                    shape = RoundedCornerShape(12.dp),
                                    color = DlColors.Subtle,
                                    border = BorderStroke(1.dp, DlColors.Border),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = "Paylaş",
                                            modifier = Modifier.size(15.dp),
                                            tint = DlColors.Ink
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Paylaş",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DlColors.Ink
                                        )
                                    }
                                }
                            }
                            if (onDelete != null) {
                                Surface(
                                    onClick = { confirmDelete = true },
                                    shape = RoundedCornerShape(12.dp),
                                    color = DlColors.NegativeTint,
                                    border = BorderStroke(1.dp, DlColors.Negative.copy(alpha = 0.25f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Sil",
                                            modifier = Modifier.size(15.dp),
                                            tint = DlColors.Negative
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            text = "Sil",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = DlColors.Negative
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    QuestionEvidencePanel(exam)
                    Spacer(Modifier.height(19.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = DlColors.Surface,
                        shape = RoundedCornerShape(19.dp),
                        border = BorderStroke(1.dp, DlColors.Border)
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Text("TOPLAM NET", color = DlColors.Muted, fontSize = 11.sp)
                            Spacer(Modifier.height(7.dp))
                            Text(
                                text = LocalData.net(exam.net),
                                fontSize = 37.sp,
                                fontWeight = FontWeight.Bold,
                                color = DlColors.Ink
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "${exam.correct} doğru   ·   ${exam.wrong} yanlış   ·   ${exam.blank} boş",
                                fontSize = 12.sp,
                                color = DlColors.Muted
                            )
                        }
                    }
                    Spacer(Modifier.height(23.dp))
                    if (exam.parts.isNotEmpty()) {
                        Text(
                            text = "Ders analizi",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DlColors.Ink
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = "2026 YKS test dağılımına göre doğrulanmış sonuçların.",
                            fontSize = 11.sp,
                            color = DlColors.Muted
                        )
                        Spacer(Modifier.height(16.dp))
                        SubjectBreakdownSection(
                            parts = exam.parts,
                            issues = exam.topicIssues,
                            lessonDurationsSec = exam.lessonDurationsSec
                        )
                    } else {
                        Text(
                            text = "Ders kırılımı bulunmuyor",
                            color = DlColors.Ink,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                        Spacer(Modifier.height(7.dp))
                        Text(
                            text = "Bu deneme yalnızca toplam doğru, yanlış ve boş olarak kaydedilmiş. Ders sonuçlarını uydurmuyoruz.",
                            color = DlColors.Muted,
                            fontSize = 12.sp
                        )
                    }
                    if (exam.topicIssues.isNotEmpty() && exam.parts.isEmpty()) {
                        Spacer(Modifier.height(17.dp))
                        Text(
                            text = "Konu detayları",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DlColors.Ink
                        )
                        exam.topicIssues.forEach { issue ->
                            Spacer(Modifier.height(7.dp))
                            Text(
                                text = "• ${issue.topic} · ${issue.count} ${issue.kind.lowercase()} · ${issue.reason}",
                                fontSize = 12.sp,
                                color = DlColors.Muted
                            )
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Text(
                        text = "Giriş: ${exam.source} · Deneme tarihi: ${LocalData.date(exam.examDate)}",
                        color = DlColors.Muted,
                        fontSize = 11.sp
                    )
                }
                HorizontalDivider(color = DlColors.Border)
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 7.dp)
                ) {
                    Text("Kapat", color = DlColors.Ink, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = DlColors.Surface,
            titleContentColor = DlColors.Ink,
            textContentColor = DlColors.Body,
            title = {
                Text("Denemeyi Sil", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Text("\"${exam.name}\" kaydını kalıcı olarak silmek istediğine emin misin?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete(exam)
                    }
                ) {
                    Text("Sil", color = DlColors.Negative, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text("Vazgeç", color = DlColors.Ink)
                }
            }
        )
    }
}
