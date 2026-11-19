package com.denemelab.preview

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure Android Canvas + Bitmap renderer (1080×1350 px portrait Instagram/WhatsApp report card)
 * in signature DenemeLab monochrome aesthetic (F20 / P1-2).
 */
object ShareCardRenderer {
    const val CARD_WIDTH = 1080
    const val CARD_HEIGHT = 1350

    private val COLOR_CANVAS = Color.parseColor("#F8F8F8")
    private val COLOR_SURFACE = Color.parseColor("#FFFFFF")
    private val COLOR_SUBTLE = Color.parseColor("#F2F2F2")
    private val COLOR_BORDER = Color.parseColor("#E6E6E6")
    private val COLOR_TRACK = Color.parseColor("#DCDCDC")
    private val COLOR_INK = Color.parseColor("#111111")
    private val COLOR_INK_SOFT = Color.parseColor("#2A2A2A")
    private val COLOR_BODY = Color.parseColor("#4A4A4A")
    private val COLOR_MUTED = Color.parseColor("#737373")

    fun renderExamCardBitmap(
        exam: ExamRecord,
        hideStudentName: Boolean = false,
        studentName: String = ""
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        drawBaseBackground(canvas)
        val displayStudent = if (hideStudentName) "" else studentName.trim()
        drawBrandHeader(
            canvas = canvas,
            subtitle = "DENEME SONUÇ KARTI",
            rightBadge = LocalData.date(exam.examDate),
            studentName = displayStudent
        )

        // Hero dark box (y: 190..540)
        val heroRect = RectF(64f, 190f, CARD_WIDTH - 64f, 540f)
        drawHeroBox(canvas, heroRect)

        val metaChips = buildList {
            add(exam.category.uppercase(Locale("tr", "TR")))
            val typeTrack = listOf(exam.examType, exam.track, exam.subject)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
            if (typeTrack.isNotBlank()) add(typeTrack)
            if (exam.publisher.isNotBlank()) add(exam.publisher)
        }.joinToString("  •  ")

        val metaPaint = textPaint(24f, Color.parseColor("#BDBDBD"), bold = true)
        canvas.drawText(
            ellipsize(metaChips, metaPaint, heroRect.width() - 96f),
            heroRect.left + 48f,
            heroRect.top + 64f,
            metaPaint
        )

        val titlePaint = textPaint(42f, Color.WHITE, bold = true)
        canvas.drawText(
            ellipsize(exam.name.ifBlank { "${exam.examType} Denemesi" }, titlePaint, heroRect.width() - 96f),
            heroRect.left + 48f,
            heroRect.top + 124f,
            titlePaint
        )

        val netValuePaint = textPaint(108f, Color.WHITE, bold = true)
        val netText = LocalData.net(exam.net)
        canvas.drawText(netText, heroRect.left + 48f, heroRect.top + 258f, netValuePaint)
        val netWidth = netValuePaint.measureText(netText)

        val netUnitPaint = textPaint(32f, Color.parseColor("#D0D0D0"), bold = true)
        canvas.drawText("NET", heroRect.left + 64f + netWidth, heroRect.top + 254f, netUnitPaint)

        // Right side D / Y / B summary inside hero
        val totalQ = (exam.correct + exam.wrong + exam.blank).coerceAtLeast(1)
        val statsPaint = textPaint(26f, Color.WHITE, bold = true, align = Paint.Align.RIGHT)
        val statsMutedPaint = textPaint(22f, Color.parseColor("#BDBDBD"), bold = false, align = Paint.Align.RIGHT)
        canvas.drawText(
            "${exam.correct} Doğru  ·  ${exam.wrong} Yanlış  ·  ${exam.blank} Boş",
            heroRect.right - 48f,
            heroRect.top + 314f,
            statsPaint
        )
        canvas.drawText(
            "$totalQ soru",
            heroRect.left + 48f,
            heroRect.top + 314f,
            textPaint(23f, Color.parseColor("#BDBDBD"), bold = false)
        )

        // Context pills row (Difficulty, Mood, Duration) at y: 566..636
        var pillX = 64f
        val pillY = 566f
        val contextPills = buildList {
            if (exam.difficulty.isNotBlank() && exam.difficulty != "Belirtilmedi") {
                add("Zorluk: ${exam.difficulty}")
            }
            if (exam.mood.isNotBlank()) {
                add("Mod: ${exam.mood}")
            }
            if (exam.durationSeconds > 0) {
                add("Süre: ${ExamChronometerLogic.formatShortDuration(exam.durationSeconds)}")
            }
            val lossRoom = exam.wrong * 1.25 + exam.blank
            add("Kayıp Alanı: +${LocalData.net(lossRoom)} net")
        }
        contextPills.forEach { pillText ->
            pillX = drawLightPill(canvas, pillX, pillY, pillText) + 16f
        }

        // Subject breakdown card (y: 664..1210)
        val bodyRect = RectF(64f, 664f, CARD_WIDTH - 64f, 1210f)
        drawSurfaceCard(canvas, bodyRect)

        val sectionHeaderPaint = textPaint(28f, COLOR_INK, bold = true)
        canvas.drawText("DERS BAZLI PERFORMANS", bodyRect.left + 44f, bodyRect.top + 60f, sectionHeaderPaint)

        val displaySubjects = buildExamSubjectRows(exam)
        if (displaySubjects.isEmpty()) {
            val emptyPaint = textPaint(25f, COLOR_MUTED, bold = false)
            canvas.drawText(
                "Bu deneme toplam doğru/yanlış/boş olarak kaydedildi.",
                bodyRect.left + 44f,
                bodyRect.top + 130f,
                emptyPaint
            )
            // Draw overall accuracy bar
            drawSubjectBarRow(
                canvas = canvas,
                left = bodyRect.left + 44f,
                right = bodyRect.right - 44f,
                top = bodyRect.top + 180f,
                title = "${exam.examType} Genel Toplam",
                detail = "${exam.correct} D · ${exam.wrong} Y · ${exam.blank} B",
                netText = "${LocalData.net(exam.net)} / $totalQ",
                fraction = (exam.net / totalQ.toDouble()).toFloat().coerceIn(0f, 1f)
            )
        } else {
            val maxRows = 6
            val rows = displaySubjects.take(maxRows)
            val startY = bodyRect.top + 105f
            val rowStep = 74f
            rows.forEachIndexed { idx, row ->
                val spentSec = row.fourth
                val timeSuffix = if (spentSec > 0) " · ${ExamChronometerLogic.formatShortDuration(spentSec)}" else ""
                drawSubjectBarRow(
                    canvas = canvas,
                    left = bodyRect.left + 44f,
                    right = bodyRect.right - 44f,
                    top = startY + idx * rowStep,
                    title = row.first,
                    detail = "${row.second}$timeSuffix",
                    netText = row.third,
                    fraction = row.fifth
                )
            }
        }

        drawFooter(canvas)
        return bitmap
    }

