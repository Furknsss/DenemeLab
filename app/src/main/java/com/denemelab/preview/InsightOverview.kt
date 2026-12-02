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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Blue = Color(0xFF0067D5)
private val Red = Color(0xFFB92442)
private val Amber = Color(0xFF925900)
private val Green = Color(0xFF167447)

@Composable
fun InsightOverview(exams: List<ExamRecord>, category: String, onCategory: (String)->Unit,
    onAdd: ()->Unit, reduceMotion: Boolean) {
    var details by remember { mutableStateOf(false) }
    if(details) {
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick={details=false},modifier=Modifier.padding(start=12.dp)){Text("← Özet analize dön")}
            Box(Modifier.weight(1f)) { AnalysisDashboard(exams,category,onCategory,onAdd,reduceMotion) }
        }
        return
    }
    val all=exams.toList()
    val scopes=remember(all,category){AnalysisEngine.scopes(all,category)}
    var chosen by remember(category){mutableStateOf<AnalysisScope?>(null)}
    val selected=chosen?.takeIf { it in scopes } ?: scopes.firstOrNull { s->all.any(s::contains) } ?: scopes.firstOrNull()
    val recent=remember(all,selected){all.filter { selected?.contains(it)==true &&
        ExamRules.validCounts(it.category,it.examType,it.subject,it.correct,it.wrong,it.blank) }
        .sortedWith(compareBy<ExamRecord>{it.examDate}.thenBy{it.createdAt}.thenBy{it.id}).takeLast(5)}
    val analysis=remember(recent,selected){selected?.let { TopicAnalyticsV3.analyze(recent,it) }}
    val wrong=analysis?.risks.orEmpty().filter { it.wrong>0 }.sortedByDescending { it.wrong }
    val blank=analysis?.risks.orEmpty().filter { it.blank>0 }.sortedByDescending { it.blank }
    val strong=analysis?.strengths.orEmpty()
    val taggedWrong=wrong.sumOf { it.wrong }
    val taggedBlank=blank.sumOf { it.blank }
    Column(Modifier.fillMaxSize().background(DlColors.Canvas).verticalScroll(rememberScrollState())
        .padding(start=18.dp,end=18.dp,top=14.dp,bottom=125.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        Text("Analiz",fontSize=32.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            listOf("Genel","Branş").forEach { v->FilterChip(category==v,{onCategory(v);chosen=null},label={Text(v)}) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            scopes.forEach { s->FilterChip(selected==s,{chosen=s},label={Text(if(s.category=="Branş") s.examType+" · "+s.detail else s.label)}) }
        }
        if(recent.isEmpty()) {
            DlCard { Text("Henüz deneme yok",fontWeight=FontWeight.Bold);TextButton(onClick=onAdd){Text("Deneme ekle")} }
        } else {
            Text("Son "+recent.size+" deneme · doğrulanmış konu verileri",color=DlColors.Muted,fontSize=12.sp)
            InsightCard("EN ÇOK YANLIŞ",Red,Color(0xFFFFF1F3),
                wrong.take(3).map { Triple(it.topic,it.lessonName,it.wrong.toString()+" yanlış") },
                "Henüz doğrulanmış yanlış konu etiketi yok.")
            InsightCard("EN ÇOK BOŞ",Amber,Color(0xFFFFF6E6),
                blank.take(3).map { Triple(it.topic,it.lessonName,it.blank.toString()+" boş") },
                "Henüz doğrulanmış boş konu etiketi yok.")
            InsightCard("GÜÇLÜ KONULAR",Green,Color(0xFFEAF8F0),
                strong.take(3).map { Triple(it.topic,it.lessonName,it.correct.toString()+"/"+(it.correct+it.wrong+it.blank)+" doğru") },
                "Güçlü konu için en az 2 deneme ve 5 soru gerekir.")
            DlCard {
                Text("Konu verisi kapsamı",fontWeight=FontWeight.SemiBold,color=DlColors.Ink)
                Text("Yanlış: "+taggedWrong+"/"+recent.sumOf { it.wrong }+" · Boş: "+taggedBlank+"/"+recent.sumOf { it.blank },
                    fontSize=13.sp,color=DlColors.Muted)
                Text("Etiketsiz sorular güçlü veya zayıf konu sayılmaz.",fontSize=11.sp,color=DlColors.Muted)
            }
            TextButton(onClick={details=true}){Text("Ayrıntılı analizleri incele →",color=Blue)}
        }
    }
}

@Composable
private fun InsightCard(title:String,color:Color,tint:Color,rows:List<Triple<String,String,String>>,empty:String) {
    Surface(shape=RoundedCornerShape(24.dp),color=tint,modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            Text(title,color=color,fontSize=12.sp,fontWeight=FontWeight.Bold)
            if(rows.isEmpty()) Text(empty,color=DlColors.Muted,fontSize=13.sp)
            rows.forEachIndexed { i,row->
                if(i>0) HorizontalDivider(color=color.copy(alpha=.12f))
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(row.first,fontSize=if(i==0) 22.sp else 15.sp,fontWeight=FontWeight.Bold,color=DlColors.Ink)
                        Text(row.second,fontSize=12.sp,color=DlColors.Muted)
                    }
                    Text(row.third,color=color,fontSize=14.sp,fontWeight=FontWeight.Bold)
                }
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
