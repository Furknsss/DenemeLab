package com.denemelab.preview

import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

enum class ProAppearance(val label:String) { LIGHT("Beyaz"), BLACK("Siyah"), GRAPHITE("Grafit") }
data class ProPalette(val background:Color,val panel:Color,val raised:Color,val line:Color,
    val ink:Color,val muted:Color,val gain:Color,val loss:Color,val amber:Color,val dark:Boolean) {
    companion object {
        fun of(mode:ProAppearance)=when(mode) {
            ProAppearance.LIGHT->ProPalette(Color(0xFFF5F5F5),Color.White,Color(0xFFF1F1F1),Color(0xFFE1E1E1),Color(0xFF151515),Color(0xFF626262),Color(0xFF167447),Color(0xFFB92442),Color(0xFF895300),false)
            ProAppearance.BLACK->ProPalette(Color.Black,Color(0xFF101012),Color(0xFF19191C),Color(0xFF29292D),Color(0xFFF5F5F6),Color(0xFFB0B0B7),Color(0xFF65DDA2),Color(0xFFFF8A9E),Color(0xFFFFCB72),true)
            ProAppearance.GRAPHITE->ProPalette(Color(0xFF151619),Color(0xFF202125),Color(0xFF2B2D32),Color(0xFF393B40),Color(0xFFF3F4F5),Color(0xFFB5B7BE),Color(0xFF65DDA2),Color(0xFFFF8A9E),Color(0xFFFFCB72),true)
        }
    }
    fun scheme()=if(dark) darkColorScheme(primary=ink,onPrimary=background,surface=panel,onSurface=ink,
        background=background,onBackground=ink,surfaceVariant=raised,onSurfaceVariant=muted,outline=line,secondaryContainer=raised,onSecondaryContainer=ink)
        else lightColorScheme(primary=ink,onPrimary=Color.White,surface=panel,onSurface=ink,background=background,onBackground=ink,
            surfaceVariant=raised,onSurfaceVariant=muted,outline=line,secondaryContainer=raised,onSecondaryContainer=ink)
}
object ProPreferences {
    fun load(context:Context):ProAppearance=runCatching { ProAppearance.valueOf(context.getSharedPreferences("denemelab_appearance",Context.MODE_PRIVATE).getString("mode","BLACK") ?: "BLACK") }.getOrDefault(ProAppearance.BLACK)
    fun save(context:Context,mode:ProAppearance) { context.getSharedPreferences("denemelab_appearance",Context.MODE_PRIVATE).edit().putString("mode",mode.name).apply() }
}
private data class ProData(val history:List<ExamRecord>,val report:NetLossReport,val profile:PerformanceProfile,val topics:TopicAnalysisV3)
private fun fmt(value:Double?)=value?.let{LocalData.net(it)}?:"—"
private fun signed(value:Double?)=value?.let{(if(it>0)"+" else "")+fmt(it)}?:"—"

