package com.denemelab.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.graphics.Matrix
import android.media.ExifInterface
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ScannedWord(val value: String, val centerX: Float, val centerY: Float)

data class ReportSourceRow(val lessonKey: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

data class ReportResult(
    val counts: Map<String, Pair<Int, Int>>,
    val topics: List<ExamTopicIssue>,
    val title: String,
    val warnings: List<String>,
    val rawText: String,
    val outcomes: List<TopicOutcome> = emptyList(),
    val detectedExamType: String = "TYT",
    val detectedTrack: String = "",
    val detectedPublisher: String = "",
    val conflictingSubjectKeys: Set<String> = emptySet(),
    val conflictingTopicIdentities: Set<String> = emptySet(),
    val sourceRows: List<ReportSourceRow> = emptyList(),
    val sourceAspectRatio: Float = 0f
) {
    val foundCount: Int get() = counts.size
}

/**
 * ML Kit OCR runs on the Android device. No exam report, school, name or
 * other personal data is transmitted to any proprietary model endpoint.
 * The parser is format-aware but never claims perfect transcription:
 * all OCR results must be reviewed before save.
 */
object ExamReportScanner {

    fun uprightWidth(bufferWidth: Int, bufferHeight: Int, rotationDegrees: Int): Int {
        val rot = ((rotationDegrees % 360) + 360) % 360
        return if (rot == 90 || rot == 270) {
            bufferHeight.coerceAtLeast(1)
        } else {
            bufferWidth.coerceAtLeast(1)
        }
    }

    /** Bound bitmap memory even for unusually tall or wide scanned pages. */
    fun pdfRenderSize(width: Int, height: Int): Pair<Int, Int> {
        val w = width.coerceAtLeast(1).toDouble()
        val h = height.coerceAtLeast(1).toDouble()
        val idealWidth = (w * 2.0).coerceIn(1600.0, 2400.0)
        val scale = minOf(idealWidth / w, 4096.0 / h, kotlin.math.sqrt(6_000_000.0 / (w * h)))
        return (w * scale).toInt().coerceAtLeast(1) to (h * scale).toInt().coerceAtLeast(1)
    }

    /**
     * Do not merge separate result sheets with conflicting subject counts or metadata.
     * OCR candidates remain user-reviewed; no fabricated certainty.
     */
    fun selectPdfCandidate(pages: List<ReportResult>, combined: ReportResult, truncated: Boolean): ReportResult {
        val nonempty = pages.filter { it.foundCount > 0 }
        val conflicting = nonempty.indices.any { i ->
            (i + 1 until nonempty.size).any { j ->
                val a = nonempty[i]
                val b = nonempty[j]
                a.detectedExamType != b.detectedExamType ||
                    (a.detectedTrack.isNotBlank() && b.detectedTrack.isNotBlank() && a.detectedTrack != b.detectedTrack) ||
                    (a.detectedPublisher.isNotBlank() && b.detectedPublisher.isNotBlank() && a.detectedPublisher != b.detectedPublisher) ||
                    a.counts.any { (key, value) -> b.counts[key]?.let { it != value } == true }
            }
        }
        // Separate score-bearing pages can be different students/exams even when keys do not overlap.
        // Never synthesize a multi-page score table without a verified shared document identity.
        val multipleScorePages = nonempty.size > 1
        val candidates = if (pages.size > 1) pages else pages + combined
        val best = candidates.maxWithOrNull(
            compareBy<ReportResult> { it.foundCount }.thenBy { it.outcomes.size }.thenBy { it.topics.size }
        ) ?: combined
        val extra = buildList {
            if (conflicting) add("PDF sayfalarında çelişen deneme sonuçları bulundu. Birleştirilmedi; seçilen sonucu kontrol et.")
            else if (multipleScorePages) add("Birden fazla sonuç sayfası var. Kimlik doğrulanamadığı için sayfalar birleştirilmedi.")
            else if (pages.size > 1) add("PDF sayfaları ayrı okundu; başka sayfalardaki konu satırlarını elle kontrol et.")
            if (truncated) add("PDF sayfa sınırı nedeniyle tüm sayfalar okunmadı. Sonucu kontrol et.")
        }
        return best.copy(warnings = (best.warnings + extra).distinct())
    }

    /** Power-of-two sample factor; image decoding is bounded before allocation. */
    fun photoSampleSize(width: Int, height: Int): Int {
        require(width > 0 && height > 0)
        var factor = 1
        while (true) {
            val w = (width.toLong() + factor - 1) / factor
            val h = (height.toLong() + factor - 1) / factor
            if (maxOf(w, h) <= 4096L && w * h <= 6_000_000L) return factor
            factor *= 2
        }
    }

    private fun decodeUprightPhoto(context: Context, uri: Uri): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        (resolver.openInputStream(uri) ?: throw IOException("Fotoğraf açılamadı.")).use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Fotoğraf biçimi okunamadı.")
        val orientation = runCatching {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val options = BitmapFactory.Options().apply {
            inSampleSize = photoSampleSize(bounds.outWidth, bounds.outHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Fotoğraf çözümlenemedi.")
        val transform = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> transform.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> transform.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> transform.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { transform.setRotate(90f); transform.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> transform.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { transform.setRotate(270f); transform.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> transform.setRotate(270f)
        }
        if (transform.isIdentity) return decoded
        return try {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, transform, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } catch (e: Throwable) {
            decoded.recycle()
            throw e
        }
    }

    /** A second pass recovers faint text; the original remains the source of truth. */
    private fun enhanced(bitmap: Bitmap): Bitmap {
        val scale = minOf(2.0, 4096.0 / maxOf(bitmap.width,bitmap.height),
            kotlin.math.sqrt(6_000_000.0 / (bitmap.width.toDouble()*bitmap.height)))
        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val output = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(output)
        val matrix = android.graphics.ColorMatrix().apply { setSaturation(0f) }
        matrix.postConcat(android.graphics.ColorMatrix(floatArrayOf(
            1.65f,0f,0f,0f,-55f, 0f,1.65f,0f,0f,-55f,
            0f,0f,1.65f,0f,-55f, 0f,0f,0f,1f,0f)))
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(matrix)
        }
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap,null,android.graphics.Rect(0,0,w,h),paint)
        return output
    }

    /** Merge only independent agreeing readings, never choose conflicting counts by OCR length. */
    fun reconcilePasses(original: ReportResult, alternative: ReportResult): ReportResult {
        // A textless first pass has no meaningful schema; allow the useful pass to supply it.
        if (original.foundCount == 0 && original.conflictingSubjectKeys.isEmpty() && original.rawText.isBlank() && alternative.foundCount > 0) {
            return alternative.copy(warnings = (alternative.warnings + "İlk OCR geçişinde yazı bulunamadı; ikinci okuma kullanıldı.").distinct())
        }
        if (original.detectedExamType != alternative.detectedExamType ||
            (original.detectedTrack.isNotBlank() && alternative.detectedTrack.isNotBlank() &&
                original.detectedTrack != alternative.detectedTrack)) {
            return original.copy(warnings=(original.warnings+"OCR geçişlerinde sınav türü uyuşmuyor. Kontrol et.").distinct())
        }
        val counts = linkedMapOf<String,Pair<Int,Int>>()
        val conflicts = (original.conflictingSubjectKeys + alternative.conflictingSubjectKeys).toMutableSet()
        val groupKeys = setOf("tyt_sosyal","tyt_matematik","tyt_fen")
        val mixed = original.detectedExamType == "TYT" &&
            original.counts.keys.any { it in groupKeys } != alternative.counts.keys.any { it in groupKeys }
        if (mixed) return (if (original.foundCount >= alternative.foundCount) original else alternative).let {
            it.copy(warnings=(it.warnings+"OCR geçişlerinde ders ayrıntı düzeyi farklı; ayrı tablolar birleştirilmedi.").distinct())
        }
        for (key in original.counts.keys + alternative.counts.keys) {
            if (key in conflicts) continue
            val a=original.counts[key];val b=alternative.counts[key]
            if(a!=null && b!=null && a!=b) conflicts.add(key)
            else (a?:b)?.let { counts[key]=it }
        }
        val templates = if (original.detectedExamType=="TYT" && counts.keys.any { it in groupKeys })
            ExamStructure.tyt else ExamStructure.subjectsForEntry(original.detectedExamType,original.detectedTrack.ifBlank { alternative.detectedTrack })
        val parts=templates.mapNotNull { t -> counts[t.key]?.let { SubjectScore(t.key,t.title,t.questions,it.first,it.second) } }
        val topicConflicts = (original.conflictingTopicIdentities + alternative.conflictingTopicIdentities).toMutableSet()
        val outcomes = (original.outcomes+alternative.outcomes)
            .groupBy { TopicAnalyticsV3.identity(it.lessonKey,it.topic) }.mapNotNull { (identity, candidates) ->
                if (candidates.map { Triple(it.correct,it.wrong,it.blank) }.distinct().size > 1) topicConflicts.add(identity)
                if (identity in topicConflicts) null else candidates.first()
            }
        val valid = TopicAnalyticsV3.filterValidOutcomesPerLesson(outcomes,parts)
        val issues=valid.flatMap { o -> buildList {
            if(o.wrong>0) add(ExamTopicIssue(o.lessonKey,o.lessonName,o.topic,"Yanlış",o.wrong,provenance="Belge OCR"))
            if(o.blank>0) add(ExamTopicIssue(o.lessonKey,o.lessonName,o.topic,"Boş",o.blank,provenance="Belge OCR"))
        } }
        val warnings = buildList {
            if(conflicts.isNotEmpty()) add("Çelişen dersler okunmuş sayılmadı: "+conflicts.joinToString())
            val missing=templates.filterNot { counts.containsKey(it.key) }
            if(missing.isNotEmpty()) add("Eksik dersler: "+missing.joinToString { it.title })
            val unknownWrong=parts.sumOf { it.wrong }-issues.filter { it.kind=="Yanlış" }.sumOf { it.count }
            val unknownBlank=parts.sumOf { it.blank }-issues.filter { it.kind=="Boş" }.sumOf { it.count }
            if(unknownWrong>0 || unknownBlank>0) add("Konu etiketi eksik: "+unknownWrong+" yanlış, "+unknownBlank+" boş. Belgeden doğrula.")
            if(valid.size<outcomes.size) add("Bazı konu toplamları ders toplamlarıyla uyuşmadı.")
            if(topicConflicts.isNotEmpty()) add("Çelişen konu satırları doğrulanmadan analiz verisine eklenmedi.")
        }
        return original.copy(counts=counts,topics=issues,outcomes=valid,warnings=(original.warnings+alternative.warnings+warnings).distinct(),
            title=original.title.ifBlank { alternative.title },detectedTrack=original.detectedTrack.ifBlank { alternative.detectedTrack },
            detectedPublisher=original.detectedPublisher.ifBlank { alternative.detectedPublisher },
            conflictingSubjectKeys=conflicts.toSet(), conflictingTopicIdentities=topicConflicts.toSet())
    }

    private suspend fun parseEnhanced(recognizer: TextRecognizer, bitmap: Bitmap, original: ReportResult): ReportResult {
        val improved=enhanced(bitmap)
        return try {
            val text=processImage(recognizer,InputImage.fromBitmap(improved,0))
            reconcilePasses(original,ReportTableParser.parse(text.text,extractWords(text,0f),improved.width))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            original.copy(warnings = (original.warnings + "İkinci OCR geçişi tamamlanamadı; ilk okuma korundu.").distinct())
        } finally { improved.recycle() }
    }

    private fun needsRecovery(result: ReportResult): Boolean {
        val grouped = result.counts.keys.any { it in setOf("tyt_sosyal", "tyt_matematik", "tyt_fen") }
        val expected = if (result.detectedExamType == "TYT" && grouped) ExamStructure.tyt else
            ExamStructure.subjectsForEntry(result.detectedExamType, result.detectedTrack)
        return result.foundCount < expected.size || result.warnings.any { it.contains("Konu etiketi eksik") }
    }

    /** Overlapping horizontal strips recover small text while retaining full table width. */
    private suspend fun recoverRegions(recognizer: TextRecognizer, bitmap: Bitmap, original: ReportResult, decoder: BitmapRegionDecoder? = null): ReportResult = try {
        recoverRegionsInternal(recognizer,bitmap,original,decoder)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        original.copy(warnings=(original.warnings+"Bölgesel okuma tamamlanamadı; önceki sonuç korundu.").distinct())
    }

    private suspend fun recoverRegionsInternal(recognizer: TextRecognizer, bitmap: Bitmap, original: ReportResult, decoder: BitmapRegionDecoder?): ReportResult {
        if (bitmap.height < 600 || !needsRecovery(original)) return original
        val allWords = mutableListOf<ScannedWord>()
        val raw = StringBuilder(original.rawText)
        val h = bitmap.height
        val overlap = (h * .08).toInt()
        for (i in 0..2) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val start = (i*h/3-overlap).coerceAtLeast(0)
            val end = ((i+1)*h/3+overlap).coerceAtMost(h)
            val crop = if (decoder != null) {
                val top=(start.toLong()*decoder.height/h).toInt()
                val bottom=((end.toLong()*decoder.height+h-1)/h).toInt().coerceIn(top+1,decoder.height)
                val options=BitmapFactory.Options().apply { inSampleSize=photoSampleSize(decoder.width,bottom-top); inPreferredConfig=Bitmap.Config.ARGB_8888 }
                decoder.decodeRegion(Rect(0,top,decoder.width,bottom),options) ?: Bitmap.createBitmap(bitmap,0,start,bitmap.width,end-start)
            } else Bitmap.createBitmap(bitmap,0,start,bitmap.width,end-start)
            try {
                val high = enhanced(crop)
                try {
                    val t = processImage(recognizer, InputImage.fromBitmap(high,0))
                    raw.append("\n").append(t.text)
                    val sx = bitmap.width.toFloat()/high.width
                    val sy = (end-start).toFloat()/high.height
                    for (word in extractWords(t,0f)) {
                        val x=word.centerX*sx; val y=word.centerY*sy+start
                        // Each overlap has a single owning strip; avoid duplicating the same row.
                        if (y >= i*h/3f && (i==2 || y < (i+1)*h/3f)) allWords.add(ScannedWord(word.value,x,y))
                    }
                } finally { if (high !== crop) high.recycle() }
            } finally { if (crop !== bitmap) crop.recycle() }
        }
        if (allWords.isEmpty()) return original
        val candidate = ReportTableParser.parse(raw.toString(),allWords,bitmap.width)
        if (candidate.foundCount == 0) return original
        val merged = reconcilePasses(original,candidate)
        return merged.copy(warnings=(merged.warnings+"Bölgesel OCR geçişi uygulandı; sonuçları kontrol et.").distinct())
    }

    @Suppress("DEPRECATION")
    private fun openUprightRegionDecoder(context: Context,uri:Uri,bitmap:Bitmap):BitmapRegionDecoder? = runCatching {
        val orientation=context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        if (orientation != ExifInterface.ORIENTATION_NORMAL && orientation != ExifInterface.ORIENTATION_UNDEFINED) return null
        context.contentResolver.openInputStream(uri)?.use { input ->
            BitmapRegionDecoder.newInstance(input,false)?.let { decoder ->
                val aspect=decoder.width.toDouble()/decoder.height
                if (kotlin.math.abs(aspect-bitmap.width.toDouble()/bitmap.height) > .02 || decoder.width<=bitmap.width && decoder.height<=bitmap.height) {
                    decoder.recycle(); null
                } else decoder
            }
        }
    }.getOrNull()

    suspend fun recognize(context: Context, uri: Uri, crop: ReportCrop? = null): ReportResult = withContext(Dispatchers.IO) {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        if (mime.equals("application/pdf", ignoreCase = true) ||
            uri.toString().lowercase(Locale.ROOT).endsWith(".pdf")
        ) {
            return@withContext recognizePdf(context, uri)
        }
        val upright = decodeUprightPhoto(context, uri)
        val cropRect = crop?.pixelRect(upright.width,upright.height)
        val bitmap = try { if (cropRect==null) upright else Bitmap.createBitmap(upright,cropRect.left,cropRect.top,cropRect.width(),cropRect.height()) }
            catch (ex:Throwable) { upright.recycle(); throw ex }
        try {
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val text = processImage(recognizer, InputImage.fromBitmap(bitmap, 0))
                val original=ReportTableParser.parse(text.text, extractWords(text, yOffset = 0f), bitmap.width)
                val quality = ReportPhotoPreparation.inspect(bitmap)
                var first = parseEnhanced(recognizer,bitmap,original)
                if (needsRecovery(first)) {
                    quality.paper?.let { paper ->
                        ReportPhotoPreparation.rectify(bitmap,paper)?.let { corrected ->
                            try {
                                val t = processImage(recognizer,InputImage.fromBitmap(corrected,0))
                                val candidate = ReportTableParser.parse(t.text,extractWords(t,0f),corrected.width)
                                if (candidate.foundCount > 0) {
                                    val previous = first
                                    first = (if (previous.foundCount == 0 && previous.conflictingSubjectKeys.isEmpty() && previous.conflictingTopicIdentities.isEmpty()) candidate else reconcilePasses(previous,candidate)).let { it.copy(warnings=(it.warnings+"Belge sınırı ve perspektif düzeltme geçişi uygulandı.").distinct()) }
                                }
                            } catch (ex: kotlinx.coroutines.CancellationException) {
                                throw ex
                            } catch (ex: Exception) {
                                first = first.copy(warnings=(first.warnings+"Perspektif okuması tamamlanamadı; önceki sonuç korundu.").distinct())
                            } finally { corrected.recycle() }
                        }
                    }
                    if (first.foundCount > 0) {
                        // Decode each original-resolution strip if EXIF requires no coordinate transform.
                        // Keep the bounded upright bitmap fallback for rotated/unsupported encodings.
                        val decoder = if (cropRect==null) openUprightRegionDecoder(context,uri,bitmap) else null
                        try { first = recoverRegions(recognizer,bitmap,first,decoder) }
                        finally { decoder?.recycle() }
                    }
                }
                val rows = sourceRows(text,first,bitmap.width,bitmap.height).map { row ->
                    if (cropRect==null) row else row.copy(
                        left=(cropRect.left+row.left*bitmap.width)/upright.width,
                        right=(cropRect.left+row.right*bitmap.width)/upright.width,
                        top=(cropRect.top+row.top*bitmap.height)/upright.height,
                        bottom=(cropRect.top+row.bottom*bitmap.height)/upright.height)
                }
                first = first.copy(warnings=(first.warnings+quality.warnings+if(cropRect!=null) listOf("Elle seçilen belge alanı okundu.") else emptyList()).distinct(),
                    sourceRows = rows,
                    sourceAspectRatio = upright.width.toFloat()/upright.height)
                if (first.foundCount > 0 || first.conflictingSubjectKeys.isNotEmpty()) return@withContext first
                // Missing EXIF or a sideways scan: try bounded alternate orientations only when no scores were found.
                var best = first.copy(sourceRows = emptyList(), sourceAspectRatio = 0f)
                for (angle in listOf(90f, 270f, 180f)) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { setRotate(angle) }, true)
                    val candidate = try {
                        val rotatedText = processImage(recognizer, InputImage.fromBitmap(rotated, 0))
                        val parsed = ReportTableParser.parse(rotatedText.text, extractWords(rotatedText, 0f), rotated.width)
                        if (parsed.foundCount > 0) parseEnhanced(recognizer, rotated, parsed) else parsed
                    } finally { if (rotated !== bitmap) rotated.recycle() }
                    if (candidate.foundCount > best.foundCount) best = candidate
                    if (best.foundCount > 0) break
                }
                if (best.foundCount > 0) best.copy(warnings = (best.warnings + "Belge yönü otomatik düzeltildi; sonuçları kontrol et.").distinct()) else best
            } finally {
                recognizer.close()
            }
        } finally {
            if(bitmap !== upright) bitmap.recycle()
            upright.recycle()
        }
    }

    suspend fun recognizePdf(
        context: Context,
        uri: Uri,
        maxPages: Int = 10
    ): ReportResult = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw IOException("PDF dosyası açılamadı.")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            pfd.use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    val pageLimit = min(renderer.pageCount, maxPages.coerceIn(1, 10))
                    if (pageLimit <= 0) {
                        return@withContext ReportTableParser.parse("", emptyList(), 1200)
                    }
                    val pageResults = mutableListOf<ReportResult>()
                    val combinedRaw = StringBuilder()
                    val combinedWords = mutableListOf<ScannedWord>()
                    var referenceWidth = 1600
                    var yOffset = 0f

                    for (pageIndex in 0 until pageLimit) {
                        renderer.openPage(pageIndex).use { page ->
                            val rawW = page.width.coerceAtLeast(1)
                            val rawH = page.height.coerceAtLeast(1)
                            val (targetW, targetH) = pdfRenderSize(rawW, rawH)
                            if (pageIndex == 0) {
                                referenceWidth = targetW
                            }
                            val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            try {
                                bitmap.eraseColor(Color.WHITE)
                                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val input = InputImage.fromBitmap(bitmap, 0)
                                val text = processImage(recognizer, input)
                                val pageWords = extractWords(text, yOffset = 0f)
                                val singlePageResult = ReportTableParser.parse(text.text, pageWords, targetW)
                                pageResults.add(recoverRegions(recognizer,bitmap,parseEnhanced(recognizer,bitmap,singlePageResult)))

                                if (text.text.isNotBlank()) {
                                    if (combinedRaw.isNotEmpty()) combinedRaw.append('\n')
                                    combinedRaw.append(text.text)
                                }
                                val widthScale = referenceWidth.toFloat() / targetW.toFloat()
                                pageWords.forEach { w ->
                                    combinedWords.add(
                                        ScannedWord(
                                            value = w.value,
                                            centerX = w.centerX * widthScale,
                                            centerY = w.centerY * widthScale + yOffset
                                        )
                                    )
                                }
                                yOffset += targetH * widthScale + 120f
                            } finally {
                                if (!bitmap.isRecycled) bitmap.recycle()
                            }
                        }
                    }

                    val combinedResult = ReportTableParser.parse(
                        combinedRaw.toString(),
                        combinedWords,
                        referenceWidth
                    )
                    selectPdfCandidate(pageResults, combinedResult, pageLimit < renderer.pageCount)
                }
            }
        } finally {
            recognizer.close()
        }
    }

    private suspend fun processImage(recognizer: TextRecognizer, image: InputImage): Text =
        withContext(NonCancellable) {
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { if (cont.isActive) cont.resume(it) }
                    .addOnFailureListener { if (cont.isActive) cont.resumeWith(Result.failure(it)) }
                    .addOnCanceledListener { cont.cancel() }
            }
        }

    private fun sourceRows(text: Text, result: ReportResult, width: Int, height: Int): List<ReportSourceRow> =
        text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val key = ReportTableParser.sourceSubjectKey(line.text,result) ?: return@mapNotNull null
            val b = line.boundingBox ?: return@mapNotNull null
            ReportSourceRow(key,(b.left.toFloat()/width).coerceIn(0f,1f),(b.top.toFloat()/height).coerceIn(0f,1f),
                (b.right.toFloat()/width).coerceIn(0f,1f),(b.bottom.toFloat()/height).coerceIn(0f,1f))
        }.distinct()

    private fun extractWords(text: Text, yOffset: Float): List<ScannedWord> =
        text.textBlocks.flatMap { b -> b.lines }.flatMap { l ->
            l.elements.mapNotNull { e ->
                val box = e.boundingBox ?: return@mapNotNull null
                ScannedWord(e.text, box.exactCenterX(), box.exactCenterY() + yOffset)
            }
        }
}

