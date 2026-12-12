package com.denemelab.preview

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests the actual launcher activity rather than only isolated composables. */
@RunWith(AndroidJUnit4::class)
class ProNavigationDeviceTest {
    @get:Rule val compose=createAndroidComposeRule<PremiumActivity>()
    @Test fun allFiveDestinationsAndNativeEntryAreReachable() {
        compose.waitUntil(30000){compose.onAllNodesWithTag("nav_0").fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithTag("nav_1").performClick()
        compose.onNodeWithTag("pro_archive").assertExists()
        compose.onNodeWithTag("nav_2").performClick()
        compose.onNodeWithTag("pro_analysis").assertExists()
        compose.onNodeWithTag("nav_3").performClick()
        compose.onNodeWithTag("pro_statistics").assertExists()
        compose.onNodeWithTag("nav_4").performClick()
        compose.onNodeWithTag("nav_4").assertIsSelected()
        compose.waitForIdle()
        QaScreenshots.capture("qa-pro-question-bank.png")
        compose.onNodeWithTag("nav_0").performClick()
        compose.onNodeWithTag("pro_home").assertExists()
        compose.onNodeWithText("Deneme ekle",ignoreCase=true).performClick()
        compose.onNodeWithTag("exam_save").assertExists()
        QaScreenshots.capture("qa-pro-native-entry.png")
    }
}
