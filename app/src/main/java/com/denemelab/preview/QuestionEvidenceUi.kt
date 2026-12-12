package com.denemelab.preview

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun QuestionEvidencePanel(exam: ExamRecord) {
    val dl = LocalLegacyTones.current

    val sections = remember(exam) { QuestionEvidenceMatching.sections(exam) }
    var expanded by remember(exam.id) { mutableStateOf(false) }
    var sharedPdf by remember(exam.id) { mutableStateOf<Uri?>(null) }
    var sharedReport by remember(exam.id) { mutableStateOf<String?>(null) }
    DlCard(modifier = Modifier.fillMaxWidth()) {
        Text("Soru röntgeni", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = dl.Ink)
        Text("Kitapçık ve karne · Gerçek soru düzeyinde analiz", fontSize = 12.sp, color = dl.Muted)
        if (sections.isEmpty()) {
            Text("Önce denemenin ders bazlı doğru, yanlış ve boş bilgilerini tamamla.", fontSize = 12.sp, color = dl.Muted)
        } else {
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Kapat" else "Kitapçık ve karneyi eşleştir") }
            if (expanded) {
                var selected by remember(exam.id) { mutableIntStateOf(0) }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sections.forEachIndexed { i, section ->
                        FilterChip(selected == i, { selected = i }, label = { Text(section.title) })
                    }
                }
                key(sections[selected].key) {
                    QuestionEvidenceSection(exam,sections[selected], sharedPdf, { sharedPdf = it },
                        sharedReport, { sharedReport = it })
                }
            }
        }
    }
}