/**
 * Offline, deterministic interpretation of multi-publisher YKS (TYT / AYT / YDT) report sheets.
 * Supports 1-column and 2-column table layouts, TYT 10-subtest and 4-group tables,
 * AYT SAY/EA/SÖZ, and YDT 80-question tables.
 */
object ReportTableParser {
    private val normLocale = Locale.forLanguageTag("tr-TR")

    fun normalize(s: String): String = Normalizer.normalize(
        s.lowercase(normLocale).replace('ı', 'i'), Normalizer.Form.NFD
    ).replace(Regex("[\\u0300-\\u036f]"), "")
        .replace(Regex("[^a-z0-9]+"), " ").trim()
        .replace(Regex("\\s+"), " ")

    private data class Alias(
        val key: String,
        val label: String,
        val questions: Int,
        val names: List<String>
    )

    private val tytDetailedAliases = listOf(
        Alias("tyt_turkce", "Türkçe", 40, listOf("tyt turkce", "turkce")),
        Alias("tyt_tarih", "Tarih", 5, listOf("tyt tarih", "tarih 1", "tarih i", "tarih")),
        Alias("tyt_cografya", "Coğrafya", 5, listOf("tyt cografya", "cografya 1", "cografya i", "cografya")),
        Alias("tyt_felsefe", "Felsefe", 5, listOf("tyt felsefe", "felsefe")),
        Alias("tyt_din", "Din / Ek Felsefe", 5, listOf("din kul ve ahl bil", "din kulturu ve ahlak bilgisi", "din kul", "din kulturu", "din")),
        Alias("tyt_mat", "Matematik", 30, listOf("temel matematik 1", "matematik 1", "matematik i", "tyt matematik", "matematik")),
        Alias("tyt_geo", "Geometri", 10, listOf("tyt geometri", "geometri 1", "geometri")),
        Alias("tyt_fizik", "Fizik", 7, listOf("tyt fizik", "fizik 1", "fizik")),
        Alias("tyt_kimya", "Kimya", 7, listOf("tyt kimya", "kimya 1", "kimya")),
        Alias("tyt_biyoloji", "Biyoloji", 6, listOf("tyt biyoloji", "biyoloji 1", "biyoloji"))
    )