@Composable
fun ProAnalysisScreen(exams:List<ExamRecord>,category:String,onCategory:(String)->Unit,
    appearance:ProAppearance,onAppearance:(ProAppearance)->Unit,reduceMotion:Boolean,onAdd:()->Unit,
    onExam:(ExamRecord)->Unit,evidenceRefresh:Boolean=false) {
    val p=ProPalette.of(appearance)
    val all=exams.toList()
    val scopes=remember(all,category){AnalysisEngine.scopes(all,category)}
    var scopeKey by rememberSaveable(category){mutableStateOf("")}
    var window by rememberSaveable{mutableIntStateOf(10)}
    var page by rememberSaveable{mutableIntStateOf(0)}
    val selected=scopes.firstOrNull{it.examType+"|"+it.detail==scopeKey}?:scopes.firstOrNull{s->all.any(s::contains)}?:scopes.firstOrNull()
    val context=LocalContext.current
    val data by key(all,selected,window,evidenceRefresh) { produceState<ProData?>(null) {
        value=null
        val scope=selected ?: return@produceState
        val history=withContext(Dispatchers.IO) { ProAnalysisModel.validHistory(all,scope).takeLast(window).map { QuestionEvidenceAnalytics.enrich(context,it) } }
        value=withContext(Dispatchers.Default) { ProData(history,NetLossIntelligence.analyze(history,scope,window),
            PerformanceAnalytics.analyze(history,scope),TopicAnalyticsV3.analyze(history,scope)) }
    } }
    MaterialTheme(colorScheme=p.scheme()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(p.background).testTag("pro_analysis")) {
            val wide=maxWidth>=780.dp
            val pad=if(wide)24.dp else 16.dp
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=pad,end=pad,top=12.dp,bottom=if(wide)36.dp else 112.dp),
                verticalArrangement=Arrangement.spacedBy(16.dp)) {
                item {
                    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("DENEMELAB / X PRO",fontSize=10.sp,letterSpacing=2.sp,color=p.muted,fontWeight=FontWeight.SemiBold)
                                Text("Performans merkezi",fontSize=if(wide)36.sp else 29.sp,lineHeight=38.sp,color=p.ink,fontWeight=FontWeight.Bold)
                                Text("Veri · Kanıt · Gelişim",color=p.muted,fontSize=13.sp)
                            }
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick={menu=true},modifier=Modifier.testTag("pro_theme")) { Text(appearance.label) }
                                DropdownMenu(expanded=menu,onDismissRequest={menu=false},containerColor=p.panel) {
                                    ProAppearance.entries.forEach{ mode->DropdownMenuItem(text={Text(mode.label,color=p.ink)},onClick={onAppearance(mode);menu=false}) }
                                }
                            }
                        }
                        ProTabs(listOf("Genel","Branş"),if(category=="Genel")0 else 1,p,{onCategory(if(it==0)"Genel" else "Branş");scopeKey=""})
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            scopes.forEach{s->ProChip(if(s.category=="Branş")s.examType+" · "+s.detail else s.label,selected==s,p){scopeKey=s.examType+"|"+s.detail}}
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            listOf(3,5,10,30,Int.MAX_VALUE).forEach { n->ProChip(if(n==Int.MAX_VALUE)"Tümü" else "Son "+n,n==window,p){window=n} }
                        }
                        ProTabs(listOf("Genel bakış","Konular","Karşılaştır","Laboratuvar"),page,p,{page=it},scroll=true)
                    }
                }
                val d=data
                if(d==null) item { ProPanel(p){ if(selected==null){Text("Henüz deneme yok",color=p.ink);Button(onClick=onAdd){Text("Deneme ekle")}} else Row(verticalAlignment=Alignment.CenterVertically){CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp);Spacer(Modifier.width(12.dp));Text("Kayıtlar inceleniyor",color=p.muted)} } }
                else if(d.history.isEmpty()) item { ProPanel(p){Text("Bu kapsamda karşılaştırılabilir deneme yok.",color=p.ink);Button(onClick=onAdd){Text("Deneme ekle")}} }
                else {
                    val history=d.history
                    val unit=if(category=="Branş")"%" else "net"
                    val last=history.last()
                    val v=ProAnalysisModel.value(last)
                    val delta=history.dropLast(1).lastOrNull()?.let { v-ProAnalysisModel.value(it) }
                    when(page) {
                        0 -> {
                            item { ProPair(wide,p,{ProPanel(p){ProTitle("SON DENEME",p);Text(fmt(v)+" "+unit,color=p.ink,fontSize=42.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1).sp);Text(last.name,color=p.muted,maxLines=2);Text(signed(delta)+(if(delta==null)"" else if(unit=="%")" yp" else " net"),color=if(delta==null)p.muted else if(delta>=0)p.gain else p.loss,fontSize=16.sp,fontWeight=FontWeight.SemiBold);TextButton(onClick={onExam(last)}){Text("Denemeyi aç")}}},{
                                ProPanel(p){ProTitle("PERFORMANS",p);ProMetric("Ortalama",fmt(history.map{ProAnalysisModel.value(it)}.average())+" "+unit,p);ProMetric("Medyan net oranı",fmt(d.profile.medianRate)+"%",p);ProMetric("Doğruluk",fmt(d.profile.accuracy)+"%",p);Text(history.size.toString()+" kayıt · gerçek veriler",color=p.muted,fontSize=11.sp)}
                            }) }
                            item { ProPanel(p){ProHeading("Gelişim eğrisi","Dokun veya sürükle · denemeyi ayrıntılı incele.",p);ProTrend(history,p,reduceMotion,onExam)} }
                            item { ProPair(wide,p,{ProPanel(p){ProHeading("Ders performansı","Son deneme · net / soru",p);val parts=last.parts.takeIf{ExamStructure.valid(it,last.examType,last.track)&&ExamStructure.correct(it)==last.correct&&ExamStructure.wrong(it)==last.wrong&&ExamStructure.blank(it)==last.blank}.orEmpty();if(parts.isEmpty())Text("Doğrulanmış ders dökümü yok.",color=p.muted);parts.forEach{part->ProBar(part.title,part.net/part.questions.coerceAtLeast(1),fmt(part.net)+" / "+part.questions,p,p.ink,reduceMotion)}}},{
                                ProPanel(p){ProHeading("Net kaybı","Ortalama · yanlış × 1,25 + boş",p);Text(fmt(d.report.totalLoss/d.report.examCount.coerceAtLeast(1))+" net",color=p.loss,fontSize=32.sp,fontWeight=FontWeight.Bold);LossWaterfall(d,p,reduceMotion);Text("Teorik fark; beklenen net artışı değildir.",color=p.muted,fontSize=11.sp)}
                            }) }
                            item { ProPair(wide,p,{ProPanel(p){ProHeading("Öncelikli çalışma alanları","Gözlenen tekrar ve kayıp",p);val rows=d.report.recurring.ifEmpty{d.report.topics.filter{it.loss>0}}.take(4);if(rows.isEmpty())Text("Doğrulanmış konu kaybı yok.",color=p.muted);rows.forEach{topic->ProTopicRow(topic,p,history,onExam)}}},{
                                ProPanel(p){ProHeading("Ders kayıpları","Seçili kayıtların toplamı",p);d.report.lessons.take(6).forEach{lesson->ProBar(lesson.title,lesson.loss/d.report.totalLoss.coerceAtLeast(1.0),fmt(lesson.loss)+" net",p,p.loss,reduceMotion)};if(d.report.unknownLessonLoss>0)Text("Dersi bilinmeyen: "+fmt(d.report.unknownLessonLoss),color=p.amber)}
                            }) }
                        }
                        1 -> {
                            item { ProPair(wide,p,{ProPanel(p){ProHeading("Net kazanım senaryosu","Yalnızca kanıtlanmış konu kayıpları",p);var pct by rememberSaveable{mutableIntStateOf(50)};Text("+"+fmt(ProAnalysisModel.scenario(d.report,pct))+" net",fontSize=38.sp,fontWeight=FontWeight.Bold,color=p.gain);Slider(value=pct.toFloat(),onValueChange={pct=it.roundToInt()},valueRange=0f..100f,steps=3);Text("%"+pct+" kayıp kapanırsa · senaryo, tahmin değil",color=p.muted,fontSize=12.sp);Text("Etiket kapsamı: "+fmt(ProAnalysisModel.taggedLoss(d.report)/d.report.totalLoss.coerceAtLeast(1.0)*100)+"%",color=p.muted)}},{
                                ProPanel(p){ProHeading("Güçlü konular","En az 2 deneme / 5 doğrulanmış soru",p);val strong=d.report.strengths.take(5);if(strong.isEmpty())Text("Yeterli doğrulanmış başarı verisi yok.",color=p.muted);strong.forEach{ProTopicRow(it,p,history,onExam)}}}) }
                            item { ProPanel(p){ProHeading("Konu ısı haritası","Son 10 deneme · boş hücre = veri yok",p);HeatMap(d.report,history.takeLast(10),p,onExam)} }
                            item { ProPanel(p){ProHeading("Kronik hatalar","Deneme kanıtlarına dokunarak incele.",p);if(d.report.recurring.isEmpty())Text("Tekrar eden doğrulanmış konu yok.",color=p.muted);d.report.recurring.take(15).forEach{ProTopicRow(it,p,history,onExam)}} }
                            item { ProPanel(p){ProHeading("Hata nedenleri","Son 5 deneme · yalnızca kaydedilmiş nedenler",p);if(d.topics.reasons.isEmpty())Text("Hata nedeni kaydı yok.",color=p.muted);val total=d.topics.reasons.sumOf{it.count};d.topics.reasons.forEach{ProBar(it.reason,it.count.toDouble()/total.coerceAtLeast(1),it.count.toString()+" soru",p,p.amber,reduceMotion)}} }
                        }
                        2 -> {
                            item { ProPanel(p){ProHeading("İki deneme karşılaştır","Aynı tür ve alan · branşta normalize oran · farklı TYT dökümleri ortak 4 grupta",p);ComparePanel(history,p,onExam)} }
                            item { ProPanel(p){ProHeading("Yayınevi karşılaştırması","Gözlenen ortalama / örneklem · zorluk sıralaması değildir",p);BucketRows(ProAnalysisModel.buckets(history){it.publisher},p,unit)} }
                        }
                        else -> {
                            item { ProPair(wide,p,{ProPanel(p){ProHeading("İstatistik laboratuvarı","Normalize net oranı · yüzde puan",p);val profile=d.profile
                                ProMetric("Ortalama",fmt(profile.meanRate)+"%",p);ProMetric("Medyan",fmt(profile.medianRate)+"%",p);ProMetric("Standart sapma",fmt(profile.sampleDeviation),p);ProMetric("Eğim / deneme",signed(profile.slopePerExam),p);ProMetric("Alt / üst çeyrek",fmt(profile.lowerQuartile)+" / "+fmt(profile.upperQuartile),p);ProMetric("İşaretleme oranı",fmt(profile.attemptRate)+"%",p);Text("Sapma ≥3, eğim ≥5, çeyrekler ≥4 deneme. — = veri yetersiz.",color=p.muted,fontSize=11.sp)}},{
                                ProPanel(p){ProHeading("Süre & net ilişkisi","Soru başına saniye · normalize net",p);ProMetric("Korelasyon",fmt(d.profile.timeCorrelation),p);Text(d.profile.timedCount.toString()+" süreli deneme · en az 8 değişken gözlem gerekir.",color=p.muted,fontSize=11.sp);TimingPlot(d.profile.timedObservations,p);Text("Korelasyon nedensellik göstermez.",color=p.muted,fontSize=11.sp)}
                            }) }
                            item { ProPair(wide,p,{ProPanel(p){ProHeading("Zorluk bağlamı","Kendi işaretlediğin zorluk düzeyi",p);BucketRows(ProAnalysisModel.buckets(history){it.difficulty},p,unit)}},{ProPanel(p){ProHeading("Ruh hali bağlamı","Tanı değil, kayıtlı performans",p);BucketRows(ProAnalysisModel.buckets(history){it.mood},p,unit)}}) }
                            item { ProPanel(p){ProHeading("Kanıta dayalı çalışma rehberi","Cihaz içi kurallar · yapay zekâ tahmini değildir",p);val top=d.report.recurring.firstOrNull()?:d.report.topics.firstOrNull{it.loss>0};if(top!=null){Text(top.lesson+" · "+top.topic,color=p.ink,fontSize=19.sp,fontWeight=FontWeight.Bold);Text(top.affectedExams.toString()+" denemede gözlenen "+fmt(top.loss)+" net kaybı. Önce kayıtlı yanlış ve boş soruları tekrar incele.",color=p.muted);ProTopicRow(top,p,history,onExam)}else Text("Konu kanıtı ekledikçe çalışma önerileri oluşur.",color=p.muted);Text("Süre, zorluk ve konu kayıtlarının eksikliği sonuçları sınırlar.",color=p.muted,fontSize=12.sp)} }
                        }
                    }
                }
                item { Text("Hesaplamalar kayıtlı ve geçerli denemelere dayanır. Eksik veri başarı sayılmaz.",fontSize=11.sp,color=p.muted) }
            }
        }
    }
}
@Composable private fun ProPanel(p:ProPalette,content:@Composable ColumnScope.()->Unit) {
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),color=p.panel,contentColor=p.ink,border=androidx.compose.foundation.BorderStroke(1.dp,p.line)) {
        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(9.dp),content=content)
    }
}
@Composable private fun ProPair(wide:Boolean,p:ProPalette,a:@Composable ()->Unit,b:@Composable ()->Unit) {
    if(wide) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.Top){Column(Modifier.weight(1f)){a()};Column(Modifier.weight(1f)){b()}}
    else Column(verticalArrangement=Arrangement.spacedBy(16.dp)){a();b()}
}
@Composable private fun ProTitle(title:String,p:ProPalette) { Text(title,fontSize=10.sp,fontWeight=FontWeight.SemiBold,letterSpacing=1.6.sp,color=p.muted) }
@Composable private fun ProHeading(title:String,subtitle:String,p:ProPalette){Text(title,fontSize=20.sp,fontWeight=FontWeight.SemiBold,color=p.ink);Text(subtitle,fontSize=12.sp,color=p.muted)}
@Composable private fun ProMetric(label:String,value:String,p:ProPalette){Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Text(label,color=p.muted,fontSize=13.sp,modifier=Modifier.weight(1f));Text(value,color=p.ink,fontSize=16.sp,fontWeight=FontWeight.SemiBold)}}
@Composable private fun ProChip(label:String,active:Boolean,p:ProPalette,onClick:()->Unit){
    Surface(onClick=onClick,shape=RoundedCornerShape(11.dp),color=if(active)p.ink else p.raised,contentColor=if(active)p.background else p.ink,
        border=androidx.compose.foundation.BorderStroke(1.dp,if(active)p.ink else p.line)) {
        Text(label,Modifier.padding(horizontal=14.dp,vertical=11.dp),fontSize=12.sp,fontWeight=if(active)FontWeight.SemiBold else FontWeight.Normal,maxLines=1)
    }
}
@Composable private fun ProTabs(labels:List<String>,selected:Int,p:ProPalette,onSelect:(Int)->Unit,scroll:Boolean=false){
    Row(Modifier.fillMaxWidth().then(if(scroll)Modifier.horizontalScroll(rememberScrollState()) else Modifier),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed{i,label->ProChip(label,i==selected,p){onSelect(i)}}
    }
}
@Composable private fun ProBar(label:String,fraction:Double,value:String,p:ProPalette,color:Color,reduceMotion:Boolean) {
    Row(Modifier.fillMaxWidth()){Text(label,color=p.muted,fontSize=12.sp,modifier=Modifier.weight(1f));Text(value,color=p.ink,fontSize=12.sp,fontWeight=FontWeight.SemiBold)}
    val progress by animateFloatAsState(fraction.toFloat().coerceIn(0f,1f),if(reduceMotion)snap() else spring(dampingRatio=1f,stiffness=100f),label="proBar")
    Box(Modifier.fillMaxWidth().height(6.dp).background(p.raised,RoundedCornerShape(4.dp))) { Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(color,RoundedCornerShape(4.dp))) }
}
@Composable private fun ProTrend(all:List<ExamRecord>,p:ProPalette,reduceMotion:Boolean,onExam:(ExamRecord)->Unit){
    var zoom by rememberSaveable { mutableIntStateOf(30) }
    val history=remember(all,zoom){all.takeLast(zoom)}
    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        listOf(5,10,30,60).forEach{ n->ProChip(n.toString()+" kayıt",n==zoom,p){zoom=n} }
    }
    val values=remember(history){history.map{ProAnalysisModel.value(it)}}
    var selected by remember(history){mutableIntStateOf(history.lastIndex)}
    var drawn by remember(history){mutableStateOf(reduceMotion)}
    LaunchedEffect(history){drawn=true}
    val reveal by animateFloatAsState(if(drawn)1f else 0f,if(reduceMotion)snap() else spring(dampingRatio=1f,stiffness=90f),label="proTrend")
    val low=floor(values.min()-2);val high=ceil(values.max()+2);val range=(high-low).coerceAtLeast(1.0)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)){Text(fmt(values[selected]),color=p.ink,fontSize=28.sp,fontWeight=FontWeight.Bold);Text(history[selected].name+" · "+LocalData.date(history[selected].examDate),color=p.muted,fontSize=12.sp,maxLines=1,overflow=TextOverflow.Ellipsis)}
        TextButton(onClick={onExam(history[selected])}){Text("Aç")}
    }
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(44.dp).height(180.dp),verticalArrangement=Arrangement.SpaceBetween){listOf(high,(high+low)/2,low).forEach{Text(fmt(it),color=p.muted,fontSize=10.sp)}}
        Canvas(Modifier.weight(1f).height(180.dp).testTag("pro_trend").semantics{contentDescription=history.joinToString{it.name+": "+fmt(ProAnalysisModel.value(it))}}.pointerInput(history){detectTapGestures{pos->selected=if(values.size==1)0 else ((pos.x/size.width)*(values.lastIndex)).roundToInt().coerceIn(0,values.lastIndex)}}.pointerInput(history){detectHorizontalDragGestures{change,_->change.consume();selected=if(values.size==1)0 else ((change.position.x/size.width)*values.lastIndex).roundToInt().coerceIn(0,values.lastIndex)}}) {
            val w=size.width-12.dp.toPx();val h=size.height-12.dp.toPx();val pad=6.dp.toPx()
            fun x(i:Int)=if(values.size==1)size.width/2 else pad+w*i/values.lastIndex
            fun y(v:Double)=pad+h*(1-((v-low)/range).toFloat())
            for(i in 0..4){val yy=pad+h*i/4;drawLine(p.line,Offset(pad,yy),Offset(size.width-pad,yy),strokeWidth=1.dp.toPx())}
            val coords=values.mapIndexed{i,v->Offset(x(i),y(v))}
            val area=Path();area.moveTo(coords.first().x,coords.first().y)
            coords.drop(1).forEach{area.lineTo(it.x,it.y)};area.lineTo(coords.last().x,size.height);area.lineTo(coords.first().x,size.height);area.close()
            drawPath(area,Brush.verticalGradient(listOf(p.ink.copy(alpha=.13f*reveal),Color.Transparent)))
            val line=Path();line.moveTo(coords.first().x,coords.first().y);coords.drop(1).forEach{line.lineTo(it.x,it.y)}
            drawPath(line,p.ink.copy(alpha=reveal),style=Stroke(width=2.4.dp.toPx()))
            val point=coords[selected];drawLine(p.muted,Offset(point.x,pad),Offset(point.x,size.height-pad),strokeWidth=1.dp.toPx())
            drawCircle(p.panel,6.dp.toPx(),point);drawCircle(p.ink,4.dp.toPx(),point)
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(LocalData.date(history.first().examDate),fontSize=10.sp,color=p.muted);Text(LocalData.date(history.last().examDate),fontSize=10.sp,color=p.muted)}
    if(history.size==1)Text("Gelişim için en az iki deneme gerekir.",color=p.muted,fontSize=11.sp)
}
@Composable private fun LossWaterfall(d:ProData,p:ProPalette,reduceMotion:Boolean){
    val n=d.report.examCount.coerceAtLeast(1)
    val wrong=d.profile.wrong*1.25/n
    val blank=d.profile.blank.toDouble()/n
    val capacity=(d.profile.correct+d.profile.wrong+d.profile.blank).toDouble()/n
    val net=capacity-wrong-blank
    val tagged=ProAnalysisModel.taggedLoss(d.report)
    val hi=capacity.coerceAtLeast(1.0)
    val lo=minOf(0.0,net)
    val span=(hi-lo).coerceAtLeast(1.0)
    var drawn by remember(d){mutableStateOf(reduceMotion)}
    LaunchedEffect(d){drawn=true}
    val reveal by animateFloatAsState(if(drawn)1f else 0f,if(reduceMotion)snap() else spring(dampingRatio=1f),label="waterfall")
    val entries=listOf(Triple(0.0,capacity,p.ink),Triple(capacity-wrong,capacity,p.loss),Triple(net,capacity-wrong,p.amber),Triple(minOf(0.0,net),maxOf(0.0,net),p.gain))
    Canvas(Modifier.fillMaxWidth().height(132.dp).semantics{contentDescription="Ortalama soru "+fmt(capacity)+", yanlış kaybı "+fmt(wrong)+", boş kaybı "+fmt(blank)+", net "+fmt(net)}){
        val h=size.height-12.dp.toPx();val top=6.dp.toPx();val column=size.width/4
        fun y(value:Double)=top+h*(1-((value-lo)/span).toFloat())
        drawLine(p.line,Offset(0f,y(0.0)),Offset(size.width,y(0.0)))
        entries.forEachIndexed{i,(bottom,upper,color)->
            val x=i*column+column*.22f
            drawRect(color.copy(alpha=.9f*reveal),Offset(x,y(upper)),Size(column*.56f,(y(bottom)-y(upper)).coerceAtLeast(2.dp.toPx())))
            if(i<3){val level=if(i==0)capacity else bottom;drawLine(p.muted,Offset(x+column*.56f,y(level)),Offset((i+1)*column+column*.22f,y(level)),strokeWidth=1.dp.toPx())}
        }
    }
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        listOf("Soru" to fmt(capacity),"Yanlış" to ("−"+fmt(wrong)),"Boş" to ("−"+fmt(blank)),"Net" to fmt(net)).forEach{(label,value)->Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally){Text(value,color=p.ink,fontSize=13.sp,fontWeight=FontWeight.SemiBold);Text(label,color=p.muted,fontSize=10.sp)}}
    }
    ProBar("Konu etiketiyle açıklanan kayıp",tagged/d.report.totalLoss.coerceAtLeast(1.0),fmt(tagged/n)+" net",p,p.ink,reduceMotion)
}
@Composable private fun ProTopicRow(topic:NetLossTopic,p:ProPalette,history:List<ExamRecord>,onExam:(ExamRecord)->Unit){
    var expanded by remember(topic.key,topic.topic){mutableStateOf(false)}
    HorizontalDivider(color=p.line)
    Row(Modifier.fillMaxWidth().clickable{expanded=!expanded}.padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)){Text(topic.topic,color=p.ink,fontWeight=FontWeight.SemiBold,fontSize=15.sp);Text(topic.lesson+" · "+if(topic.strong)topic.observedQuestions.toString()+" doğrulanmış soru" else topic.affectedExams.toString()+" deneme · "+topic.wrong+" Y / "+topic.blank+" B",color=p.muted,fontSize=11.sp)}
        Text(if(topic.strong)topic.observedCorrect.toString()+" D" else fmt(topic.loss)+" net",color=if(topic.strong)p.gain else p.loss,fontWeight=FontWeight.SemiBold,fontSize=15.sp)
    }
    if(expanded)topic.evidence.asReversed().forEach{ev->val e=history.firstOrNull{it.id==ev.examId};Row(Modifier.fillMaxWidth().clickable(enabled=e!=null){e?.let(onExam)}.background(p.raised,RoundedCornerShape(10.dp)).padding(10.dp)){Column(Modifier.weight(1f)){Text(ev.examName,color=p.ink,fontSize=12.sp);Text(listOf(ev.publisher,LocalData.date(ev.date)).filter{it.isNotBlank()}.joinToString(" · "),color=p.muted,fontSize=10.sp)};Text((ev.correct?.let{it.toString()+" D / "}?:"")+ev.wrong+" Y / "+ev.blank+" B",color=p.muted,fontSize=12.sp)}}
}
@Composable private fun HeatMap(report:NetLossReport,history:List<ExamRecord>,p:ProPalette,onExam:(ExamRecord)->Unit){
    val topics=report.topics.filter{it.loss>0||it.strong}.take(20)
    if(topics.isEmpty()){Text("Konu kanıtı yok.",color=p.muted);return}
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(145.dp)){Text("Konu",color=p.muted,fontSize=11.sp,modifier=Modifier.height(30.dp));topics.forEach{Text(it.topic,Modifier.height(37.dp).padding(end=8.dp),fontSize=12.sp,color=p.ink,maxLines=2,overflow=TextOverflow.Ellipsis)}}
        history.forEachIndexed{i,e->
            Column(Modifier.width(42.dp),horizontalAlignment=Alignment.CenterHorizontally){Text((i+1).toString(),color=p.muted,fontSize=11.sp,modifier=Modifier.height(30.dp));topics.forEach{t->
                val cell=ProAnalysisModel.heatCells(t,listOf(e)).first()
                val color=if(!cell.known)p.raised else if((cell.loss?:0.0)>0)p.loss.copy(alpha=(.25+(cell.loss?:0.0)*.12).coerceAtMost(.9).toFloat()) else p.gain.copy(alpha=.55f)
                Box(Modifier.height(37.dp).width(42.dp).padding(3.dp).background(color,RoundedCornerShape(6.dp)).border(1.dp,p.line,RoundedCornerShape(6.dp)).clickable{onExam(e)}.semantics{contentDescription=t.topic+" / "+e.name+": "+(cell.loss?.let{fmt(it)+" net kayıp"}?:"veri yok")},contentAlignment=Alignment.Center){Text(if(cell.known)fmt(cell.loss) else "—",fontSize=9.sp,color=p.ink)}
            }}
        }
    }
}
@Composable private fun ComparePanel(history:List<ExamRecord>,p:ProPalette,onExam:(ExamRecord)->Unit){
    if(history.size<2){Text("En az iki karşılaştırılabilir deneme gerekli.",color=p.muted);return}
    var aId by rememberSaveable(history.first().id,history.last().id){mutableLongStateOf(history[history.lastIndex-1].id)}
    var bId by rememberSaveable(history.first().id,history.last().id){mutableLongStateOf(history.last().id)}
    val a=history.firstOrNull{it.id==aId}?:history[history.lastIndex-1];val b=history.firstOrNull{it.id==bId}?:history.last()
    @Composable fun Pick(label:String,e:ExamRecord,other:Long,select:(Long)->Unit){var open by remember{mutableStateOf(false)};Box{OutlinedButton(onClick={open=true}){Text(label+" · "+e.name,maxLines=1,overflow=TextOverflow.Ellipsis)};DropdownMenu(open,{open=false},containerColor=p.panel){history.asReversed().filter{it.id!=other}.forEach{item->DropdownMenuItem(text={Text(item.name+" · "+LocalData.date(item.examDate))},onClick={select(item.id);open=false})}}}}
    Pick("A",a,b.id){aId=it};Pick("B",b,a.id){bId=it}
    if(a.id==b.id){Text("Farklı denemeler seç.",color=p.muted);return}
    Row(Modifier.fillMaxWidth()){Text("Ölçüm",Modifier.weight(1.5f),color=p.muted);Text("A",Modifier.weight(1f),color=p.muted);Text("B",Modifier.weight(1f),color=p.muted);Text("B−A",Modifier.weight(1f),color=p.muted)}
    ProAnalysisModel.compare(a,b).forEach{row->HorizontalDivider(color=p.line);Row(Modifier.fillMaxWidth().padding(vertical=5.dp)){Text(row.label,Modifier.weight(1.5f),color=p.ink,fontSize=12.sp);Text(fmt(row.a),Modifier.weight(1f),color=p.ink,fontSize=12.sp);Text(fmt(row.b),Modifier.weight(1f),color=p.ink,fontSize=12.sp);Text(signed(row.delta),Modifier.weight(1f),color=p.muted,fontSize=12.sp)}}
    Row{TextButton(onClick={onExam(a)}){Text("A denemesini aç")};TextButton(onClick={onExam(b)}){Text("B denemesini aç")}}
}
@Composable private fun BucketRows(rows:List<ProAnalysisModel.Bucket>,p:ProPalette,unit:String){
    if(rows.isEmpty())Text("Bu alanda kayıt yok.",color=p.muted)
    rows.forEach{row->HorizontalDivider(color=p.line);Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text(row.label,color=p.ink,fontWeight=FontWeight.Medium);Text(row.count.toString()+" deneme · aralık "+fmt(row.low)+" – "+fmt(row.high),color=p.muted,fontSize=11.sp)};Text(fmt(row.average)+" "+unit,color=p.ink,fontWeight=FontWeight.SemiBold)}}
}
@Composable private fun TimingPlot(points:List<TimedObservation>,p:ProPalette){
    if(points.size<2){Text("Grafik için iki süre kaydı gerekli.",color=p.muted);return}
    val minX=points.minOf{it.secondsPerQuestion};val maxX=points.maxOf{it.secondsPerQuestion};val minY=points.minOf{it.netRate};val maxY=points.maxOf{it.netRate}
    var selected by remember(points){mutableIntStateOf(points.lastIndex)}
    Text(points[selected].label+" · "+fmt(points[selected].secondsPerQuestion)+" sn · "+fmt(points[selected].netRate)+"%",color=p.ink,fontSize=12.sp)
    fun nx(i:Int)=(points[i].secondsPerQuestion-minX)/maxOf(maxX-minX,1.0)
    fun ny(i:Int)=(points[i].netRate-minY)/maxOf(maxY-minY,1.0)
    Canvas(Modifier.fillMaxWidth().height(150.dp).pointerInput(points){detectTapGestures{pos->selected=points.indices.minByOrNull{i->val dx=pos.x-(12.dp.toPx()+nx(i)*(size.width-24.dp.toPx()));val dy=pos.y-(12.dp.toPx()+(1-ny(i))*(size.height-24.dp.toPx()));dx*dx+dy*dy}?:selected}}){
        val pad=12.dp.toPx();val w=size.width-pad*2;val h=size.height-pad*2
        for(i in 0..4){drawLine(p.line,Offset(pad,pad+h*i/4),Offset(pad+w,pad+h*i/4));drawLine(p.line,Offset(pad+w*i/4,pad),Offset(pad+w*i/4,pad+h))}
        points.indices.forEach{i->drawCircle(if(i==selected)p.gain else p.ink.copy(alpha=.65f),if(i==selected)6.dp.toPx() else 4.dp.toPx(),Offset(pad+w*nx(i).toFloat(),pad+h*(1-ny(i)).toFloat()))}
    }
    Text(fmt(minX)+" – "+fmt(maxX)+" sn/soru · "+fmt(minY)+" – "+fmt(maxY)+"% net oranı",color=p.muted,fontSize=11.sp)
}

