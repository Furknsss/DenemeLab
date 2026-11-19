package com.denemelab.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

data class ChronometerResult(
    val examType: String,
    val category: String,
    val track: String,
    val branchSubject: String,
    val totalSeconds: Int,
    val lessonDurationsSec: Map<String, Int>
)

data class ChronometerLessonOption(
    val key: String,
    val title: String
)

data class ChronometerState(
    val category: String = "Genel",
    val examType: String = "TYT",
    val track: String = "SAY",
    val branchSubject: String = "Matematik",
    val targetMinutes: Int = ExamStructure.officialDurationMinutes("TYT"),
    val isRunning: Boolean = false,
    val activeLessonKey: String = "tyt_turkce",
    val lastResumeMillis: Long = 0L,
    val accumulatedTotalMillis: Long = 0L,
    val accumulatedLessonMillis: Map<String, Long> = emptyMap()
)

object ExamChronometerLogic {

    fun defaultDurationMinutes(category: String, examType: String): Int =
        if (category == "Branş") 40 else ExamStructure.officialDurationMinutes(examType)

    fun lessonOptions(
        category: String,
        examType: String,
        track: String,
        branchSubject: String = "Branş"
    ): List<ChronometerLessonOption> {
        if (category == "Branş") {
            return listOf(ChronometerLessonOption("branch", branchSubject.ifBlank { "Branş" }))
        }
        val templates = ExamStructure.subjectsForEntry(examType, if (examType == "AYT") track else "")
        return templates.map { ChronometerLessonOption(it.key, it.title) }
    }

    fun initialState(
        category: String = "Genel",
        examType: String = "TYT",
        track: String = "SAY",
        branchSubject: String = "Matematik",
        customMinutes: Int? = null
    ): ChronometerState {
        val options = lessonOptions(category, examType, track, branchSubject)
        val firstKey = options.firstOrNull()?.key ?: "branch"
        val mins = (customMinutes ?: defaultDurationMinutes(category, examType)).coerceIn(1, 600)
        return ChronometerState(
            category = category,
            examType = examType,
            track = track,
            branchSubject = branchSubject,
            targetMinutes = mins,
            isRunning = false,
            activeLessonKey = firstKey,
            lastResumeMillis = 0L,
            accumulatedTotalMillis = 0L,
            accumulatedLessonMillis = emptyMap()
        )
    }

    fun startOrResume(state: ChronometerState, nowMillis: Long): ChronometerState {
        if (state.isRunning) return state
        return state.copy(
            isRunning = true,
            lastResumeMillis = nowMillis
        )
    }

    fun pause(state: ChronometerState, nowMillis: Long): ChronometerState {
        if (!state.isRunning) return state
        val delta = (nowMillis - state.lastResumeMillis).coerceAtLeast(0L)
        val updatedLessons = state.accumulatedLessonMillis.toMutableMap()
        if (state.activeLessonKey.isNotBlank()) {
            updatedLessons[state.activeLessonKey] = (updatedLessons[state.activeLessonKey] ?: 0L) + delta
        }
        return state.copy(
            isRunning = false,
            lastResumeMillis = 0L,
            accumulatedTotalMillis = state.accumulatedTotalMillis + delta,
            accumulatedLessonMillis = updatedLessons
        )
    }

    fun switchLesson(state: ChronometerState, newLessonKey: String, nowMillis: Long): ChronometerState {
        val validKeys = lessonOptions(state.category, state.examType, state.track, state.branchSubject).map { it.key }
        if (newLessonKey !in validKeys || newLessonKey == state.activeLessonKey) return state
        return if (state.isRunning) {
            val paused = pause(state, nowMillis)
            paused.copy(
                activeLessonKey = newLessonKey,
                isRunning = true,
                lastResumeMillis = nowMillis
            )
        } else {
            state.copy(activeLessonKey = newLessonKey)
        }
    }

    fun reset(state: ChronometerState): ChronometerState =
        initialState(
            category = state.category,
            examType = state.examType,
            track = state.track,
            branchSubject = state.branchSubject,
            customMinutes = state.targetMinutes
        )

    fun elapsedTotalSeconds(state: ChronometerState, nowMillis: Long): Int {
        val activeDelta = if (state.isRunning) (nowMillis - state.lastResumeMillis).coerceAtLeast(0L) else 0L
        return ((state.accumulatedTotalMillis + activeDelta) / 1000L).toInt().coerceAtLeast(0)
    }