    private val tytFourGroupAliases = listOf(
        Alias("tyt_turkce", "Türkçe", 40, listOf("tyt turkce", "turkce")),
        Alias("tyt_sosyal", "Sosyal Bilimler", 20, listOf("tyt sosyal bilimler", "sosyal bilimler", "tyt sosyal", "sosyal")),
        Alias("tyt_matematik", "Temel Matematik", 40, listOf("tyt temel matematik", "temel matematik", "tyt matematik", "matematik")),
        Alias("tyt_fen", "Fen Bilimleri", 20, listOf("tyt fen bilimleri", "fen bilimleri", "tyt fen", "fen"))
    )

    private val aytSayAliases = listOf(
        Alias("ayt_mat", "Matematik", 40, listOf("ayt matematik", "matematik 2", "matematik ii", "ileri matematik", "matematik")),
        Alias("ayt_fiz", "Fizik", 14, listOf("ayt fizik", "fizik 2", "fizik ii", "fizik")),
        Alias("ayt_kim", "Kimya", 13, listOf("ayt kimya", "kimya 2", "kimya ii", "kimya")),
        Alias("ayt_biy", "Biyoloji", 13, listOf("ayt biyoloji", "biyoloji 2", "biyoloji ii", "biyoloji"))
    )

    private val aytEaAliases = listOf(
        Alias("ayt_mat", "Matematik", 40, listOf("ayt matematik", "matematik 2", "matematik ii", "ileri matematik", "matematik")),
        Alias("ayt_edeb", "Türk Dili ve Edebiyatı", 24, listOf("ayt turk dili ve edebiyati", "turk dili ve edebiyati", "turk dili edebiyati", "edebiyat")),
        Alias("ayt_tar1", "Tarih-1", 10, listOf("ayt tarih 1", "tarih 1", "tarih i", "tarih")),
        Alias("ayt_cog1", "Coğrafya-1", 6, listOf("ayt cografya 1", "cografya 1", "cografya i", "cografya"))
    )