@Composable
fun ProHomeScreen(exams:List<ExamRecord>,appearance:ProAppearance,reduceMotion:Boolean,onAdd:()->Unit,
    onChronometer:()->Unit,onNavigate:(Int)->Unit,onExam:(ExamRecord)->Unit) {
    val p=ProPalette.of(appearance)
    val snapshot=exams.toList()
    val general=remember(snapshot){snapshot.filter{it.category=="Genel"}}
    val branches=remember(snapshot){snapshot.filter{it.category=="Branş"}}
    val valid=remember(snapshot){snapshot.filter{ExamRules.validCounts(it.category,it.examType,it.subject,it.correct,it.wrong,it.blank)}.distinctBy{it.id}.sortedWith(compareBy<ExamRecord>{it.examDate}.thenBy{it.createdAt}.thenBy{it.id})}
    val last=valid.lastOrNull{it.category=="Genel"}?:valid.lastOrNull()
    val recent=remember(valid,last){if(last==null)emptyList() else ProAnalysisModel.validHistory(valid,AnalysisScope(last.category,last.examType,if(last.category=="Branş")last.subject else last.track))}
    MaterialTheme(colorScheme=p.scheme()) {
        BoxWithConstraints(Modifier.fillMaxSize().background(p.background).testTag("pro_home")) {
            val wide=maxWidth>=780.dp
            val pad=if(wide)24.dp else 16.dp
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=pad,end=pad,top=12.dp,bottom=if(wide)36.dp else 112.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
                item {
                    Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("DENEMELAB / X PRO",fontSize=10.sp,letterSpacing=2.sp,fontWeight=FontWeight.SemiBold,color=p.muted)
                        Text("Genel bakış",fontSize=if(wide)38.sp else 32.sp,fontWeight=FontWeight.Bold,color=p.ink)
                        Text("Denemelerin, ilerlemen ve çalışma alanların.",fontSize=13.sp,color=p.muted)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Button(onClick=onAdd,modifier=Modifier.weight(1f)){Icon(Icons.Rounded.Add,null,modifier=Modifier.size(18.dp));Spacer(Modifier.width(7.dp));Text("Deneme ekle")}
                            OutlinedButton(onClick=onChronometer,modifier=Modifier.weight(1f)){Icon(Icons.Rounded.Timer,null,modifier=Modifier.size(18.dp));Spacer(Modifier.width(7.dp));Text("Kronometre")}
                        }
                    }
                }
                if(last==null) {
                    item { ProPanel(p){
                        ProTitle("KİŞİSEL ÇALIŞMA ALANIN",p)
                        Text("İlk denemenle başla",fontSize=30.sp,fontWeight=FontWeight.Bold,color=p.ink)
                        Text("Sonuç belgesini fotoğraf veya PDF olarak ekle. Gerçek denemelerin geldikçe grafikler ve konu analizleri oluşur.",color=p.muted,fontSize=14.sp,lineHeight=21.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)){
                            listOf("1 · Ekle","2 · Doğrula","3 · İncele").forEach{label->Box(Modifier.weight(1f).background(p.raised,RoundedCornerShape(10.dp)).padding(12.dp)){Text(label,color=p.ink,fontSize=12.sp,fontWeight=FontWeight.Medium)}}
                        }
                        Button(onClick=onAdd){Text("İlk denemeyi ekle")}
                    } }
                    item { ProPair(wide,p,{ProPanel(p){Icon(Icons.Rounded.Analytics,null,tint=p.ink);ProHeading("Performans merkezi","Net, konu ve kayıp analizi",p);TextButton(onClick={onNavigate(2)}){Text("Analizi keşfet")}}},{ProPanel(p){Icon(Icons.Rounded.Bookmarks,null,tint=p.ink);ProHeading("Soru bankası","Yanlışlarını ve çözümlerini düzenle",p);TextButton(onClick={onNavigate(4)}){Text("Soru bankasını aç")}}}) }
                    item { ProPanel(p){Icon(Icons.Rounded.Timeline,null,tint=p.ink);ProHeading("Hedef ve gelişim","Kendi hedefini belirle; yeterli kayıt oluşunca ilerlemeni izle.",p);TextButton(onClick={onNavigate(3)}){Text("İstatistikleri aç")}} }
                }
                else {
                    val score=ProAnalysisModel.value(last)
                    val prev=recent.dropLast(1).lastOrNull()?.let{score-ProAnalysisModel.value(it)}
                    val unit=if(last.category=="Branş")"%" else "net"
                    item {ProPair(wide,p,{ProPanel(p){
                        ProTitle("SON "+last.examType+" · "+last.category,p)
                        Text(fmt(score)+" "+unit,color=p.ink,fontSize=48.sp,fontWeight=FontWeight.Bold,letterSpacing=(-1.5).sp)
                        Text(last.name,color=p.muted,fontSize=14.sp)
                        if(prev!=null)Text(signed(prev)+if(unit=="%")" yp" else " net",color=if(prev>=0)p.gain else p.loss,fontWeight=FontWeight.Medium)
                        TextButton(onClick={onExam(last)}){Text("Denemeyi incele")}
                    }},{ProPanel(p){
                        ProTitle("DENEME ARŞİVİ",p)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(16.dp)){
                            Column(Modifier.weight(1f)){Text(general.size.toString(),fontSize=33.sp,color=p.ink,fontWeight=FontWeight.Bold);Text("Genel",color=p.muted)}
                            Column(Modifier.weight(1f)){Text(branches.size.toString(),fontSize=33.sp,color=p.ink,fontWeight=FontWeight.Bold);Text("Branş",color=p.muted)}
                        }
                        TextButton(onClick={onNavigate(1)}){Text("Tüm denemeler");Icon(Icons.Rounded.ArrowForward,null,Modifier.size(15.dp))}
                    }})}
                    item {ProPanel(p){ProHeading("Net eğilimi",last.examType+" · "+if(last.category=="Branş")last.subject else last.track.ifBlank{"Genel"},p);ProTrend(recent,p,reduceMotion,onExam)}}
                    item {ProPair(wide,p,{ProPanel(p){ProHeading("Performans merkezi","Konu, süre, istikrar ve net kaybı.",p);Button(onClick={onNavigate(2)}){Text("Analizi aç")}}},{ProPanel(p){ProHeading("İstatistiklerim","Kişisel hedef, performans geçmişi ve ölçümler.",p);OutlinedButton(onClick={onNavigate(3)}){Text("İstatistikleri aç")}}})}
                }
                if(last!=null)item{ProPanel(p){ProHeading("Soru bankası","Denemelerde karşılaştığın soruları ve tekrarlarını düzenle.",p);TextButton(onClick={onNavigate(4)}){Text("Soru bankasını aç")}}}
                if(valid.size!=snapshot.size)item{Text("Arşivdeki "+(snapshot.size-valid.size)+" kayıt özet hesaplamasına alınmadı; kayıtlar korunuyor.",color=p.muted,fontSize=12.sp)}
            }
        }
    }
}