@Composable
private fun QuestionEvidenceSection(exam: ExamRecord, section: EvidenceSection,
    pdf: Uri?, onPdf: (Uri) -> Unit, sharedReport: String?, onReport: (String) -> Unit) {
    val dl = LocalLegacyTones.current

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var firstPage by remember { mutableStateOf("1") }
    var lastPage by remember { mutableStateOf("1") }
    var firstNumber by remember { mutableStateOf("1") }
    var columns by remember { mutableIntStateOf(2) }
    var booklet by remember { mutableStateOf("") }
    var reportBooklet by remember { mutableStateOf("") }
    var answerKey by remember { mutableStateOf("") }
    var student by remember { mutableStateOf("") }
    val keyCandidates = remember(sharedReport,section) { QuestionEvidenceMatching.candidates(sharedReport.orEmpty(),section.count,false) }
    val studentCandidates = remember(sharedReport,section) { QuestionEvidenceMatching.candidates(sharedReport.orEmpty(),section.count,true) }
    var crops by remember { mutableStateOf(emptyList<QuestionCrop>()) }
    var saved by remember { mutableStateOf<QuestionEvidence?>(null) }
    var index by remember { mutableIntStateOf(0) }
    var confirmed by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Tümü") }
    LaunchedEffect(exam,section) {
        try {
            saved = withContext(Dispatchers.IO) { QuestionEvidenceStore.load(context,exam,section) }
        } catch (e: Exception) { status = e.message ?: "Kayıt okunamadı." }
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { onPdf(uri); crops = emptyList(); confirmed = false; index = 0 }
    }
    val reportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            working = true; confirmed = false
            scope.launch {
                try {
                    val report = ExamReportScanner.recognize(context,uri)
                    onReport(report.rawText)
                    status = "Karne okundu ve diğer dersler için de hazır. Doğru cevap satırlarını seç veya elle düzelt."
                } catch(e: Exception) { status = e.message ?: "Karne okunamadı." }
                finally { working = false }
            }
        }
    }
    Text(section.title + " · " + section.count + " soru", fontWeight = FontWeight.SemiBold)
    Text("Karnede " + section.correct + " D · " + section.wrong + " Y · " +
        (section.count-section.correct-section.wrong) + " B", fontSize = 12.sp, color = dl.Muted)
    saved?.let { evidence ->
        HorizontalDivider()
        Text("Kayıtlı soru analizi · Kitapçık " + evidence.booklet, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Tümü","Yanlış","Boş","Doğru").forEach { label ->
                FilterChip(filter == label,{ filter = label; index = 0 },label = { Text(label) })
            }
        }
        val topics = evidence.rows.groupBy { it.crop.topic.ifBlank { "Etiketlenmemiş" } }
        topics.entries.sortedByDescending { entry -> entry.value.count { it.answer.outcome != "Doğru" } }.forEach { (topic,rows) ->
            val wrong = rows.count { it.answer.outcome=="Yanlış" }
            val blank = rows.count { it.answer.outcome=="Boş" }
            Text(topic + " · " + rows.size + " soru · " + wrong + " Y / " + blank + " B",
                fontSize=11.sp,color=dl.Muted)
        }
        val visible = evidence.rows.filter { filter == "Tümü" || it.answer.outcome == filter }
        if (visible.isNotEmpty()) {
            val row = visible[index.coerceIn(0,visible.lastIndex)]
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { index = (index-1).coerceAtLeast(0) }) { Text("Önceki") }
                Text((index.coerceIn(0,visible.lastIndex)+1).toString() + "/" + visible.size)
                TextButton(onClick = { index = (index+1).coerceAtMost(visible.lastIndex) }) { Text("Sonraki") }
            }
            Text("Soru " + row.answer.number + " · " + row.answer.outcome + " · Anahtar " + row.answer.key + " / Sen " + row.answer.marked)
            AsyncImage(model = File(row.crop.image), contentDescription = "Soru " + row.crop.number,
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp),contentScale = ContentScale.Fit)
            Text(listOf(row.crop.topic.ifBlank { "Konu belirtilmedi" },row.crop.subtopic).filter { it.isNotBlank() }.joinToString(" · "),
                color = dl.Muted, fontSize = 12.sp)
        } else Text("Bu filtreye uygun soru yok.")
    }
    HorizontalDivider()
    Text("Yeni eşleştirme", fontWeight = FontWeight.Bold)
    Text("PDF'de dersin sayfalarını, soru başlangıç numarasını ve sütun sayısını seç. Karne ile aynı kitapçığı kullandığını kontrol et.",
        color = dl.Muted, fontSize = 12.sp)
    OutlinedButton(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }, enabled = !working,
        modifier = Modifier.fillMaxWidth()) { Text(if (pdf == null) "Deneme kitapçığı PDF seç" else "Kitapçık seçildi · değiştir") }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(firstPage,{ firstPage = it; crops = emptyList(); confirmed = false },label={ Text("İlk sayfa") },singleLine=true,modifier=Modifier.weight(1f),enabled=!working)
        OutlinedTextField(lastPage,{ lastPage = it; crops = emptyList(); confirmed = false },label={ Text("Son sayfa") },singleLine=true,modifier=Modifier.weight(1f),enabled=!working)
    }
    OutlinedTextField(firstNumber,{ firstNumber = it; crops = emptyList(); confirmed = false }, label={ Text("Kitapçıkta ilk soru numarası") },singleLine=true,enabled=!working,modifier=Modifier.fillMaxWidth())
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1,2).forEach { n -> FilterChip(columns == n,{ columns = n; crops = emptyList(); confirmed = false },label={Text("$n sütun")},enabled=!working) }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(booklet,{booklet=it;confirmed=false},label={Text("PDF kitapçık")},singleLine=true,modifier=Modifier.weight(1f),enabled=!working)
        OutlinedTextField(reportBooklet,{reportBooklet=it;confirmed=false},label={Text("Karne kitapçık")},singleLine=true,modifier=Modifier.weight(1f),enabled=!working)
    }
    Button(onClick = {
        val uri = pdf ?: return@Button
        working=true; confirmed=false
        scope.launch {
            try {
                crops = BookletCropScanner.scan(context,uri,firstPage.toInt(),lastPage.toInt(),firstNumber.toInt(),section.count,columns)
                index=0;status=crops.size.toString()+" soru bulundu. Tüm kırpmaları görsel olarak kontrol et."
            } catch(e: Exception) { status=e.message ?: "Kırpma başarısız." }
            finally { working=false }
        }
    },enabled=pdf!=null && !working,modifier=Modifier.fillMaxWidth()) { Text("Soruları otomatik kırp") }
    OutlinedButton(onClick={ reportPicker.launch(arrayOf("application/pdf","image/*")) },enabled=!working,
        modifier=Modifier.fillMaxWidth()) { Text(if(sharedReport == null) "Karne PDF / fotoğraf oku" else "Karne okundu · değiştir") }
    keyCandidates.forEach { value ->
        TextButton(onClick={answerKey=value;confirmed=false}) { Text("Anahtar adayı: $value",fontSize=11.sp) }
    }
    studentCandidates.forEach { value ->
        TextButton(onClick={student=value;confirmed=false}) { Text("Cevap adayı: $value",fontSize=11.sp) }
    }
    OutlinedTextField(answerKey,{answerKey=it;confirmed=false},label={Text("Doğru cevaplar (A–E)")},enabled=!working,modifier=Modifier.fillMaxWidth())
    OutlinedTextField(student,{student=it;confirmed=false},label={Text("İşaretlediklerin (boş = -)")},enabled=!working,modifier=Modifier.fillMaxWidth())
    val matching = remember(firstNumber,answerKey,student,section) {
        runCatching { QuestionEvidenceMatching.match(section,firstNumber.toInt(),answerKey,student) }
    }
    Text(if(matching.isSuccess) "Cevap sayısı ve karne toplamı uyumlu." else matching.exceptionOrNull()?.message.orEmpty(),
        fontSize=12.sp,color=if(matching.isSuccess) dl.Positive else dl.Muted)
    if(crops.isNotEmpty()) {
        val position=index.coerceIn(0,crops.lastIndex)
        val crop=crops[position]
        Text("Kırpma önizlemesi " + (position+1) + "/" + crops.size + " · Soru " + crop.number)
        AsyncImage(model=File(crop.image),contentDescription="Kırpılmış soru "+crop.number,
            modifier=Modifier.fillMaxWidth().heightIn(max=520.dp),contentScale=ContentScale.Fit)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick={index=(position-1).coerceAtLeast(0)}){Text("Önceki")}
            TextButton(onClick={index=(position+1).coerceAtMost(crops.lastIndex)}){Text("Sonraki")}
        }
        val suggestions = remember(crop.text,section) { QuestionEvidenceMatching.topicCandidates(section,crop.text) }
        if (suggestions.isNotEmpty()) {
            Text("OCR konu adayları · doğrulamak için seç", fontSize=11.sp,color=dl.Muted)
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                suggestions.forEach { topic ->
                    FilterChip(crop.topic==topic,{
                        crops=crops.toMutableList().apply { set(position,crop.copy(topic=topic)) }
                        confirmed=false
                    },label={Text(topic)})
                }
            }
        }
        OutlinedTextField(crop.topic,{v->crops=crops.toMutableList().apply { set(position,crop.copy(topic=v)) };confirmed=false},
            label={Text("Konu (doğrulanmış)")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(crop.subtopic,{v->crops=crops.toMutableList().apply { set(position,crop.copy(subtopic=v)) };confirmed=false},
            label={Text("Alt konu (doğrulanmış)")},modifier=Modifier.fillMaxWidth())
        Row { Checkbox(confirmed,{confirmed=it}); Text("Tüm soru görüntülerini ve iki kaynağın aynı kitapçığa ait olduğunu kontrol ettim.",fontSize=12.sp) }
    }
    Button(onClick={
        working=true
        scope.launch {
            try {
                val rows=matching.getOrThrow()
                withContext(Dispatchers.IO) { QuestionEvidenceStore.save(context,exam,section,booklet.trim(),crops,rows) }
                saved=withContext(Dispatchers.IO){QuestionEvidenceStore.load(context,exam,section)}
                status="Soru eşleşmesi yerel arşive kaydedildi.";crops=emptyList();index=0;confirmed=false
            } catch(e:Exception){status=e.message ?: "Kayıt başarısız."}
            finally{working=false}
        }
    },enabled=!working && confirmed && matching.isSuccess && crops.size==section.count &&
        booklet.isNotBlank() && booklet.trim().equals(reportBooklet.trim(),ignoreCase=true),
        modifier=Modifier.fillMaxWidth()){Text("Doğrulanan soruları kaydet")}
    if(working) LinearProgressIndicator(Modifier.fillMaxWidth())
    if(status.isNotBlank()) Text(status,fontSize=12.sp,color=dl.Ink)
}