    private val aytSozAliases = listOf(
        Alias("ayt_edeb", "Türk Dili ve Edebiyatı", 24, listOf("ayt turk dili ve edebiyati", "turk dili ve edebiyati", "turk dili edebiyati", "edebiyat")),
        Alias("ayt_tar1", "Tarih-1", 10, listOf("ayt tarih 1", "tarih 1", "tarih i")),
        Alias("ayt_cog1", "Coğrafya-1", 6, listOf("ayt cografya 1", "cografya 1", "cografya i")),
        Alias("ayt_tar2", "Tarih-2", 11, listOf("ayt tarih 2", "tarih 2", "tarih ii")),
        Alias("ayt_cog2", "Coğrafya-2", 11, listOf("ayt cografya 2", "cografya 2", "cografya ii")),
        Alias("ayt_fels", "Felsefe Grubu", 12, listOf("ayt felsefe grubu", "felsefe grubu", "felsefe")),
        Alias("ayt_din", "Din / Ek Felsefe", 6, listOf("ayt din kulturu", "din kul ve ahl bil", "din kulturu ve ahlak bilgisi", "din kulturu", "din kul", "din"))
    )

    private val ydtAliases = listOf(
        Alias("ydt_dil", "Yabancı Dil (YDT)", 80, listOf("yabanci dil ydt", "yabanci dil ingilizce", "yabanci dil", "ydt ingilizce", "ingilizce ydt", "ingilizce", "ydt", "dil"))
    )

