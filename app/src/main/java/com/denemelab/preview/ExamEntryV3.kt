package com.denemelab.preview

import android.app.DatePickerDialog
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.io.File
import java.util.Calendar
import kotlin.math.min
import kotlin.math.roundToInt

private val Black = DlColors.Ink
private val Muted = DlColors.Muted
private val Hairline = DlColors.Border
private val Paper = DlColors.Surface
private val Soft = DlColors.Subtle

private val ScoresDraftSaver = listSaver<SnapshotStateMap<String, Pair<Int,Int>>, String>(
    save = { map -> map.flatMap { (key,pair) -> listOf(key,pair.first.toString(),pair.second.toString()) } },
    restore = { items -> mutableStateMapOf<String,Pair<Int,Int>>().apply {
        items.chunked(3).filter { it.size==3 }.forEach { put(it[0],it[1].toInt() to it[2].toInt()) }
    } }
)
private val DurationDraftSaver = listSaver<SnapshotStateMap<String,Int>,String>(
    save = { map -> map.flatMap { (key,value) -> listOf(key,value.toString()) } },
    restore = { items -> mutableStateMapOf<String,Int>().apply { items.chunked(2).filter { it.size==2 }.forEach { put(it[0],it[1].toInt()) } } }
)
private val IssueDraftSaver = listSaver<SnapshotStateList<ExamTopicIssue>,String>(
    save = { rows -> rows.flatMap { listOf(it.lessonKey,it.lessonName,it.topic,it.kind,it.count.toString(),it.reason,it.provenance) } },
    restore = { items -> mutableStateListOf<ExamTopicIssue>().apply {
        items.chunked(7).filter { it.size==7 }.forEach { add(ExamTopicIssue(it[0],it[1],it[2],it[3],it[4].toInt(),it[5],it[6])) }
    } }
)
private val OutcomeDraftSaver = listSaver<SnapshotStateList<TopicOutcome>,String>(
    save = { rows -> rows.flatMap { listOf(it.lessonKey,it.lessonName,it.topic,it.correct.toString(),it.wrong.toString(),it.blank.toString(),it.provenance) } },
    restore = { items -> mutableStateListOf<TopicOutcome>().apply {
        items.chunked(7).filter { it.size==7 }.forEach { add(TopicOutcome(it[0],it[1],it[2],it[3].toInt(),it[4].toInt(),it[5].toInt(),it[6])) }
    } }
)

data class ExamEntrySubmission(
    val exam: ExamRecord,
    val newPublisherLogo: Uri?,
    val editingExamId: Long? = null,
    val durationSeconds: Int = exam.durationSeconds,
    val lessonDurationsSec: Map<String, Int> = exam.lessonDurationsSec
)

object ExamEntryLogic {

    /**
     * Filters `topicOutcomes` per lesson so that editing a single lesson's slider
     * preserves valid `topicOutcomes` for all other lessons.
     */
    fun filterValidTopicOutcomesPerLesson(
        outcomes: List<TopicOutcome>,
        parts: List<SubjectScore>
    ): List<TopicOutcome> {
        if (outcomes.isEmpty() || parts.isEmpty()) return emptyList()
        val subjects = parts.associateBy { it.key }
        val result = mutableListOf<TopicOutcome>()
        for ((key, lessonOutcomes) in outcomes.groupBy { it.lessonKey }) {
            val lesson = subjects[key] ?: continue
            val validItems = lessonOutcomes.filter {
                it.topic.isNotBlank() &&
                    it.correct >= 0 &&
                    it.wrong >= 0 &&
                    it.blank >= 0 &&
                    it.questions > 0
            }
            if (validItems.size != lessonOutcomes.size) continue
            val distinctCount = validItems.map { TopicAnalyticsV3.identity(key, it.topic) }.distinct().size
            if (distinctCount != validItems.size) continue
            val sumC = validItems.sumOf { it.correct }
            val sumW = validItems.sumOf { it.wrong }
            val sumB = validItems.sumOf { it.blank }
            if (sumC <= lesson.correct && sumW <= lesson.wrong && sumB <= lesson.blank) {
                result.addAll(validItems)
            }
        }
        return result
    }

    /**
     * Clamps `branchCorrect` and `branchWrong` whenever `branchCount` shrinks
     * so `correct + wrong <= newCount` and `blank >= 0` always hold.
     */
    fun clampBranchScores(newCount: Int, currentCorrect: Int, currentWrong: Int): Pair<Int, Int> {
        val safeCount = newCount.coerceAtLeast(0)
        val clampedCorrect = currentCorrect.coerceIn(0, safeCount)
        val clampedWrong = currentWrong.coerceIn(0, (safeCount - clampedCorrect).coerceAtLeast(0))
        return clampedCorrect to clampedWrong
    }

    /**
     * Valid lesson keys for the current `(category, examType, track)` configuration.
     */
    fun allowedLessonKeys(category: String, examType: String, track: String, fourGroupTyt: Boolean = false): Set<String> =
        if (category == "Branş") {
            setOf("branch")
        } else {
            (if (examType == "TYT" && fourGroupTyt) ExamStructure.tyt else
                ExamStructure.subjectsForEntry(examType, if (examType == "AYT") track else ""))
                .map { it.key }
                .toSet()
        }

    fun pruneStaleIssues(
        issues: List<ExamTopicIssue>,
        category: String,
        examType: String,
        track: String,
        fourGroupTyt: Boolean = false
    ): List<ExamTopicIssue> {
        val allowed = allowedLessonKeys(category, examType, track, fourGroupTyt)
        return issues.filter { it.lessonKey in allowed }
    }

    fun pruneStaleOutcomes(
        outcomes: List<TopicOutcome>,
        category: String,
        examType: String,
        track: String,
        fourGroupTyt: Boolean = false
    ): List<TopicOutcome> {
        if (category == "Branş") return emptyList()
        val allowed = allowedLessonKeys(category, examType, track, fourGroupTyt)
        return outcomes.filter { it.lessonKey in allowed }
    }

    /**
     * Actionable status message for the bottom bar (F06).
     * Never returns the misleading `"AI belge okuma henüz etkin değil"` string.
     */
    fun statusGuidanceMessage(
        saveEnabled: Boolean,
        correct: Int,
        wrong: Int,
        blanks: Int,
        selectedMethod: String,
        hasDocument: Boolean,
        readingReport: Boolean,
        reportError: String?,
        hasReportResult: Boolean,
        examNameBlank: Boolean,
        publisherNameBlank: Boolean,
        scoresValid: Boolean,
        unverifiedLessonCount: Int,
        reviewedReport: Boolean,
        issueError: String?
    ): String {
        if (saveEnabled) {
            return "$correct doğru · $wrong yanlış · $blanks boş"
        }
        if (issueError != null) return issueError
        if (selectedMethod != "Manuel Ekle") {
            if (readingReport) return "Belge cihaz üzerinde analiz ediliyor..."
            if (reportError != null) return "Okuma hatası: başka bir fotoğraf/PDF seçin veya kamerayla çekin"
            if (!hasDocument || !hasReportResult) return "Fotoğraf/PDF seçin veya kamerayla çekin"
            if (unverifiedLessonCount > 0) return "Doğrulanmamış ders satırlarını kontrol edin ($unverifiedLessonCount ders)"
            if (!scoresValid) return "En az bir ders için doğru veya yanlış sayısı girin"
            if (!reviewedReport) return "Kontrol kutusunu onaylayın"
            if (examNameBlank || publisherNameBlank) return "Deneme adı ve yayınevi seçin"
        } else {
            if (examNameBlank && publisherNameBlank) return "Deneme adı ve yayınevi seçin"
            if (examNameBlank) return "Deneme adını girin"
            if (publisherNameBlank) return "Yayınevi adını girin veya seçin"
            if (!scoresValid) return "Ders doğru/yanlış sayılarını girin"
        }
        return "Eksik alanları kontrol edin"
    }
}

