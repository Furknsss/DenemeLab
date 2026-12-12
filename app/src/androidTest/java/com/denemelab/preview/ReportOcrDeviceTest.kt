package com.denemelab.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** Synthetic documents rendered as pixels; no parser or recognizer mocking. */
internal object DeviceReportFixtures {
    val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    val rows = listOf("345 YDT DENEME", "Yabancı Dil 80 70 6")
    private fun file(suffix: String): File {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        return File.createTempFile("qa-report-", suffix, dir)
    }
    fun uri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    private fun draw(canvas: Canvas, lines: List<String>, textSize: Float, background: Int = Color.WHITE) {
        canvas.drawColor(background)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            this.textSize = textSize
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        lines.forEachIndexed { i, text -> canvas.drawText(text, textSize, textSize * (2 + i * 2), paint) }
    }
    fun perspectivePhoto(): File {
        val raw=Bitmap.createBitmap(1000,700,Bitmap.Config.ARGB_8888)
        draw(Canvas(raw), rows, 44f)
        val image=Bitmap.createBitmap(1600,1100,Bitmap.Config.ARGB_8888)
        val matrix=Matrix().apply { setPolyToPoly(floatArrayOf(0f,0f,1000f,0f,1000f,700f,0f,700f),0,
            floatArrayOf(260f,150f,1280f,100f,1400f,950f,180f,900f),0,4) }
        return try {
            Canvas(image).apply { drawColor(Color.DKGRAY); drawBitmap(raw,matrix,Paint(Paint.FILTER_BITMAP_FLAG)) }
            file(".jpg").also { output -> output.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG,90,it)) } }
        } finally { raw.recycle(); image.recycle() }
    }
    fun photo(lines: List<String> = rows, angle: Float = 0f, background: Int = Color.WHITE): File {
        val raw = Bitmap.createBitmap(1600, maxOf(1000, 124*(lines.size+1)), Bitmap.Config.ARGB_8888)
        draw(Canvas(raw), lines, 62f, background)
        val image = if (angle == 0f) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height,
            Matrix().apply { setRotate(angle) }, true)
        return try {
            file(".jpg").also { output ->
                output.outputStream().use { check(image.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            }
        } finally {
            if (image !== raw) image.recycle()
            raw.recycle()
        }
    }
    fun pdf(pages: List<List<String>> = listOf(rows)): File {
        val document = PdfDocument()
        return try {
            pages.forEachIndexed { index, lines ->
                val page = document.startPage(PdfDocument.PageInfo.Builder(800, 500, index + 1).create())
                draw(page.canvas, lines, 31f)
                document.finishPage(page)
            }
            file(".pdf").also { target -> target.outputStream().use { document.writeTo(it) } }
        } finally { document.close() }
    }
    fun corrupt(): File = file(".jpg").apply { writeText("not a JPEG") }
}

@RunWith(AndroidJUnit4::class)
class ReportOcrDeviceTest {
    private fun scan(file: File, crop:ReportCrop?=null): ReportResult = try {
        runBlocking { withTimeout(90_000) { ExamReportScanner.recognize(DeviceReportFixtures.context, DeviceReportFixtures.uri(file),crop) } }
    } finally { file.delete() }

    private fun assertYdt(result: ReportResult) {
        assertEquals(result.rawText, "YDT", result.detectedExamType)
        assertEquals(result.rawText, 70 to 6, result.counts["ydt_dil"])
        assertEquals(1, result.foundCount)
        assertEquals(68.5, ExamRules.net(70, 6), 0.001)
    }

    @Test fun actualJpegRecognizesExactYdtCounts() = assertYdt(scan(DeviceReportFixtures.photo()))
    @Test fun actualSidewaysJpegRecognizesExactCounts() = assertYdt(scan(DeviceReportFixtures.photo(angle = 90f)))
    @Test fun actualUpsideDownJpegRecognizesExactCounts() = assertYdt(scan(DeviceReportFixtures.photo(angle = 180f)))
    @Test fun actualLowContrastPaperRecognizesExactCounts() = assertYdt(scan(DeviceReportFixtures.photo(background = Color.LTGRAY)))
    @Test fun actualPdfRendersAndRecognizesExactCounts() = assertYdt(scan(DeviceReportFixtures.pdf()))
    @Test fun actualPerspectivePhotoPreservesScores() = assertYdt(scan(DeviceReportFixtures.perspectivePhoto()))
    @Test fun actualManualCropReadsOnlySelectedRegion() = assertYdt(scan(DeviceReportFixtures.photo(),ReportCrop(bottom=.6f)))
    @Test fun actualReorderedColumnsPreserveExactCounts() = assertYdt(scan(DeviceReportFixtures.photo(listOf("345 YDT DENEME", "Ders Soru Bos Dogru Yanlis", "Yabancı Dil 80 4 70 6"))))
    @Test fun actualFourGroupTytUsesKnownGroups() {
        val r=scan(DeviceReportFixtures.photo(listOf("OZDEBIR TYT DENEME", "Türkçe 40 30 5", "Sosyal Bilimler 20 15 3", "Temel Matematik 40 24 6", "Fen Bilimleri 20 12 5")))
        assertEquals(4,r.foundCount)
        assertEquals(24 to 6,r.counts["tyt_matematik"])
    }

    @Test fun blankImageDoesNotInventScores() {
        assertTrue(scan(DeviceReportFixtures.photo(lines = emptyList())).counts.isEmpty())
    }
    @Test fun corruptJpegFailsWithoutProducingScores() {
        assertTrue(runCatching { scan(DeviceReportFixtures.corrupt()) }.exceptionOrNull() is IOException)
    }
    @Test fun conflictingPdfPagesAreNotMerged() {
        val result = scan(DeviceReportFixtures.pdf(listOf(DeviceReportFixtures.rows,
            listOf("345 YDT DENEME", "Yabancı Dil 80 60 10"))))
        assertTrue(result.counts["ydt_dil"] in listOf(70 to 6, 60 to 10))
        assertTrue(result.warnings.any { it.contains("PDF sayfalarında çelişen") })
    }
}