    fun sourceSubjectKey(line: String, result: ReportResult): String? {
        val active = when(result.detectedExamType) {
            "YDT" -> ydtAliases
            "AYT" -> when(result.detectedTrack) { "EA" -> aytEaAliases; "SÖZ" -> aytSozAliases; else -> aytSayAliases }
            else -> if ((result.counts.keys + result.conflictingSubjectKeys).any { it in setOf("tyt_sosyal","tyt_matematik","tyt_fen") }) tytFourGroupAliases else tytDetailedAliases
        }
        val normalized = normalize(line)
        return active.flatMap { alias -> alias.names.map { it to alias.key } }.sortedByDescending { it.first.length }
            .firstOrNull { (name,_) -> normalized == name || normalized.startsWith("$name ") }?.second
    }

    private data class PublisherRule(val displayName: String, val tokens: List<String>, val allowYayinlariSuffix: Boolean)

    private val publisherRules = listOf(
        PublisherRule("3D", listOf("3d yayinlari", "3d"), allowYayinlariSuffix = true),
        PublisherRule("345", listOf("345 yayinlari", "ucdortbes", "uc dort bes", "3 4 5", "345"), allowYayinlariSuffix = true),
        PublisherRule("Özdebir", listOf("ozdebir"), allowYayinlariSuffix = false),
        PublisherRule("Bilgi Sarmal", listOf("bilgi sarmal", "bilgisarmal"), allowYayinlariSuffix = false),
        PublisherRule("Apotemi", listOf("apotemi"), allowYayinlariSuffix = false),
        PublisherRule("Limit", listOf("limit yayinlari", "limit"), allowYayinlariSuffix = true),
        PublisherRule("Palme", listOf("palme"), allowYayinlariSuffix = false),
        PublisherRule("TÖDER", listOf("toder"), allowYayinlariSuffix = false),
        PublisherRule("Toprak", listOf("toprak"), allowYayinlariSuffix = false),
        PublisherRule("Acil", listOf("acil yayinlari", "acil"), allowYayinlariSuffix = false),
        PublisherRule("Orijinal", listOf("orijinal"), allowYayinlariSuffix = false),
        PublisherRule("Paraf", listOf("paraf"), allowYayinlariSuffix = false),
        PublisherRule("Hız ve Renk", listOf("hiz ve renk"), allowYayinlariSuffix = false),
        PublisherRule("Aydın", listOf("aydin yayinlari", "aydin"), allowYayinlariSuffix = false),
        PublisherRule("Krallar Karması", listOf("krallar karmasi"), allowYayinlariSuffix = false),
        PublisherRule("EİS", listOf("eis yayinlari", "eis"), allowYayinlariSuffix = false),
        PublisherRule("Endemik", listOf("endemik"), allowYayinlariSuffix = false),
        PublisherRule("Çap", listOf("cap yayinlari", "cap"), allowYayinlariSuffix = false),
        PublisherRule("Barış", listOf("baris yayinlari", "baris"), allowYayinlariSuffix = false),
        PublisherRule("Metin", listOf("metin yayinlari", "metin"), allowYayinlariSuffix = false)
    )

    private val numbers = Regex("(\\d{1,3})\\s+(\\d{1,3})\\s+(\\d{1,3})(?:\\s|$)")
    private val topicNumbers = Regex("\\s+(\\d{1,3})\\s+(\\d{1,3})\\s+(\\d{1,3})\\s+(\\d{1,3})\\s*$")

    private fun sanitizeOcrDigits(input: String): String =
        input
            .replace(Regex("(?<=\\d)[oO]|(?<=\\s)[oO](?=\\d)|(?<=\\s)[oO](?=\\s+\\d)|(?<=\\d\\s)[oO](?=\\s|$)"), "0")
            .replace(Regex("(?<=\\d)[lI](?=\\d|\\s|$)"), "1")

    /**
     * Converts a TYT 4-group count map (`tyt_turkce`, `tyt_sosyal`, `tyt_matematik`, `tyt_fen`)
     * into the 10-subtest entry schema used by `ExamEntryV3` while preserving exact total
     * correct, wrong, blank, and net counts.
     */
    fun expandTytFourGroupToDetailed(counts: Map<String, Pair<Int, Int>>): Map<String, Pair<Int, Int>> {
        if (counts.keys.all { it in tytDetailedAliases.map(Alias::key) } && counts.size == 10) {
            return counts
        }
        val out = linkedMapOf<String, Pair<Int, Int>>()
        out["tyt_turkce"] = counts["tyt_turkce"] ?: (0 to 0)

        fun distribute(totalC: Int, totalW: Int, targets: List<Pair<String, Int>>) {
            var remC = totalC.coerceAtLeast(0)
            var remW = totalW.coerceAtLeast(0)
            for ((key, cap) in targets) {
                val c = min(remC, cap)
                remC -= c
                val w = min(remW, (cap - c).coerceAtLeast(0))
                remW -= w
                out[key] = c to w
            }
        }

        if ("tyt_sosyal" in counts) {
            val (c, w) = counts.getValue("tyt_sosyal")
            distribute(
                c, w,
                listOf("tyt_tarih" to 5, "tyt_cografya" to 5, "tyt_felsefe" to 5, "tyt_din" to 5)
            )
        } else {
            for (k in listOf("tyt_tarih", "tyt_cografya", "tyt_felsefe", "tyt_din")) {
                out[k] = counts[k] ?: (0 to 0)
            }
        }

        if ("tyt_matematik" in counts) {
            val (c, w) = counts.getValue("tyt_matematik")
            distribute(c, w, listOf("tyt_mat" to 30, "tyt_geo" to 10))
        } else {
            for (k in listOf("tyt_mat", "tyt_geo")) {
                out[k] = counts[k] ?: (0 to 0)
            }
        }

        if ("tyt_fen" in counts) {
            val (c, w) = counts.getValue("tyt_fen")
            distribute(c, w, listOf("tyt_fizik" to 7, "tyt_kimya" to 7, "tyt_biyoloji" to 6))
        } else {
            for (k in listOf("tyt_fizik", "tyt_kimya", "tyt_biyoloji")) {
                out[k] = counts[k] ?: (0 to 0)
            }
        }
        return out
    }

