package com.denemelab.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume

data class QuestionCrop(val number: Int, val page: Int, val image: String, val text: String,
    val topic: String = "", val subtopic: String = "")
private data class Anchor(val number: Int,val x: Int,val y: Int)

object BookletCropScanner {
    private val marker = Regex("""^\s*(\d{1,3})[.)]\s*(?:.*)$""")
    fun numbersAreExact(numbers: List<Int>, first: Int, count: Int): Boolean =
        numbers == (first until first + count).toList()

    suspend fun scan(context: Context, uri: Uri, firstPage: Int, lastPage: Int,
        firstNumber: Int, count: Int, columns: Int): List<QuestionCrop> = withContext(Dispatchers.IO) {
        require(firstPage > 0 && lastPage >= firstPage && lastPage - firstPage < 100)
        require(columns in 1..2 && count in 1..120 && firstNumber in 1..160 && firstNumber + count <= 161)
        val directory = File(context.filesDir, "question_evidence/" + UUID.randomUUID())
        check(directory.mkdirs()) { "Soru klasörü oluşturulamadı." }
        val pdf = File(directory, "booklet.pdf")
        try {
            (context.contentResolver.openInputStream(uri) ?: throw IOException("Kitapçık açılamadı.")).use { input ->
                pdf.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= 100L * 1024 * 1024) { "Kitapçık 100 MB sınırını aşıyor." }
                        output.write(buffer, 0, n)
                    }
                }
            }
            val descriptor = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val crops = mutableListOf<QuestionCrop>()
            try {
                PdfRenderer(descriptor).use { renderer ->
                    require(lastPage <= renderer.pageCount) { "Sayfa aralığı PDF sınırını aşıyor." }
                    for (pageIndex in firstPage - 1 until lastPage) {
                        renderer.openPage(pageIndex).use { page ->
                            val (w,h) = ExamReportScanner.pdfRenderSize(page.width,page.height)
                            val bitmap = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                            try {
                                bitmap.eraseColor(Color.WHITE)
                                page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val recognized = withContext(NonCancellable) {
                                    suspendCancellableCoroutine<Text> { cont ->
                                        recognizer.process(InputImage.fromBitmap(bitmap,0))
                                            .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                                            .addOnFailureListener { if (cont.isActive) cont.resumeWith(Result.failure(it)) }
                                            .addOnCanceledListener { cont.cancel() }
                                    }
                                }
                                val lines = recognized.textBlocks.flatMap { it.lines }
                                val anchors = lines.mapNotNull { line ->
                                    val rect = line.boundingBox ?: return@mapNotNull null
                                    val number = marker.matchEntire(line.text.trim())?.groupValues?.get(1)?.toIntOrNull()
                                        ?: return@mapNotNull null
                                    if (number !in firstNumber until firstNumber + count) return@mapNotNull null
                                    val column = if (columns == 2 && rect.left >= w / 2) 1 else 0
                                    val left = column * w / columns
                                    if (rect.left - left > (w / columns) * .23 || rect.top < h * .035 || rect.top > h * .96)
                                        return@mapNotNull null
                                    Anchor(number,rect.left,rect.top)
                                }
                                for (column in 0 until columns) {
                                    val left = column * w / columns
                                    val right = (column + 1) * w / columns
                                    val ordered = anchors.filter { it.x in left until right }.sortedBy { it.y }
                                    for ((index,anchor) in ordered.withIndex()) {
                                        val top = (anchor.y - 10).coerceAtLeast(0)
                                        val bottom = (ordered.getOrNull(index+1)?.y?.minus(10) ?: h).coerceIn(top+1,h)
                                        val crop = Bitmap.createBitmap(bitmap,left,top,right-left,bottom-top)
                                        val file = File(directory,"p" + (pageIndex+1) + "_c" + column + "_q" + anchor.number + ".png")
                                        try {
                                            file.outputStream().use { check(crop.compress(Bitmap.CompressFormat.PNG,100,it)) }
                                        } finally { if (crop !== bitmap) crop.recycle() }
                                        val questionText = lines.filter { line ->
                                            val rect = line.boundingBox
                                            rect != null && rect.centerX() in left until right && rect.centerY() in top until bottom
                                        }.joinToString("\n") { it.text }
                                        crops.add(QuestionCrop(anchor.number,pageIndex+1,file.absolutePath,questionText))
                                    }
                                }
                            } finally { bitmap.recycle() }
                        }
                    }
                }
            } finally { recognizer.close() }
            require(numbersAreExact(crops.map { it.number },firstNumber,count)) {
                "Soru sırası eksik veya çakışıyor: " + crops.joinToString(", ") { it.number.toString() } +
                    ". Sayfa aralığını, ilk soru numarasını ve sütun sayısını kontrol et."
            }
            crops
        } catch (e: Throwable) {
            directory.deleteRecursively()
            throw e
        }
    }
}
