package com.denemelab.preview

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Ink = DlColors.Ink
private val Grey = DlColors.Muted
private val Light = DlColors.Canvas
private val Line = DlColors.Border
private val Pale = DlColors.Subtle

private data class NavTab(val title: String, val icon: ImageVector)
private val TABS = listOf(
    NavTab("Anasayfa", Icons.Rounded.Home),
    NavTab("Denemeler", Icons.Rounded.Description),
    NavTab("Analiz", Icons.Rounded.Analytics),
    NavTab("İstatistiklerim", Icons.Rounded.Timeline),
    NavTab("Soru bankası", Icons.Rounded.Bookmarks)
)

class PremiumActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val palette=ProPalette.of(ProPreferences.load(this))
        window.statusBarColor = if(palette.dark)AndroidColor.BLACK else AndroidColor.rgb(248,248,248)
        window.navigationBarColor = window.statusBarColor
        androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
            isAppearanceLightStatusBars=!palette.dark
            isAppearanceLightNavigationBars=!palette.dark
        }
        setContent { DenemeLabApp() }
    }
}

@Composable
private fun DenemeLabApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf<Result<List<ExamRecord>>?>(null) }
    var recoveryStatus by remember { mutableStateOf("") }
    var recoveryWorking by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }
    LaunchedEffect(attempt) {
        loaded = null
        loaded = withContext(Dispatchers.IO) {
            runCatching {
                val raw = ExamArchiveStore.current(context)
                check(ExamArchiveIntegrity.isComplete(raw)) { "Deneme arşivi eksik okunuyor." }
                ExamJsonCodec.decode(raw)
            }
        }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            recoveryWorking = true
            scope.launch {
                val result = withContext(Dispatchers.IO) { BackupManager.exportArchiveRecoveryToUri(context, uri) }
                recoveryStatus = result.fold({ "Kurtarma dosyası kaydedildi." }, { it.message ?: "Kurtarma dosyası kaydedilemedi." })
                recoveryWorking = false
            }
        }
    }
    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        pendingRestore = uri
    }
    val initial = loaded
    if (initial == null || initial.isFailure) {
        val startup=remember { ProPalette.of(ProPreferences.load(context)) }
        val reduce=remember { LocalData.reduceMotion(context) }
        var revealed by remember { mutableStateOf(reduce) }
        LaunchedEffect(Unit){revealed=true}
        val scale by animateFloatAsState(if(revealed)1f else .94f,if(reduce)snap() else spring(dampingRatio=1f,stiffness=120f),label="startupScale")
        MaterialTheme(colorScheme = startup.scheme()) {
            Column(Modifier.fillMaxSize().background(startup.background).statusBarsPadding().navigationBarsPadding().padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(Modifier.size(80.dp).graphicsLayer{scaleX=scale;scaleY=scale},shape=RoundedCornerShape(22.dp),color=Color.White) {
                    Image(painterResource(R.drawable.ic_denemelab),contentDescription="DenemeLab",modifier=Modifier.padding(12.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text("DenemeLab X", color = startup.ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                if (initial == null) {
                    CircularProgressIndicator(color = startup.ink)
                    Spacer(Modifier.height(12.dp))
                    Text("Deneme arşivi doğrulanıyor", color = startup.muted, fontSize = 13.sp)
                } else {
                    Text("Arşiv güvenlik modu", color = startup.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("Arşiv eksiksiz okunamadığı için boş veya hatalı bir deneme listesi açılmadı. Mevcut dosyalar otomatik silinmedi.",
                        color = startup.muted, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(18.dp))
                    TextButton(enabled = !recoveryWorking, onClick = { export.launch("denemelab_arsiv_kurtarma.json") }) {
                        Text("Ham kurtarma kopyasını kaydet")
                    }
                    TextButton(enabled = !recoveryWorking, onClick = { importPicker.launch(arrayOf("application/json", "text/plain")) }) {
                        Text("Doğrulanmış JSON yedeğinden kurtar")
                    }
                    TextButton(enabled = !recoveryWorking, onClick = { attempt++ }) { Text("Tekrar kontrol et") }
                    if (recoveryStatus.isNotBlank()) Text(recoveryStatus, color = startup.muted, fontSize = 12.sp)
                }
            }
            pendingRestore?.let { uri ->
                AlertDialog(onDismissRequest = { pendingRestore = null },
                    title = { Text("Deneme arşivini kurtar") },
                    text = { Text("Seçilen doğrulanmış yedek deneme arşivinin yerine geçer. Mevcut ham arşiv önceki sürüm olarak korunur. Bulut otomatik eşitlemesi kapatılır.") },
                    confirmButton = {
                        TextButton(onClick = {
                            pendingRestore = null
                            recoveryWorking = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { BackupManager.recoverExamsFromUri(context, uri) }
                                recoveryWorking = false
                                result.onSuccess { attempt++ }.onFailure { recoveryStatus = it.message ?: "Kurtarma başarısız." }
                            }
                        }) { Text("Arşivi kurtar") }
                    },
                    dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Vazgeç") } })
            }
        }
        return
    }
    DenemeLabLoadedApp(initial.getOrThrow())
}

@Composable
private fun DenemeLabLoadedApp(initialExams: List<ExamRecord>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val publishers = remember {
        mutableStateListOf<PublisherBrand>().apply { addAll(PublisherCatalog.list(context)) }
    }
    var savingExam by remember { mutableStateOf(false) }
    val exams = remember {
        mutableStateListOf<ExamRecord>().apply { addAll(initialExams) }
    }
    val questions = remember {
        mutableStateListOf<QuestionRecord>().apply { addAll(LocalData.loadQuestions(context)) }
    }
    var target by remember { mutableStateOf(LocalData.loadTarget(context)) }
    var studentProfile by remember { mutableStateOf(LocalData.loadProfile(context)) }
    var reduceMotion by remember { mutableStateOf(LocalData.reduceMotion(context)) }
    var proAppearance by remember { mutableStateOf(ProPreferences.load(context)) }
    var selectedProgram by remember { mutableStateOf<AtlasProgram?>(null) }
    var showProfileDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAtlasDialog by remember { mutableStateOf(false) }
    var openSelectedDetail by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val screenState=rememberSaveableStateHolder()
    var showStatisticsDetails by remember { mutableStateOf(false) }
    var showAddExam by rememberSaveable { mutableStateOf(false) }
    var editingExamId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editingExam = exams.firstOrNull { it.id == editingExamId }
    var pendingPdfUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingChronometer by remember { mutableStateOf<ChronometerResult?>(null) }
    var showChronometerDialog by remember { mutableStateOf(false) }
    var showAddQuestion by remember { mutableStateOf(false) }
    var editingQuestion by remember { mutableStateOf<QuestionRecord?>(null) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var openedExam by remember { mutableStateOf<ExamRecord?>(null) }
    var generalMode by remember { mutableStateOf("Genel") }
    var analysisMode by remember { mutableStateOf("Genel") }
    var progressScope by remember { mutableStateOf("TYT") }

    var cloudAutoEnabled by remember { mutableStateOf(CloudArchiveSync.autoEnabled(context)) }
    val syncExamSnapshot = exams.toList()
    LaunchedEffect(syncExamSnapshot, cloudAutoEnabled, savingExam, showAddExam, showSettingsDialog, openedExam?.id) {
        if (!cloudAutoEnabled || savingExam || showAddExam || showSettingsDialog || openedExam != null) return@LaunchedEffect
        kotlinx.coroutines.delay(1500)
        try {
            val result = CloudArchiveSync.sync(context)
            if (result.changedLocally) {
                val updated = LocalData.loadExams(context)
                exams.clear()
                exams.addAll(updated)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Toast.makeText(context, e.localizedMessage ?: "Bulut eşitleme tamamlanamadı; yerel arşiv korundu.", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(target.programCode) {
        if (target.programCode > 0) {
            selectedProgram = try {
                YokAtlasCatalog.programByCode(target.programCode)
            } catch (_: Exception) {
                null
            }
        } else {
            selectedProgram = null
        }
    }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            editingExamId = null
            pendingChronometer = null
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            pendingPdfUri = uri
            showAddExam = true
        }
    }

    val chrome = ProPalette.of(proAppearance)
    val palette = chrome.scheme()
    androidx.compose.runtime.SideEffect {
        (context as? android.app.Activity)?.window?.let { w ->
            w.statusBarColor = if(chrome.dark) AndroidColor.BLACK else AndroidColor.rgb(248,248,248)
            w.navigationBarColor = w.statusBarColor
            val controller = androidx.core.view.WindowCompat.getInsetsController(w,w.decorView)
            controller.isAppearanceLightStatusBars = !chrome.dark
            controller.isAppearanceLightNavigationBars = !chrome.dark
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalLegacyTones provides LegacyTones(chrome)) {
    MaterialTheme(colorScheme = palette) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(chrome.background)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val wide = maxWidth >= 840.dp
            Row(Modifier.fillMaxSize()) {
            if(wide) ProNavigationRail(tab, { tab = it }, chrome,reduceMotion)
            Column(Modifier.weight(1f).fillMaxHeight()) {
                ProfileTopBar(
                    title = TABS[tab].title,
                    profile = studentProfile,
                    chrome = chrome,
                    appearance = proAppearance,
                    onAppearance = { proAppearance = it; ProPreferences.save(context,it) },
                    showAddExam = tab == 1,
                    showAddQuestion = tab == 4,
                    onAddExam = {
                        editingExamId = null
                        pendingPdfUri = null
                        pendingChronometer = null
                        showAddExam = true
                    },
                    onAddQuestion = {
                        editingQuestion = null
                        showAddQuestion = true
                    },
                    onProfile = { showProfileDialog = true },
                    onSettings = { showSettingsDialog = true }
                )
                AnimatedContent(
                    targetState = tab,
                    modifier=Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec={
                        if(reduceMotion) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        else (fadeIn(tween(220))+slideInVertically(tween(220)){it/30}) togetherWith
                            (fadeOut(tween(110))+slideOutVertically(tween(110)){-it/50})
                    },
                    label = "DenemeLabSection"
                ) { selected ->
                    screenState.SaveableStateProvider(selected) {
                    when (selected) {
                        0 -> ProHomeScreen(
                            exams = exams,
                            appearance = proAppearance,
                            onExam = { openedExam = it },
                            reduceMotion = reduceMotion,
                            onAdd = {
                                editingExamId = null
                                pendingPdfUri = null
                                pendingChronometer = null
                                showAddExam = true
                            },
                            onChronometer = { showChronometerDialog = true },
                            onNavigate = { tab = it }
                        )
                        1 -> ProArchiveScreen(
                            exams = exams,
                            appearance = proAppearance,
                            category = generalMode,
                            onCategory = { generalMode = it },
                            onAdd = {
                                editingExamId = null
                                pendingPdfUri = null
                                pendingChronometer = null
                                showAddExam = true
                            },
                            onPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                            onChronometer = { showChronometerDialog = true },
                            onExam = { openedExam = it }
                        )
                        2 -> ProAnalysisScreen(
                            exams = exams,
                            category = analysisMode,
                            onCategory = { analysisMode = it },
                            appearance = proAppearance,
                            onAppearance = { proAppearance = it; ProPreferences.save(context,it) },
                            onAdd = {
                                editingExamId = null
                                pendingPdfUri = null
                                pendingChronometer = null
                                showAddExam = true
                            },
                            reduceMotion = reduceMotion,
                            onExam = { openedExam = it },
                            evidenceRefresh = openedExam != null
                        )
                        3 -> if (!showStatisticsDetails) {
                            ProStatisticsScreen(exams,proAppearance,reduceMotion,onDetails={ showStatisticsDetails = true },onExam={openedExam=it})
                        } else Column(Modifier.fillMaxSize()) {
                            androidx.compose.material3.TextButton(onClick = { showStatisticsDetails = false }) { Text("← İstatistik özetine dön") }
                            Box(Modifier.weight(1f)) { ProgressScreen(
                            exams = exams,
                            selectedScope = progressScope,
                            onScopeChange = { progressScope = it },
                            target = target,
                            onUpdateTarget = { updatedTarget ->
                                target = updatedTarget
                                LocalData.saveTarget(context, updatedTarget)
                            },
                            onGoal = {
                                openSelectedDetail = false
                                showAtlasDialog = true
                            },
                            onManualGoal = { showGoalDialog = true },
                            onInspect = {
                                openSelectedDetail = true
                                showAtlasDialog = true
                            },
                            onShareProgress = {
                                val fullName = listOf(studentProfile.firstName, studentProfile.surname)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" ")
                                ShareCardRenderer.shareProgressCard(
                                    context = context,
                                    exams = exams.toList(),
                                    target = target,
                                    estimate = null,
                                    studentName = fullName
                                ).onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message ?: "Gelişim kartı paylaşılamadı.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            },
                            program = selectedProgram,
                            reduceMotion = reduceMotion
                        )
                            }
                        }
                        else -> QuestionBankScreen(
                            questions = questions,
                            onAdd = {
                                editingQuestion = null
                                showAddQuestion = true
                            },
                            onEdit = { question ->
                                editingQuestion = question
                                showAddQuestion = true
                            },
                            onDelete = { question ->
                                val idx = questions.indexOfFirst { it.id == question.id }
                                if (idx >= 0) {
                                    val removed = questions.removeAt(idx)
                                    if (removed.questionImageFile.isNotBlank()) {
                                        AppImageStorage.deleteFile(context, removed.questionImageFile)
                                    }
                                    if (removed.solutionImageFile.isNotBlank()) {
                                        AppImageStorage.deleteFile(context, removed.solutionImageFile)
                                    }
                                    LocalData.saveQuestions(context, questions)
                                }
                            },
                            onAttempt = { question, correct ->
                                val index = questions.indexOfFirst { it.id == question.id }
                                if (index >= 0) {
                                    questions[index] = SpacedRepetition.recordAttempt(
                                        question = question,
                                        correct = correct
                                    )
                                    LocalData.saveQuestions(context, questions)
                                }
                            }
                        )
                    }
                    }
                }
            }
            }
            if(!wide) FloatingDock(
                selected = tab,
                chrome = chrome,
                onSelect = { tab = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 13.dp),
                reduceMotion = reduceMotion
            )
        }

    if (showChronometerDialog) {
        ExamChronometerDialog(
            onDismiss = { showChronometerDialog = false },
            onFinishToEntry = { result ->
                showChronometerDialog = false
                editingExamId = null
                pendingPdfUri = null
                pendingChronometer = result
                showAddExam = true
            }
        )
    }

    if (showAddExam) {
        ExamEntryV3(
            publishers = publishers,
            isSaving = savingExam,
            editingExam = editingExam,
            initialPdfUri = pendingPdfUri,
            initialChronometer = pendingChronometer,
            onDismiss = {
                if (!savingExam) {
                    showAddExam = false
                    editingExamId = null
                    pendingPdfUri = null
                    pendingChronometer = null
                }
            },
            onSave = { submission ->
                if (!savingExam) {
                    savingExam = true
                    val previousExams = exams.toList()
                    val finalRecord = submission.exam.copy(
                        id = submission.editingExamId ?: submission.exam.id,
                        createdAt = editingExam?.createdAt ?: submission.exam.createdAt,
                        durationSeconds = submission.durationSeconds,
                        lessonDurationsSec = submission.lessonDurationsSec
                    )
                    val updatedList = if (submission.editingExamId != null) {
                        val existingIdx = previousExams.indexOfFirst { it.id == submission.editingExamId }
                        if (existingIdx >= 0) {
                            previousExams.toMutableList().apply { set(existingIdx, finalRecord) }
                        } else {
                            listOf(finalRecord) + previousExams
                        }
                    } else {
                        listOf(finalRecord) + previousExams
                    }

                    scope.launch {
                        val outcome = withContext(Dispatchers.IO) {
                            runCatching {
                                PublisherCatalog.upsert(
                                    context,
                                    finalRecord.publisher,
                                    submission.newPublisherLogo
                                )
                                LocalData.saveExams(context, updatedList, expected = previousExams)
                            }
                        }
                        savingExam = false
                        if (outcome.getOrNull() == true) {
                            publishers.clear()
                            publishers.addAll(PublisherCatalog.list(context))
                            exams.clear()
                            exams.addAll(updatedList)
                            showAddExam = false
                            editingExamId = null
                            pendingPdfUri = null
                            pendingChronometer = null
                            tab = 1
                            generalMode = finalRecord.category
                        } else {
                            Toast.makeText(
                                context,
                                outcome.exceptionOrNull()?.message ?: "Deneme kaydedilemedi.",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }
        )
    }

    if (showAddQuestion) {
        QuestionEntryDialog(
            initial = editingQuestion,
            onDismiss = {
                showAddQuestion = false
                editingQuestion = null
            },
            onSave = { question ->
                val existingIndex = questions.indexOfFirst { it.id == question.id }
                if (existingIndex >= 0) {
                    questions[existingIndex] = question
                } else {
                    questions.add(0, question)
                }
                LocalData.saveQuestions(context, questions)
                showAddQuestion = false
                editingQuestion = null
                tab = 1
            }
        )
    }

    if (showProfileDialog) {
        StudentProfileDialog(
            initial = studentProfile,
            onDismiss = { showProfileDialog = false },
            onSave = {
                studentProfile = it
                LocalData.saveProfile(context, it)
                showProfileDialog = false
            },
            onPickTarget = {
                showProfileDialog = false
                openSelectedDetail = false
                showAtlasDialog = true
            }
        )
    }

    if (showSettingsDialog) {
        DenemeLabSettingsDialog(
            reduceMotion = reduceMotion,
            onMotionChanged = {
                reduceMotion = it
                LocalData.saveReduceMotion(context, it)
            },
            onDismiss = { showSettingsDialog = false },
            onCloudChanged = {
                cloudAutoEnabled = CloudArchiveSync.autoEnabled(context)
                val latest = LocalData.loadExams(context)
                if (exams.toList().sortedBy { it.id } != latest.sortedBy { it.id }) {
                    exams.clear()
                    exams.addAll(latest)
                }
            },
            onBackupRestored = {
                CloudArchiveSync.setAutoEnabled(context, false)
                cloudAutoEnabled = false
                exams.clear()
                exams.addAll(LocalData.loadExams(context))
                questions.clear()
                questions.addAll(LocalData.loadQuestions(context))
                target = LocalData.loadTarget(context)
                studentProfile = LocalData.loadProfile(context)
                publishers.clear()
                publishers.addAll(PublisherCatalog.list(context))
            }
        )
    }

    if (showAtlasDialog) {
        AtlasSearchDialog(
            onDismiss = {
                showAtlasDialog = false
                openSelectedDetail = false
            },
            initialProgram = if (openSelectedDetail) selectedProgram else null,
            onChoose = { program ->
                selectedProgram = program
                target = target.copy(
                    university = program.university,
                    department = program.program,
                    programCode = program.code,
                    universityType = program.universityType,
                    language = program.language,
                    scholarship = program.scholarship,
                    scoreType = program.scoreType
                )
                LocalData.saveTarget(context, target)
                showAtlasDialog = false
                openSelectedDetail = false
                tab = 3
            }
        )
    }

    if (showGoalDialog) {
        TargetEntryDialog(
            initial = target,
            onDismiss = { showGoalDialog = false },
            onSave = {
                target = it
                LocalData.saveTarget(context, it)
                showGoalDialog = false
            }
        )
    }

    if (openedExam != null) {
        val currentOpened = openedExam!!
        ExamDetailsV2(
            exam = currentOpened,
            onDismiss = { openedExam = null },
            onEdit = { exam ->
                openedExam = null
                editingExamId = exam.id
                pendingPdfUri = null
                pendingChronometer = null
                showAddExam = true
            },
            onDelete = { exam ->
                val before = exams.toList()
                val remaining = before.filterNot { it.id == exam.id }
                if (LocalData.saveExams(context, remaining, expected = before)) {
                    exams.clear()
                    exams.addAll(remaining)
                    openedExam = null
                } else {
                    Toast.makeText(context, "Deneme silinemedi.", Toast.LENGTH_LONG).show()
                }
            },
            onShare = { exam ->
                val fullName = listOf(studentProfile.firstName, studentProfile.surname)
                    .filter { it.isNotBlank() }
                    .joinToString(" ")
                ShareCardRenderer.shareExamCard(
                    context = context,
                    exam = exam,
                    studentName = fullName
                ).onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: "Sonuç kartı paylaşılamadı.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }
    }
    }
}

@Composable
private fun ProNavigationRail(selected:Int,onSelect:(Int)->Unit,chrome:ProPalette,reduceMotion:Boolean) {
    Surface(Modifier.width(92.dp).fillMaxHeight(),color=chrome.panel,border=BorderStroke(1.dp,chrome.line)) {
        Column(Modifier.padding(horizontal=8.dp,vertical=18.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Text("DL / X",fontSize=13.sp,fontWeight=FontWeight.Bold,color=chrome.ink)
            Spacer(Modifier.height(14.dp))
            TABS.forEachIndexed { i,entry ->
                val active=i==selected
                val bg by animateColorAsState(if(active)chrome.ink else chrome.panel,if(reduceMotion)snap() else tween(180),label="railBackground")
                val fg by animateColorAsState(if(active)chrome.background else chrome.muted,if(reduceMotion)snap() else tween(180),label="railForeground")
                Surface(onClick={onSelect(i)},shape=RoundedCornerShape(17.dp),color=bg,modifier=Modifier.fillMaxWidth().testTag("nav_"+i).semantics{contentDescription=entry.title;this.selected=active}) {
                    Column(Modifier.padding(vertical=13.dp,horizontal=3.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)) {
                        Icon(entry.icon,entry.title,tint=fg,modifier=Modifier.size(23.dp))
                        Text(entry.title,color=fg,fontSize=10.sp,textAlign=TextAlign.Center,maxLines=2)
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingDock(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = false,
    chrome: ProPalette = ProPalette.of(ProAppearance.LIGHT)
) {
    Surface(
        modifier = modifier
            .fillMaxWidth(0.96f)
            .shadow(16.dp, RoundedCornerShape(33.dp)),
        shape = RoundedCornerShape(33.dp),
        color = chrome.panel,
        border = BorderStroke(1.dp, chrome.line)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            TABS.forEachIndexed { index, entry ->
                val active = selected == index
                val dimension by animateDpAsState(
                    targetValue = if (active) 55.dp else 48.dp,
                    animationSpec = tween(if (reduceMotion) 0 else 200),
                    label = "DockIconSize"
                )
                Surface(
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .size(dimension)
                        .testTag("nav_"+index)
                        .semantics { contentDescription = entry.title; this.selected=active },
                    shape = CircleShape,
                    color = if (active) chrome.ink else chrome.panel
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = entry.icon,
                            contentDescription = entry.title,
                            tint = if (active) chrome.background else chrome.muted,
                            modifier = Modifier.size(if (active) 26.dp else 23.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScrollScreen(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 21.dp, end = 21.dp, top = 13.dp, bottom = 102.dp),
        content = content
    )
}

@Composable
private fun Headline(title: String, subtitle: String) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Grey = dl.Muted

    Text(title, fontSize = 28.sp, lineHeight = 33.sp, fontWeight = FontWeight.Bold, color = Ink)
    Spacer(Modifier.height(6.dp))
    Text(subtitle, fontSize = 13.sp, color = Grey)
    Spacer(Modifier.height(23.dp))
}

@Composable
private fun SectionTitle(text: String) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink

    Text(text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Ink)
    Spacer(Modifier.height(13.dp))
}

@Composable
private fun PremiumCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val dl = LocalLegacyTones.current
    val Line = dl.Border

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = dl.Surface,
        border = BorderStroke(1.dp, Line)
    ) {
        Column(Modifier.padding(18.dp), content = content)
    }
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) {
    val dl = LocalLegacyTones.current
    val Grey = dl.Muted

    Text(text, modifier, color = Grey, fontSize = 12.sp, lineHeight = 18.sp)
}

@Composable
private fun Pill(
    title: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Grey = dl.Muted
    val Line = dl.Border
    val Pale = dl.Subtle

    Surface(
        onClick = onClick,
        modifier = modifier,
        color = if (active) Ink else Pale,
        shape = CircleShape,
        border = if (active) null else BorderStroke(1.dp, Line)
    ) {
        Text(
            text = title,
            modifier = Modifier.padding(horizontal = 17.dp, vertical = 11.dp),
            color = if (active) dl.OnInk else Grey,
            fontSize = 13.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CategoryPicker(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Pill("Genel denemeler", selected == "Genel", { onSelect("Genel") })
        Pill("Branş denemeleri", selected == "Branş", { onSelect("Branş") })
    }
    Spacer(Modifier.height(22.dp))
}

@Composable
private fun PrimaryAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        color = Ink,
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            Modifier.padding(vertical = 16.dp, horizontal = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = null,
                tint = dl.OnInk,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text(text, color = dl.OnInk, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

@Composable
private fun BlankState(
    title: String,
    explanation: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink

    PremiumCard(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(9.dp))
        Muted(explanation)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(22.dp))
            PrimaryAction(actionText, onAction)
        }
        Spacer(Modifier.height(15.dp))
    }
}

@Composable
private fun HomeScreen(
    exams: List<ExamRecord>,
    reduceMotion: Boolean,
    onAdd: () -> Unit,
    onChronometer: () -> Unit,
    onNavigate: (Int) -> Unit
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Grey = dl.Muted

    val examListSnapshot = exams.toList()
    val generals = remember(examListSnapshot) {
        examListSnapshot.filter { it.category == "Genel" }.sortedByDescending { it.examDate }
    }
    val branches = remember(examListSnapshot) {
        examListSnapshot.filter { it.category == "Branş" }.sortedByDescending { it.examDate }
    }
    // A4 Fix: If generalExams is empty but student has Branch exams, show latest Branch exam summary
    // and trend (with "Branş Denemeleri Özeti" badge) instead of contradicting "Kayıtlı deneme: 3"
    val isBranchFallback = generals.isEmpty() && branches.isNotEmpty()
    val activePool = if (isBranchFallback) branches else generals
    val last = activePool.firstOrNull()

    ScrollScreen {
        Headline("Genel Bakış", "Denemelerin, ölçümlerin ve performans geçmişin.")
        if (last == null) {
            BlankState(
                title = "İlk denemenle başla",
                explanation = "İstatistikleri gerçek sonuçlarına göre oluşturacağız. Henüz kayıtlı denemen yok.",
                actionText = "Deneme ekle",
                onAction = onAdd
            )
        } else {
            PremiumCard(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Muted(
                        if (isBranchFallback) {
                            "SON ${last.examType} · ${last.subject.uppercase(Locale("tr", "TR"))} BRANŞ DENEMEN"
                        } else {
                            "SON ${last.examType} DENEMEN"
                        }
                    )
                    if (isBranchFallback) {
                        DlBadge(
                            text = "Branş Denemeleri Özeti",
                            containerColor = dl.Subtle,
                            contentColor = dl.Ink
                        )
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    text = LocalData.net(last.net),
                    fontSize = 43.sp,
                    color = Ink,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "net · ${last.name}" +
                        if (last.publisher.isNotBlank()) " (${last.publisher})" else "",
                    color = Grey,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(13.dp))
                val prev = activePool.drop(1).firstOrNull { ExamRules.comparable(it, last) }
                if (prev != null) {
                    val diff = last.net - prev.net
                    Text(
                        text = (if (diff > 0) "+" else "") + LocalData.net(diff) + " net · önceki denemeye göre",
                        color = Ink,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionTitle(if (isBranchFallback) "Branş net eğilimi (${last.subject})" else "Net eğilimi")
            PremiumCard(Modifier.fillMaxWidth()) {
                val comparableSorted = remember(activePool, last) {
                    activePool.filter { ExamRules.comparable(it, last) }
                        .sortedWith(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt })
                }
                TrendChart(
                    exams = comparableSorted,
                    height = 175,
                    reduceMotion = reduceMotion
                )
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DlPrimaryButton(
                    text = "Yeni deneme ekle",
                    onClick = onAdd,
                    icon = Icons.Rounded.Add,
                    modifier = Modifier.weight(1f)
                )
                DlSecondaryButton(
                    text = "Kronometre",
                    onClick = onChronometer,
                    icon = Icons.Rounded.Timer
                )
            }
        }
        Spacer(Modifier.height(27.dp))
        SectionTitle("Deneme arşivi")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PremiumCard(Modifier.weight(1f).clickable { onNavigate(1) }) {
                Text(generals.size.toString(), fontSize = 29.sp,
                    fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(6.dp))
                Muted("Genel deneme")
            }
            PremiumCard(Modifier.weight(1f).clickable { onNavigate(1) }) {
                Text(branches.size.toString(), fontSize = 29.sp,
                    fontWeight = FontWeight.Bold, color = Ink)
                Spacer(Modifier.height(6.dp))
                Muted("Branş denemesi")
            }
        }
        Spacer(Modifier.height(16.dp))
        PremiumCard(Modifier.fillMaxWidth().clickable { onNavigate(2) }) {
            Text("Performans laboratuvarı", fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(6.dp))
            Muted("Net, konu, hata dağılımı, süre ve istikrar verilerini incele.")
            Spacer(Modifier.height(12.dp))
            Text("Analizleri aç  →", color = Ink, fontSize = 12.sp,
                fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun ExamsScreen(
    exams: List<ExamRecord>,
    mode: String,
    onMode: (String) -> Unit,
    onAdd: () -> Unit,
    onPdf: () -> Unit,
    onChronometer: () -> Unit,
    onDetail: (ExamRecord) -> Unit
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Grey = dl.Muted
    val Line = dl.Border
    val Pale = dl.Subtle

    ScrollScreen {
        Headline("Denemeler", "Bütün sonuçların, tek bir düzenli arşivde.")
        CategoryPicker(mode, onMode)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onAdd,
                modifier = Modifier.weight(1.1f),
                color = Ink,
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        tint = dl.OnInk,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Deneme Ekle",
                        color = dl.OnInk,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }
            Surface(
                onClick = onPdf,
                modifier = Modifier.weight(1f),
                color = Pale,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Line)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        tint = Ink,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "PDF Karne",
                        color = Ink,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }
            Surface(
                onClick = onChronometer,
                modifier = Modifier.weight(1.1f),
                color = Pale,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Line)
            ) {
                Row(
                    modifier = Modifier.padding(vertical = 14.dp, horizontal = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = Ink,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "Kronometre",
                        color = Ink,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        fontSize = 12.sp,
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(11.dp))
        Muted("PDF karne veya fotoğraf yükleyerek TYT, AYT ve YDT sonuçlarını cihaz üzerinde otomatik okuyabilirsin.")
        Spacer(Modifier.height(26.dp))
        val filtered = exams.filter { it.category == mode }.sortedByDescending { it.examDate }
        SectionTitle(if (mode == "Genel") "Genel denemelerim" else "Branş denemelerim")
        if (filtered.isEmpty()) {
            BlankState(
                title = "Burada henüz kayıt yok",
                explanation = "İlk " + mode.lowercase(Locale("tr", "TR")) +
                    " denemeni ekleyerek arşivini başlatabilirsin.",
                actionText = "Deneme ekle",
                onAction = onAdd
            )
        } else {
            filtered.forEach { exam ->
                Surface(
                    onClick = { onDetail(exam) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = dl.Surface,
                    border = BorderStroke(1.dp, Line)
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (exam.publisher.isNotBlank()) {
                            PublisherLogo(exam.publisher, size = 47.dp)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            if (exam.publisher.isNotBlank()) {
                                Text(
                                    text = exam.publisher,
                                    color = Grey,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(5.dp))
                            }
                            Text(
                                text = exam.name,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = Ink,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(7.dp))
                            val typeDetail = buildList {
                                add(exam.examType)
                                if (exam.track.isNotBlank() && exam.examType == "AYT") add(exam.track)
                                if (exam.subject.isNotBlank()) add(exam.subject)
                                add(LocalData.date(exam.examDate))
                                if (exam.durationSeconds > 0) {
                                    add(ExamChronometerLogic.formatShortDuration(exam.durationSeconds))
                                }
                            }.joinToString(" · ")
                            Muted(typeDetail)
                            Spacer(Modifier.height(7.dp))
                            Muted("${exam.correct} D  ·  ${exam.wrong} Y  ·  ${exam.blank} B")
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = LocalData.net(exam.net),
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = Ink
                            )
                            Muted("net")
                            Spacer(Modifier.height(7.dp))
                            DifficultyMiniBadge(exam.difficulty)
                        }
                    }
                }
                Spacer(Modifier.height(11.dp))
            }
        }
    }
}

@Composable
private fun TrendChart(
    exams: List<ExamRecord>,
    height: Int,
    reduceMotion: Boolean = false
) {
    // A3 Fix: Use val recent = exams.takeLast(12) for BOTH chart points and left/right date labels
    val recent = remember(exams) { exams.takeLast(12) }
    val points = remember(recent) {
        recent.map { exam ->
            val sub = buildList {
                if (exam.publisher.isNotBlank()) add(exam.publisher)
                if (exam.name.isNotBlank()) add(exam.name)
                if (exam.durationSeconds > 0) add(ExamChronometerLogic.formatShortDuration(exam.durationSeconds))
            }.joinToString(" · ")
            DlTrendPoint(
                value = exam.net,
                label = LocalData.date(exam.examDate),
                subtitle = sub,
                badge = exam.difficulty.takeIf { it.isNotBlank() && it != "Belirtilmedi" }.orEmpty()
            )
        }
    }
    DlInteractiveTrendChart(
        points = points,
        height = height.dp,
        reduceMotion = reduceMotion
    )
}

@Composable
private fun ProgressScreen(
    exams: List<ExamRecord>,
    selectedScope: String,
    onScopeChange: (String) -> Unit,
    target: TargetRecord,
    onUpdateTarget: (TargetRecord) -> Unit,
    onGoal: () -> Unit,
    onManualGoal: () -> Unit,
    onInspect: () -> Unit,
    onShareProgress: () -> Unit,
    program: AtlasProgram?,
    reduceMotion: Boolean = false
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Grey = dl.Muted
    val Line = dl.Border
    val Pale = dl.Subtle

    val context = LocalContext.current
    val examListSnapshot = exams.toList()

    // A5 Fix: Scope selector pills ("TYT", "AYT · SAY", "AYT · EA", "AYT · SÖZ", "YDT", "Branş")
    val scopeOptions = remember {
        listOf("TYT", "AYT · SAY", "AYT · EA", "AYT · SÖZ", "YDT", "Branş")
    }

    fun matchesProgressScope(exam: ExamRecord, scopeKey: String): Boolean = when (scopeKey) {
        "TYT" -> exam.category == "Genel" && exam.examType == "TYT"
        "AYT · SAY" -> exam.category == "Genel" && exam.examType == "AYT" && (exam.track == "SAY" || exam.track.isBlank())
        "AYT · EA" -> exam.category == "Genel" && exam.examType == "AYT" && exam.track == "EA"
        "AYT · SÖZ" -> exam.category == "Genel" && exam.examType == "AYT" && exam.track == "SÖZ"
        "YDT" -> exam.category == "Genel" && exam.examType == "YDT"
        "Branş" -> exam.category == "Branş"
        else -> exam.category == "Genel" && exam.examType == "TYT"
    }

    // Smart auto-select first non-empty scope if current selectedScope has no exams
    val effectiveScope = remember(examListSnapshot, selectedScope) {
        if (examListSnapshot.any { matchesProgressScope(it, selectedScope) }) {
            selectedScope
        } else {
            scopeOptions.firstOrNull { opt -> examListSnapshot.any { matchesProgressScope(it, opt) } }
                ?: selectedScope
        }
    }

    val branchSubjects = remember(examListSnapshot) {
        examListSnapshot.filter { it.category == "Branş" && it.subject.isNotBlank() }
            .map { it.subject }
            .distinct()
    }
    var selectedBranchSubject by remember(branchSubjects) {
        mutableStateOf(branchSubjects.firstOrNull().orEmpty())
    }

    val comparable = remember(examListSnapshot, effectiveScope, selectedBranchSubject) {
        val base = examListSnapshot
            .filter { matchesProgressScope(it, effectiveScope) }
            .sortedWith(compareBy<ExamRecord> { it.examDate }.thenBy { it.createdAt })
        if (effectiveScope == "Branş" && selectedBranchSubject.isNotBlank()) {
            base.filter { it.subject.equals(selectedBranchSubject, ignoreCase = true) }
        } else {
            base
        }
    }

    ScrollScreen {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "İlerlemem",
                    fontSize = 28.sp,
                    lineHeight = 33.sp,
                    fontWeight = FontWeight.Bold,
                    color = Ink
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Ay ay gelişimin, YKS sıralama simülatörün ve hedefin.",
                    fontSize = 13.sp,
                    color = Grey
                )
            }
            Spacer(Modifier.width(8.dp))
            DlSecondaryButton(
                text = "Gelişim Kartını Paylaş",
                onClick = onShareProgress,
                icon = Icons.Rounded.Share
            )
        }

        Spacer(Modifier.height(18.dp))

        // Scope selector pills (A5)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            scopeOptions.forEach { option ->
                val count = remember(examListSnapshot, option) {
                    examListSnapshot.count { matchesProgressScope(it, option) }
                }
                val label = if (count > 0) "$option ($count)" else option
                DlPill(
                    label = label,
                    selected = effectiveScope == option,
                    onClick = { onScopeChange(option) }
                )
            }
        }

        if (effectiveScope == "Branş" && branchSubjects.size > 1) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                branchSubjects.forEach { subj ->
                    DlPill(
                        label = subj,
                        selected = selectedBranchSubject.equals(subj, ignoreCase = true),
                        onClick = { selectedBranchSubject = subj }
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("Aylık gelişim · $effectiveScope")
        if (comparable.isEmpty()) {
            BlankState(
                title = "Bu kapsamda henüz deneme yok",
                explanation = "$effectiveScope türünde deneme eklediğinde aylık ortalamaların ve gelişim eğrin burada oluşacak."
            )
        } else {
            val scopeCaption = if (effectiveScope == "Branş" && selectedBranchSubject.isNotBlank()) {
                "Branş · $selectedBranchSubject (${comparable.size} deneme)"
            } else {
                "$effectiveScope (${comparable.size} deneme)"
            }
            Muted("Karşılaştırılan sınav kapsamı: $scopeCaption")
            Spacer(Modifier.height(11.dp))
            val groups = remember(comparable) {
                comparable.groupBy { LocalData.monthKey(it.examDate) }
            }
            PremiumCard(Modifier.fillMaxWidth()) {
                val entries = groups.entries.toList()
                entries.forEachIndexed { idx, (_, items) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = LocalData.month(items.first().examDate),
                                color = Ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${items.size} deneme",
                                color = Grey,
                                fontSize = 11.sp
                            )
                        }
                        Text(
                            text = LocalData.net(items.map { it.net }.average()) + " net",
                            color = Ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (idx != entries.lastIndex) HorizontalDivider(color = Line)
                }
            }
            Spacer(Modifier.height(15.dp))
            PremiumCard(Modifier.fillMaxWidth()) {
                Muted("Deneme bazında net eğilimin")
                Spacer(Modifier.height(12.dp))
                TrendChart(
                    exams = comparable,
                    height = 175,
                    reduceMotion = reduceMotion
                )
            }
        }

        Spacer(Modifier.height(26.dp))

        // YKS Score & Rank Estimator UI (F20 / A5)
        YksScoreSection(
            exams = exams,
            target = target,
            onUpdateTarget = onUpdateTarget,
            onShareProgress = onShareProgress,
            program = program,
            onPickTargetProgram = onGoal
        )

        Spacer(Modifier.height(25.dp))
        SectionTitle("Hedef üniversitem")
        PremiumCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (program != null) {
                    UniversityLogo(program.universityId, program.university, 46.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (target.university.isNotBlank()) target.university else "Hedef üniversiteni belirle",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Ink
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (target.department.isNotBlank()) target.department else "Bölümünü ve hedef sıralamanı kaydet.",
                        fontSize = 13.sp,
                        color = Grey
                    )
                }
            }
            if (target.targetRank.isNotBlank()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Kişisel hedef sıralaman · " + target.targetRank,
                    fontSize = 13.sp,
                    color = Ink,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(Modifier.height(18.dp))
            if (target.programCode > 0L) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    listOf(target.scoreType, target.universityType, target.language, target.scholarship)
                        .filter { it.isNotBlank() && it != "null" }
                        .forEach { name ->
                            Surface(color = Pale, shape = CircleShape) {
                                Text(
                                    text = name,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    color = Ink,
                                    fontSize = 11.sp
                                )
                            }
                        }
                }
            }
            Spacer(Modifier.height(11.dp))
            PrimaryAction(
                text = if (target.programCode > 0) "Hedef bölümümü değiştir" else "Üniversite ve bölüm seç",
                onClick = onGoal
            )
            Spacer(Modifier.height(7.dp))
            TextButton(onClick = onManualGoal) {
                Text("Kişisel hedef sıralamam ve diploma notum", color = Grey, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        PremiumCard(Modifier.fillMaxWidth()) {
            Text("Resmî yerleştirme verisi", fontWeight = FontWeight.SemiBold, color = Ink, fontSize = 15.sp)
            Spacer(Modifier.height(10.dp))
            if (target.programCode == 0L) {
                Muted("Hedef programını seçtiğinde yıl etiketli başarı sıralaması, kontenjan ve son yerleşen verileri burada görünecek.")
            } else if (program == null) {
                Muted("Seçili programın resmî verilerine şu anda ulaşılamıyor. Bilgileri uydurmuyoruz; bağlantını kontrol edip tekrar deneyebilirsin.")
                Spacer(Modifier.height(8.dp))
                Muted("Program kodu: " + target.programCode)
            } else {
                val latest = program.current
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Muted("Taban sıralama · " + (latest?.year ?: "—"))
                        Text(
                            text = latest?.lastRank?.let { "%,d".format(Locale("tr", "TR"), it) } ?: "Veri yok",
                            color = Ink,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Muted("Kontenjan · " + (latest?.year ?: "—"))
                        Text(
                            text = latest?.quota?.toString() ?: "Veri yok",
                            color = Ink,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Surface(onClick = onInspect, shape = RoundedCornerShape(15.dp), color = Pale) {
                    Text(
                        text = "Yıllık sıralama, OBP ve net ayrıntılarını gör",
                        color = Ink,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(13.dp),
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.height(15.dp))
            Surface(
                onClick = {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://yokatlas.yok.gov.tr/"))
                    )
                },
                shape = RoundedCornerShape(14.dp),
                color = Pale
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(13.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Resmî YÖK Atlas'ı aç", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Ink)
                    Spacer(Modifier.width(7.dp))
                    Icon(Icons.Rounded.OpenInNew, null, tint = Ink, modifier = Modifier.size(17.dp))
                }
            }
        }
    }
}

@Composable
private fun TargetEntryDialog(
    initial: TargetRecord,
    onDismiss: () -> Unit,
    onSave: (TargetRecord) -> Unit
) {
    val dl = LocalLegacyTones.current
    val Ink = dl.Ink
    val Grey = dl.Muted

    var university by remember { mutableStateOf(initial.university) }
    var department by remember { mutableStateOf(initial.department) }
    var rank by remember { mutableStateOf(initial.targetRank) }
    var grade by remember { mutableStateOf(initial.schoolGrade) }
    var brokenObp by remember { mutableStateOf(initial.brokenObp) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hedefim", fontWeight = FontWeight.Bold, color = Ink) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                OutlinedTextField(
                    value = university,
                    onValueChange = { university = it },
                    label = { Text("Hedef üniversite") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = department,
                    onValueChange = { department = it },
                    label = { Text("Hedef bölüm") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rank,
                    onValueChange = { rank = it.filter { c -> c.isDigit() } },
                    label = { Text("Kişisel hedef sıralama") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = grade,
                    onValueChange = { grade = it },
                    label = { Text("Diploma notu (50–100) veya OBP (250–500)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Kırık OBP (Geçen yıl yerleştim)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Ink
                        )
                        Text(
                            text = "OBP katsayısı 0.12 yerine 0.06 olarak hesaplanır.",
                            fontSize = 11.sp,
                            color = Grey
                        )
                    }
                    Switch(
                        checked = brokenObp,
                        onCheckedChange = { brokenObp = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            university = university.trim(),
                            department = department.trim(),
                            targetRank = rank.trim(),
                            schoolGrade = grade.trim(),
                            brokenObp = brokenObp
                        )
                    )
                }
            ) {
                Text("Kaydet", color = Ink, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç", color = Grey)
            }
        },
        containerColor = dl.Surface
    )
}