    /**
     * Testing accepts text without layout. Real scanner additionally creates
     * coordinate-grouped rows to reconstruct table cells recognized separately.
     */
    fun parse(raw: String, words: List<ScannedWord> = emptyList(), imageWidth: Int = 1000): ReportResult {
        val safeWidth = imageWidth.coerceAtLeast(1)
        val isTwoCol = words.isNotEmpty() && isTwoColumnLayout(words, safeWidth)

        val left: List<String>
        val right: List<String>
        if (words.isEmpty()) {
            val rawLines = raw.lines()
            left = rawLines
            right = rawLines
        } else if (isTwoCol) {
            val splitX = safeWidth * 0.505f
            left = clusterLines(words.filter { it.centerX < splitX }, safeWidth)
            right = clusterLines(words.filter { it.centerX >= splitX }, safeWidth)
        } else {
            val fullLines = clusterLines(words, safeWidth)
            left = fullLines
            right = fullLines
        }

        val allLinesForMeta = (raw.lines() + left + right).filter { it.isNotBlank() }
        val fullNormalized = normalize(allLinesForMeta.joinToString(" "))

        val detectedPublisher = detectPublisher(fullNormalized)
        val (detectedExamType, detectedTrack, activeAliases) = selectSchema(fullNormalized, left)

        val conflicts = mutableSetOf<String>()
        val counts = parseSubjectCounts(left, activeAliases, detectedExamType, conflicts)

        val title = extractTitle(raw, allLinesForMeta, detectedExamType, detectedPublisher)

        val warnings = mutableListOf<String>()
        if (counts.size != activeAliases.size) {
            warnings.add("${activeAliases.size - counts.size} alt ders güvenle okunamadı; kaydetmeden önce elle kontrol et.")
        }
        if (raw.isBlank() && words.isEmpty()) {
            warnings.add("Belgeden yazı okunamadı.")
        }

        if (conflicts.isNotEmpty()) warnings.add("Çelişen ders satırları: " + conflicts.joinToString() + ". Elle doğrula.")
        val topicIssues = mutableListOf<ExamTopicIssue>()
        val outcomeCandidates = mutableListOf<TopicOutcome>()
        var current = ""

        for (rawLine in right) {
            val line = sanitizeOcrDigits(rawLine)
            val lowered = normalize(line)
            val switched = if (detectedExamType == "TYT" && activeAliases.any { it.key == "tyt_sosyal" }) {
                when (lowered) {
                    "tyt sosyal", "tyt sosyal bilimler", "sosyal bilimler" -> "tyt_sosyal"
                    "tyt matematik", "temel matematik", "tyt temel matematik" -> "tyt_matematik"
                    "tyt fen", "tyt fen bilimleri", "fen bilimleri" -> "tyt_fen"
                    else -> when (val detailed = matchTopicHeader(lowered, detectedExamType)) {
                        "tyt_tarih", "tyt_cografya", "tyt_felsefe", "tyt_din" -> "tyt_sosyal"
                        "tyt_mat", "tyt_geo" -> "tyt_matematik"
                        "tyt_fizik", "tyt_kimya", "tyt_biyoloji" -> "tyt_fen"
                        else -> detailed
                    }
                }
            } else matchTopicHeader(lowered, detectedExamType)
            if (switched != null) {
                current = switched
                continue
            }
            if (current.isEmpty()) continue
            val m = topicNumbers.find(line) ?: continue
            if (line.substring(0,m.range.first).trimEnd().endsWith('-') || line.substring(0,m.range.first).trimEnd().endsWith('−')) continue
            val questionCount = m.groupValues[1].toIntOrNull() ?: continue
            val correctCount = m.groupValues[2].toIntOrNull() ?: continue
            val wrongCount = m.groupValues[3].toIntOrNull() ?: continue
            val blankCount = questionCount - correctCount - wrongCount
            val topic = line.substring(0, m.range.first).trim().trim('-', '·', '.')
            val alias = activeAliases.firstOrNull { it.key == current } ?: continue
            if (topic.length < 3 || topic.length > 175 ||
                questionCount !in 1..alias.questions ||
                correctCount < 0 || wrongCount < 0 || blankCount < 0
            ) continue
            val titleForLesson = alias.label
            outcomeCandidates.add(
                TopicOutcome(
                    current, titleForLesson, topic, correctCount, wrongCount, blankCount
                )
            )
            if (wrongCount > 0) {
                topicIssues.add(
                    ExamTopicIssue(
                        current, titleForLesson, topic, "Yanlış", wrongCount, "Belirtilmedi", "Belge OCR"
                    )
                )
            }
            if (blankCount > 0) {
                topicIssues.add(
                    ExamTopicIssue(
                        current, titleForLesson, topic, "Boş", blankCount, "Belirtilmedi", "Belge OCR"
                    )
                )
            }
        }

        // Deduplicate & bound topicIssues so they never inflate actual exam counts.
        val validTopics = topicIssues.groupBy { it.lessonKey }.flatMap { (key, candidates) ->
            val pair = counts[key] ?: return@flatMap emptyList()
            val alias = activeAliases.firstOrNull { it.key == key } ?: return@flatMap emptyList()
            val wrongLimit = pair.second
            val blankLimit = alias.questions - pair.first - pair.second
            var wrongUsed = 0
            var blankUsed = 0
            val seenIssue = mutableSetOf<String>()
            candidates.filter { issue ->
                val issueIdentity = "${issue.kind}|${TopicAnalyticsV3.identity(key, issue.topic)}"
                if (!seenIssue.add(issueIdentity)) {
                    false
                } else if (issue.kind == "Yanlış" && wrongUsed + issue.count <= wrongLimit) {
                    wrongUsed += issue.count
                    true
                } else if (issue.kind == "Boş" && blankUsed + issue.count <= blankLimit) {
                    blankUsed += issue.count
                    true
                } else {
                    false
                }
            }
        }
        if (validTopics.size < topicIssues.size) {
            warnings.add("Bazı konu satırları belirsiz olduğu için alınmadı; konuları kontrol et.")
        }

        // Only keep non-overlapping topic observations which can fit inside
        // the verified subject totals. Unknown OCR rows are not proof of success.
        val acceptedOutcomes = mutableListOf<TopicOutcome>()
        val conflictingTopicIdentities = mutableSetOf<String>()
        for ((key, candidates) in outcomeCandidates.groupBy { it.lessonKey }) {
            val totals = counts[key] ?: continue
            val alias = activeAliases.firstOrNull { it.key == key } ?: continue
            var usedCorrect = 0
            var usedWrong = 0
            var usedBlank = 0
            val seen = mutableSetOf<String>()
            val contradictory = candidates.groupBy { TopicAnalyticsV3.identity(key, it.topic) }
                .filterValues { rows -> rows.map { Triple(it.correct, it.wrong, it.blank) }.distinct().size > 1 }.keys
            conflictingTopicIdentities.addAll(contradictory)
            for (candidate in candidates) {
                val normalized = TopicAnalyticsV3.identity(key, candidate.topic)
                if (normalized in contradictory) continue
                if (!seen.add(normalized)) continue
                if (usedCorrect + candidate.correct > totals.first ||
                    usedWrong + candidate.wrong > totals.second ||
                    usedBlank + candidate.blank > alias.questions - totals.first - totals.second
                ) continue
                acceptedOutcomes.add(candidate)
                usedCorrect += candidate.correct
                usedWrong += candidate.wrong
                usedBlank += candidate.blank
            }
        }
        if (acceptedOutcomes.size < outcomeCandidates.size) {
            warnings.add("Bazı kazanım satırları çakıştığı için başarı verisine eklenmedi.")
        }

        return ReportResult(
            counts = counts,
            topics = acceptedOutcomes.flatMap { outcome ->
                buildList {
                    if (outcome.wrong > 0) add(ExamTopicIssue(outcome.lessonKey, outcome.lessonName, outcome.topic, "Yanlış", outcome.wrong, provenance = "Belge OCR"))
                    if (outcome.blank > 0) add(ExamTopicIssue(outcome.lessonKey, outcome.lessonName, outcome.topic, "Boş", outcome.blank, provenance = "Belge OCR"))
                }
            },
            title = title,
            warnings = warnings,
            rawText = raw,
            outcomes = acceptedOutcomes,
            detectedExamType = detectedExamType,
            detectedTrack = detectedTrack,
            detectedPublisher = detectedPublisher,
            conflictingSubjectKeys = conflicts.toSet(),
            conflictingTopicIdentities = conflictingTopicIdentities.toSet()
        )
    }

