package com.denemelab.preview

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure-JVM, backward-compatible serialization of DenemeLab QuestionRecord lists.
 * Safely decodes legacy 8-field records alongside new photo, note, and
 * spaced-repetition fields, sanitizing JSON nulls, negative counters, and
 * unsafe relative image paths.
 */
object QuestionJsonCodec {
    fun encode(questions: List<QuestionRecord>): String {
        val array = JSONArray()
        questions.forEach { q ->
            array.put(
                JSONObject()
                    .put("id", q.id)
                    .put("title", q.title)
                    .put("subject", q.subject)
                    .put("topic", q.topic)
                    .put("source", q.source)
                    .put("outcome", q.outcome)
                    .put("correctStreak", q.correctStreak.coerceAtLeast(0))
                    .put("createdAt", q.createdAt)
                    .put("questionImageFile", safeRelativePath(q.questionImageFile))
                    .put("solutionImageFile", safeRelativePath(q.solutionImageFile))
                    .put("note", q.note)
                    .put("reviewStage", q.reviewStage.coerceAtLeast(0))
                    .put("nextReviewAt", q.nextReviewAt.coerceAtLeast(0L))
                    .put("lastReviewedAt", q.lastReviewedAt.coerceAtLeast(0L))
            )
        }
        return array.toString()
    }

    fun decode(json: String): List<QuestionRecord> {
        if (json.isBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val obj = array.getJSONObject(i)
                val id = obj.getLong("id")
                val createdAt = obj.getLong("createdAt")
                val outcome = obj.safeString("outcome", "Yanlış").ifBlank { "Yanlış" }
                QuestionRecord(
                    id = id,
                    title = obj.safeString("title"),
                    subject = obj.safeString("subject"),
                    topic = obj.safeString("topic"),
                    source = obj.safeString("source"),
                    outcome = outcome,
                    correctStreak = obj.safeInt("correctStreak", 0).coerceAtLeast(0),
                    createdAt = createdAt,
                    questionImageFile = safeRelativePath(obj.safeString("questionImageFile")),
                    solutionImageFile = safeRelativePath(obj.safeString("solutionImageFile")),
                    note = obj.safeString("note"),
                    reviewStage = obj.safeInt("reviewStage", 0).coerceAtLeast(0),
                    nextReviewAt = obj.safeLong("nextReviewAt", 0L).coerceAtLeast(0L),
                    lastReviewedAt = obj.safeLong("lastReviewedAt", 0L).coerceAtLeast(0L)
                )
            }.getOrNull()
        }.sortedByDescending { it.createdAt }
    }

    private fun JSONObject.safeString(key: String, default: String = ""): String =
        if (!has(key) || isNull(key)) default else optString(key, default)

    private fun JSONObject.safeInt(key: String, default: Int): Int =
        if (!has(key) || isNull(key)) default else optInt(key, default)

    private fun JSONObject.safeLong(key: String, default: Long): Long =
        if (!has(key) || isNull(key)) default else optLong(key, default)

    private fun safeRelativePath(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.startsWith("/") || trimmed.startsWith("\\")) return ""
        if (trimmed.contains("..") || trimmed.contains("\\") || trimmed.contains('\u0000')) return ""
        return trimmed
    }
}
