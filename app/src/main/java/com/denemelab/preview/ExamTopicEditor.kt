package com.denemelab.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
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
fun LessonIssueButtons(
    lesson: SubjectScore,
    issues: List<ExamTopicIssue>,
    onOpen: (String) -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("Yanlış" to lesson.wrong, "Boş" to lesson.blank).forEach { (kind, count) ->
                val taggedCount = issues.filter { it.kind == kind }.sumOf { it.count }
                Surface(
                    onClick = { onOpen(kind) },
                    enabled = count > 0 || taggedCount > 0,
                    color = DlColors.Subtle,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, DlColors.Border)
                ) {
                    Text(
                        text = "$kind detaylandır" + if (count > 0) " · $count" else "",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (count > 0) DlColors.Ink else DlColors.Muted
                    )
                }
            }
        }
        if (issues.isNotEmpty()) {
            Spacer(Modifier.height(7.dp))
            Text("${issues.size} konu kaydedildi", fontSize = 10.sp, color = DlColors.Muted)
        }
    }
}

/**
 * A small independent sheet per subject, never a large crowded page. The
 * user explicitly chooses a topic, count and reason; OCR gets no guessed reason.
 * Supports adding new issues and editing existing ones while strictly clamping
 * count to 0 when available == 0.
 */
@Composable
fun ExamTopicEditor(
    lesson: SubjectScore,
    kind: String,
    initial: List<ExamTopicIssue>,
    onDismiss: () -> Unit,
    onChange: (List<ExamTopicIssue>) -> Unit
) {
    val matching = initial.filter { it.lessonKey == lesson.key && it.kind == kind }
    var editingTarget by remember(lesson.key, kind) { mutableStateOf<ExamTopicIssue?>(null) }

    val total = if (kind == "Yanlış") lesson.wrong else lesson.blank
    val usedExcludingEditing = matching.filter { it != editingTarget }.sumOf { it.count }
    val available = (total - usedExcludingEditing).coerceAtLeast(0)
    val options = TopicBreakdown.choices(lesson.key)

    var topic by remember(lesson.key, kind) { mutableStateOf("") }
    var custom by remember(lesson.key, kind) { mutableStateOf("") }
    var reason by remember(lesson.key, kind) { mutableStateOf("Belirtilmedi") }
    var count by remember(lesson.key, kind) { mutableIntStateOf(if (available > 0) 1 else 0) }
    var topicsExpanded by remember { mutableStateOf(false) }
    var reasonsExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(available, editingTarget) {
        count = if (available <= 0) {
            0
        } else {
            count.coerceIn(1, available)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.82f),
            shape = RoundedCornerShape(26.dp),
            color = DlColors.Surface
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.padding(start = 19.dp, end = 8.dp, top = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(lesson.title, color = DlColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text("$kind detaylandır · toplam $total", color = DlColors.Muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Kapat", tint = DlColors.Ink)
                    }
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 19.dp)
                ) {
                    Spacer(Modifier.height(13.dp))
                    matching.forEachIndexed { index, issue ->
                        val isEditingThis = editingTarget == issue
                        Surface(
                            onClick = {
                                if (isEditingThis) {
                                    editingTarget = null
                                    topic = ""
                                    custom = ""
                                    reason = "Belirtilmedi"
                                    val newAvail = (total - matching.sumOf { it.count }).coerceAtLeast(0)
                                    count = if (newAvail > 0) 1 else 0
                                } else {
                                    editingTarget = issue
                                    if (issue.topic in options && issue.topic != "Diğer / özel kazanım") {
                                        topic = issue.topic
                                        custom = ""
                                    } else {
                                        topic = "Diğer / özel kazanım"
                                        custom = issue.topic
                                    }
                                    reason = issue.reason
                                    count = issue.count.coerceIn(1, (total - matching.filter { it != issue }.sumOf { it.count }).coerceAtLeast(1))
                                }
                            },
                            shape = RoundedCornerShape(15.dp),
                            color = if (isEditingThis) DlColors.Ink else DlColors.Subtle,
                            border = BorderStroke(1.dp, if (isEditingThis) DlColors.Ink else DlColors.Border),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 7.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "Hata ${index + 1} · ${issue.topic}",
                                        color = if (isEditingThis) Color.White else DlColors.Ink,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "${issue.count} soru · ${issue.reason}" + if (isEditingThis) " (Düzenleniyor)" else " · Düzenlemek için dokun",
                                        color = if (isEditingThis) Color(0xFFD4D4D4) else DlColors.Muted,
                                        fontSize = 11.sp
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Düzenle",
                                    modifier = Modifier.size(17.dp),
                                    tint = if (isEditingThis) Color.White else DlColors.Muted
                                )
                                IconButton(onClick = {
                                    if (editingTarget == issue) {
                                        editingTarget = null
                                        topic = ""
                                        custom = ""
                                        reason = "Belirtilmedi"
                                    }
                                    onChange(initial - issue)
                                }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Bu konuyu kaldır",
                                        modifier = Modifier.size(20.dp),
                                        tint = if (isEditingThis) Color.White else DlColors.Muted
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (editingTarget != null) "$kind kaydını düzenle" else "Yeni $kind kaydı",
                            fontWeight = FontWeight.SemiBold,
                            color = DlColors.Ink,
                            fontSize = 15.sp
                        )
                        if (editingTarget != null) {
                            TextButton(onClick = {
                                editingTarget = null
                                topic = ""
                                custom = ""
                                reason = "Belirtilmedi"
                                val newAvail = (total - matching.sumOf { it.count }).coerceAtLeast(0)
                                count = if (newAvail > 0) 1 else 0
                            }) {
                                Text("İptal", color = DlColors.Muted, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                    Box {
                        Surface(
                            onClick = { topicsExpanded = true },
                            color = DlColors.Subtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DlColors.Border)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = topic.ifBlank { "Konu seçiniz" },
                                    color = if (topic.isBlank()) DlColors.Muted else DlColors.Ink,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(Icons.Rounded.ExpandMore, null, tint = DlColors.Ink)
                            }
                        }
                        DropdownMenu(
                            expanded = topicsExpanded,
                            onDismissRequest = { topicsExpanded = false },
                            modifier = Modifier
                                .heightIn(max = 295.dp)
                                .widthIn(min = 265.dp),
                            containerColor = DlColors.Surface
                        ) {
                            options.forEach { name ->
                                DropdownMenuItem(
                                    text = { Text(name, fontSize = 12.sp, color = DlColors.Ink) },
                                    onClick = {
                                        topic = name
                                        topicsExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    if (topic == "Diğer / özel kazanım") {
                        Spacer(Modifier.height(7.dp))
                        OutlinedTextField(
                            value = custom,
                            onValueChange = { custom = it.take(140) },
                            label = { Text("Konu veya kazanım adı") },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true
                        )
                    }
                    Spacer(Modifier.height(15.dp))
                    Text(
                        text = "Bu konudan kaç $kind?",
                        fontSize = 13.sp,
                        color = DlColors.Ink,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(7.dp))
                    val displayCount = if (available == 0) 0 else count.coerceIn(1, available)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(15.dp)
                    ) {
                        OutlinedButton(
                            onClick = { count = (displayCount - 1).coerceAtLeast(1) },
                            enabled = available > 0 && displayCount > 1
                        ) {
                            Text("−", color = DlColors.Ink)
                        }
                        Text(
                            text = "$displayCount",
                            fontSize = 21.sp,
                            color = DlColors.Ink,
                            fontWeight = FontWeight.Bold
                        )
                        OutlinedButton(
                            onClick = { count = (displayCount + 1).coerceAtMost(available) },
                            enabled = available > 0 && displayCount < available
                        ) {
                            Text("+", color = DlColors.Ink)
                        }
                        Text(
                            text = "$displayCount · $available soru kaldı",
                            fontSize = 11.sp,
                            color = DlColors.Muted
                        )
                    }
                    Spacer(Modifier.height(13.dp))
                    Text(
                        text = "Hata nedeni",
                        color = DlColors.Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(7.dp))
                    Box {
                        Surface(
                            onClick = { reasonsExpanded = true },
                            color = DlColors.Subtle,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, DlColors.Border)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = reason,
                                    color = DlColors.Ink,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.sp
                                )
                                Icon(Icons.Rounded.ExpandMore, null, tint = DlColors.Ink)
                            }
                        }
                        DropdownMenu(
                            expanded = reasonsExpanded,
                            onDismissRequest = { reasonsExpanded = false },
                            containerColor = DlColors.Surface
                        ) {
                            TopicBreakdown.reasons.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option, fontSize = 12.sp, color = DlColors.Ink) },
                                    onClick = {
                                        reason = option
                                        reasonsExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(17.dp))
                    val selectedTopic = if (topic == "Diğer / özel kazanım") custom.trim() else topic
                    val canSave = available > 0 && selectedTopic.isNotBlank() && displayCount in 1..available
                    Surface(
                        onClick = {
                            if (canSave) {
                                val newIssue = ExamTopicIssue(
                                    lessonKey = lesson.key,
                                    lessonName = lesson.title,
                                    topic = selectedTopic,
                                    kind = kind,
                                    count = displayCount,
                                    reason = reason,
                                    provenance = editingTarget?.provenance ?: "Manuel"
                                )
                                val updatedList = if (editingTarget != null) {
                                    initial.map { if (it == editingTarget) newIssue else it }
                                } else {
                                    initial + newIssue
                                }
                                onChange(updatedList)
                                editingTarget = null
                                topic = ""
                                custom = ""
                                reason = "Belirtilmedi"
                                val nextAvail = (available - displayCount).coerceAtLeast(0)
                                count = if (nextAvail > 0) 1 else 0
                            }
                        },
                        enabled = canSave,
                        shape = RoundedCornerShape(14.dp),
                        color = if (canSave) DlColors.Ink else DlColors.Border,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(13.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (editingTarget != null) Icons.Rounded.Check else Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                                tint = if (canSave) Color.White else DlColors.Muted
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (editingTarget != null) "Güncelle" else "Ekle",
                                color = if (canSave) Color.White else DlColors.Muted,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = DlColors.Border)
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 5.dp)
                ) {
                    Text("Bitti", color = DlColors.Ink, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