    private fun isTwoColumnLayout(words: List<ScannedWord>, width: Int): Boolean {
        val splitX = width * 0.505f
        val leftWords = words.filter { it.centerX < splitX }
        val rightWords = words.filter { it.centerX >= splitX }
        if (leftWords.isEmpty() || rightWords.isEmpty()) return false

        // In a 2-column report sheet, the left half already contains both lesson names AND their numbers,
        // while the right half starts with alphabetic topic/header words (not just numbers for the left column).
        val leftLines = clusterLines(leftWords, width)
        val leftHasCompleteSubjectRows = leftLines.any { line ->
            val norm = normalize( sanitizeOcrDigits(line) )
            numbers.containsMatchIn(norm)
        }
        val rightHasAlphabeticWords = rightWords.any { word ->
            normalize(word.value).any { it in 'a'..'z' }
        }
        return leftHasCompleteSubjectRows && rightHasAlphabeticWords
    }

    private fun clusterLines(subset: List<ScannedWord>, width: Int): List<String> {
        val tolerance = max(5f, width * 0.009f)
        val clusters = mutableListOf<MutableList<ScannedWord>>()
        subset.sortedBy { it.centerY }.forEach { word ->
            val last = clusters.lastOrNull()
            if (last != null && abs(last.map { it.centerY }.average() - word.centerY) <= tolerance) {
                last.add(word)
            } else {
                clusters.add(mutableListOf(word))
            }
        }
        return clusters.map { group ->
            group.sortedBy { it.centerX }.joinToString(" ") { it.value }
        }
    }

    private fun detectPublisher(fullNormalized: String): String {
        val words = fullNormalized.split(" ").filter { it.isNotBlank() }
        for (rule in publisherRules) {
            for (token in rule.tokens) {
                val tokenParts = token.split(" ")
                val matchIndex = findSubsequence(words, tokenParts)
                if (matchIndex >= 0) {
                    if (rule.allowYayinlariSuffix) {
                        val nextWord = words.getOrNull(matchIndex + tokenParts.size)
                        if (nextWord == "yayinlari" || token.endsWith("yayinlari")) {
                            return "${rule.displayName} Yayınları"
                        }
                    }
                    return rule.displayName
                }
            }
        }
        return ""
    }

    private fun findSubsequence(words: List<String>, target: List<String>): Int {
        if (target.isEmpty() || words.size < target.size) return -1
        for (i in 0..(words.size - target.size)) {
            var ok = true
            for (j in target.indices) {
                if (words[i + j] != target[j]) {
                    ok = false
                    break
                }
            }
            if (ok) return i
        }
        return -1
    }

    private fun selectSchema(
        fullNormalized: String,
        leftLines: List<String>
    ): Triple<String, String, List<Alias>> {
        val padded = " $fullNormalized "
        val hasYdtToken = padded.contains(" ydt ") || padded.contains(" yabanci dil ")
        val hasAytToken = padded.contains(" ayt ") ||
            padded.contains(" sayisal ") ||
            padded.contains(" esit agirlik ") ||
            padded.contains(" sozel ") ||
            padded.contains(" turk dili ve edebiyati ") ||
            padded.contains(" felsefe grubu ")

        if (hasYdtToken) {
            val ydtCounts = parseSubjectCounts(leftLines, ydtAliases, "YDT")
            if (ydtCounts.isNotEmpty()) {
                return Triple("YDT", "", ydtAliases)
            }
        }

        if (hasAytToken) {
            val sayCounts = parseSubjectCounts(leftLines, aytSayAliases, "AYT")
            val eaCounts = parseSubjectCounts(leftLines, aytEaAliases, "AYT")
            val sozCounts = parseSubjectCounts(leftLines, aytSozAliases, "AYT")

            val explicitTrack = when {
                padded.contains(" sayisal ") -> "SAY"
                padded.contains(" esit agirlik ") -> "EA"
                padded.contains(" sozel ") -> "SÖZ"
                else -> ""
            }
            return when (explicitTrack) {
                "SAY" -> Triple("AYT", "SAY", aytSayAliases)
                "EA" -> Triple("AYT", "EA", aytEaAliases)
                "SÖZ" -> Triple("AYT", "SÖZ", aytSozAliases)
                else -> {
                    when {
                        sozCounts.size >= 5 -> Triple("AYT", "SÖZ", aytSozAliases)
                        eaCounts.size > sayCounts.size && ("ayt_edeb" in eaCounts) -> Triple("AYT", "EA", aytEaAliases)
                        sayCounts.isNotEmpty() -> Triple("AYT", "SAY", aytSayAliases)
                        eaCounts.isNotEmpty() -> Triple("AYT", "EA", aytEaAliases)
                        else -> Triple("AYT", "SÖZ", aytSozAliases)
                    }
                }
            }
        }

        val detailedCounts = parseSubjectCounts(leftLines, tytDetailedAliases, "TYT")
        val fourGroupCounts = parseSubjectCounts(leftLines, tytFourGroupAliases, "TYT")
        val hasFourGroupDistinct = ("tyt_sosyal" in fourGroupCounts || "tyt_matematik" in fourGroupCounts || "tyt_fen" in fourGroupCounts)
        return if (hasFourGroupDistinct && detailedCounts.size < 5) {
            Triple("TYT", "", tytFourGroupAliases)
        } else {
            Triple("TYT", "", tytDetailedAliases)
        }
    }