    fun renderProgressCardBitmap(
        exams: List<ExamRecord>,
        target: TargetRecord,
        estimate: YksYearEstimate?,
        studentName: String = ""
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(CARD_WIDTH, CARD_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        drawBaseBackground(canvas)

        val resolvedEstimate = estimate ?: run {
            val latestTyt = exams.filter { it.category == "Genel" && it.examType == "TYT" }
                .maxByOrNull { it.examDate }
            val scoreType = target.scoreType.ifBlank { "SAY" }
            val latestSecond = when (scoreType) {
                "TYT" -> null
                "DİL" -> exams.filter { it.category == "Genel" && it.examType == "YDT" }.maxByOrNull { it.examDate }
                else -> exams.filter { it.category == "Genel" && it.examType == "AYT" }.maxByOrNull { it.examDate }
            }
            val diploma = target.schoolGrade.replace(',', '.').toDoubleOrNull()
            YksScoreEngine.estimate(scoreType, latestTyt, latestSecond, diploma, target.brokenObp)
                .firstOrNull { it.year == 2026 }
        }

        drawBrandHeader(
            canvas = canvas,
            subtitle = "YKS GELİŞİM & HEDEF KARTI",
            rightBadge = "${exams.size} Kayıtlı Deneme",
            studentName = studentName.trim()
        )

        // Hero Box: YKS Placement Score + Rank Interval (y: 190..540)
        val heroRect = RectF(64f, 190f, CARD_WIDTH - 64f, 540f)
        drawHeroBox(canvas, heroRect)

        val scoreTypeLabel = resolvedEstimate?.scoreType ?: target.scoreType.ifBlank { "YKS" }
        val metaPaint = textPaint(24f, Color.parseColor("#BDBDBD"), bold = true)
        canvas.drawText(
            "2026 Y-YKS $scoreTypeLabel PROJEKSİYONU",
            heroRect.left + 48f,
            heroRect.top + 64f,
            metaPaint
        )

        if (resolvedEstimate != null) {
            val rankText = "#${formatRank(resolvedEstimate.minRank)} – #${formatRank(resolvedEstimate.maxRank)}"
            val rankPaint = textPaint(62f, Color.WHITE, bold = true)
            canvas.drawText(
                ellipsize(rankText, rankPaint, heroRect.width() - 96f),
                heroRect.left + 48f,
                heroRect.top + 156f,
                rankPaint
            )

            val scoreLinePaint = textPaint(30f, Color.parseColor("#E0E0E0"), bold = true)
            canvas.drawText(
                "Yerleştirme: ${formatScore(resolvedEstimate.placementScore)} puan   ·   Ham: ${formatScore(resolvedEstimate.rawScore)}",
                heroRect.left + 48f,
                heroRect.top + 225f,
                scoreLinePaint
            )

            val obpMode = if (target.brokenObp) "Kırık OBP ×0.06" else "Tam OBP ×0.12"
            val obpPaint = textPaint(24f, Color.parseColor("#B0B0B0"), bold = false)
            canvas.drawText(
                "OBP Katkısı: +${String.format(Locale("tr", "TR"), "%.1f", resolvedEstimate.obpContribution)} puan ($obpMode)",
                heroRect.left + 48f,
                heroRect.top + 280f,
                obpPaint
            )
        } else {
            val fallbackPaint = textPaint(44f, Color.WHITE, bold = true)
            canvas.drawText(
                "Deneme verisi birikiyor",
                heroRect.left + 48f,
                heroRect.top + 165f,
                fallbackPaint
            )
        }

        // Target University Box (y: 566..760)
        val targetRect = RectF(64f, 566f, CARD_WIDTH - 64f, 760f)
        drawSurfaceCard(canvas, targetRect)
        val targetHeaderPaint = textPaint(22f, COLOR_MUTED, bold = true)
        canvas.drawText("HEDEF ÜNİVERSİTE & BÖLÜM", targetRect.left + 44f, targetRect.top + 52f, targetHeaderPaint)

        val uniTitle = when {
            target.university.isNotBlank() && target.department.isNotBlank() ->
                "${target.university} · ${target.department}"
            target.university.isNotBlank() -> target.university
            target.department.isNotBlank() -> target.department
            else -> "Hedef üniversite henüz seçilmedi"
        }
        val uniPaint = textPaint(32f, COLOR_INK, bold = true)
        canvas.drawText(
            ellipsize(uniTitle, uniPaint, targetRect.width() - 88f),
            targetRect.left + 44f,
            targetRect.top + 106f,
            uniPaint
        )

        val targetSub = buildList {
            if (target.targetRank.isNotBlank()) add("Kişisel Hedef Sıralama: #${target.targetRank}")
            if (target.scoreType.isNotBlank()) add("Puan Türü: ${target.scoreType}")
            if (target.scholarship.isNotBlank() && target.scholarship != "null") add(target.scholarship)
        }.joinToString("  ·  ").ifBlank { "DenemeLab YÖK Atlas hedef takibi" }
        val targetSubPaint = textPaint(23f, COLOR_BODY, bold = false)
        canvas.drawText(
            ellipsize(targetSub, targetSubPaint, targetRect.width() - 88f),
            targetRect.left + 44f,
            targetRect.top + 154f,
            targetSubPaint
        )

        // Trend Curve Card (y: 786..1210)
        val trendRect = RectF(64f, 786f, CARD_WIDTH - 64f, 1210f)
        drawSurfaceCard(canvas, trendRect)

        val sortedExams = exams.sortedBy { it.examDate }
        val latestExam = sortedExams.lastOrNull()
        val comparable = if (latestExam != null) {
            sortedExams.filter { ExamRules.comparable(it, latestExam) }.takeLast(12)
        } else emptyList()

        val trendHeader = if (latestExam != null) {
            val scopeTitle = if (latestExam.category == "Branş") {
                "${latestExam.examType} · ${latestExam.subject}"
            } else if (latestExam.examType == "AYT" && latestExam.track.isNotBlank()) {
                "AYT ${latestExam.track}"
            } else {
                latestExam.examType
            }
            "NET GELİŞİM EĞRİSİ ($scopeTitle · SON ${comparable.size} DENEME)"
        } else {
            "NET GELİŞİM EĞRİSİ"
        }
        canvas.drawText(trendHeader, trendRect.left + 44f, trendRect.top + 56f, textPaint(24f, COLOR_INK, bold = true))

        if (comparable.size >= 2) {
            drawTrendPlot(
                canvas = canvas,
                plotRect = RectF(
                    trendRect.left + 54f,
                    trendRect.top + 100f,
                    trendRect.right - 54f,
                    trendRect.bottom - 66f
                ),
                exams = comparable
            )
            val datePaint = textPaint(20f, COLOR_MUTED, bold = false)
            val rightDatePaint = textPaint(20f, COLOR_MUTED, bold = false, align = Paint.Align.RIGHT)
            canvas.drawText(
                LocalData.date(comparable.first().examDate),
                trendRect.left + 54f,
                trendRect.bottom - 24f,
                datePaint
            )
            canvas.drawText(
                LocalData.date(comparable.last().examDate),
                trendRect.right - 54f,
                trendRect.bottom - 24f,
                rightDatePaint
            )
        } else {
            val infoPaint = textPaint(25f, COLOR_MUTED, bold = false)
            val singleInfo = if (latestExam != null) {
                "Son deneme: ${latestExam.name} (${LocalData.net(latestExam.net)} net)"
            } else {
                "Gelişim eğrisi için en az 2 karşılaştırılabilir deneme gerekiyor."
            }
            canvas.drawText(singleInfo, trendRect.left + 44f, trendRect.top + 160f, infoPaint)
        }

        drawFooter(canvas)
        return bitmap
    }

    fun shareExamCard(
        context: Context,
        exam: ExamRecord,
        hideStudentName: Boolean = false,
        studentName: String = ""
    ): Result<Unit> = runCatching {
        val bitmap = renderExamCardBitmap(
            exam = exam,
            hideStudentName = hideStudentName,
            studentName = studentName
        )
        try {
            val file = saveCardBitmapToCache(context, bitmap)
            launchShareIntent(
                context = context,
                file = file,
                subject = "DenemeLab Sonuç Kartı · ${exam.name}",
                text = "${exam.name} (${exam.examType}): ${LocalData.net(exam.net)} net"
            )
        } finally {
            bitmap.recycle()
        }
    }

    fun shareProgressCard(
        context: Context,
        exams: List<ExamRecord>,
        target: TargetRecord,
        estimate: YksYearEstimate?,
        studentName: String = ""
    ): Result<Unit> = runCatching {
        val bitmap = renderProgressCardBitmap(
            exams = exams,
            target = target,
            estimate = estimate,
            studentName = studentName
        )
        try {
            val file = saveCardBitmapToCache(context, bitmap)
            launchShareIntent(
                context = context,
                file = file,
                subject = "DenemeLab Gelişim Kartı",
                text = "DenemeLab YKS gelişim ve sıralama raporum."
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun saveCardBitmapToCache(context: Context, bitmap: Bitmap): File {
        val dir = File(context.cacheDir, "shared_cards")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IOException("Paylaşım klasörü oluşturulamadı.")
        }
        // Clean up older shared cards to keep cache lean
        dir.listFiles()?.filter { it.isFile && it.name.startsWith("denemelab_card_") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(8)
            ?.forEach { runCatching { it.delete() } }

        val outFile = File(dir, "denemelab_card_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                throw IOException("PNG kart görseli oluşturulamadı.")
            }
            stream.flush()
        }
        if (!outFile.isFile || outFile.length() == 0L) {
            throw IOException("Paylaşım dosyası kaydedilemedi.")
        }
        return outFile
    }

    private fun launchShareIntent(
        context: Context,
        file: File,
        subject: String,
        text: String
    ) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "Rapor kartını paylaş").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun drawBaseBackground(canvas: Canvas) {
        canvas.drawColor(COLOR_CANVAS)
        // Subtle geometric top-right accent circles
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = COLOR_BORDER
            strokeWidth = 2f
        }
        canvas.drawCircle(CARD_WIDTH - 90f, 90f, 180f, accentPaint)
        canvas.drawCircle(CARD_WIDTH - 90f, 90f, 240f, accentPaint)
    }

    private fun drawBrandHeader(
        canvas: Canvas,
        subtitle: String,
        rightBadge: String,
        studentName: String
    ) {
        // Brand monogram square
        val logoRect = RectF(64f, 64f, 148f, 148f)
        val logoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(logoRect, 24f, 24f, logoPaint)
        val dPaint = textPaint(48f, Color.WHITE, bold = true, align = Paint.Align.CENTER)
        canvas.drawText("D", logoRect.centerX(), logoRect.centerY() + 17f, dPaint)

        val brandPaint = textPaint(36f, COLOR_INK, bold = true)
        canvas.drawText("DenemeLab", 172f, 102f, brandPaint)

        val subText = if (studentName.isNotBlank()) "$subtitle  •  $studentName" else subtitle
        val subPaint = textPaint(22f, COLOR_MUTED, bold = true)
        canvas.drawText(ellipsize(subText, subPaint, 580f), 172f, 138f, subPaint)

        if (rightBadge.isNotBlank()) {
            val badgeTextPaint = textPaint(22f, COLOR_INK, bold = true)
            val textW = badgeTextPaint.measureText(rightBadge)
            val pillRect = RectF(
                CARD_WIDTH - 64f - textW - 48f,
                76f,
                CARD_WIDTH - 64f,
                136f
            )
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_SUBTLE
                style = Paint.Style.FILL
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_BORDER
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawRoundRect(pillRect, 30f, 30f, pillPaint)
            canvas.drawRoundRect(pillRect, 30f, 30f, borderPaint)
            canvas.drawText(rightBadge, pillRect.left + 24f, pillRect.centerY() + 8f, badgeTextPaint)
        }
    }

    private fun drawHeroBox(canvas: Canvas, rect: RectF) {
        val heroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                COLOR_INK,
                COLOR_INK_SOFT,
                Shader.TileMode.CLAMP
            )
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, 44f, 44f, heroPaint)
    }

    private fun drawSurfaceCard(canvas: Canvas, rect: RectF) {
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SURFACE
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(rect, 38f, 38f, fillPaint)
        canvas.drawRoundRect(rect, 38f, 38f, strokePaint)
    }

    private fun drawLightPill(canvas: Canvas, left: Float, top: Float, text: String): Float {
        val paint = textPaint(22f, COLOR_INK, bold = true)
        val textW = paint.measureText(text)
        val rect = RectF(left, top, (left + textW + 44f).coerceAtMost(CARD_WIDTH - 64f), top + 56f)
        if (rect.width() < 80f) return left
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SURFACE
            style = Paint.Style.FILL
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(rect, 28f, 28f, bgPaint)
        canvas.drawRoundRect(rect, 28f, 28f, borderPaint)
        canvas.drawText(ellipsize(text, paint, rect.width() - 32f), rect.left + 22f, rect.centerY() + 8f, paint)
        return rect.right
    }

    private data class Quintuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    private fun buildExamSubjectRows(
        exam: ExamRecord
    ): List<Quintuple<String, String, String, Int, Float>> {
        if (exam.parts.isEmpty()) return emptyList()
        if (exam.examType == "TYT" && exam.parts.size > 4) {
            // Group into 4 canonical TYT groups for clean card fit while showing sub-counts
            val snapshot = AnalysisEngine.analyze(
                listOf(exam),
                AnalysisScope(exam.category, exam.examType, exam.track)
            )
            return snapshot.subjectInsights.map { ins ->
                Quintuple(
                    first = ins.name,
                    second = "${ins.correct} D · ${ins.wrong} Y · ${ins.blank} B",
                    third = "${LocalData.net(ins.net)} / ${ins.questions}",
                    fourth = ins.averageSeconds,
                    fifth = ins.fraction
                )
            }
        }
        return exam.parts.map { part ->
            val spent = exam.lessonDurationsSec[part.key] ?: 0
            val fraction = (part.net / part.questions.coerceAtLeast(1).toDouble()).toFloat().coerceIn(0f, 1f)
            Quintuple(
                first = part.title,
                second = "${part.correct} D · ${part.wrong} Y · ${part.blank} B",
                third = "${LocalData.net(part.net)} / ${part.questions}",
                fourth = spent,
                fifth = fraction
            )
        }
    }

    private fun drawSubjectBarRow(
        canvas: Canvas,
        left: Float,
        right: Float,
        top: Float,
        title: String,
        detail: String,
        netText: String,
        fraction: Float
    ) {
        val titlePaint = textPaint(24f, COLOR_INK, bold = true)
        val detailPaint = textPaint(20f, COLOR_MUTED, bold = false)
        val netPaint = textPaint(25f, COLOR_INK, bold = true, align = Paint.Align.RIGHT)

        canvas.drawText(ellipsize(title, titlePaint, (right - left) * 0.45f), left, top, titlePaint)
        canvas.drawText(
            ellipsize(detail, detailPaint, (right - left) * 0.35f),
            left + (right - left) * 0.46f,
            top,
            detailPaint
        )
        canvas.drawText(netText, right, top, netPaint)

        val barTop = top + 16f
        val barRect = RectF(left, barTop, right, barTop + 14f)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SUBTLE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(barRect, 7f, 7f, trackPaint)

        val activeWidth = (barRect.width() * fraction.coerceIn(0f, 1f)).coerceAtLeast(if (fraction > 0f) 14f else 0f)
        if (activeWidth > 0f) {
            val activeRect = RectF(left, barTop, left + activeWidth, barTop + 14f)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_INK
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(activeRect, 7f, 7f, fillPaint)
        }
    }

    private fun drawTrendPlot(
        canvas: Canvas,
        plotRect: RectF,
        exams: List<ExamRecord>
    ) {
        val values = exams.map { it.net }
        val minVal = (values.minOrNull() ?: 0.0) - 2.0
        val maxVal = (values.maxOrNull() ?: 1.0) + 2.0
        val range = (maxVal - minVal).coerceAtLeast(1.0)

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        for (i in 0..2) {
            val y = plotRect.top + plotRect.height() * (i / 2f)
            canvas.drawLine(plotRect.left, y, plotRect.right, y, gridPaint)
        }

        val stepX = plotRect.width() / (exams.size - 1).coerceAtLeast(1)
        val points = exams.mapIndexed { idx, exam ->
            val x = plotRect.left + idx * stepX
            val norm = ((exam.net - minVal) / range).toFloat().coerceIn(0f, 1f)
            val y = plotRect.bottom - norm * plotRect.height()
            x to y
        }

        val linePath = Path().apply {
            moveTo(points.first().first, points.first().second)
            for (i in 1 until points.size) {
                lineTo(points[i].first, points[i].second)
            }
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            style = Paint.Style.STROKE
            strokeWidth = 6f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawPath(linePath, linePaint)

        val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            style = Paint.Style.FILL
        }
        val dotCenter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val labelPaint = textPaint(20f, COLOR_INK, bold = true, align = Paint.Align.CENTER)

        points.forEachIndexed { idx, (x, y) ->
            canvas.drawCircle(x, y, 10f, dotFill)
            canvas.drawCircle(x, y, 4.5f, dotCenter)
            if (exams.size <= 6 || idx == 0 || idx == exams.lastIndex) {
                canvas.drawText(
                    LocalData.net(exams[idx].net),
                    x.coerceIn(plotRect.left + 28f, plotRect.right - 28f),
                    (y - 18f).coerceAtLeast(plotRect.top - 10f),
                    labelPaint
                )
            }
        }
    }

    private fun drawFooter(canvas: Canvas) {
        val footerPaint = textPaint(21f, COLOR_MUTED, bold = true)
        canvas.drawText(
            "DenemeLab  •  YKS Analiz & Sıralama Simülatörü",
            64f,
            CARD_HEIGHT - 54f,
            footerPaint
        )
        val rightPaint = textPaint(21f, COLOR_INK, bold = true, align = Paint.Align.RIGHT)
        canvas.drawText(
            "v${BuildConfig.VERSION_NAME}",
            CARD_WIDTH - 64f,
            CARD_HEIGHT - 54f,
            rightPaint
        )
    }

    private fun textPaint(
        sizePx: Float,
        color: Int,
        bold: Boolean,
        align: Paint.Align = Paint.Align.LEFT
    ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = sizePx
        this.color = color
        this.textAlign = align
        this.typeface = Typeface.create(
            Typeface.SANS_SERIF,
            if (bold) Typeface.BOLD else Typeface.NORMAL
        )
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f || paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end--
        }
        return text.substring(0, end) + ellipsis
    }

    private fun formatScore(score: Double): String =
        String.format(Locale("tr", "TR"), "%.2f", score)

    private fun formatRank(rank: Int): String =
        String.format(Locale("tr", "TR"), "%,d", rank)
}
