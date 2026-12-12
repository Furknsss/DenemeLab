package com.denemelab.preview

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ProWorkspaceDeviceTest {
    @get:Rule val compose=createComposeRule()
    private val sample=(1..10).map { i ->
        val parts=ExamStructure.tyt.mapIndexed { j,t -> SubjectScore(t.key,t.title,t.questions,(t.questions*(.56+i*.023)).toInt(),if(j==0)4 else 2) }
        val e=ExamRecord(i.toLong(),"Test deneme "+i,"Genel","TYT","",parts.sumOf{it.correct},parts.sumOf{it.wrong},parts.sumOf{it.blank},1700000000000L+i*86400000L,
            parts=parts,publisher=if(i%2==0)"3D" else "Bilgi Sarmal",durationSeconds=7200+i*50,
            difficulty=if(i%2==0)"Orta" else "Zor",
            topicIssues=listOf(ExamTopicIssue("tyt_turkce","Türkçe","Paragraf","Yanlış",2)))
        e
    }
    private fun capture(name:String) {
        val bitmap=InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: error("Ekran görüntüsü alınamadı")
        try { File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir,name).outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))} }
        finally{bitmap.recycle()}
    }
    @Test fun realWorkspaceThemesTabsAndEvidence() {
        compose.setContent {
            var appearance by remember{mutableStateOf(ProAppearance.BLACK)}
            var category by remember{mutableStateOf("Genel")}
            ProAnalysisScreen(sample,category,{category=it},appearance,{appearance=it},true,{},{})
        }
        compose.waitUntil(30000){compose.onAllNodesWithText("SON DENEME").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText("Performans merkezi").assertIsDisplayed()
        capture("qa-pro-black.png")
        compose.onNodeWithTag("pro_theme").performClick()
        compose.onNodeWithText("Beyaz").performClick()
        compose.onNodeWithText("Beyaz").assertIsDisplayed()
        capture("qa-pro-white.png")
        compose.onNodeWithTag("pro_theme").performClick()
        compose.onNodeWithText("Grafit").performClick()
        capture("qa-pro-graphite.png")
        compose.onNodeWithText("Konular").performClick()
        compose.onNodeWithText("Net kazanım senaryosu").assertExists()
        capture("qa-pro-topics.png")
        compose.onNodeWithText("Karşılaştır").performClick()
        compose.onNodeWithText("İki deneme karşılaştır").assertExists()
        capture("qa-pro-compare.png")
        compose.onNodeWithText("Laboratuvar").performClick()
        compose.onNodeWithText("İstatistik laboratuvarı").assertExists()
        capture("qa-pro-lab.png")
    }
}
