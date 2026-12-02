package com.denemelab.preview

import org.json.JSONArray

/**
 * A permissive legacy decoder is useful for display, but must not authorize a
 * destructive rewrite. Detect dropped records, duplicate IDs and lost details.
 * No migration or automatic recovery may replace the original bytes.
 */
object ExamArchiveIntegrity {
    const val PREVIOUS_ARCHIVE_KEY = "exams_previous_raw_v1"

    fun isComplete(raw: String): Boolean = runCatching {
        val source = JSONArray(raw)
        val decoded = ExamJsonCodec.decode(raw)
        if (source.length() != decoded.size) return false
        val byId = decoded.associateBy { it.id }
        if (byId.size != decoded.size) return false
        for (i in 0 until source.length()) {
            val row = source.getJSONObject(i)
            val record = byId[row.getLong("id")] ?: return false
            if (!matchesArray(row, "parts", record.parts.size)) return false
            if (!matchesArray(row, "topicIssues", record.topicIssues.size)) return false
            if (!matchesArray(row, "topicOutcomes", record.topicOutcomes.size)) return false
            if (row.has("lessonDurationsSec") && !row.isNull("lessonDurationsSec")) {
                val durations = row.getJSONObject("lessonDurationsSec")
                if (durations.length() != record.lessonDurationsSec.size) return false
            }
        }
        true
    }.getOrDefault(false)

    private fun matchesArray(row: org.json.JSONObject, key: String, count: Int): Boolean =
        if (!row.has(key) || row.isNull(key)) count == 0 else row.getJSONArray(key).length() == count

    fun canWrite(records: List<ExamRecord>): Boolean = runCatching {
        val encoded = ExamJsonCodec.encode(records)
        records.map { it.id }.distinct().size == records.size &&
            isComplete(encoded) &&
            ExamJsonCodec.decode(encoded).sortedBy { it.id } == records.sortedBy { it.id }
    }.getOrDefault(false)
}
