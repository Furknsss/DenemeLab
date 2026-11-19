package com.denemelab.preview

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class QuestionFilter {
    ALL,
    DUE_TODAY,
    WITH_PHOTO,
    ACTIVE,
    COMPLETED
}

private val QUESTION_SUBJECTS = listOf(
    "Matematik",
    "Geometri",
    "Türkçe",
    "Fizik",
    "Kimya",
    "Biyoloji",
    "Tarih",
    "Coğrafya",
    "Felsefe",
    "Din Kültürü",
    "Edebiyat",
    "Yabancı Dil (YDT)"
)

@Composable
fun QuestionBankScreen(
    questions: List<QuestionRecord>,
    onAdd: () -> Unit,
    onEdit: (QuestionRecord) -> Unit = {},
    onDelete: (QuestionRecord) -> Unit = {},
    onAttempt: (QuestionRecord, Boolean) -> Unit
) {
    val context = LocalContext.current
    val nowMillis = System.currentTimeMillis()
    val dueList = remember(questions, nowMillis) { SpacedRepetition.dueQueue(questions, nowMillis) }
    val dueIds = remember(dueList) { dueList.map { it.id }.toSet() }
    val activeCount = remember(questions) { questions.count { !it.completed } }
    val completedCount = remember(questions) { questions.count { it.completed } }
    val photoCount = remember(questions) {
        questions.count { it.questionImageFile.isNotBlank() || it.solutionImageFile.isNotBlank() }
    }

    var selectedFilter by remember { mutableStateOf(QuestionFilter.ALL) }
    var selectedSubject by remember { mutableStateOf("Tüm Dersler") }
    var revealedSolutions by remember { mutableStateOf(setOf<Long>()) }
    var viewerPhoto by remember { mutableStateOf<Pair<File, String>?>(null) }
    var pendingDelete by remember { mutableStateOf<QuestionRecord?>(null) }

    val availableSubjects = remember(questions) {
        val dynamic = questions.map { it.subject.trim() }.filter { it.isNotBlank() }.distinct()
        listOf("Tüm Dersler") + dynamic
    }

    val filteredQuestions = remember(questions, selectedFilter, selectedSubject, dueIds, dueList) {
        val base = when (selectedFilter) {
            QuestionFilter.ALL -> questions
            QuestionFilter.DUE_TODAY -> dueList
            QuestionFilter.WITH_PHOTO -> questions.filter {
                it.questionImageFile.isNotBlank() || it.solutionImageFile.isNotBlank()
            }
            QuestionFilter.ACTIVE -> questions.filter { !it.completed }
            QuestionFilter.COMPLETED -> questions.filter { it.completed }
        }
        if (selectedSubject == "Tüm Dersler") {
            base
        } else {
            base.filter { it.subject.trim().equals(selectedSubject, ignoreCase = true) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        DlSectionHeader(
            title = "Soru Kumbaram",
            subtitle = "1-3-7-14 gün aralıklı tekrar ve 0 Hata fotoğraf kumbarası."
        )

        DlHeroCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "0 HATA KİTAPÇIĞI · ARALIKLI TEKRAR",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFBDBDBD)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (dueList.isNotEmpty()) {
                            "Bugün Tekrar Et: ${dueList.size} soru"
                        } else {
                            "Bugünkü tekrarların tamamlandı"
                        },
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Soruyu üst üste 2 kez doğru çözdüğünde 0 Hata statüsüne geçer.",
                        fontSize = 12.sp,
                        color = Color(0xFFD4D4D4)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HeroStatBox(
                    label = "Bugün Tekrar",
                    value = dueList.size.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = { selectedFilter = QuestionFilter.DUE_TODAY }
                )
                HeroStatBox(
                    label = "Aktif Soru",
                    value = activeCount.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = { selectedFilter = QuestionFilter.ACTIVE }
                )
                HeroStatBox(
                    label = "0 Hata (Biten)",
                    value = completedCount.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = { selectedFilter = QuestionFilter.COMPLETED }
                )
            }
        }

        DlPrimaryButton(
            text = "Kumbarama Soru Ekle",
            onClick = onAdd,
            icon = Icons.Rounded.Add,
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DlPill(
                label = "Tümü (${questions.size})",
                selected = selectedFilter == QuestionFilter.ALL,
                onClick = { selectedFilter = QuestionFilter.ALL }
            )
            DlPill(
                label = "Bugün Tekrar (${dueList.size})",
                selected = selectedFilter == QuestionFilter.DUE_TODAY,
                onClick = { selectedFilter = QuestionFilter.DUE_TODAY }
            )
            DlPill(
                label = "Fotoğraflı ($photoCount)",
                selected = selectedFilter == QuestionFilter.WITH_PHOTO,
                onClick = { selectedFilter = QuestionFilter.WITH_PHOTO }
            )
            DlPill(
                label = "Aktif ($activeCount)",
                selected = selectedFilter == QuestionFilter.ACTIVE,
                onClick = { selectedFilter = QuestionFilter.ACTIVE }
            )
            DlPill(
                label = "Tamamlanan (0 Hata) ($completedCount)",
                selected = selectedFilter == QuestionFilter.COMPLETED,
                onClick = { selectedFilter = QuestionFilter.COMPLETED }
            )
        }

        if (availableSubjects.size > 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                availableSubjects.forEach { subj ->
                    DlPill(
                        label = subj,
                        selected = selectedSubject == subj,
                        onClick = { selectedSubject = subj }
                    )
                }
            }
        }

        if (filteredQuestions.isEmpty()) {
            val emptyTitle = when (selectedFilter) {
                QuestionFilter.DUE_TODAY -> "Bugün tekrar edilecek soru kalmadı"
                QuestionFilter.COMPLETED -> "Henüz 0 Hata ile tamamlanan soru yok"
                QuestionFilter.WITH_PHOTO -> "Fotoğraflı soru kaydı bulunamadı"
                else -> "Soru kumbaran henüz boş"
            }
            val emptyMsg = when (selectedFilter) {
                QuestionFilter.DUE_TODAY -> "Yeni soru ekleyebilir veya tüm aktif sorularını inceleyebilirsin."
                QuestionFilter.COMPLETED -> "Bir soruyu 1-3-7-14 gün takviminde 2 kez üst üste doğru çözdüğünde burada listelenir."
                else -> "Denemelerde yanlış veya boş bıraktığın soruları fotoğrafı ve çözüm notuyla kaydet."
            }
            DlEmptyState(
                title = emptyTitle,
                message = emptyMsg,
                icon = Icons.Rounded.Bookmarks,
                actionLabel = if (questions.isEmpty()) "İlk Soruyu Ekle" else null,
                onAction = if (questions.isEmpty()) onAdd else null
            )
        } else {
            filteredQuestions.forEach { q ->
                val isDue = q.id in dueIds
                val isSolutionRevealed = q.id in revealedSolutions
                val questionFile = remember(q.questionImageFile) {
                    AppImageStorage.resolveFile(context, q.questionImageFile)
                }
                val solutionFile = remember(q.solutionImageFile) {
                    AppImageStorage.resolveFile(context, q.solutionImageFile)
                }

                QuestionCardItem(
                    question = q,
                    isDue = isDue,
                    questionFile = questionFile,
                    solutionFile = solutionFile,
                    isSolutionRevealed = isSolutionRevealed,
                    onToggleSolution = {
                        revealedSolutions = if (isSolutionRevealed) {
                            revealedSolutions - q.id
                        } else {
                            revealedSolutions + q.id
                        }
                    },
                    onOpenPhoto = { file, title -> viewerPhoto = file to title },
                    onAttempt = { correct -> onAttempt(q, correct) },
                    onEdit = { onEdit(q) },
                    onDeleteRequest = { pendingDelete = q }
                )
            }
        }
    }

    viewerPhoto?.let { (file, label) ->
        ZoomablePhotoViewerDialog(
            file = file,
            title = label,
            onDismiss = { viewerPhoto = null }
        )
    }

    pendingDelete?.let { targetQuestion ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(
                    text = "Soruyu Sil",
                    fontWeight = FontWeight.Bold,
                    color = DlColors.Ink
                )
            },
            text = {
                Text(
                    text = "\"${targetQuestion.title}\" sorusunu ve bağlı fotoğraflarını kumbaradan silmek istediğine emin misin?",
                    color = DlColors.Body,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        AppImageStorage.deleteFile(context, targetQuestion.questionImageFile)
                        AppImageStorage.deleteFile(context, targetQuestion.solutionImageFile)
                        onDelete(targetQuestion)
                        pendingDelete = null
                    }
                ) {
                    Text("Sil", color = DlColors.Negative, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Vazgeç", color = DlColors.Muted)
                }
            },
            containerColor = DlColors.Surface
        )
    }
}

