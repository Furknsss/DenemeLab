package com.denemelab.preview

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReportOcrAndTopicsTest {
    private val sample = """
        SONUÇ BELGESİ
        3D TYT TG 1.SAYI(26-27)
        Ders Soru Doğru Yanlış Net
        Türkçe 40 32 6 30,50 76
        Tarih-1 5 4 1 3,75 75
        Coğrafya-1 5 4 1 3,75 75
        Felsefe 5 4 1 3,75 75
        Din Kül. ve Ahl. Bil. 5 4 1 3,75 75
        Felsefe (Seçmeli) 5 0 0 0,00
        TYT Sosyal 20 16 4 15,00
        Matematik-1 30 18 2 17,50
        Geometri 10 2 1 1,75
        TYT Matematik 40 20 3 19,25
        Fizik 7 4 3 3,25
        Kimya 7 4 3 3,25
        Biyoloji 6 2 3 1,25
        TYT Fen 20 10 9 7,75
        Toplam 120 78 22 72,50
        DERSLERE GÖRE ANALİZ
        TYT Türkçe
        Paragrafta Ana Düşünce / Ana Fikir 6 3 2 50
        Paragrafta Yardımcı Düşünceler 7 6 1 86
        TYT Matematik
        Matematik-1
        Denklem ve Eşitsizlikler 10 6 4 60
        TYT Fen
        Fizik
        Fiziksel Niceliklerin Sınıflandırılması 1 0 1 0
    """.trimIndent()

    private fun loadOcrFixture(path: String): JSONObject {
        val stream = javaClass.classLoader!!.getResourceAsStream("e2e/$path")
            ?: throw IllegalStateException("Missing fixture: e2e/$path")
        val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        return JSONObject(text)
    }

    private fun parseWords(json: JSONObject): List<ScannedWord> {
        val arr = json.optJSONArray("words") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val obj = arr.getJSONObject(i)
            ScannedWord(
                value = obj.getString("value"),
                centerX = obj.getDouble("centerX").toFloat(),
                centerY = obj.getDouble("centerY").toFloat()
            )
        }
    }

    @Test
    fun fullSampleScansOnlyActual120Questions() {
        val r = ReportTableParser.parse(sample)
        assertEquals("TYT", r.detectedExamType)
        assertEquals("", r.detectedTrack)
        assertEquals("3D", r.detectedPublisher)
        assertEquals(10, r.counts.size)
        assertEquals(32 to 6, r.counts["tyt_turkce"])
        assertEquals(4 to 1, r.counts["tyt_tarih"])
        assertEquals(18 to 2, r.counts["tyt_mat"])
        assertEquals(2 to 1, r.counts["tyt_geo"])
        assertEquals(4 to 3, r.counts["tyt_fizik"])
        assertEquals(2 to 3, r.counts["tyt_biyoloji"])
        val templates = ExamStructure.subjectsForEntry("TYT", "")
        val scores = templates.map { t ->
            val values = r.counts.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, values.first, values.second)
        }
        assertTrue(ExamStructure.valid(scores, "TYT", ""))
        assertEquals(120, scores.sumOf { it.questions })
        assertEquals(78, scores.sumOf { it.correct })
        assertEquals(22, scores.sumOf { it.wrong })
        assertEquals(20, scores.sumOf { it.blank })
        assertEquals(72.5, scores.sumOf { it.net }, 1e-5)
    }

    @Test
    fun partiallyRecognizedReportNeverPretendsToBeComplete() {
        val scanned = ReportTableParser.parse("Türkçe 40 22 8 20,00\nFizik 7 5 1 4,75")
        assertEquals(2, scanned.foundCount)
        assertTrue(scanned.warnings.any { it.contains("okunamadı") })
        assertEquals(22 to 8, scanned.counts["tyt_turkce"])
    }

    @Test
    fun topicCountsNeverExceedWrongOrBlankTotals() {
        val entry = SubjectScore("tyt_turkce", "Türkçe", 40, 32, 6)
        val wrong = ExamTopicIssue(entry.key, entry.title, "Paragraf", "Yanlış", 4, "Dikkat hatası")
        assertNull(TopicBreakdown.validate(listOf(wrong), listOf(entry)))
        assertNotNull(TopicBreakdown.validate(listOf(wrong.copy(count = 7)), listOf(entry)))
        assertNotNull(TopicBreakdown.validate(listOf(wrong.copy(kind = "Boş", count = 3)), listOf(entry)))
        assertNotNull(TopicBreakdown.validate(listOf(wrong.copy(reason = "Bilinmeyen")), listOf(entry)))
    }

    @Test
    fun photoOcrTopicHintsNeverInventReason() {
        val parsed = ReportTableParser.parse(sample)
        assertTrue(parsed.topics.isNotEmpty())
        assertTrue(parsed.topics.all { it.reason == "Belirtilmedi" })
        assertTrue(parsed.topics.all { it.provenance == "Belge OCR" })
        val parts = ExamStructure.subjectsForEntry("TYT", "").map { t ->
            val (c, w) = parsed.counts.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }
        assertNull(TopicBreakdown.validate(parsed.topics, parts))
    }

    @Test
    fun examTopicDataRoundTripPreservesOldRecords() {
        val exam = ExamRecord(
            10, "Deneme", "Genel", "TYT", "", 32, 6, 82, 10,
            parts = emptyList(), topicIssues = emptyList(), source = "Manuel"
        )
        assertEquals(exam, ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(exam))).single())
        val scores = ExamStructure.subjectsForEntry("TYT", "").map {
            SubjectScore(it.key, it.title, it.questions, 0, 0)
        }
        val detail = listOf(ExamTopicIssue("tyt_turkce", "Türkçe", "Paragraf", "Boş", 1))
        val changed = exam.copy(
            correct = 0, wrong = 0, blank = 120, parts = scores, topicIssues = detail,
            source = "Belge OCR + kullanıcı onayı"
        )
        assertEquals(changed, ExamJsonCodec.decode(ExamJsonCodec.encode(listOf(changed))).single())
    }

    @Test
    fun fixture3dTyt10Subtest2ColIncludes22QuestionParagrafTopic() {
        val json = loadOcrFixture("ocr/ocr_3d_tyt_10subtest_2col.json")
        val result = ReportTableParser.parse(
            raw = json.getString("rawText"),
            words = parseWords(json),
            imageWidth = json.getInt("imageWidth")
        )
        assertEquals("TYT", result.detectedExamType)
        assertEquals("", result.detectedTrack)
        assertEquals("3D Yayınları", result.detectedPublisher)
        assertEquals(10, result.counts.size)
        assertEquals(34 to 4, result.counts["tyt_turkce"])
        assertEquals(24 to 4, result.counts["tyt_mat"])
        assertEquals(6, result.outcomes.size)
        assertTrue(result.outcomes.any { it.topic == "Paragrafta Anlam" && it.questions == 22 && it.correct == 18 && it.wrong == 3 })
    }

    @Test
    fun fixtureOzdebirTyt4Group1ColParsesAndExpandsCleanly() {
        val json = loadOcrFixture("ocr/ocr_ozdebir_tyt_4group_1col.json")
        val result = ReportTableParser.parse(
            raw = json.getString("rawText"),
            words = parseWords(json),
            imageWidth = json.getInt("imageWidth")
        )
        assertEquals("TYT", result.detectedExamType)
        assertEquals("", result.detectedTrack)
        assertEquals("Özdebir", result.detectedPublisher)
        assertEquals(4, result.counts.size)
        assertEquals(33 to 5, result.counts["tyt_turkce"])
        assertEquals(16 to 2, result.counts["tyt_sosyal"])
        assertEquals(31 to 5, result.counts["tyt_matematik"])
        assertEquals(15 to 3, result.counts["tyt_fen"])

        val expanded = ReportTableParser.expandTytFourGroupToDetailed(result.counts)
        assertEquals(10, expanded.size)
        assertEquals(95, expanded.values.sumOf { it.first })
        assertEquals(15, expanded.values.sumOf { it.second })
    }

    @Test
    fun fixtureBilgiSarmalAytSay2ColParsesSubjectsAndTopics() {
        val json = loadOcrFixture("ocr/ocr_bilgisarmal_ayt_say_2col.json")
        val result = ReportTableParser.parse(
            raw = json.getString("rawText"),
            words = parseWords(json),
            imageWidth = json.getInt("imageWidth")
        )
        assertEquals("AYT", result.detectedExamType)
        assertEquals("SAY", result.detectedTrack)
        assertEquals("Bilgi Sarmal", result.detectedPublisher)
        assertEquals(4, result.counts.size)
        assertEquals(33 to 4, result.counts["ayt_mat"])
        assertEquals(11 to 2, result.counts["ayt_fiz"])
        assertEquals(11 to 1, result.counts["ayt_kim"])
        assertEquals(10 to 2, result.counts["ayt_biy"])
        assertEquals(4, result.outcomes.size)
    }

    @Test
    fun fixtureLimitAytEaAndApotemiAytSoz1ColParseExactCounts() {
        val eaJson = loadOcrFixture("ocr/ocr_limit_ayt_ea_1col.json")
        val eaResult = ReportTableParser.parse(
            raw = eaJson.getString("rawText"),
            words = parseWords(eaJson),
            imageWidth = eaJson.getInt("imageWidth")
        )
        assertEquals("AYT", eaResult.detectedExamType)
        assertEquals("EA", eaResult.detectedTrack)
        assertEquals("Limit Yayınları", eaResult.detectedPublisher)
        assertEquals(4, eaResult.counts.size)
        assertEquals(28 to 6, eaResult.counts["ayt_mat"])
        assertEquals(20 to 3, eaResult.counts["ayt_edeb"])
        assertEquals(8 to 1, eaResult.counts["ayt_tar1"])
        assertEquals(5 to 1, eaResult.counts["ayt_cog1"])

        val sozJson = loadOcrFixture("ocr/ocr_apotemi_ayt_soz_1col.json")
        val sozResult = ReportTableParser.parse(
            raw = sozJson.getString("rawText"),
            words = parseWords(sozJson),
            imageWidth = sozJson.getInt("imageWidth")
        )
        assertEquals("AYT", sozResult.detectedExamType)
        assertEquals("SÖZ", sozResult.detectedTrack)
        assertEquals("Apotemi", sozResult.detectedPublisher)
        assertEquals(7, sozResult.counts.size)
        assertEquals(21 to 2, sozResult.counts["ayt_edeb"])
        assertEquals(10 to 1, sozResult.counts["ayt_fels"])
        assertEquals(5 to 1, sozResult.counts["ayt_din"])
    }

    @Test
    fun fixture345Ydt80q1ColParsesYabanciDil() {
        val json = loadOcrFixture("ocr/ocr_345_ydt_80q_1col.json")
        val result = ReportTableParser.parse(
            raw = json.getString("rawText"),
            words = parseWords(json),
            imageWidth = json.getInt("imageWidth")
        )
        assertEquals("YDT", result.detectedExamType)
        assertEquals("", result.detectedTrack)
        assertEquals("345 Yayınları", result.detectedPublisher)
        assertEquals(1, result.counts.size)
        assertEquals(71 to 6, result.counts["ydt_dil"])
    }

    @Test
    fun rotated90And270ExifUsesUprightWidthAndSeparatesColumns() {
        val json = loadOcrFixture("ocr/ocr_rotated_90deg_upright_coords.json")
        val bufferW = json.getInt("bufferWidth")
        val bufferH = json.getInt("bufferHeight")
        val rot = json.getInt("rotationDegrees")
        val uprightW = ExamReportScanner.uprightWidth(bufferW, bufferH, rot)
        assertEquals(1200, uprightW)
        assertEquals(1200, ExamReportScanner.uprightWidth(bufferW, bufferH, 270))
        assertEquals(1600, ExamReportScanner.uprightWidth(bufferW, bufferH, 0))

        val result = ReportTableParser.parse(
            raw = json.getString("rawText"),
            words = parseWords(json),
            imageWidth = uprightW
        )
        assertEquals(10, result.counts.size)
        assertEquals(3, result.outcomes.size)
    }

    @Test
    fun noisyOverflowAndDuplicateTopicsAreCappedAndDeduplicated() {
        val json = loadOcrFixture("ocr/ocr_noisy_overflow_duplicate_topics.json")
        val result = ReportTableParser.parse(
            raw = json.getString("rawText"),
            words = parseWords(json),
            imageWidth = json.getInt("imageWidth")
        )
        assertEquals(10, result.counts.size)
        assertTrue(result.warnings.isNotEmpty())
        val matOutcomes = result.outcomes.filter { it.lessonKey == "tyt_mat" }
        assertEquals(
            matOutcomes.size,
            matOutcomes.map { TopicAnalyticsV3.identity("tyt_mat", it.topic) }.distinct().size
        )
        val physWrong = result.topics.filter { it.lessonKey == "tyt_fizik" && it.kind == "Yanlış" }.sumOf { it.count }
        val physBlank = result.topics.filter { it.lessonKey == "tyt_fizik" && it.kind == "Boş" }.sumOf { it.count }
        assertTrue(physWrong <= 1)
        assertEquals(0, physBlank)
    }

    @Test
    fun singleLessonSliderEditPreservesOtherLessonsTopicOutcomes() {
        val json = loadOcrFixture("ocr/ocr_3d_tyt_10subtest_2col.json")
        val result = ReportTableParser.parse(
            raw = json.getString("rawText"),
            words = parseWords(json),
            imageWidth = json.getInt("imageWidth")
        )
        val templates = ExamStructure.subjectsForEntry("TYT", "")
        // Mutate tyt_turkce to 36 correct, 2 wrong (which invalidates tyt_turkce's 4-wrong topic outcomes)
        val modifiedParts = templates.map { t ->
            val (c, w) = if (t.key == "tyt_turkce") (36 to 2) else result.counts.getValue(t.key)
            SubjectScore(t.key, t.title, t.questions, c, w)
        }
        val filtered = ExamEntryLogic.filterValidTopicOutcomesPerLesson(result.outcomes, modifiedParts)
        val preservedKeys = filtered.map { it.lessonKey }.toSet()
        assertFalse("tyt_turkce" in preservedKeys)
        assertTrue("tyt_mat" in preservedKeys)
        assertTrue("tyt_geo" in preservedKeys)
        assertTrue("tyt_fizik" in preservedKeys)
        assertTrue(TopicAnalyticsV3.validOutcomes(filtered, modifiedParts))
    }

    @Test
    fun branchScoreClampingAndStatusGuidanceMessages() {
        assertEquals(15 to 5, ExamEntryLogic.clampBranchScores(20, 15, 10))
        assertEquals(10 to 0, ExamEntryLogic.clampBranchScores(10, 15, 10))

        val photoMissingMsg = ExamEntryLogic.statusGuidanceMessage(
            saveEnabled = false,
            correct = 0,
            wrong = 0,
            blanks = 120,
            selectedMethod = "Fotoğraf ile Ekle",
            hasDocument = false,
            readingReport = false,
            reportError = null,
            hasReportResult = false,
            examNameBlank = true,
            publisherNameBlank = true,
            scoresValid = false,
            unverifiedLessonCount = 10,
            reviewedReport = false,
            issueError = null
        )
        assertFalse(photoMissingMsg.contains("AI belge okuma henüz etkin değil"))
        assertTrue(photoMissingMsg.contains("Fotoğraf/PDF seçin"))
    }
}
