package com.denemelab.preview

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupCodecTest {
    private fun loadFixture(relativePath: String): String {
        val stream = javaClass.classLoader?.getResourceAsStream("e2e/$relativePath")
            ?: throw IllegalStateException("Fixture bulunamadı: e2e/$relativePath")
        return stream.use { it.readBytes().toString(StandardCharsets.UTF_8) }
    }

    @Test
    fun v1FullFixtureDecodesAndRoundTripsLosslessly() {
        val raw = loadFixture("backups/backup_v1_full.json")
        val snapshot = BackupCodec.decode(raw)

        assertEquals(1, snapshot.schemaVersion)
        assertEquals(1_775_865_600_000L, snapshot.exportedAt)
        assertEquals("0.8.0", snapshot.appVersion)
        assertEquals(6, snapshot.exams.size)
        assertEquals(4, snapshot.questions.size)
        assertEquals(2, snapshot.focusCompletions.size)

        // Verify target & profile fields
        assertEquals("İSTANBUL TEKNİK ÜNİVERSİTESİ", snapshot.target.university)
        assertEquals("Bilgisayar Mühendisliği (İngilizce)", snapshot.target.department)
        assertEquals("1150", snapshot.target.targetRank)
        assertEquals("94.0", snapshot.target.schoolGrade)
        assertEquals(105510597L, snapshot.target.programCode)
        assertEquals("SAY", snapshot.target.scoreType)
        assertFalse(snapshot.target.brokenObp)

        assertEquals("Elif", snapshot.profile.firstName)
        assertEquals("Yılmaz", snapshot.profile.surname)
        assertEquals("12. Sınıf", snapshot.profile.grade)
        assertEquals("profile-avatars/elif.jpg", snapshot.profile.pictureUri)

        // Round-trip encode -> decode preserves every field identically
        val reEncoded = BackupCodec.encode(snapshot)
        val roundTripped = BackupCodec.decode(reEncoded)
        assertEquals(snapshot, roundTripped)
    }

    @Test
    fun legacyPreV1FixtureMigratesWithSafeDefaults() {
        val raw = loadFixture("backups/backup_legacy_pre_v1.json")
        val snapshot = BackupCodec.decode(raw)

        assertEquals(1, snapshot.schemaVersion)
        assertEquals(1_768_000_000_000L, snapshot.exportedAt)
        assertEquals(2, snapshot.exams.size)
        assertEquals(1, snapshot.questions.size)
        assertTrue(snapshot.focusCompletions.isEmpty())

        val q = snapshot.questions.first()
        assertEquals(201L, q.id)
        assertEquals("Mutlak değer eşitsizlik sorusu", q.title)
        assertEquals(1, q.correctStreak)
        assertEquals("", q.questionImageFile)
        assertEquals("", q.solutionImageFile)
        assertEquals("", q.note)
        assertEquals(0, q.reviewStage)
        assertEquals(0L, q.nextReviewAt)
        assertEquals(0L, q.lastReviewedAt)

        assertEquals("Deniz", snapshot.profile.firstName)
        assertFalse(snapshot.target.brokenObp)
    }

    @Test
    fun minimalEmptyFixtureDecodesToEmptyCollectionsAndDefaultRecords() {
        val raw = loadFixture("backups/backup_minimal_empty.json")
        val snapshot = BackupCodec.decode(raw)

        assertEquals(1, snapshot.schemaVersion)
        assertTrue(snapshot.exams.isEmpty())
        assertTrue(snapshot.questions.isEmpty())
        assertTrue(snapshot.focusCompletions.isEmpty())
        assertEquals(TargetRecord(), snapshot.target)
        assertEquals(StudentProfile(), snapshot.profile)

        val summary = snapshot.summary()
        assertEquals(0, summary.examCount)
        assertEquals(0, summary.questionCount)
        assertEquals(0, summary.focusCompletionCount)
        assertFalse(summary.hasTarget)
        assertFalse(summary.hasProfile)
    }

    @Test
    fun boundaryOversizedFixtureRoundTrips30Exams40QuestionsAndDiacritics() {
        val raw = loadFixture("backups/backup_boundary_oversized.json")
        val snapshot = BackupCodec.decode(raw)

        assertEquals(30, snapshot.exams.size)
        assertEquals(40, snapshot.questions.size)
        assertEquals(2, snapshot.focusCompletions.size)
        assertEquals("Çağrı", snapshot.profile.firstName)
        assertEquals("Şahinöğretmen", snapshot.profile.surname)

        // Check long note (~2KB) & Turkish diacritics survived
        val longNoteQuestion = snapshot.questions.firstOrNull { it.note.length > 500 }
        assertNotNull(longNoteQuestion)

        // Check extreme nets (-30.0 and 120.0)
        val minNetExam = snapshot.exams.first { it.id == 3001L }
        assertEquals(-30.0, minNetExam.net, 0.0001)
        val maxNetExam = snapshot.exams.first { it.id == 3002L }
        assertEquals(120.0, maxNetExam.net, 0.0001)

        val roundTripped = BackupCodec.decode(BackupCodec.encode(snapshot))
        assertEquals(snapshot, roundTripped)
    }

    @Test
    fun corruptMalformedFixtureAndInvalidInputsThrowIllegalArgumentException() {
        val corruptRaw = loadFixture("backups/backup_corrupt_malformed.json")
        val invalidPayloads = listOf(
            corruptRaw,
            "",
            "   ",
            "[]",
            "\"just a string\"",
            "{\"unknownField\": 123}",
            "{\"schemaVersion\": 0, \"exams\": []}",
            "{\"schemaVersion\": -2, \"exams\": []}",
            "{\"schemaVersion\": 99, \"exams\": []}",
            "{\"schemaVersion\": 1, \"exams\": \"not-an-array\"}"
        )

        for (payload in invalidPayloads) {
            try {
                BackupCodec.decode(payload)
                fail("Beklenen IllegalArgumentException fırlatılmadı: ${payload.take(40)}")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message.orEmpty().isNotBlank())
            }
        }
    }

    @Test
    fun embeddedCorruptExamEntryDoesNotDropValidEntriesInBackup() {
        val json = """
            {
              "schemaVersion": 1,
              "exportedAt": 1775800000000,
              "exams": [
                {
                  "id": 501,
                  "name": "Geçerli TYT",
                  "category": "Genel",
                  "examType": "TYT",
                  "subject": "",
                  "correct": 80,
                  "wrong": 20,
                  "blank": 20,
                  "createdAt": 1775000000000
                },
                {
                  "name": "Bozuk Kayıt ID Yok"
                }
              ],
              "questions": [
                {
                  "id": 601,
                  "title": "Geçerli Soru",
                  "subject": "Matematik",
                  "topic": "Limit",
                  "source": "3D",
                  "outcome": "Yanlış",
                  "correctStreak": 1,
                  "createdAt": 1775000000000
                },
                "bozuk-eleman"
              ]
            }
        """.trimIndent()

        val snapshot = BackupCodec.decode(json)
        assertEquals(1, snapshot.exams.size)
        assertEquals(501L, snapshot.exams.first().id)
        assertEquals(1, snapshot.questions.size)
        assertEquals(601L, snapshot.questions.first().id)
    }
}