    fun elapsedLessonSeconds(state: ChronometerState, nowMillis: Long): Map<String, Int> {
        val activeDelta = if (state.isRunning) (nowMillis - state.lastResumeMillis).coerceAtLeast(0L) else 0L
        val options = lessonOptions(state.category, state.examType, state.track, state.branchSubject)
        val result = linkedMapOf<String, Int>()
        for (option in options) {
            val baseMillis = state.accumulatedLessonMillis[option.key] ?: 0L
            val extra = if (state.activeLessonKey == option.key) activeDelta else 0L
            val secs = ((baseMillis + extra) / 1000L).toInt().coerceAtLeast(0)
            if (secs > 0) {
                result[option.key] = secs
            }
        }
        return result
    }

    fun remainingSeconds(state: ChronometerState, nowMillis: Long): Int {
        val targetSec = state.targetMinutes.coerceAtLeast(1) * 60
        return targetSec - elapsedTotalSeconds(state, nowMillis)
    }

    fun isOvertime(state: ChronometerState, nowMillis: Long): Boolean =
        remainingSeconds(state, nowMillis) < 0

    fun formatDurationClock(seconds: Int): String {
        val absSec = kotlin.math.abs(seconds)
        val hours = absSec / 3600
        val mins = (absSec % 3600) / 60
        val secs = absSec % 60
        val prefix = if (seconds < 0) "+" else ""
        return if (hours > 0) {
            String.format("%s%02d:%02d:%02d", prefix, hours, mins, secs)
        } else {
            String.format("%s%02d:%02d", prefix, mins, secs)
        }
    }

    fun formatShortDuration(seconds: Int): String {
        if (seconds <= 0) return "0 dk"
        val mins = seconds / 60
        val secs = seconds % 60
        return when {
            mins == 0 -> "$secs sn"
            secs == 0 -> "$mins dk"
            else -> "$mins dk $secs sn"
        }
    }

    fun finish(state: ChronometerState, nowMillis: Long): ChronometerResult {
        val finalState = if (state.isRunning) pause(state, nowMillis) else state
        val lessonSec = elapsedLessonSeconds(finalState, nowMillis)
        val totalFromLessons = lessonSec.values.sum()
        val rawTotal = elapsedTotalSeconds(finalState, nowMillis)
        val totalSec = maxOf(rawTotal, totalFromLessons)
        return ChronometerResult(
            examType = finalState.examType,
            category = finalState.category,
            track = if (finalState.category == "Genel" && finalState.examType == "AYT") finalState.track else "",
            branchSubject = if (finalState.category == "Branş") finalState.branchSubject.ifBlank { "Branş" } else "",
            totalSeconds = totalSec,
            lessonDurationsSec = lessonSec
        )
    }
}

