package com.denemelab.preview

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Blue = Color(0xFF0067D5)
private val Red = Color(0xFFB92442)
private val Amber = Color(0xFF925900)
private val Green = Color(0xFF167447)

@Composable
fun InsightOverview(exams: List<ExamRecord>, category: String, onCategory: (String)->Unit,
    onAdd: ()->Unit, reduceMotion: Boolean, onExam: (ExamRecord)->Unit = {}, evidenceRefresh: Boolean = false) {
    val all=exams.toList()
    val scopes=remember(all,category){AnalysisEngine.scopes(all,category)}
    var chosen by remember(category){mutableStateOf<AnalysisScope?>(null)}
    var window by remember { mutableIntStateOf(5) }
    var showTopics by remember(category) { mutableStateOf(false) }
    var showRecurring by remember(category) { mutableStateOf(false) }
    var showLessons by remember(category) { mutableStateOf(false) }
    var showStrengths by remember(category) { mutableStateOf(false) }
    val selected=chosen?.takeIf { it in scopes } ?: scopes.firstOrNull { s->all.any(s::contains) } ?: scopes.firstOrNull()
    val context=LocalContext.current
    var enriched by remember(all,selected,window,evidenceRefresh) { mutableStateOf(all) }
    LaunchedEffect(all,selected,window,evidenceRefresh) {
        if(evidenceRefresh || selected==null) return@LaunchedEffect
        enriched=withContext(Dispatchers.IO) {
            all.filter { selected.contains(it) && ExamRules.validCounts(it.category,it.examType,it.subject,it.correct,it.wrong,it.blank) }
                .distinctBy { it.id }.sortedWith(compareBy<ExamRecord>{it.examDate}.thenBy{it.createdAt}.thenBy{it.id})
                .takeLast(window).map { QuestionEvidenceAnalytics.enrich(context,it) }
        }
    }
    val report=remember(enriched,selected,window){selected?.let { NetLossIntelligence.analyze(enriched,it,window) }}
    val recurring=report?.recurring.orEmpty()
    val losses=report?.topics.orEmpty().filter { it.loss>0 }
    val strongest=report?.strengths.orEmpty()
    val openEvidence: (Long)->Unit={ id->all.firstOrNull { it.id==id }?.let(onExam) }
    Column(Modifier.fillMaxSize().background(DlColors.Canvas).verticalScroll(rememberScrollState())
        .padding(start=18.dp,end=18.dp,top=14.dp,bottom=125.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Text("Analiz",fontSize=32.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Genel","Branş").forEach { v->FilterChip(category==v,{onCategory(v);chosen=null},label={Text(v)}) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            scopes.forEach { s->FilterChip(selected==s,{chosen=s},label={Text(if(s.category=="Branş") s.examType+" · "+s.detail else s.label)}) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            listOf(3,5,10,30).forEach { n->FilterChip(window==n,{window=n},label={Text("Son "+n)}) }
        }
        if(report==null || report.examCount==0) {
            DlCard { Text("Henüz deneme yok",fontWeight=FontWeight.Bold);TextButton(onClick=onAdd){Text("Deneme ekle")} }
        } else {
            DlCard {
                Text("NET KAYBI · SON "+report.examCount+" DENEME",color=Red,fontSize=11.sp,fontWeight=FontWeight.Bold)
                Text(LocalData.net(report.totalLoss/report.examCount)+" net",fontSize=38.sp,fontWeight=FontWeight.Bold,color=Red)
                Text("Deneme başına ortalama kayıp · "+LocalData.net(report.totalLoss)+" toplam",fontSize=12.sp,color=DlColors.Muted)
                Spacer(Modifier.height(5.dp))
                Text("Tüm sorular doğru olsaydı oluşacak net farkı: yanlış × 1,25 + boş. Beklenen net artışı değildir.",fontSize=11.sp,color=DlColors.Muted)
            }
            Text("Tekrar eden hatalar",fontSize=20.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
            if(recurring.isEmpty()) DlCard { Text("Birden fazla denemede doğrulanmış ortak konu hatası henüz yok.",fontSize=13.sp,color=DlColors.Muted) }
            else {
                recurring.take(if(showRecurring)recurring.size else 2).forEach { topic-> TopicEvidenceCard(topic,openEvidence,Red) }
                if(recurring.size>2) TextButton(onClick={showRecurring=!showRecurring}){Text(if(showRecurring)"Daha az" else "Tüm "+recurring.size+" tekrar eden konuyu göster",color=Blue)}
            }
            Text("En fazla net kaybettiren dersler",fontSize=20.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
            report.lessons.take(if(showLessons)report.lessons.size else 4).forEach { lesson ->
                key(lesson.key,selected,window) { LessonLossCard(lesson,report.examCount,openEvidence,reduceMotion) }
            }
            if(report.lessons.size>4) TextButton(onClick={showLessons=!showLessons}){Text(if(showLessons)"İlk 4 dersi göster" else "Tüm "+report.lessons.size+" dersi göster",color=Blue)}
            if(report.unknownLessonLoss>0) Text("Ders dökümü eksik kayıtlarda "+LocalData.net(report.unknownLessonLoss)+" net kayıp var; derslere dağıtılmadı.",fontSize=12.sp,color=Amber)
            Text("En çok net kaybettiren konular",fontSize=20.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
            if(losses.isEmpty()) DlCard { Text("Konu etiketleri eksik. Karne veya soru röntgeniyle doğrula.",fontSize=13.sp,color=DlColors.Muted) }
            else {
                val visible=if(showTopics)losses else losses.take(3)
                visible.forEach { topic->TopicEvidenceCard(topic,openEvidence,Red) }
                if(losses.size>3) TextButton(onClick={showTopics=!showTopics}) { Text(if(showTopics)"İlk 3 konuyu göster" else "Tüm "+losses.size+" konuyu göster",color=Blue) }
            }
            Text("Kanıtlanmış güçlü konular",fontSize=20.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
            if(strongest.isEmpty()) DlCard { Text("En az iki deneme ve beş açıkça doğrulanmış, hatasız soru gerekir.",fontSize=13.sp,color=DlColors.Muted) }
            else {
                strongest.take(if(showStrengths)strongest.size else 3).forEach { topic->TopicEvidenceCard(topic,openEvidence,Green) }
                if(strongest.size>3) TextButton(onClick={showStrengths=!showStrengths}){Text(if(showStrengths)"Daha az" else "Tüm güçlü konuları göster",color=Blue)}
            }
        }
    }
}

@Composable
private fun LessonLossCard(lesson:LessonNetLoss,examCount:Int,onExam:(Long)->Unit,reduceMotion:Boolean) {
    var expanded by remember { mutableStateOf(false) }
    DlCard {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(lesson.title,fontSize=19.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
                Text(lesson.exams.toString()+"/"+examCount+" denemede ders sonucu",fontSize=11.sp,color=DlColors.Muted)
            }
            Column(horizontalAlignment=Alignment.End) {
                Text(LocalData.net(lesson.loss)+" net",fontSize=24.sp,fontWeight=FontWeight.Bold,color=if(lesson.loss>0)Red else Green)
                Text("Toplam kayıp",fontSize=11.sp,color=DlColors.Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        val wrongLoss=lesson.wrong*1.25
        val fraction=if(lesson.loss>0)(wrongLoss/lesson.loss).toFloat() else 0f
        val bar by animateFloatAsState(fraction,if(reduceMotion)snap() else spring(dampingRatio=1f),label="lossSplit")
        Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(7.dp)).background(if(lesson.loss>0)Color(0xFFD99424) else Green.copy(alpha=.2f))) {
            Box(Modifier.fillMaxWidth(bar.coerceIn(0f,1f)).fillMaxHeight().background(Red))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text(lesson.wrong.toString()+" yanlış · "+LocalData.net(wrongLoss)+" net",fontSize=12.sp,color=Red)
            Text(lesson.blank.toString()+" boş · "+lesson.blank+" net",fontSize=12.sp,color=Amber)
        }
        Text("Deneme başına "+LocalData.net(lesson.loss/lesson.exams)+" net kayıp",fontSize=12.sp,color=DlColors.Muted)
        val mostWrong=lesson.topics.filter { it.wrong>0 }.maxByOrNull { it.wrong }
        val mostBlank=lesson.topics.filter { it.blank>0 }.maxByOrNull { it.blank }
        if(mostWrong!=null) Text("En çok yanlış: "+mostWrong.topic+" · "+mostWrong.wrong+" soru",fontSize=12.sp,color=Red,fontWeight=FontWeight.Medium)
        if(mostBlank!=null) Text("En çok boş: "+mostBlank.topic+" · "+mostBlank.blank+" soru",fontSize=12.sp,color=Amber,fontWeight=FontWeight.Medium)
        val top=lesson.topics.filter { it.loss>0 }
        if(top.isNotEmpty()) {
            Spacer(Modifier.height(9.dp))
            HorizontalDivider(color=DlColors.Border)
            Spacer(Modifier.height(7.dp))
            top.take(if(expanded)top.size else 2).forEach { topic ->
                Row(Modifier.fillMaxWidth().padding(vertical=5.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(topic.topic,fontWeight=FontWeight.SemiBold,fontSize=14.sp,color=DlColors.Ink)
                        Text(topic.affectedExams.toString()+" denemede · "+topic.wrong+" Y / "+topic.blank+" B",fontSize=11.sp,color=DlColors.Muted)
                    }
                    Text(LocalData.net(topic.loss)+" net",fontSize=14.sp,color=Red,fontWeight=FontWeight.Bold)
                }
                if(expanded) TopicExamRows(topic,onExam)
            }
            TextButton(onClick={expanded=!expanded}){Text(if(expanded)"Kanıtları gizle" else "Konu ve deneme kanıtlarını aç",color=Blue)}
        }
        if(lesson.unknownLoss>0) Text(LocalData.net(lesson.unknownLoss)+" net kaybın konusu henüz bilinmiyor.",fontSize=11.sp,color=Amber)
    }
}

@Composable
private fun TopicEvidenceCard(topic:NetLossTopic,onExam:(Long)->Unit,color:Color) {
    var expanded by remember(topic.key,topic.topic) { mutableStateOf(false) }
    DlCard {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(topic.lesson,color=DlColors.Muted,fontSize=11.sp)
                Text(topic.topic,color=DlColors.Ink,fontWeight=FontWeight.Bold,fontSize=19.sp)
            }
            Text(if(topic.strong)topic.observedCorrect.toString()+" doğru" else LocalData.net(topic.loss)+" net",
                color=color,fontWeight=FontWeight.Bold,fontSize=21.sp)
        }
        Text(if(topic.strong) topic.observedExams.toString()+" denemede "+topic.observedQuestions+" doğrulanmış soru, kayıp yok"
            else topic.affectedExams.toString()+" denemede · "+topic.wrong+" yanlış · "+topic.blank+" boş",
            color=DlColors.Muted,fontSize=12.sp)
        if(!topic.strong) Text("Yanlış görülen deneme: "+topic.wrongExams+" · Boş görülen: "+topic.blankExams, fontSize=11.sp,color=DlColors.Muted)
        if(topic.wrongStreak>=2) Text("Son "+topic.wrongStreak+" denemedir bu konudan yanlışın var.",fontWeight=FontWeight.SemiBold,color=Red,fontSize=13.sp)
        if(topic.blankStreak>=2) Text("Son "+topic.blankStreak+" denemedir bu konuyu boş bırakıyorsun.",fontWeight=FontWeight.SemiBold,color=Amber,fontSize=13.sp)
        TopicExamRows(topic,onExam,if(expanded)Int.MAX_VALUE else 3)
        if(topic.evidence.size>3) TextButton(onClick={expanded=!expanded}){Text(if(expanded)"Daha az" else "Tüm denemeleri göster",color=Blue)}
    }
}

@Composable
private fun TopicExamRows(topic:NetLossTopic,onExam:(Long)->Unit,limit:Int=Int.MAX_VALUE) {
    topic.evidence.asReversed().take(limit).forEach { e->
        Surface(onClick={onExam(e.examId)},color=DlColors.Subtle,shape=RoundedCornerShape(12.dp),
            modifier=Modifier.fillMaxWidth().padding(top=6.dp)) {
            Column(Modifier.padding(10.dp)) {
                Text(e.examName,fontSize=12.sp,fontWeight=FontWeight.SemiBold,color=DlColors.Ink)
                Text(listOf(e.publisher,LocalData.date(e.date)).filter { it.isNotBlank() }.joinToString(" · "),fontSize=10.sp,color=DlColors.Muted)
                Text((e.correct?.let { it.toString()+" D · " } ?: "")+e.wrong+" Y · "+e.blank+" B · "+
                    LocalData.net(e.wrong*1.25+e.blank)+" net kayıp",fontSize=11.sp,color=if(e.wrong+e.blank>0)Red else Green)
            }
        }
    }
}

@Composable
fun StatisticsOverview(exams: List<ExamRecord>, reduceMotion:Boolean, onDetails:()->Unit) {
    val all=exams.toList()
    var category by remember { mutableStateOf("Genel") }
    val scopes=remember(all,category){AnalysisEngine.scopes(all,category)}
    var chosen by remember(category){mutableStateOf<AnalysisScope?>(null)}
    var limit by remember { mutableIntStateOf(10) }
    val selected=chosen?.takeIf { it in scopes }?:scopes.firstOrNull { s->all.any(s::contains) }?:scopes.firstOrNull()
    val history=remember(all,selected){all.filter { selected?.contains(it)==true &&
        ExamRules.validCounts(it.category,it.examType,it.subject,it.correct,it.wrong,it.blank) }
        .sortedWith(compareBy<ExamRecord>{it.examDate}.thenBy{it.createdAt}.thenBy{it.id})}
    val recent=history.takeLast(limit)
    val normalized=category=="Branş"
    fun value(e:ExamRecord)=if(normalized) 100.0*e.net/(e.correct+e.wrong+e.blank).coerceAtLeast(1) else e.net
    val unit=if(normalized) "% net oranı" else "net"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start=18.dp,end=18.dp,top=14.dp,bottom=125.dp),
        verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("İstatistiklerim",fontSize=31.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf("Genel","Branş").forEach { v->FilterChip(category==v,{category=v},label={Text(v)}) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            scopes.forEach{s->FilterChip(selected==s,{chosen=s},label={Text(if(normalized)s.examType+" · "+s.detail else s.label)})}
        }
        if(recent.isEmpty()) Text("Bu kapsamda kayıtlı deneme yok.",color=DlColors.Muted)
        else {
            val last=recent.last()
            DlCard {
                Text("SON DENEME",color=Blue,fontSize=12.sp,fontWeight=FontWeight.Bold)
                Text(LocalData.net(value(last))+" "+unit,fontSize=36.sp,color=Blue,fontWeight=FontWeight.Bold)
                Text(last.name,color=DlColors.Muted,fontSize=12.sp)
                if(recent.size>=2) {
                    val delta=value(last)-value(recent[recent.lastIndex-1])
                    Text((if(delta>0)"+" else "")+LocalData.net(delta)+" "+(if(normalized)"puan" else "net"),
                        color=if(delta>=0)Green else Red,fontWeight=FontWeight.SemiBold)
                }
                Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    listOf(5,10,30).forEach { n->FilterChip(limit==n,{limit=n},label={Text("Son "+n)}) }
                }
                DlInteractiveTrendChart(points=recent.map { e->DlTrendPoint(value=value(e),label=LocalData.date(e.examDate),subtitle=e.name) },
                    reduceMotion=reduceMotion,valueUnit=unit)
            }
            DlCard {
                Text("Ortalama",fontSize=12.sp,color=DlColors.Muted)
                Text(LocalData.net(recent.map { value(it) }.average())+" "+unit,fontSize=27.sp,fontWeight=FontWeight.Bold)
                Text(recent.size.toString()+" / "+history.size+" deneme",color=DlColors.Muted,fontSize=12.sp)
            }
            if(last.parts.isNotEmpty()) DlCard {
                Text("Son deneme · dersler",fontSize=17.sp,fontWeight=FontWeight.Bold)
                last.parts.forEach { part->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                        Text(part.title,modifier=Modifier.weight(1f),fontSize=13.sp)
                        Text(LocalData.net(part.net)+" net",color=Blue,fontWeight=FontWeight.SemiBold)
                    }
                    val target=(part.net/part.questions.coerceAtLeast(1)).toFloat().coerceIn(0f,1f)
                    val progress by animateFloatAsState(target,if(reduceMotion)snap() else spring(dampingRatio=1f),label="subjectProgress")
                    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFFE4ECF8))) {
                        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Blue))
                    }
                    Spacer(Modifier.height(7.dp))
                }
            }
        }
        TextButton(onClick=onDetails){Text("Hedef ve ayrıntılı istatistikler →",color=Blue)}
    }
}