@Composable
private fun HeroStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF232323),
        border = BorderStroke(1.dp, Color(0xFF343434))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.sp,
                color = Color(0xFFBDBDBD),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuestionCardItem(
    question: QuestionRecord,
    isDue: Boolean,
    questionFile: File?,
    solutionFile: File?,
    isSolutionRevealed: Boolean,
    onToggleSolution: () -> Unit,
    onOpenPhoto: (File, String) -> Unit,
    onAttempt: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    val hasSolutionContent = solutionFile != null || question.note.isNotBlank()

    DlCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DlBadge(
                    text = question.subject.ifBlank { "Ders" },
                    containerColor = DlColors.Ink,
                    contentColor = Color.White
                )
                if (question.topic.isNotBlank()) {
                    DlBadge(
                        text = question.topic,
                        containerColor = DlColors.Subtle,
                        contentColor = DlColors.Body
                    )
                }
                DlBadge(
                    text = question.outcome.ifBlank { "Yanlış" },
                    containerColor = if (question.outcome == "Boş") DlColors.WarningTint else DlColors.NegativeTint,
                    contentColor = if (question.outcome == "Boş") DlColors.Warning else DlColors.Negative
                )
                DlBadge(
                    text = SpacedRepetition.stageLabel(question),
                    containerColor = when {
                        question.completed -> DlColors.PositiveTint
                        isDue -> DlColors.WarningTint
                        else -> DlColors.Subtle
                    },
                    contentColor = when {
                        question.completed -> DlColors.Positive
                        isDue -> DlColors.Warning
                        else -> DlColors.Ink
                    }
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Soruyu düzenle",
                        tint = DlColors.Body,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(
                    onClick = onDeleteRequest,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Soruyu sil",
                        tint = DlColors.Muted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = question.title.ifBlank { "${question.subject} Sorusu" },
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            color = DlColors.Ink
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val sourceText = if (question.source.isNotBlank()) {
                "Kaynak: ${question.source}"
            } else {
                "Eklenme: ${LocalData.date(question.createdAt)}"
            }
            Text(
                text = sourceText,
                fontSize = 12.sp,
                color = DlColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            val streakLabel = if (question.completed) {
                "2/2 · 0 Hata"
            } else {
                "Seri: ${question.correctStreak.coerceIn(0, 2)}/2"
            }
            DlBadge(
                text = streakLabel,
                containerColor = if (question.completed) DlColors.PositiveTint else DlColors.Subtle,
                contentColor = if (question.completed) DlColors.Positive else DlColors.Ink
            )
        }

        if (question.nextReviewAt > 0L && !question.completed) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isDue) {
                    "Tekrar zamanı geldi (${LocalData.date(question.nextReviewAt)})"
                } else {
                    "Sonraki tekrar: ${LocalData.date(question.nextReviewAt)}"
                },
                fontSize = 11.sp,
                fontWeight = if (isDue) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isDue) DlColors.Warning else DlColors.Muted
            )
        }

        if (questionFile != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                onClick = { onOpenPhoto(questionFile, "${question.title} · Soru Fotoğrafı") },
                shape = RoundedCornerShape(16.dp),
                color = DlColors.Subtle,
                border = BorderStroke(1.dp, DlColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(185.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AsyncImage(
                        model = questionFile,
                        contentDescription = "Soru fotoğrafı",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        shape = CircleShape,
                        color = DlColors.Ink.copy(alpha = 0.78f),
                        contentColor = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ZoomIn,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Büyüt",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        if (hasSolutionContent) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                onClick = onToggleSolution,
                shape = RoundedCornerShape(14.dp),
                color = DlColors.Subtle,
                border = BorderStroke(1.dp, DlColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (isSolutionRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = null,
                            tint = DlColors.Ink,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (isSolutionRevealed) "Çözümü Gizle" else "Çözümü Gör (Kendini Test Et)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = DlColors.Ink
                        )
                    }
                    Text(
                        text = if (isSolutionRevealed) "Kapat" else "Göster",
                        fontSize = 11.sp,
                        color = DlColors.Muted
                    )
                }
            }

            AnimatedVisibility(visible = isSolutionRevealed) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (question.note.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = DlColors.Canvas,
                            border = BorderStroke(1.dp, DlColors.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "ÇÖZÜM NOTU & İPUCU",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = DlColors.Muted
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = question.note,
                                    fontSize = 13.sp,
                                    color = DlColors.Ink,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                    if (solutionFile != null) {
                        Surface(
                            onClick = { onOpenPhoto(solutionFile, "${question.title} · Çözüm Fotoğrafı") },
                            shape = RoundedCornerShape(16.dp),
                            color = DlColors.Subtle,
                            border = BorderStroke(1.dp, DlColors.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(175.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = solutionFile,
                                    contentDescription = "Çözüm fotoğrafı",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = DlColors.Ink.copy(alpha = 0.78f),
                                    contentColor = Color.White,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ZoomIn,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = "Çözümü Büyüt",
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
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!question.completed) {
                Surface(
                    onClick = { onAttempt(true) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = DlColors.Ink,
                    contentColor = Color.White
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Doğru Çözdüm",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Surface(
                    onClick = { onAttempt(false) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                    color = DlColors.Subtle,
                    contentColor = DlColors.Ink,
                    border = BorderStroke(1.dp, DlColors.Border)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Tekrar Yanlış",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                Surface(
                    onClick = { onAttempt(false) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = DlColors.Subtle,
                    contentColor = DlColors.Body,
                    border = BorderStroke(1.dp, DlColors.Border)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Tekrar Kuyruğuna Geri Al (Sıfırla)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ZoomablePhotoViewerDialog(
    file: File,
    title: String,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xF2111111),
            contentColor = Color.White
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = file,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                                scale = newScale
                                offset = if (newScale <= 1.02f) {
                                    Offset.Zero
                                } else {
                                    offset + pan
                                }
                            }
                        }
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y
                        )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color(0x99111111))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (scale > 1.05f) {
                            Surface(
                                onClick = {
                                    scale = 1f
                                    offset = Offset.Zero
                                },
                                shape = CircleShape,
                                color = Color(0xFF2C2C2C)
                            ) {
                                Text(
                                    text = "1x",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = onDismiss,
                            shape = CircleShape,
                            color = Color(0xFF2C2C2C)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Kapat",
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuestionEntryDialog(
    initial: QuestionRecord? = null,
    onDismiss: () -> Unit,
    onSave: (QuestionRecord) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by remember(initial) { mutableStateOf(initial?.title.orEmpty()) }
    var subject by remember(initial) {
        mutableStateOf(initial?.subject?.ifBlank { "Matematik" } ?: "Matematik")
    }
    var topic by remember(initial) { mutableStateOf(initial?.topic.orEmpty()) }
    var source by remember(initial) { mutableStateOf(initial?.source.orEmpty()) }
    var outcome by remember(initial) {
        mutableStateOf(initial?.outcome?.ifBlank { "Yanlış" } ?: "Yanlış")
    }
    var note by remember(initial) { mutableStateOf(initial?.note.orEmpty()) }
    var questionImagePath by remember(initial) { mutableStateOf(initial?.questionImageFile.orEmpty()) }
    var solutionImagePath by remember(initial) { mutableStateOf(initial?.solutionImageFile.orEmpty()) }
    var isProcessingImage by remember { mutableStateOf(false) }

    var pendingQuestionCamera by remember { mutableStateOf<Pair<Uri, File>?>(null) }
    var pendingSolutionCamera by remember { mutableStateOf<Pair<Uri, File>?>(null) }

    fun importPhotoAsync(uri: Uri, subdir: String, onSaved: (String) -> Unit, tempFile: File? = null) {
        isProcessingImage = true
        scope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                val path = AppImageStorage.copyUriToInternal(context, uri, subdir)
                runCatching { tempFile?.delete() }
                path
            }
            isProcessingImage = false
            if (savedPath != null) {
                onSaved(savedPath)
            } else {
                Toast.makeText(context, "Görsel kaydedilemedi.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val questionGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            importPhotoAsync(uri, "question-images", onSaved = { questionImagePath = it })
        }
    }

    val solutionGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            importPhotoAsync(uri, "solution-images", onSaved = { solutionImagePath = it })
        }
    }

    val questionCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val capture = pendingQuestionCamera
        pendingQuestionCamera = null
        if (success && capture != null) {
            importPhotoAsync(
                uri = capture.first,
                subdir = "question-images",
                onSaved = { questionImagePath = it },
                tempFile = capture.second
            )
        } else {
            runCatching { capture?.second?.delete() }
        }
    }

    val solutionCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val capture = pendingSolutionCamera
        pendingSolutionCamera = null
        if (success && capture != null) {
            importPhotoAsync(
                uri = capture.first,
                subdir = "solution-images",
                onSaved = { solutionImagePath = it },
                tempFile = capture.second
            )
        } else {
            runCatching { capture?.second?.delete() }
        }
    }

    val questionFile = remember(questionImagePath) {
        AppImageStorage.resolveFile(context, questionImagePath)
    }
    val solutionFile = remember(solutionImagePath) {
        AppImageStorage.resolveFile(context, solutionImagePath)
    }

    Dialog(
        onDismissRequest = { if (!isProcessingImage) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = DlColors.Surface,
            modifier = Modifier.fillMaxWidth(0.94f)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .heightIn(max = 650.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (initial == null) "Kumbaraya Soru Ekle" else "Soruyu Düzenle",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = DlColors.Ink
                    )
                    IconButton(
                        onClick = { if (!isProcessingImage) onDismiss() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = DlColors.Muted)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DlPill(
                        label = "Yanlış",
                        selected = outcome == "Yanlış",
                        onClick = { outcome = "Yanlış" }
                    )
                    DlPill(
                        label = "Boş",
                        selected = outcome == "Boş",
                        onClick = { outcome = "Boş" }
                    )
                }

                Text(
                    text = "Ders Seçimi",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DlColors.Ink
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QUESTION_SUBJECTS.forEach { option ->
                        DlPill(
                            label = option,
                            selected = subject.equals(option, ignoreCase = true),
                            onClick = { subject = option }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Soru Başlığı / Kısa Açıklama") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = topic,
                        onValueChange = { topic = it },
                        label = { Text("Konu") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = source,
                        onValueChange = { source = it },
                        label = { Text("Kaynak / Yayın") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Çözüm Notu / Püf Noktası (İsteğe Bağlı)") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = DlColors.Border)

                PhotoAttachmentRow(
                    label = "Soru Fotoğrafı",
                    previewFile = questionFile,
                    enabled = !isProcessingImage,
                    onCameraClick = {
                        runCatching {
                            val capture = AppImageStorage.createCameraCaptureUri(context, "question")
                            pendingQuestionCamera = capture
                            questionCameraLauncher.launch(capture.first)
                        }.onFailure {
                            Toast.makeText(context, "Kamera başlatılamadı.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onGalleryClick = { questionGalleryLauncher.launch("image/*") },
                    onClearClick = { questionImagePath = "" }
                )

                PhotoAttachmentRow(
                    label = "Çözüm Fotoğrafı (Gizli / İsteğe Bağlı)",
                    previewFile = solutionFile,
                    enabled = !isProcessingImage,
                    onCameraClick = {
                        runCatching {
                            val capture = AppImageStorage.createCameraCaptureUri(context, "solution")
                            pendingSolutionCamera = capture
                            solutionCameraLauncher.launch(capture.first)
                        }.onFailure {
                            Toast.makeText(context, "Kamera başlatılamadı.", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onGalleryClick = { solutionGalleryLauncher.launch("image/*") },
                    onClearClick = { solutionImagePath = "" }
                )

                Spacer(modifier = Modifier.height(4.dp))

                val canSave = !isProcessingImage &&
                    subject.isNotBlank() &&
                    (title.isNotBlank() || topic.isNotBlank() || questionImagePath.isNotBlank())

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DlSecondaryButton(
                        text = "Vazgeç",
                        onClick = onDismiss,
                        enabled = !isProcessingImage,
                        modifier = Modifier.weight(1f)
                    )
                    DlPrimaryButton(
                        text = if (initial == null) "Kaydet" else "Güncelle",
                        enabled = canSave,
                        onClick = {
                            val now = System.currentTimeMillis()
                            val cleanTitle = title.trim().ifBlank {
                                if (topic.isNotBlank()) "${subject.trim()} · ${topic.trim()}"
                                else "${subject.trim()} Sorusu"
                            }
                            val baseRecord = if (initial != null) {
                                initial.copy(
                                    title = cleanTitle,
                                    subject = subject.trim(),
                                    topic = topic.trim(),
                                    source = source.trim(),
                                    outcome = outcome,
                                    questionImageFile = questionImagePath,
                                    solutionImageFile = solutionImagePath,
                                    note = note.trim()
                                )
                            } else {
                                SpacedRepetition.scheduleInitial(
                                    QuestionRecord(
                                        id = now,
                                        title = cleanTitle,
                                        subject = subject.trim(),
                                        topic = topic.trim(),
                                        source = source.trim(),
                                        outcome = outcome,
                                        correctStreak = 0,
                                        createdAt = now,
                                        questionImageFile = questionImagePath,
                                        solutionImageFile = solutionImagePath,
                                        note = note.trim(),
                                        reviewStage = 0,
                                        nextReviewAt = 0L,
                                        lastReviewedAt = 0L
                                    ),
                                    nowMillis = now
                                )
                            }
                            onSave(baseRecord)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoAttachmentRow(
    label: String,
    previewFile: File?,
    enabled: Boolean,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onClearClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = DlColors.Ink
            )
            if (previewFile != null) {
                Text(
                    text = "Kaldır",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = DlColors.Negative,
                    modifier = Modifier.clickable(enabled = enabled) { onClearClick() }
                )
            }
        }

        if (previewFile != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DlColors.Subtle,
                border = BorderStroke(1.dp, DlColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
            ) {
                AsyncImage(
                    model = previewFile,
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onCameraClick,
                enabled = enabled,
                shape = RoundedCornerShape(12.dp),
                color = DlColors.Subtle,
                border = BorderStroke(1.dp, DlColors.Border),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = DlColors.Ink,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Kamera",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = DlColors.Ink
                    )
                }
            }
            Surface(
                onClick = onGalleryClick,
                enabled = enabled,
                shape = RoundedCornerShape(12.dp),
                color = DlColors.Subtle,
                border = BorderStroke(1.dp, DlColors.Border),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        tint = DlColors.Ink,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Galeri",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = DlColors.Ink
                    )
                }
            }
        }
    }
}