/**
 * Unified Exam Entry & Edit dialog supporting Manual entry, Photo/Camera/PDF ML Kit OCR
 * across TYT / AYT / YDT, chronometer handoff, `- / +` steppers, and dirty-form protection.
 */
@Composable
fun ExamEntryV3(
    publishers: List<PublisherBrand>,
    isSaving: Boolean,
    editingExam: ExamRecord? = null,
    initialPdfUri: Uri? = null,
    initialChronometer: ChronometerResult? = null,
    initialPhotoUri: Uri? = null,
    onDismiss: () -> Unit,
    onSave: (ExamEntrySubmission) -> Unit
) {
    val dl = LocalLegacyTones.current
    val Black = dl.Ink
    val Muted = dl.Muted
    val Hairline = dl.Border
    val Paper = dl.Surface
    val Soft = dl.Subtle

    val context = LocalContext.current
    var selectedMethod by rememberSaveable(editingExam, initialPdfUri, initialPhotoUri) {
        mutableStateOf(if (initialPdfUri != null || initialPhotoUri != null) "Fotoğraf ile Ekle" else "Manuel Ekle")
    }
    var examName by rememberSaveable(editingExam) { mutableStateOf(editingExam?.name.orEmpty()) }
    var publisherName by rememberSaveable(editingExam) { mutableStateOf(editingExam?.publisher.orEmpty()) }
    var newLogo by rememberSaveable { mutableStateOf<Uri?>(null) }
    var examCategory by rememberSaveable(editingExam, initialChronometer) {
        mutableStateOf(editingExam?.category ?: initialChronometer?.category ?: "Genel")
    }
    var examType by rememberSaveable(editingExam, initialChronometer) {
        mutableStateOf(editingExam?.examType ?: initialChronometer?.examType ?: "TYT")
    }
    var track by rememberSaveable(editingExam, initialChronometer) {
        mutableStateOf(
            editingExam?.track?.takeIf { it.isNotBlank() }
                ?: initialChronometer?.track?.takeIf { it.isNotBlank() }
                ?: "SAY"
        )
    }
    var branchSubject by rememberSaveable(editingExam, initialChronometer) {
        mutableStateOf(editingExam?.subject ?: initialChronometer?.branchSubject.orEmpty())
    }
    var branchCount by rememberSaveable(editingExam) {
        mutableStateOf(
            if (editingExam != null && editingExam.category == "Branş") {
                (editingExam.correct + editingExam.wrong + editingExam.blank).coerceIn(1, 120).toString()
            } else {
                "40"
            }
        )
    }
    var branchCorrect by rememberSaveable(editingExam) {
        mutableIntStateOf(if (editingExam?.category == "Branş") editingExam.correct else 0)
    }
    var branchWrong by rememberSaveable(editingExam) {
        mutableIntStateOf(if (editingExam?.category == "Branş") editingExam.wrong else 0)
    }
    var mood by rememberSaveable(editingExam) { mutableStateOf(editingExam?.mood ?: "Normal") }
    var difficulty by rememberSaveable(editingExam) { mutableStateOf(editingExam?.difficulty ?: "Belirtilmedi") }

    val initialDurationSec = editingExam?.durationSeconds ?: initialChronometer?.totalSeconds ?: 0
    var durationMinutesText by rememberSaveable(editingExam, initialChronometer) {
        mutableStateOf(if (initialDurationSec > 0) ((initialDurationSec + 30) / 60).coerceAtLeast(1).toString() else "")
    }
    var exactDurationSeconds by rememberSaveable(editingExam, initialChronometer) {
        mutableIntStateOf(initialDurationSec)
    }
    val lessonDurations = rememberSaveable(editingExam, initialChronometer, saver = DurationDraftSaver) {
        mutableStateMapOf<String, Int>().apply {
            putAll(editingExam?.lessonDurationsSec ?: initialChronometer?.lessonDurationsSec.orEmpty())
        }
    }

    var examDate by rememberSaveable(editingExam) {
        mutableLongStateOf(
            editingExam?.examDate ?: Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        )
    }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) newLogo = uri
    }

    var resultsImage by rememberSaveable(initialPdfUri, initialPhotoUri) { mutableStateOf(initialPdfUri ?: initialPhotoUri) }
    var isPdfDocument by rememberSaveable(initialPdfUri) { mutableStateOf(initialPdfUri != null) }
    var scanNonce by remember { mutableIntStateOf(0) }
    var manualCrop by rememberSaveable { mutableStateOf<ReportCrop?>(null) }
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingCameraFile by rememberSaveable { mutableStateOf<File?>(null) }

    // Scores survive recreation; approval never does. Re-read the source without overwriting restored edits.
    var importedDraft by rememberSaveable { mutableStateOf(false) }
    var reportResult by remember { mutableStateOf<ReportResult?>(null) }
    var reportError by remember { mutableStateOf<String?>(null) }
    var readingReport by remember { mutableStateOf(false) }
    var reviewedReport by remember { mutableStateOf(false) }
    val verifiedKeys = remember { mutableStateMapOf<String, Boolean>() }

    val issueItems = rememberSaveable(editingExam, saver = IssueDraftSaver) {
        mutableStateListOf<ExamTopicIssue>().apply {
            if (editingExam != null) addAll(editingExam.topicIssues)
        }
    }
    val successItems = rememberSaveable(editingExam, saver = OutcomeDraftSaver) {
        mutableStateListOf<TopicOutcome>().apply {
            if (editingExam != null) addAll(editingExam.topicOutcomes)
        }
    }
    var editingIssue by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showDiscardConfirm by remember { mutableStateOf(false) }

    var fourGroupTyt by rememberSaveable(editingExam) { mutableStateOf(editingExam?.let { it.examType == "TYT" && it.parts.size == 4 } == true) }
    val numbers = rememberSaveable(editingExam, saver = ScoresDraftSaver) {
        mutableStateMapOf<String, Pair<Int, Int>>().apply {
            if (editingExam != null && editingExam.parts.isNotEmpty()) {
                val rawMap = editingExam.parts.associate { it.key to (it.correct to it.wrong) }
                putAll(rawMap)
            }
        }
    }

    fun triggerDocumentScan(uri: Uri, isPdf: Boolean) {
        selectedMethod = "Fotoğraf ile Ekle"
        importedDraft = false
        manualCrop = null
        reportResult = null
        reportError = null
        reviewedReport = false
        verifiedKeys.clear()
        // Keep the existing draft until a new OCR result is available.
        isPdfDocument = isPdf
        resultsImage = uri
        scanNonce += 1
    }

    val reportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            triggerDocumentScan(uri, isPdf = false)
        }
    }

    val pdfReportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            triggerDocumentScan(uri, isPdf = true)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val capturedUri = pendingCameraUri
        if (success && capturedUri != null) {
            triggerDocumentScan(capturedUri, isPdf = false)
        } else {
            runCatching { pendingCameraFile?.delete() }
        }
    }

    // F09: Whenever examCategory, examType, track, or branchSubject changes, prune stale issues & outcomes
    LaunchedEffect(examCategory, examType, track, branchSubject, fourGroupTyt) {
        val prunedIssues = ExamEntryLogic.pruneStaleIssues(issueItems.toList(), examCategory, examType, track, fourGroupTyt)
            .map { issue ->
                if (examCategory == "Branş" && issue.lessonKey == "branch") {
                    issue.copy(lessonName = branchSubject.ifBlank { "Branş" })
                } else {
                    issue
                }
            }
        if (prunedIssues != issueItems.toList()) {
            issueItems.clear()
            issueItems.addAll(prunedIssues)
        }
        val prunedOutcomes = ExamEntryLogic.pruneStaleOutcomes(successItems.toList(), examCategory, examType, track, fourGroupTyt)
        if (prunedOutcomes != successItems.toList()) {
            successItems.clear()
            successItems.addAll(prunedOutcomes)
        }
    }

    val selectedBrand = publishers.firstOrNull {
        it.key == PublisherCatalog.normalize(publisherName)
    }

    // F10 & F11: Re-scan support via scanNonce + Photo/PDF OCR across TYT/AYT/YDT
    LaunchedEffect(resultsImage, scanNonce) {
        val uri = resultsImage ?: return@LaunchedEffect
        if (selectedMethod != "Fotoğraf ile Ekle") return@LaunchedEffect
        readingReport = true
        reviewedReport = false
        verifiedKeys.clear()
        reportResult = null
        reportError = null
        try {
            val parsed = if (isPdfDocument) {
                ExamReportScanner.recognizePdf(context, uri)
            } else {
                ExamReportScanner.recognize(context, uri, manualCrop)
            }
            reportResult = parsed
            if (parsed.foundCount == 0) {
                reportError = "Güvenilir ders satırı bulunamadı. Daha net fotoğraf seç veya manuel eklemeye dön. Mevcut taslak korundu."
                reportResult = null
                return@LaunchedEffect
            }
            if (importedDraft) {
                // Manual corrections restored from saved state are not replaced by a fresh OCR reading.
                verifiedKeys.clear()
                if (examType == parsed.detectedExamType && (examType != "AYT" || track == parsed.detectedTrack)) {
                    parsed.counts.forEach { (key,value) -> if (numbers[key] == value) verifiedKeys[key] = true }
                }
                return@LaunchedEffect
            }
            val detectedType = parsed.detectedExamType.ifBlank { "TYT" }
            examType = detectedType
            examCategory = "Genel"
            if (detectedType == "AYT" && parsed.detectedTrack.isNotBlank()) {
                track = parsed.detectedTrack
            }
            fourGroupTyt = detectedType == "TYT" &&
                parsed.counts.keys.any { it in setOf("tyt_sosyal","tyt_matematik","tyt_fen") } &&
                !ExamStructure.tytDetailed.all { parsed.counts.containsKey(it.key) }
            val normalizedCounts = parsed.counts
            numbers.clear()
            verifiedKeys.clear()
            normalizedCounts.forEach { (key, value) ->
                numbers[key] = value
                verifiedKeys[key] = true
            }
            issueItems.clear()
            issueItems.addAll(parsed.topics)
            successItems.clear()
            successItems.addAll(parsed.outcomes)
            importedDraft = true
            if (examName.isBlank() && parsed.title.isNotBlank()) {
                examName = parsed.title
            }
            if (publisherName.isBlank() && parsed.detectedPublisher.isNotBlank()) {
                publisherName = parsed.detectedPublisher
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            reportResult = null
            reportError = e.localizedMessage ?: "Belge okunamadı."
        } finally {
            readingReport = false
        }
    }

    val templates = if (examType == "TYT" && fourGroupTyt) ExamStructure.tyt
        else ExamStructure.subjectsForEntry(examType, if (examType == "AYT") track else "")
    val parts = templates.map { item ->
        val (c, w) = numbers[item.key] ?: (0 to 0)
        SubjectScore(item.key, item.title, item.questions, c, w)
    }
    val generalOk = ExamStructure.valid(parts, examType, if (examType == "AYT") track else "") &&
        (parts.any { it.correct + it.wrong > 0 } ||
            (selectedMethod == "Fotoğraf ile Ekle" && templates.all { verifiedKeys[it.key] == true }))
    val selectedCount = branchCount.toIntOrNull() ?: 0
    val branchOk = branchSubject.isNotBlank() && selectedCount in 1..120 &&
        branchCorrect + branchWrong in 1..selectedCount
    val correct = if (examCategory == "Genel") parts.sumOf { it.correct } else branchCorrect
    val wrong = if (examCategory == "Genel") parts.sumOf { it.wrong } else branchWrong
    val blanks = (if (examCategory == "Genel") templates.sumOf { it.questions } else selectedCount) -
        correct - wrong

    val branchIssues = issueItems.filter { it.lessonKey == "branch" }
    val issueError = TopicBreakdown.validate(
        if (examCategory == "Genel") issueItems.toList() else branchIssues,
        if (examCategory == "Genel") parts else emptyList(),
        if (examCategory == "Branş") SubjectScore(
            "branch", branchSubject.ifBlank { "Branş" }, selectedCount, branchCorrect, branchWrong
        ) else null
    )

    // F08: Per-lesson topicOutcomes preservation
    val preservedOutcomes = remember(successItems.toList(), parts, examCategory) {
        if (examCategory == "Genel") {
            ExamEntryLogic.filterValidTopicOutcomesPerLesson(successItems.toList(), parts)
        } else {
            emptyList()
        }
    }
    val droppedOutcomeLessons = remember(successItems.toList(), preservedOutcomes) {
        val origKeys = successItems.map { it.lessonKey }.toSet()
        val keptKeys = preservedOutcomes.map { it.lessonKey }.toSet()
        origKeys - keptKeys
    }

    val unverifiedCount = templates.count { verifiedKeys[it.key] != true }
    // An approval is valid only for the exact reviewed scores, schema and topics.
    LaunchedEffect(examType, track, fourGroupTyt, numbers.toMap(), issueItems.toList(), successItems.toList()) {
        reviewedReport = false
    }
    val photoReady = reportResult != null && !readingReport && reviewedReport &&
        examCategory == "Genel" && unverifiedCount == 0
    val scoresValid = if (examCategory == "Genel") generalOk else branchOk
    val saveEnabled = examName.isNotBlank() &&
        publisherName.isNotBlank() && !isSaving && !readingReport && issueError == null &&
        scoresValid &&
        (selectedMethod == "Manuel Ekle" || photoReady)

    val statusSubtitle = ExamEntryLogic.statusGuidanceMessage(
        saveEnabled = saveEnabled,
        correct = correct,
        wrong = wrong,
        blanks = blanks,
        selectedMethod = selectedMethod,
        hasDocument = resultsImage != null,
        readingReport = readingReport,
        reportError = reportError,
        hasReportResult = reportResult != null,
        examNameBlank = examName.isBlank(),
        publisherNameBlank = publisherName.isBlank(),
        scoresValid = scoresValid,
        unverifiedLessonCount = unverifiedCount,
        reviewedReport = reviewedReport,
        issueError = issueError
    )

    val isDirty = if (editingExam != null) {
        examName != editingExam.name || publisherName != editingExam.publisher ||
            examCategory != editingExam.category || examType != editingExam.examType ||
            (examType == "AYT" && examCategory == "Genel" && track != editingExam.track) ||
            (examCategory == "Branş" && branchSubject != editingExam.subject) ||
            correct != editingExam.correct || wrong != editingExam.wrong || blanks != editingExam.blank ||
            (examCategory == "Genel" && parts != editingExam.parts) ||
            issueItems.toList() != editingExam.topicIssues || successItems.toList() != editingExam.topicOutcomes ||
            examDate != editingExam.examDate || mood != editingExam.mood || difficulty != editingExam.difficulty ||
            exactDurationSeconds != editingExam.durationSeconds || lessonDurations.toMap() != editingExam.lessonDurationsSec ||
            newLogo != null || resultsImage != null
    } else {
        examName.isNotBlank() || publisherName.isNotBlank() || correct + wrong > 0 ||
            resultsImage != null || issueItems.isNotEmpty() || successItems.isNotEmpty() ||
            durationMinutesText.isNotBlank() || newLogo != null
    }

    fun requestDismiss() {
        if (isSaving) return
        if (isDirty) {
            showDiscardConfirm = true
        } else {
            onDismiss()
        }
    }

    Dialog(
        onDismissRequest = { requestDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.97f)
                .fillMaxHeight(0.95f),
            shape = RoundedCornerShape(28.dp),
            color = Paper
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 17.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (editingExam != null) "Denemeyi Düzenle" else "Deneme Ekle",
                        fontWeight = FontWeight.Bold,
                        color = Black,
                        fontSize = 23.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { requestDismiss() }, enabled = !isSaving) {
                        Icon(Icons.Rounded.Close, "Kapat", tint = Black)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 19.dp)
                        .background(Soft, RoundedCornerShape(18.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Manuel Ekle", "Fotoğraf ile Ekle").forEach { method ->
                        Surface(
                            onClick = {
                                if (!readingReport) selectedMethod = method
                                if (!readingReport && method == "Fotoğraf ile Ekle") {
                                    examCategory = "Genel"
                                }
                            },
                            modifier = Modifier.weight(1f),
                            color = if (selectedMethod == method) Black else Soft,
                            shape = RoundedCornerShape(15.dp)
                        ) {
                            Text(
                                text = if (method == "Fotoğraf ile Ekle") "Belge / OCR ile Ekle" else method,
                                modifier = Modifier.padding(vertical = 12.dp),
                                color = if (selectedMethod == method) dl.OnInk else Muted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 19.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Deneme bilgileri",
                        fontWeight = FontWeight.SemiBold,
                        color = Black,
                        fontSize = 16.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = examName,
                        onValueChange = { examName = it.take(90) },
                        label = { Text("Deneme adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = publisherName,
                        onValueChange = { input ->
                            if (PublisherCatalog.normalize(input) != PublisherCatalog.normalize(publisherName)) {
                                newLogo = null
                            }
                            publisherName = input.take(90)
                        },
                        label = { Text("Yayın adı") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp)
                    )
                    if (publishers.isNotEmpty()) {
                        Spacer(Modifier.height(9.dp))
                        Text("Daha önce eklediğin yayınlar", color = Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            publishers.forEach { publisher ->
                                EntryChip(
                                    label = publisher.displayName,
                                    selected = publisher.key == PublisherCatalog.normalize(publisherName)
                                ) {
                                    publisherName = publisher.displayName
                                    newLogo = null
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(13.dp))
                    Surface(
                        color = Soft,
                        shape = RoundedCornerShape(17.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            PublisherLogo(publisherName, size = 55.dp, pendingSelection = newLogo)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        newLogo != null -> "Yeni yayın logosu seçildi"
                                        selectedBrand?.logoFile?.isNotBlank() == true ->
                                            "Kayıtlı yayın logosu kullanılacak"
                                        else -> "Yayın logosu ekle"
                                    },
                                    color = Black,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "Bir kez ekle; aynı yayında otomatik gelsin.",
                                    color = Muted,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            TextButton(onClick = { logoPicker.launch("image/*") }) {
                                Text(
                                    text = if (newLogo == null && selectedBrand?.logoFile?.isNotBlank() != true) "Seç" else "Değiştir",
                                    color = Black,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(15.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Deneme tarihi",
                            color = Black,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = {
                                val calendar = Calendar.getInstance().apply { timeInMillis = examDate }
                                DatePickerDialog(
                                    context,
                                    { _, year, month, day ->
                                        examDate = Calendar.getInstance().apply {
                                            set(year, month, day, 0, 0, 0)
                                            set(Calendar.MILLISECOND, 0)
                                        }.timeInMillis
                                    },
                                    calendar.get(Calendar.YEAR),
                                    calendar.get(Calendar.MONTH),
                                    calendar.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = Soft
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, null, modifier = Modifier.size(17.dp), tint = Black)
                                Spacer(Modifier.width(8.dp))
                                Text(LocalData.date(examDate), color = Black, fontSize = 12.sp)
                            }
                        }
                    }
                    Spacer(Modifier.height(19.dp))
                    Text(
                        text = "Sınav türü seçiniz",
                        color = Black,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(9.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("TYT", "AYT", "YDT").forEach { type ->
                            EntryChip(type, examType == type) { examType = type }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Deneme kategorisi",
                        color = Black,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(9.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EntryChip("Genel", examCategory == "Genel") { examCategory = "Genel" }
                        EntryChip(
                            label = "Branş",
                            selected = examCategory == "Branş",
                            enabled = selectedMethod == "Manuel Ekle"
                        ) {
                            if (selectedMethod == "Manuel Ekle") {
                                examCategory = "Branş"
                            }
                        }
                    }
                    if (selectedMethod != "Manuel Ekle") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Belge OCR modu Genel (TYT / AYT / YDT) sonuç belgeleri içindir.",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                    if (examCategory == "Genel" && examType == "AYT") {
                        Spacer(Modifier.height(13.dp))
                        Text(
                            text = "AYT puan türü",
                            color = Black,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(7.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("SAY", "EA", "SÖZ").forEach { value ->
                                EntryChip(value, value == track) { track = value }
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            text = "AYT alanına ait 80 sorunun alt dersleri kaydedilir.",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.height(22.dp))
                    if (selectedMethod == "Fotoğraf ile Ekle") {
                        PhotoImportPanel(
                            documentUri = resultsImage,
                            isPdf = isPdfDocument,
                            report = reportResult,
                            crop = manualCrop,
                            onCrop = { next -> if (!readingReport) {
                                manualCrop = next
                                importedDraft = false
                                reviewedReport = false
                                scanNonce += 1
                            } },
                            onPickGallery = { if (!readingReport) reportPicker.launch(arrayOf("image/*")) },
                            onTakeCamera = {
                                if (!readingReport) runCatching {
                                    val (uri, file) = AppImageStorage.createCameraCaptureUri(context, "ocr")
                                    pendingCameraUri = uri
                                    pendingCameraFile = file
                                    cameraLauncher.launch(uri)
                                }.onFailure { err ->
                                    runCatching { pendingCameraFile?.delete() }
                                    pendingCameraFile = null
                                    pendingCameraUri = null
                                    reportError = err.localizedMessage ?: "Kamera başlatılamadı."
                                }
                            },
                            onPickPdf = { if (!readingReport) pdfReportPicker.launch(arrayOf("application/pdf")) },
                            onRescan = {
                                if (resultsImage != null && !readingReport) {
                                    reviewedReport = false
                                    importedDraft = false
                                    scanNonce += 1
                                }
                            }
                        )
                        Spacer(Modifier.height(13.dp))
                        if (readingReport) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    color = Black,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(19.dp)
                                )
                                Spacer(Modifier.width(11.dp))
                                Text("Belge cihaz üzerinde okunuyor...", color = Muted, fontSize = 12.sp)
                            }
                        }
                        if (reportError != null) {
                            Text(
                                text = "Okuma hatası: $reportError",
                                color = dl.Negative,
                                fontSize = 12.sp
                            )
                        }
                        reportResult?.let { report ->
                            if (fourGroupTyt && examType == "TYT") Text("Karne dört ana test toplamı içeriyor. Alt dersler uydurulmadan ana test olarak kaydedilir.", fontSize = 12.sp, color = dl.Warning)
                            val expectedCount = templates.size
                            Text(
                                text = "${ report.counts.keys.count { key -> templates.any { it.key == key } } }/$expectedCount ders OCR ile algılandı" +
                                    if (report.detectedPublisher.isNotBlank()) " · ${report.detectedPublisher}" else "",
                                color = Black,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            )
                            val taggedWrong = issueItems.filter { it.kind == "Yanlış" }.sumOf { it.count }
                            val taggedBlank = issueItems.filter { it.kind == "Boş" }.sumOf { it.count }
                            Text("Doğrulanan ders: "+(expectedCount-unverifiedCount)+"/"+expectedCount+
                                " · Konusu bilinen yanlış: "+taggedWrong+"/"+wrong+
                                " · Boş: "+taggedBlank+"/"+blanks,
                                color = if(unverifiedCount==0 && taggedWrong==wrong && taggedBlank==blanks)
                                    dl.Positive else dl.Warning,
                                fontSize=12.sp,fontWeight=FontWeight.SemiBold)
                            if(taggedWrong<wrong || taggedBlank<blanks) {
                                Text("Eksik konu etiketleri analizde bilinmiyor olarak tutulur; doğrulayarak tamamlayabilirsin.",
                                    color=dl.Warning,fontSize=11.sp)
                            }
                            report.warnings.forEach {
                                Text(it, color = Muted, fontSize = 11.sp)
                            }
                            if (preservedOutcomes.isNotEmpty()) {
                                Text(
                                    text = "${preservedOutcomes.size} konu için doğru cevap kanıtı algılandı.",
                                    color = Black,
                                    fontSize = 11.sp
                                )
                            }
                            if (droppedOutcomeLessons.isNotEmpty()) {
                                Text(
                                    text = "${droppedOutcomeLessons.size} derste sürgü değiştirildiği için yalnızca o dersin konu doğruları güncellendi; diğer derslerin kazanımları korundu.",
                                    color = dl.Warning,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                text = "OCR ile okunan sayıları ve konuları kontrol et. Yanlış okunan dersin sürgüsünü veya -/+ düğmelerini düzelt.",
                                color = Muted,
                                fontSize = 11.sp
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    if (selectedMethod == "Manuel Ekle" || reportResult != null) {
                        Text(
                            text = "Ders sonuçları",
                            color = Black,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Sürgüleri kaydırarak veya − / + düğmeleriyle doğru ve yanlış sayılarını hassasça ayarla.",
                            fontSize = 12.sp,
                            color = Muted,
                            lineHeight = 17.sp
                        )
                        Spacer(Modifier.height(13.dp))
                        if (examCategory == "Genel") {
                            val grouped = templates.groupBy { ExamStructure.groupName(examType, it.key) }
                            val expanded = remember { mutableStateMapOf<String, Boolean>() }
                            grouped.forEach { (group, items) ->
                                val groupCorrect = items.sumOf { numbers[it.key]?.first ?: 0 }
                                val groupWrong = items.sumOf { numbers[it.key]?.second ?: 0 }
                                val count = items.sumOf { it.questions }
                                val open = expanded[group] ?: (group == "Türkçe" || examType != "TYT" ||
                                    selectedMethod == "Fotoğraf ile Ekle" || editingExam != null)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 11.dp)
                                        .animateContentSize(animationSpec = tween(240)),
                                    color = Paper,
                                    shape = RoundedCornerShape(21.dp),
                                    border = BorderStroke(1.dp, Hairline)
                                ) {
                                    Column(Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { expanded[group] = !open },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    text = group,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Black,
                                                    fontSize = 15.sp
                                                )
                                                Spacer(Modifier.height(4.dp))
                                                Text(
                                                    text = "$count soru · ${LocalData.net(ExamRules.net(groupCorrect, groupWrong))} net",
                                                    color = Muted,
                                                    fontSize = 12.sp
                                                )
                                            }
                                            Icon(
                                                imageVector = if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                                contentDescription = if (open) "Kapat" else "Dersleri aç",
                                                tint = Black
                                            )
                                        }
                                        AnimatedVisibility(visible = open) {
                                            Column {
                                                Spacer(Modifier.height(14.dp))
                                                items.forEachIndexed { index, lesson ->
                                                    val values = numbers[lesson.key] ?: (0 to 0)
                                                    ScoreSliderRow(
                                                        label = lesson.title,
                                                        questions = lesson.questions,
                                                        correct = values.first,
                                                        wrong = values.second
                                                    ) { c, w ->
                                                        numbers[lesson.key] = c to w
                                                        if (selectedMethod == "Fotoğraf ile Ekle") {
                                                            verifiedKeys[lesson.key] = true
                                                        }
                                                    }
                                                    Spacer(Modifier.height(8.dp))
                                                    if (selectedMethod == "Fotoğraf ile Ekle" &&
                                                        verifiedKeys[lesson.key] != true
                                                    ) {
                                                        Text(
                                                            text = "Bu ders OCR ile okunamadı; rakamları kontrol edip doğrula.",
                                                            color = dl.Negative,
                                                            fontSize = 10.sp
                                                        )
                                                        TextButton(onClick = {
                                                            verifiedKeys[lesson.key] = true
                                                        }) {
                                                            Text("Bu dersi kontrol ettim", color = Black, fontSize = 11.sp)
                                                        }
                                                    }
                                                    LessonIssueButtons(
                                                        lesson = SubjectScore(
                                                            lesson.key, lesson.title,
                                                            lesson.questions, values.first, values.second
                                                        ),
                                                        issues = issueItems.filter { it.lessonKey == lesson.key },
                                                        onOpen = { kind -> editingIssue = lesson.key to kind }
                                                    )
                                                    if (index < items.lastIndex) {
                                                        HorizontalDivider(
                                                            color = Hairline,
                                                            modifier = Modifier.padding(vertical = 10.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = branchSubject,
                                onValueChange = { branchSubject = it.take(60) },
                                label = { Text("Branş dersi") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(15.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            OutlinedTextField(
                                value = branchCount,
                                onValueChange = { raw ->
                                    val digits = raw.filter(Char::isDigit).take(3)
                                    branchCount = digits
                                    val newCount = digits.toIntOrNull() ?: 0
                                    val (clampedC, clampedW) = ExamEntryLogic.clampBranchScores(
                                        newCount, branchCorrect, branchWrong
                                    )
                                    branchCorrect = clampedC
                                    branchWrong = clampedW
                                },
                                label = { Text("Toplam soru sayısı") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(15.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Paper,
                                border = BorderStroke(1.dp, Hairline)
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    ScoreSliderRow(
                                        label = branchSubject.ifBlank { "Branş" },
                                        questions = selectedCount,
                                        correct = branchCorrect,
                                        wrong = branchWrong
                                    ) { c, w ->
                                        branchCorrect = c
                                        branchWrong = w
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    LessonIssueButtons(
                                        lesson = SubjectScore(
                                            "branch",
                                            branchSubject.ifBlank { "Branş" },
                                            selectedCount,
                                            branchCorrect,
                                            branchWrong
                                        ),
                                        issues = issueItems.filter { it.lessonKey == "branch" },
                                        onOpen = { kind -> editingIssue = "branch" to kind }
                                    )
                                }
                            }
                        }
                    }
                    if (selectedMethod == "Fotoğraf ile Ekle" && reportResult != null) {
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = reviewedReport,
                                modifier = Modifier.testTag("ocr_review_checkbox"),
                                onCheckedChange = { reviewedReport = it },
                                colors = CheckboxDefaults.colors(checkedColor = Black)
                            )
                            Text(
                                text = "Belge sonuçlarını ve konu detaylarını kontrol ettim",
                                color = Black,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (issueError != null) {
                        Text(issueError, color = dl.Negative, fontSize = 11.sp)
                    }

                    Spacer(Modifier.height(22.dp))
                    Text(
                        text = "Süre bilgisi (isteğe bağlı)",
                        color = Black,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "Denemeyi kaç dakikada tamamladın? Hız ve süre analizinde kullanılır.",
                        color = Muted,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(9.dp))
                    OutlinedTextField(
                        value = durationMinutesText,
                        onValueChange = { raw ->
                            val clean = raw.filter(Char::isDigit).take(3)
                            durationMinutesText = clean
                            val mins = clean.toIntOrNull() ?: 0
                            exactDurationSeconds = (mins * 60).coerceAtLeast(0)
                        },
                        label = {
                            val official = ExamStructure.officialDurationMinutes(examType)
                            Text("Tamamlama süresi (dk) · ÖSYM: $official dk")
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = Black)
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(15.dp)
                    )
                    if (lessonDurations.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Kronometreden ${lessonDurations.size} dersin süre dağılımı aktarıldı (${ExamChronometerLogic.formatShortDuration(exactDurationSeconds)}).",
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }

                    Spacer(Modifier.height(23.dp))
                    DifficultyPicker(
                        selected = difficulty,
                        onSelected = { difficulty = it }
                    )
                    Spacer(Modifier.height(21.dp))
                    Text(
                        text = "Deneme modu",
                        color = Black,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("Sınav sırasında nasıl hissettin?", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(11.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        listOf("Sakin", "Normal", "Stresli", "Çok stresli").forEach { label ->
                            EntryChip(label, selected = mood == label) { mood = label }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                HorizontalDivider(color = Hairline)
                Column(Modifier.padding(horizontal = 19.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (saveEnabled) {
                                    LocalData.net(ExamRules.net(correct, wrong)) + " net"
                                } else if (correct + wrong > 0) {
                                    LocalData.net(ExamRules.net(correct, wrong)) + " net (Eksik bilgi)"
                                } else {
                                    "Net hesaplanıyor"
                                },
                                color = Black,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = statusSubtitle,
                                color = if (saveEnabled) Muted else dl.Body,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(11.dp))
                    Surface(
                        onClick = {
                            if (!saveEnabled) return@Surface
                            val nowTs = System.currentTimeMillis()
                            val recordId = editingExam?.id ?: nowTs
                            val createdTs = editingExam?.createdAt ?: nowTs
                            val finalDurationSec = if (exactDurationSeconds > 0) {
                                exactDurationSeconds
                            } else {
                                (durationMinutesText.toIntOrNull() ?: 0) * 60
                            }
                            val allowedKeys = ExamEntryLogic.allowedLessonKeys(examCategory, examType, track, fourGroupTyt)
                            val finalLessonDurations = lessonDurations.filterKeys { it in allowedKeys }
                            val finalIssues = if (examCategory == "Genel") {
                                issueItems.filter { it.lessonKey in allowedKeys }
                            } else {
                                issueItems.filter { it.lessonKey == "branch" }.map {
                                    it.copy(lessonName = branchSubject.trim().ifBlank { "Branş" })
                                }
                            }
                            val exam = ExamRecord(
                                id = recordId,
                                name = examName.trim(),
                                category = examCategory,
                                examType = examType,
                                subject = if (examCategory == "Branş") branchSubject.trim() else "",
                                correct = correct,
                                wrong = wrong,
                                blank = blanks,
                                createdAt = createdTs,
                                track = if (examCategory == "Genel" && examType == "AYT") track else "",
                                parts = if (examCategory == "Genel") parts else emptyList(),
                                publisher = publisherName.trim(),
                                examDate = examDate,
                                mood = mood,
                                difficulty = difficulty,
                                topicIssues = finalIssues,
                                topicOutcomes = preservedOutcomes,
                                source = if (selectedMethod == "Fotoğraf ile Ekle") {
                                    "Belge OCR + kullanıcı onayı"
                                } else {
                                    editingExam?.source ?: "Manuel"
                                },
                                durationSeconds = finalDurationSec,
                                lessonDurationsSec = finalLessonDurations
                            )
                            onSave(
                                ExamEntrySubmission(
                                    exam = exam,
                                    newPublisherLogo = newLogo,
                                    editingExamId = editingExam?.id,
                                    durationSeconds = finalDurationSec,
                                    lessonDurationsSec = finalLessonDurations
                                )
                            )
                        },
                        enabled = saveEnabled,
                        color = if (saveEnabled) Black else Hairline,
                        shape = RoundedCornerShape(17.dp),
                        modifier = Modifier.fillMaxWidth().testTag("exam_save")
                    ) {
                        Text(
                            text = when {
                                isSaving -> "Kaydediliyor..."
                                editingExam != null -> "Değişiklikleri Kaydet"
                                else -> "Denemeyi Kaydet"
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                            color = if (saveEnabled) dl.OnInk else Muted,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }

    editingIssue?.let { (key, kind) ->
        val lesson = if (key == "branch") {
            SubjectScore(
                "branch",
                branchSubject.ifBlank { "Branş" },
                selectedCount,
                branchCorrect,
                branchWrong
            )
        } else {
            parts.firstOrNull { it.key == key }
        }
        if (lesson != null) {
            ExamTopicEditor(
                lesson = lesson,
                kind = kind,
                initial = issueItems.toList(),
                onDismiss = { editingIssue = null },
                onChange = { updated ->
                    issueItems.clear()
                    issueItems.addAll(updated)
                }
            )
        } else {
            editingIssue = null
        }
    }

    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            containerColor = Paper,
            titleContentColor = Black,
            textContentColor = dl.Body,
            title = {
                Text("Değişikliklerden Çıkılsın mı?", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            },
            text = {
                Text("Kaydedilmemiş deneme bilgilerin var. Çıkarsan girdiğin veriler kaybolacak.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardConfirm = false
                        onDismiss()
                    }
                ) {
                    Text("Çık", color = dl.Negative, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) {
                    Text("Devam Et", color = Black, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

@Composable
private fun EntryChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val dl = LocalLegacyTones.current
    val Black = dl.Ink
    val Muted = dl.Muted
    val Paper = dl.Surface
    val Soft = dl.Subtle

    Surface(
        onClick = onClick,
        enabled = enabled,
        color = if (selected) Black else Soft,
        shape = CircleShape
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            color = when {
                selected -> dl.OnInk
                !enabled -> Muted
                else -> Black
            },
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun ScoreSliderRow(
    label: String,
    questions: Int,
    correct: Int,
    wrong: Int,
    onChange: (Int, Int) -> Unit
) {
    val dl = LocalLegacyTones.current
    val Black = dl.Ink
    val Muted = dl.Muted
    val Hairline = dl.Border

    val allowed = questions.coerceAtLeast(1)
    val c = min(correct, questions.coerceAtLeast(0))
    val w = min(wrong, (questions - c).coerceAtLeast(0))
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                color = Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${LocalData.net(ExamRules.net(c, w))} net",
                color = Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "$questions soru · ${(questions - c - w).coerceAtLeast(0)} boş",
            fontSize = 11.sp,
            color = Muted
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Doğru $c", fontSize = 11.sp, color = Black, modifier = Modifier.width(64.dp))
            SmallStepButton(
                symbol = "−",
                enabled = c > 0,
                contentDesc = "$label doğru azalt"
            ) {
                val next = (c - 1).coerceAtLeast(0)
                onChange(next, min(w, questions - next))
            }
            Slider(
                value = c.toFloat(),
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(0, questions.coerceAtLeast(0))
                    onChange(next, min(w, questions - next))
                },
                valueRange = 0f..allowed.toFloat(),
                enabled = questions > 0,
                steps = (allowed - 1).coerceAtLeast(0),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .semantics { contentDescription = "$label doğru sayısı" },
                colors = SliderDefaults.colors(
                    thumbColor = Black,
                    activeTrackColor = Black,
                    inactiveTrackColor = Hairline
                )
            )
            SmallStepButton(
                symbol = "+",
                enabled = c < questions,
                contentDesc = "$label doğru artır"
            ) {
                val next = (c + 1).coerceAtMost(questions.coerceAtLeast(0))
                onChange(next, min(w, questions - next))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Yanlış $w", fontSize = 11.sp, color = Muted, modifier = Modifier.width(64.dp))
            SmallStepButton(
                symbol = "−",
                enabled = w > 0,
                contentDesc = "$label yanlış azalt"
            ) {
                val next = (w - 1).coerceAtLeast(0)
                onChange(min(c, questions - next), next)
            }
            Slider(
                value = w.toFloat(),
                onValueChange = { raw ->
                    val next = raw.roundToInt().coerceIn(0, questions.coerceAtLeast(0))
                    onChange(min(c, questions - next), next)
                },
                valueRange = 0f..allowed.toFloat(),
                enabled = questions > 0,
                steps = (allowed - 1).coerceAtLeast(0),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp)
                    .semantics { contentDescription = "$label yanlış sayısı" },
                colors = SliderDefaults.colors(
                    thumbColor = Muted,
                    activeTrackColor = Muted,
                    inactiveTrackColor = Hairline
                )
            )
            SmallStepButton(
                symbol = "+",
                enabled = w < questions,
                contentDesc = "$label yanlış artır"
            ) {
                val next = (w + 1).coerceAtMost(questions.coerceAtLeast(0))
                onChange(min(c, questions - next), next)
            }
        }
    }
}

@Composable
private fun SmallStepButton(
    symbol: String,
    enabled: Boolean,
    contentDesc: String,
    onClick: () -> Unit
) {
    val dl = LocalLegacyTones.current
    val Black = dl.Ink
    val Muted = dl.Muted
    val Hairline = dl.Border
    val Soft = dl.Subtle

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Soft,
        border = BorderStroke(1.dp, Hairline),
        modifier = Modifier
            .size(28.dp)
            .semantics { contentDescription = contentDesc }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = symbol,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (enabled) Black else Muted
            )
        }
    }
}

@Composable
private fun PhotoImportPanel(
    documentUri: Uri?,
    isPdf: Boolean,
    report: ReportResult?,
    crop: ReportCrop?,
    onCrop: (ReportCrop?) -> Unit,
    onPickGallery: () -> Unit,
    onTakeCamera: () -> Unit,
    onPickPdf: () -> Unit,
    onRescan: () -> Unit
) {
    val dl = LocalLegacyTones.current
    val Black = dl.Ink
    val Muted = dl.Muted
    val Hairline = dl.Border
    val Paper = dl.Surface
    val Soft = dl.Subtle

    var showFullPhoto by remember(documentUri) { mutableStateOf(false) }
    var showCrop by remember(documentUri) { mutableStateOf(false) }
    if(showCrop && documentUri!=null && !isPdf) ReportCropDialog(documentUri,crop,onDismiss={showCrop=false},onApply={ next -> showCrop=false; onCrop(next) })
    if (showFullPhoto && documentUri != null && !isPdf) {
        Dialog(onDismissRequest = { showFullPhoto = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(modifier = Modifier.fillMaxWidth(0.98f).fillMaxHeight(0.96f), color = Paper, shape = RoundedCornerShape(24.dp)) {
                var showEvidence by remember { mutableStateOf(true) }
                var zoom by remember { mutableStateOf(1f) }
                var offset by remember { mutableStateOf(Offset.Zero) }
                val transform = rememberTransformableState { zoomChange, panChange, _ ->
                    zoom = (zoom * zoomChange).coerceIn(1f, 5f)
                    offset = if (zoom <= 1f) Offset.Zero else offset + panChange
                }
                Column(Modifier.fillMaxSize().padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Orijinal sonuç belgesi", modifier = Modifier.weight(1f), color = Black, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { zoom = 1f; offset = Offset.Zero }) { Text("Sıfırla") }
                        IconButton(onClick = { showFullPhoto = false }) { Icon(Icons.Rounded.Close, "Kapat") }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().transformable(transform), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            scaleX = zoom; scaleY = zoom; translationX = offset.x; translationY = offset.y
                        }) {
                            AsyncImage(model = documentUri, contentDescription = "Büyütülebilir sonuç belgesi",
                                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            val evidence = report
                            if (showEvidence && evidence != null && evidence.sourceAspectRatio > 0f) {
                                Canvas(Modifier.fillMaxSize()) {
                                    val w = minOf(size.width, size.height * evidence.sourceAspectRatio)
                                    val h = w / evidence.sourceAspectRatio
                                    val x = (size.width-w)/2; val y = (size.height-h)/2
                                    for (row in evidence.sourceRows) {
                                        val uncertain = row.lessonKey !in evidence.counts || row.lessonKey in evidence.conflictingSubjectKeys
                                        val color = if (uncertain) dl.Warning else dl.Positive
                                        val rect = Size((row.right-row.left)*w,(row.bottom-row.top)*h)
                                        if (rect.width > 0 && rect.height > 0) {
                                            drawRect(color.copy(alpha=.13f), Offset(x+row.left*w,y+row.top*h),rect)
                                            drawRect(color, Offset(x+row.left*w,y+row.top*h),rect,style=Stroke(width=2.dp.toPx()))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (report?.sourceRows?.isNotEmpty() == true) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = showEvidence, onCheckedChange = { showEvidence = it })
                            Text("Okunan ders etiketleri: yeşil · belirsiz etiketler: turuncu", color = Muted, fontSize = 11.sp)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Yakınlaştır", color = Muted, fontSize = 12.sp)
                        Slider(value = zoom, onValueChange = { zoom = it; if (it <= 1f) offset = Offset.Zero },
                            valueRange = 1f..5f, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
                        Text("${(zoom * 100).roundToInt()}%", color = Black, fontSize = 12.sp)
                    }
                }
            }
        }
    }
    Surface(
        color = Soft,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(17.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = if (isPdf) Icons.Rounded.Description else Icons.Rounded.PhotoLibrary,
                contentDescription = null,
                tint = Black,
                modifier = Modifier.size(32.dp)
            )
            Spacer(Modifier.height(11.dp))
            Text(
                text = "Sonuç belgeni seç veya çek",
                color = Black,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "ML Kit fotoğraf veya PDF karnesini cihazında analiz eder (TYT / AYT / YDT). Kontrol etmeden kayıt yapılmaz.",
                color = Muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp
            )
            if (documentUri != null) {
                Spacer(Modifier.height(12.dp))
                if (isPdf) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Paper,
                        border = BorderStroke(1.dp, Hairline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Description, null, tint = Black, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "PDF Sonuç Belgesi Seçildi",
                                color = Black,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                } else {
                    AsyncImage(
                        model = documentUri,
                        contentDescription = "Seçilen sonuç belgesi",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .clickable { showFullPhoto = true },
                        contentScale = ContentScale.Fit
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { showFullPhoto = true }) { Text("Büyüt ve incele") }
                        TextButton(onClick = { showCrop = true }) { Text(if(crop==null) "Belgeyi kırp" else "Kırpmayı düzenle") }
                    }
                }
            }
            Spacer(Modifier.height(13.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
            ) {
                Surface(
                    onClick = onPickGallery,
                    shape = RoundedCornerShape(14.dp),
                    color = Paper,
                    border = BorderStroke(1.dp, Hairline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.AddAPhoto, null, tint = Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (documentUri == null || isPdf) "Galeri" else "Fotoğraf Değiştir",
                            color = Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Surface(
                    onClick = onTakeCamera,
                    shape = RoundedCornerShape(14.dp),
                    color = Paper,
                    border = BorderStroke(1.dp, Hairline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.CameraAlt, null, tint = Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Kamera",
                            color = Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                Surface(
                    onClick = onPickPdf,
                    shape = RoundedCornerShape(14.dp),
                    color = Paper,
                    border = BorderStroke(1.dp, Hairline)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Description, null, tint = Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "PDF Seç",
                            color = Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                if (documentUri != null) {
                    Surface(
                        onClick = onRescan,
                        shape = RoundedCornerShape(14.dp),
                        color = Paper,
                        border = BorderStroke(1.dp, Hairline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Refresh, null, tint = Black, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Yeniden Tara",
                                color = Black,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportCropDialog(uri:Uri, current:ReportCrop?, onDismiss:()->Unit, onApply:(ReportCrop?)->Unit) {
    val dl = LocalLegacyTones.current
    val Black = dl.Ink
    val Muted = dl.Muted
    val Paper = dl.Surface

    var l by remember { mutableFloatStateOf(current?.left?:0f) }
    var t by remember { mutableFloatStateOf(current?.top?:0f) }
    var r by remember { mutableFloatStateOf(current?.right?:1f) }
    var b by remember { mutableFloatStateOf(current?.bottom?:1f) }
    var aspect by remember { mutableFloatStateOf(0f) }
    Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(modifier=Modifier.fillMaxWidth(.97f).fillMaxHeight(.95f),shape=RoundedCornerShape(24.dp),color=Paper) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Text("Belge okuma alanı",color=Black,fontWeight=FontWeight.Bold,fontSize=20.sp)
                Text("Kâğıdın tamamını ve tüm ders satırlarını çerçeve içinde tut.",color=Muted,fontSize=12.sp)
                Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.weight(1.2f).fillMaxHeight()) {
                        AsyncImage(model=uri,contentDescription="Kırpma önizlemesi",modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Fit,
                            onSuccess={ state ->
                                val w=state.result.drawable.intrinsicWidth
                                val h=state.result.drawable.intrinsicHeight
                                if(w>0&&h>0) aspect=w.toFloat()/h
                            })
                        if(aspect>0f) Canvas(Modifier.fillMaxSize()) {
                            val w=minOf(size.width,size.height*aspect); val h=w/aspect
                            val x=(size.width-w)/2; val y=(size.height-h)/2
                            val x1=x+l*w; val x2=x+r*w; val y1=y+t*h; val y2=y+b*h
                            val shade=Color.Black.copy(alpha=.55f)
                            drawRect(shade,Offset(x,y),Size(w,(y1-y).coerceAtLeast(0f)))
                            drawRect(shade,Offset(x,y2),Size(w,(y+h-y2).coerceAtLeast(0f)))
                            drawRect(shade,Offset(x,y1),Size((x1-x).coerceAtLeast(0f),y2-y1))
                            drawRect(shade,Offset(x2,y1),Size((x+w-x2).coerceAtLeast(0f),y2-y1))
                            drawRect(dl.Positive,Offset(x1,y1),Size(x2-x1,y2-y1),style=Stroke(2.dp.toPx()))
                        }
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        Text("Sol kenar",color=Black,fontSize=12.sp)
                        Slider(value=l,onValueChange={l=it.coerceAtMost(r-.2f).coerceAtLeast(0f)},valueRange=0f..0.8f)
                        Text("Sağ kenar",color=Black,fontSize=12.sp)
                        Slider(value=r,onValueChange={r=it.coerceAtLeast(l+.2f).coerceAtMost(1f)},valueRange=.2f..1f)
                        Text("Üst kenar",color=Black,fontSize=12.sp)
                        Slider(value=t,onValueChange={t=it.coerceAtMost(b-.2f).coerceAtLeast(0f)},valueRange=0f..0.8f)
                        Text("Alt kenar",color=Black,fontSize=12.sp)
                        Slider(value=b,onValueChange={b=it.coerceAtLeast(t+.2f).coerceAtMost(1f)},valueRange=.2f..1f)
                    }
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                    TextButton(onClick={l=0f;t=0f;r=1f;b=1f}){Text("Sıfırla")}
                    TextButton(onClick=onDismiss){Text("Vazgeç")}
                    Button(onClick={onApply(if(l==0f&&t==0f&&r==1f&&b==1f)null else ReportCrop(l,t,r,b))}){Text("Alanı tara")}
                }
            }
        }
    }
}