@Composable
fun ProArchiveScreen(exams:List<ExamRecord>,category:String,onCategory:(String)->Unit,
    appearance:ProAppearance,onAdd:()->Unit,onPdf:()->Unit,onChronometer:()->Unit,onExam:(ExamRecord)->Unit) {
    val p=ProPalette.of(appearance)
    val snapshot=exams.toList()
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("Tümü") }
    var sort by rememberSaveable { mutableStateOf("Yeni") }
    val filtered=remember(snapshot,category,query,type,sort){
        val q=ReportTableParser.normalize(query)
        val rows=snapshot.filter{e->e.category==category && (type=="Tümü"||e.examType==type) &&
            (q.isBlank()||ReportTableParser.normalize(listOf(e.name,e.publisher,e.subject,e.track).joinToString(" ")).contains(q))}
        when(sort) {"Eski"->rows.sortedWith(compareBy<ExamRecord>{it.examDate}.thenBy{it.id});"Yüksek net"->rows.sortedByDescending{if(it.category=="Branş")ProAnalysisModel.value(it) else it.net};else->rows.sortedWith(compareByDescending<ExamRecord>{it.examDate}.thenByDescending{it.id})}
    }
    MaterialTheme(colorScheme=p.scheme()){
        BoxWithConstraints(Modifier.fillMaxSize().background(p.background).testTag("pro_archive")){
            val wide=maxWidth>=780.dp
            val pad=if(wide)24.dp else 16.dp
            LazyVerticalGrid(columns=GridCells.Fixed(if(wide)2 else 1),modifier=Modifier.fillMaxSize(),
                contentPadding=PaddingValues(start=pad,end=pad,top=12.dp,bottom=if(wide)36.dp else 112.dp),
                verticalArrangement=Arrangement.spacedBy(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                item(span={GridItemSpan(maxLineSpan)}){
                    Column(verticalArrangement=Arrangement.spacedBy(12.dp)){
                        Text("KAYIT / ARŞİV",fontSize=10.sp,letterSpacing=2.sp,color=p.muted,fontWeight=FontWeight.SemiBold)
                        Text("Denemeler",fontSize=if(wide)38.sp else 32.sp,fontWeight=FontWeight.Bold,color=p.ink)
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            Button(onClick=onAdd,modifier=Modifier.weight(1f)){Icon(Icons.Rounded.Add,null,Modifier.size(17.dp));Spacer(Modifier.width(6.dp));Text("Ekle")}
                            OutlinedButton(onClick=onPdf,modifier=Modifier.weight(1f)){Icon(Icons.Rounded.PictureAsPdf,null,Modifier.size(17.dp));Spacer(Modifier.width(6.dp));Text("PDF")}
                            OutlinedButton(onClick=onChronometer,modifier=Modifier.weight(1f)){Icon(Icons.Rounded.Timer,null,Modifier.size(17.dp));Spacer(Modifier.width(6.dp));Text("Süre")}
                        }
                        OutlinedTextField(value=query,onValueChange={query=it.take(100)},modifier=Modifier.fillMaxWidth().testTag("pro_archive_search"),singleLine=true,label={Text("Deneme, yayınevi veya ders ara")},leadingIcon={Icon(Icons.Rounded.Search,null)})
                        ProTabs(listOf("Genel","Branş"),if(category=="Genel")0 else 1,p,{onCategory(if(it==0)"Genel" else "Branş")})
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("Tümü","TYT","AYT","YDT").forEach{ProChip(it,it==type,p){type=it}}}
                        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("Yeni","Eski").forEach{ProChip(it,it==sort,p){sort=it}}}
                        Text(filtered.size.toString()+" deneme",fontSize=12.sp,color=p.muted)
                    }
                }
                if(filtered.isEmpty()) item(span={GridItemSpan(maxLineSpan)}){ProPanel(p){Text("Bu filtrede kayıt yok.",color=p.ink);TextButton(onClick=onAdd){Text("Deneme ekle")}}}
                items(filtered.distinctBy{it.id},key={it.id}){e->
                    Surface(onClick={onExam(e)},shape=RoundedCornerShape(18.dp),color=p.panel,contentColor=p.ink,border=androidx.compose.foundation.BorderStroke(1.dp,p.line),modifier=Modifier.fillMaxWidth()){
                        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.Top){
                                Column(Modifier.weight(1f)){
                                    Text(listOf(e.examType,e.track,e.publisher).filter{it.isNotBlank()}.joinToString(" · "),color=p.muted,fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    Text(e.name,color=p.ink,fontSize=18.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                                    Text(listOf(e.subject,LocalData.date(e.examDate)).filter{it.isNotBlank()}.joinToString(" · "),color=p.muted,fontSize=11.sp)
                                }
                                Column(horizontalAlignment=Alignment.End){Text(fmt(e.net),fontSize=26.sp,fontWeight=FontWeight.Bold,color=p.ink);Text("net",fontSize=10.sp,color=p.muted)}
                            }
                            if(ExamRules.validCounts(e.category,e.examType,e.subject,e.correct,e.wrong,e.blank)){
                                val total=(e.correct+e.wrong+e.blank).coerceAtLeast(1)
                                Canvas(Modifier.fillMaxWidth().height(6.dp)){
                                    val w=size.width;val a=w*e.correct/total;val b=w*e.wrong/total
                                    drawRect(p.gain,Offset.Zero,Size(a,size.height));drawRect(p.loss,Offset(a,0f),Size(b,size.height));drawRect(p.raised,Offset(a+b,0f),Size((w-a-b).coerceAtLeast(0f),size.height))
                                }
                            }
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                                Text(e.correct.toString()+" D",color=p.gain,fontSize=12.sp);Text(e.wrong.toString()+" Y",color=p.loss,fontSize=12.sp);Text(e.blank.toString()+" B",color=p.muted,fontSize=12.sp)
                                if(e.durationSeconds>0)Text(ExamChronometerLogic.formatShortDuration(e.durationSeconds),color=p.muted,fontSize=11.sp)
                            }
                            if(e.difficulty!="Belirtilmedi")Text(e.difficulty,color=p.muted,fontSize=11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProStatisticsScreen(exams:List<ExamRecord>,appearance:ProAppearance,reduceMotion:Boolean,onDetails:()->Unit,onExam:(ExamRecord)->Unit) {
    val p=ProPalette.of(appearance);val all=exams.toList()
    var category by rememberSaveable{mutableStateOf("Genel")}
    var key by rememberSaveable(category){mutableStateOf("")}
    var window by rememberSaveable{mutableIntStateOf(10)}
    val scopes=remember(all,category){AnalysisEngine.scopes(all,category)}
    val scope=scopes.firstOrNull{it.examType+"|"+it.detail==key}?:scopes.firstOrNull{s->all.any(s::contains)}?:scopes.firstOrNull()
    val history=remember(all,scope,window){scope?.let{ProAnalysisModel.validHistory(all,it).takeLast(window)}.orEmpty()}
    val profile=remember(history,scope){scope?.let{PerformanceAnalytics.analyze(history,it)}}
    MaterialTheme(colorScheme=p.scheme()){
        BoxWithConstraints(Modifier.fillMaxSize().background(p.background).testTag("pro_statistics")){
            val wide=maxWidth>=780.dp;val pad=if(wide)24.dp else 16.dp
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(start=pad,end=pad,top=12.dp,bottom=if(wide)36.dp else 112.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
                item{Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
                    Text("ÖLÇÜM / GEÇMİŞ",fontSize=10.sp,letterSpacing=2.sp,fontWeight=FontWeight.SemiBold,color=p.muted)
                    Text("İstatistiklerim",fontSize=if(wide)38.sp else 32.sp,fontWeight=FontWeight.Bold,color=p.ink)
                    ProTabs(listOf("Genel","Branş"),if(category=="Genel")0 else 1,p,{category=if(it==0)"Genel" else "Branş";key=""})
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){scopes.forEach{s->ProChip(if(category=="Branş")s.examType+" · "+s.detail else s.label,s==scope,p){key=s.examType+"|"+s.detail}}}
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf(5,10,30).forEach{n->ProChip("Son "+n,n==window,p){window=n}}}
                }}
                if(history.isEmpty())item{ProPanel(p){Text("Henüz karşılaştırılabilir deneme yok.",color=p.muted)}}
                else{
                    val v=history.map{ProAnalysisModel.value(it)}
                    val unit=if(category=="Branş")"%" else "net"
                    item{ProPair(wide,p,{ProPanel(p){ProTitle("SON DENEME",p);Text(fmt(v.last())+" "+unit,fontSize=42.sp,color=p.ink,fontWeight=FontWeight.Bold);Text(history.last().name,color=p.muted);TextButton(onClick={onExam(history.last())}){Text("Denemeyi incele")}}},{ProPanel(p){ProTitle("SEÇİLİ DÖNEM",p);ProMetric("Ortalama",fmt(v.average())+" "+unit,p);ProMetric("En yüksek",fmt(v.max())+" "+unit,p);ProMetric("En düşük",fmt(v.min())+" "+unit,p);ProMetric("Kayıt",history.size.toString(),p)}})}
                    item{ProPanel(p){ProHeading("Gelişim geçmişi","Aynı tür ve alan · ölçülen netler",p);ProTrend(history,p,reduceMotion,onExam)}}
                    item{ProPair(wide,p,{ProPanel(p){ProHeading("Doğru / yanlış / boş","Seçili dönem toplamı",p);profile?.let{r->val total=(r.correct+r.wrong+r.blank).coerceAtLeast(1);ProBar("Doğru",r.correct.toDouble()/total,r.correct.toString(),p,p.gain,reduceMotion);ProBar("Yanlış",r.wrong.toDouble()/total,r.wrong.toString(),p,p.loss,reduceMotion);ProBar("Boş",r.blank.toDouble()/total,r.blank.toString(),p,p.muted,reduceMotion)}}},{ProPanel(p){ProHeading("İstikrar & hız","Normalize net oranı",p);ProMetric("Sapma",fmt(profile?.sampleDeviation),p);ProMetric("Eğim",signed(profile?.slopePerExam),p);ProMetric("Süreli deneme",(profile?.timedCount?:0).toString(),p);Text("— = veri yetersiz",color=p.muted,fontSize=11.sp)}})}
                }
                item{ProPanel(p){ProHeading("Hedef ve yerleştirme","Mevcut hedef ayarları ve YÖK Atlas verileri.",p);Button(onClick=onDetails){Text("Hedef ve ayrıntılı istatistikler")}}}
            }
        }
    }
}
