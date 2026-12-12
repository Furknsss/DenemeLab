package com.denemelab.preview

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Production Compose entry screen, production ML Kit engine, real document URI. */
@RunWith(AndroidJUnit4::class)
class ReportImportScreenDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun photoRequiresReviewBeforeSaveAndSubmitsExactCounts() {
        val file = DeviceReportFixtures.photo()
        var submitted: ExamEntrySubmission? = null
        try {
            compose.setContent {
                MaterialTheme {
                    ExamEntryV3(publishers = emptyList(), isSaving = false,
                        initialPhotoUri = DeviceReportFixtures.uri(file),
                        onDismiss = {}, onSave = { submitted = it })
                }
            }
            compose.waitUntil(90_000) {
                compose.onAllNodesWithText("1/1 ders OCR ile algılandı", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("exam_save").assertIsNotEnabled()
            compose.onNodeWithTag("ocr_review_checkbox").performScrollTo().assertIsOff()
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            if (screenshot != null) {
                try {
                    File(DeviceReportFixtures.context.filesDir, "qa-ocr-review.png").outputStream().use {
                        screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                } finally { screenshot.recycle() }
            }
            compose.onNodeWithTag("ocr_review_checkbox").performClick().assertIsOn()
            compose.onNodeWithTag("exam_save").assertIsEnabled().performClick()
            compose.runOnIdle {
                val record = requireNotNull(submitted).exam
                assertEquals("YDT", record.examType)
                assertEquals(70, record.correct)
                assertEquals(6, record.wrong)
                assertEquals(4, record.blank)
                assertEquals("Belge OCR + kullanıcı onayı", record.source)
            }
        } finally { file.delete() }
    }

    @Test fun restoredDraftRequiresFreshApproval() {
        val file=DeviceReportFixtures.photo()
        try {
            val restoration=StateRestorationTester(compose)
            restoration.setContent {
                MaterialTheme {
                    ExamEntryV3(publishers=emptyList(),isSaving=false,initialPhotoUri=DeviceReportFixtures.uri(file),onDismiss={},onSave={})
                }
            }
            fun waitForReport() {
                compose.waitUntil(90_000) {
                    compose.onAllNodesWithText("1/1 ders OCR ile algılandı",substring=true).fetchSemanticsNodes().isNotEmpty()
                }
            }
            waitForReport()
            compose.onNodeWithTag("ocr_review_checkbox").performScrollTo().performClick().assertIsOn()
            restoration.emulateSavedInstanceStateRestore()
            waitForReport()
            compose.onNodeWithTag("ocr_review_checkbox").performScrollTo().assertIsOff()
            compose.onNodeWithTag("exam_save").assertIsNotEnabled()
        } finally { file.delete() }
    }
}
