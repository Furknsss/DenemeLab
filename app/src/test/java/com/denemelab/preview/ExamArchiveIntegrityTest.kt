package com.denemelab.preview

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ExamArchiveIntegrityTest {
    private fun sample(id: Long = 1L) = ExamRecord(
        id, "Deneme", "Genel", "TYT", "", 80, 20, 20, 1000L
    )
    @Test fun emptyAndValidArchivesAreWritable() {
        assertTrue(ExamArchiveIntegrity.isComplete("[]"))
        assertTrue(ExamArchiveIntegrity.canWrite(listOf(sample(), sample(2L))))
    }
    @Test fun malformedAndPartialArchivesCannotBeRewritten() {
        assertFalse(ExamArchiveIntegrity.isComplete("[broken"))
        val raw = JSONArray(ExamJsonCodec.encode(listOf(sample())))
            .put(JSONObject().put("id", 2))
        assertEquals(1, ExamJsonCodec.decode(raw.toString()).size)
        assertFalse(ExamArchiveIntegrity.isComplete(raw.toString()))
    }
    @Test fun duplicateIdsAreRejected() {
        assertFalse(ExamArchiveIntegrity.canWrite(listOf(sample(), sample())))
    }
    @Test fun droppedNestedDetailsAreRejected() {
        val raw = JSONArray(ExamJsonCodec.encode(listOf(sample())))
        raw.getJSONObject(0).put("topicIssues", JSONArray().put(JSONObject().put("count", 1)))
        assertFalse(ExamArchiveIntegrity.isComplete(raw.toString()))
    }
    @Test fun legacyTotalOnlyRecordRemainsReadable() {
        val raw = JSONArray(ExamJsonCodec.encode(listOf(sample())))
        val row = raw.getJSONObject(0)
        listOf("parts", "topicIssues", "topicOutcomes", "lessonDurationsSec", "examDate")
            .forEach { row.remove(it) }
        assertTrue(ExamArchiveIntegrity.isComplete(raw.toString()))
    }
}