    /** Column labels are evidence; do not assume that D/Y/B are always in the same order. */
    private fun scoreHeader(line: String): List<String>? {
        val words=normalize(line).replace("soru sayisi", "soru").split(' ')
        if (words.firstOrNull() !in setOf("ders","test","alt","soru","s","dogru","d","yanlis","y","bos","b")) return null
        val roles=words.mapNotNull { when(it) {
            "soru","s","ss" -> "n"
            "dogru","d" -> "c"
            "yanlis","y" -> "w"
            "bos","b" -> "b"
            "net","puan","yuzde","basari" -> "x"
            else -> null
        } }.dropLastWhile { it == "x" }
        if ("c" !in roles || "w" !in roles || ("n" !in roles && "b" !in roles)) return null
        if (roles.filter { it != "x" }.distinct().size != roles.count { it != "x" }) return null
        return roles
    }

    private fun numericSubjectLine(line:String):String = normalize(sanitizeOcrDigits(line)
        .replace(Regex("(?<![\\p{L}\\d])[-−]\\s*\\d+(?:[.,]\\d+)?")," invalid ")
        .replace(Regex("(?<!\\d)\\d+[.,]\\d+(?!\\d)")," decimal "))

    private fun parseSubjectCounts(
        lines: List<String>,
        aliases: List<Alias>,
        examType: String,
        conflicts: MutableSet<String> = mutableSetOf()
    ): LinkedHashMap<String, Pair<Int, Int>> {
        val isFourGroupTyt = examType == "TYT" && aliases.any { it.key == "tyt_sosyal" }
        val counts = linkedMapOf<String, Pair<Int, Int>>()
        var columnOrder=listOf("n","c","w")
        for (rawLine in lines) {
            val header = scoreHeader(rawLine)
            if (header != null) { columnOrder=header; continue }
            val normalized = numericSubjectLine(rawLine)
            if (normalized.isBlank()) continue
            if (normalized.contains("sec meli") || normalized.contains("secmeli")) continue
            if (normalized.startsWith("toplam") || normalized.startsWith("tyt toplam") || normalized.startsWith("ayt toplam") || normalized.startsWith("ydt toplam")) continue
            if (examType == "TYT" && !isFourGroupTyt) {
                // In 10-subtest TYT reports, "TYT Sosyal 20...", "TYT Matematik 40...", "TYT Fen 20..." are subtotal rows
                if (normalized.startsWith("tyt sosyal") ||
                    normalized.startsWith("tyt matematik") ||
                    normalized.startsWith("tyt fen")
                ) continue
            }
            for (alias in aliases) {
                if (alias.key in conflicts) continue
                val starts = alias.names.sortedByDescending { it.length }.firstOrNull {
                    normalized == it || normalized.startsWith("$it ")
                } ?: continue
                val tokens=normalized.removePrefix(starts).trim().split(' ')
                if (tokens.size < columnOrder.size) continue
                val values=mutableMapOf<String,Int>()
                var validRow=true
                for ((index,role) in columnOrder.withIndex()) {
                    if (role=="x") continue
                    val value=tokens[index].toIntOrNull()
                    if (value==null || value !in 0..120) { validRow=false; break }
                    values[role]=value
                }
                if (!validRow) continue
                val c=values["c"] ?: continue
                val w=values["w"] ?: continue
                val b=values["b"]
                val n=values["n"] ?: if(b!=null) c+w+b else continue
                if (n == alias.questions && c + w <= n && (b==null || c+w+b==n)) {
                    val previous = counts[alias.key]
                    if (previous != null && previous != (c to w)) {
                        counts.remove(alias.key)
                        conflicts.add(alias.key)
                    } else {
                        counts[alias.key] = c to w
                    }
                    break
                }
            }
        }
        return counts
    }

    private fun matchTopicHeader(lowered: String, examType: String): String? {
        if (lowered.isBlank()) return null
        if (lowered.contains("secmeli") || lowered.contains("sec meli")) return ""
        return when (examType) {
            "TYT" -> when {
                lowered == "tyt turkce" || lowered == "turkce" -> "tyt_turkce"
                lowered == "tyt sosyal" || lowered == "sosyal bilimler" -> ""
                lowered == "tyt matematik" || lowered == "temel matematik" -> ""
                lowered == "tyt fen" || lowered == "fen bilimleri" -> ""
                lowered == "tarih 1" || lowered == "tarih" || lowered == "tyt tarih" -> "tyt_tarih"
                lowered == "cografya 1" || lowered == "cografya" || lowered == "tyt cografya" -> "tyt_cografya"
                lowered == "felsefe" || lowered == "tyt felsefe" -> "tyt_felsefe"
                lowered.startsWith("din kul") || lowered == "din kulturu" || lowered == "tyt din" -> "tyt_din"
                lowered == "matematik 1" || lowered == "matematik" -> "tyt_mat"
                lowered == "geometri" || lowered == "tyt geometri" -> "tyt_geo"
                lowered == "fizik" || lowered == "tyt fizik" -> "tyt_fizik"
                lowered == "kimya" || lowered == "tyt kimya" -> "tyt_kimya"
                lowered == "biyoloji" || lowered == "tyt biyoloji" -> "tyt_biyoloji"
                else -> null
            }
            "AYT" -> when {
                lowered == "ayt matematik" || lowered == "matematik" || lowered == "matematik 2" -> "ayt_mat"
                lowered == "ayt fizik" || lowered == "fizik" || lowered == "fizik 2" -> "ayt_fiz"
                lowered == "ayt kimya" || lowered == "kimya" || lowered == "kimya 2" -> "ayt_kim"
                lowered == "ayt biyoloji" || lowered == "biyoloji" || lowered == "biyoloji 2" -> "ayt_biy"
                lowered == "ayt turk dili ve edebiyati" || lowered == "turk dili ve edebiyati" || lowered == "edebiyat" -> "ayt_edeb"
                lowered == "ayt tarih 1" || lowered == "tarih 1" -> "ayt_tar1"
                lowered == "ayt cografya 1" || lowered == "cografya 1" -> "ayt_cog1"
                lowered == "ayt tarih 2" || lowered == "tarih 2" -> "ayt_tar2"
                lowered == "ayt cografya 2" || lowered == "cografya 2" -> "ayt_cog2"
                lowered == "ayt felsefe grubu" || lowered == "felsefe grubu" || lowered == "felsefe" -> "ayt_fels"
                lowered.startsWith("din kul") || lowered == "ayt din kulturu" || lowered == "din kulturu" -> "ayt_din"
                else -> null
            }
            "YDT" -> when {
                lowered == "yabanci dil" || lowered == "yabanci dil ydt" || lowered == "ydt" || lowered == "ingilizce" -> "ydt_dil"
                else -> null
            }
            else -> null
        }
    }

    private fun extractTitle(
        raw: String,
        allLines: List<String>,
        examType: String,
        publisher: String
    ): String {
        val candidate = allLines.firstOrNull { line ->
            val hasType = line.contains("TYT", true) || line.contains("AYT", true) || line.contains("YDT", true)
            val hasMarker = line.contains("TG", true) || line.contains("SAYI", true) ||
                line.contains("DENEME", true) || line.contains("SONUÇ", true) || line.contains("SONUC", true)
            hasType && hasMarker
        }?.trim()?.take(90)
        if (!candidate.isNullOrBlank()) return candidate
        if (publisher.isNotBlank()) return "$publisher $examType Denemesi"
        return raw.lines().firstOrNull { it.isNotBlank() }?.trim()?.take(90).orEmpty()
    }
}