@Composable
fun ExamChronometerDialog(
    onDismiss: () -> Unit,
    onFinishToEntry: (ChronometerResult) -> Unit
) {
    val view = LocalView.current
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose {
            view.keepScreenOn = previous
        }
    }

    var state by remember { mutableStateOf(ExamChronometerLogic.initialState()) }
    var customMinutesInput by remember { mutableStateOf(state.targetMinutes.toString()) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(state.isRunning) {
        while (state.isRunning) {
            nowMillis = System.currentTimeMillis()
            delay(250L)
        }
    }

    val elapsedSec = ExamChronometerLogic.elapsedTotalSeconds(state, nowMillis)
    val remainingSec = ExamChronometerLogic.remainingSeconds(state, nowMillis)
    val overtime = remainingSec < 0
    val lessonSecs = ExamChronometerLogic.elapsedLessonSeconds(state, nowMillis)
    val lessons = ExamChronometerLogic.lessonOptions(
        state.category, state.examType, state.track, state.branchSubject
    )
    val lockedConfig = state.isRunning || elapsedSec > 0

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f),
            shape = RoundedCornerShape(28.dp),
            color = DlColors.Surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = DlColors.Ink,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "ÖSYM Kronometresi",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = DlColors.Ink,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = DlColors.Ink)
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    DlHeroCard(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (overtime) "SÜRE AŞIMI" else "KALAN SÜRE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFD4D4D4)
                            )
                            DlBadge(
                                text = "Geçen: ${ExamChronometerLogic.formatDurationClock(elapsedSec)}",
                                containerColor = Color(0xFF2C2C2C),
                                contentColor = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = ExamChronometerLogic.formatDurationClock(remainingSec),
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val activeTitle = lessons.firstOrNull { it.key == state.activeLessonKey }?.title ?: "Ders"
                        val activeSec = lessonSecs[state.activeLessonKey] ?: 0
                        Text(
                            text = "Aktif Ders: $activeTitle (${ExamChronometerLogic.formatDurationClock(activeSec)})",
                            fontSize = 12.sp,
                            color = Color(0xFFE0E0E0),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DlPrimaryButton(
                            text = if (state.isRunning) "Duraklat" else if (elapsedSec > 0) "Devam Et" else "Başlat",
                            icon = if (state.isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            onClick = {
                                val ts = System.currentTimeMillis()
                                nowMillis = ts
                                state = if (state.isRunning) {
                                    ExamChronometerLogic.pause(state, ts)
                                } else {
                                    ExamChronometerLogic.startOrResume(state, ts)
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        DlSecondaryButton(
                            text = "Sıfırla",
                            icon = Icons.Rounded.Refresh,
                            enabled = elapsedSec > 0 || state.isRunning,
                            onClick = {
                                nowMillis = System.currentTimeMillis()
                                state = ExamChronometerLogic.reset(state)
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Text(
                        text = "Sınav Yapılandırması",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DlColors.Ink
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Genel", "Branş").forEach { cat ->
                            DlPill(
                                label = cat,
                                selected = state.category == cat,
                                onClick = {
                                    if (!lockedConfig) {
                                        val next = ExamChronometerLogic.initialState(
                                            category = cat,
                                            examType = state.examType,
                                            track = state.track,
                                            branchSubject = state.branchSubject
                                        )
                                        state = next
                                        customMinutesInput = next.targetMinutes.toString()
                                    }
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("TYT" to "TYT (165 dk)", "AYT" to "AYT (180 dk)", "YDT" to "YDT (120 dk)").forEach { (type, label) ->
                            DlPill(
                                label = label,
                                selected = state.examType == type,
                                onClick = {
                                    if (!lockedConfig) {
                                        val next = ExamChronometerLogic.initialState(
                                            category = state.category,
                                            examType = type,
                                            track = state.track,
                                            branchSubject = state.branchSubject
                                        )
                                        state = next
                                        customMinutesInput = next.targetMinutes.toString()
                                    }
                                }
                            )
                        }
                    }

                    if (state.category == "Genel" && state.examType == "AYT") {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("SAY", "EA", "SÖZ").forEach { trk ->
                                DlPill(
                                    label = trk,
                                    selected = state.track == trk,
                                    onClick = {
                                        if (!lockedConfig) {
                                            state = ExamChronometerLogic.initialState(
                                                category = state.category,
                                                examType = state.examType,
                                                track = trk,
                                                branchSubject = state.branchSubject,
                                                customMinutes = state.targetMinutes
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }

                    if (state.category == "Branş") {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = state.branchSubject,
                            onValueChange = { input ->
                                if (!lockedConfig) {
                                    state = state.copy(branchSubject = input.take(50))
                                }
                            },
                            enabled = !lockedConfig,
                            label = { Text("Branş dersi") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = customMinutesInput,
                        onValueChange = { raw ->
                            val digits = raw.filter(Char::isDigit).take(3)
                            customMinutesInput = digits
                            val parsed = digits.toIntOrNull()
                            if (parsed != null && parsed in 1..600) {
                                state = state.copy(targetMinutes = parsed)
                            }
                        },
                        enabled = !lockedConfig,
                        label = { Text("Hedef süre (dakika)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "Ders التوزيع / Tur (Lap) Seçimi",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = DlColors.Ink
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Çözdüğün derse dokunarak süreyi o derse yazabilirsin.",
                        fontSize = 11.sp,
                        color = DlColors.Muted
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    lessons.forEach { option ->
                        val active = state.activeLessonKey == option.key
                        val spentSec = lessonSecs[option.key] ?: 0
                        Surface(
                            onClick = {
                                val ts = System.currentTimeMillis()
                                nowMillis = ts
                                state = ExamChronometerLogic.switchLesson(state, option.key, ts)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 7.dp),
                            shape = RoundedCornerShape(15.dp),
                            color = if (active) DlColors.Ink else DlColors.Subtle,
                            contentColor = if (active) Color.White else DlColors.Ink,
                            border = if (active) null else BorderStroke(1.dp, DlColors.Border)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = option.title,
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) Color.White else DlColors.Ink
                                )
                                Text(
                                    text = ExamChronometerLogic.formatDurationClock(spentSec),
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) Color.White else DlColors.Body
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = DlColors.Border)
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    DlPrimaryButton(
                        text = "Bitir & Deneme Kaydına Aktar",
                        onClick = {
                            val ts = System.currentTimeMillis()
                            val result = ExamChronometerLogic.finish(state, ts)
                            onFinishToEntry(result)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
