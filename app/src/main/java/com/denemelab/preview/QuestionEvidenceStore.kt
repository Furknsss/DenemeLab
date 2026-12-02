package com.denemelab.preview

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class MatchedQuestion(val crop: QuestionCrop, val answer: EvidenceAnswer)
data class QuestionEvidence(val booklet: String, val rows: List<MatchedQuestion>)

object QuestionEvidenceStore {
    private fun manifest(context: Context, exam: ExamRecord, section: EvidenceSection): AtomicFile {
        require(section.key.matches(Regex("[a-z0-9_]+")))
        val dir = File(context.filesDir, "question_evidence_index/" + exam.id)
        check(dir.isDirectory || dir.mkdirs())
        return AtomicFile(File(dir, section.key + ".json"))
    }

    fun load(context: Context, exam: ExamRecord, section: EvidenceSection): QuestionEvidence? {
        val file = manifest(context,exam,section)
        if (!file.baseFile.exists()) return null
        val root = JSONObject(file.readFully().toString(Charsets.UTF_8))
        require(root.getString("examName") == exam.name && root.getString("publisher") == exam.publisher &&
            root.getString("examType") == exam.examType && root.getString("track") == exam.track &&
            root.getLong("examDate") == exam.examDate) { "Deneme bilgisi değişti; soru eşleşmesi yeniden doğrulanmalı." }
        val arr = root.getJSONArray("rows")
        val rows = (0 until arr.length()).map { i ->
            val row = arr.getJSONObject(i)
            val number = row.getInt("number")
            val image = row.getString("image")
            require(File(image).isFile)
            MatchedQuestion(QuestionCrop(number,row.getInt("page"),image,row.optString("text"),
                row.optString("topic"),row.optString("subtopic")),
                EvidenceAnswer(number,row.getString("key").single(),row.getString("marked").single()))
        }
        val valid = QuestionEvidenceMatching.match(section,rows.first().answer.number,
            rows.joinToString("") { it.answer.key.toString() }, rows.joinToString("") { it.answer.marked.toString() })
        require(valid == rows.map { it.answer })
        return QuestionEvidence(root.getString("booklet"),rows)
    }

    fun save(context: Context, exam: ExamRecord, section: EvidenceSection, booklet: String,
        crops: List<QuestionCrop>, answers: List<EvidenceAnswer>) {
        require(booklet.isNotBlank())
        require(crops.isNotEmpty() && crops.map { it.number } == answers.map { it.number })
        require(crops.all { File(it.image).isFile })
        val checked = QuestionEvidenceMatching.match(section,answers.first().number,
            answers.joinToString("") { it.key.toString() },answers.joinToString("") { it.marked.toString() })
        require(checked == answers)
        val rows = JSONArray()
        crops.zip(answers).forEach { (crop,answer) ->
            rows.put(JSONObject().put("number",crop.number).put("page",crop.page)
                .put("image",crop.image).put("text",crop.text).put("topic",crop.topic).put("subtopic",crop.subtopic)
                .put("key",answer.key.toString()).put("marked",answer.marked.toString()))
        }
        val data = JSONObject().put("examName",exam.name).put("publisher",exam.publisher)
            .put("examType",exam.examType).put("track",exam.track).put("examDate",exam.examDate)
            .put("booklet",booklet).put("rows",rows).toString()
        val file = manifest(context,exam,section)
        val out = file.startWrite()
        try {
            out.write(data.toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Throwable) {
            file.failWrite(out)
            throw e
        }
    }
}
