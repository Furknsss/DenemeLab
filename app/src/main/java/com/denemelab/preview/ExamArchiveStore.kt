package com.denemelab.preview

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest

/**
 * Transactional SQLite authority for exam archives. Legacy SharedPreferences
 * remain untouched as a migration recovery source. Chunking avoids CursorWindow
 * limits for large archives, and a checksum detects missing or altered chunks.
 */
object ExamArchiveStore {
    private const val LEGACY = "denemelab_local_v1"
    private const val CURRENT = "exams"
    private const val PREVIOUS = "exams_previous_raw_v1"
    private const val BASELINE = "cloud_archive_baseline_v1"
    private const val OWNER = "cloud_archive_owner_v1"
    private const val CHUNK = 32_768
    private var helper: ArchiveDb? = null

    private class ArchiveDb(context: Context) : SQLiteOpenHelper(context, "denemelab_archive.db", null, 1,
        DatabaseErrorHandler { android.util.Log.e("ExamArchiveStore", "Arşiv veritabanı bozuk; otomatik silme engellendi.") }) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE archive_meta (key TEXT PRIMARY KEY NOT NULL, chunks INTEGER NOT NULL, digest TEXT NOT NULL)")
            db.execSQL("CREATE TABLE archive_chunks (key TEXT NOT NULL, position INTEGER NOT NULL, value TEXT NOT NULL, PRIMARY KEY(key,position))")
        }
        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            error("Desteklenmeyen arşiv veritabanı geçişi.")
        }
    }

    private fun hash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun read(db: SQLiteDatabase, key: String): String? {
        val meta = db.rawQuery("SELECT chunks,digest FROM archive_meta WHERE key=?", arrayOf(key)).use { c ->
            if (!c.moveToFirst()) return null
            c.getInt(0) to c.getString(1)
        }
        val value = db.rawQuery("SELECT position,value FROM archive_chunks WHERE key=? ORDER BY position", arrayOf(key)).use { c ->
            buildString {
                var index = 0
                while (c.moveToNext()) {
                    check(c.getInt(0) == index++) { "Arşiv parçası eksik." }
                    append(c.getString(1))
                }
                check(index == meta.first) { "Arşiv parça sayısı eşleşmiyor." }
            }
        }
        check(hash(value) == meta.second) { "Arşiv bütünlük kontrolü başarısız." }
        return value
    }

    private fun write(db: SQLiteDatabase, key: String, value: String) {
        // Do not split UTF-16 surrogate pairs at chunk boundaries.
        val chunks = mutableListOf<String>()
        var start = 0
        while (start < value.length) {
            var end = minOf(start + CHUNK, value.length)
            if (end < value.length && Character.isHighSurrogate(value[end - 1])) end--
            chunks.add(value.substring(start, end))
            start = end
        }
        db.delete("archive_chunks", "key=?", arrayOf(key))
        chunks.forEachIndexed { index, chunk ->
            db.insertOrThrow("archive_chunks", null, ContentValues().apply {
                put("key", key); put("position", index); put("value", chunk)
            })
        }
        db.insertWithOnConflict("archive_meta", null, ContentValues().apply {
            put("key", key); put("chunks", chunks.size); put("digest", hash(value))
        }, SQLiteDatabase.CONFLICT_REPLACE).also { check(it != -1L) }
        check(read(db, key) == value)
    }

    private inline fun <T> transaction(db: SQLiteDatabase, action: () -> T): T {
        db.beginTransaction()
        try {
            val result = action()
            db.setTransactionSuccessful()
            return result
        } finally {
            db.endTransaction()
        }
    }

    private fun exists(db: SQLiteDatabase, key: String): Boolean = db.rawQuery(
        "SELECT 1 FROM archive_meta WHERE key=?", arrayOf(key)
    ).use { it.moveToFirst() }

    private fun database(context: Context): SQLiteDatabase {
        val db = (helper ?: ArchiveDb(context.applicationContext).also { helper = it }).writableDatabase
        // Marker is the current archive itself, created in the same transaction as migration.
        if (!exists(db, CURRENT)) {
            val prefs = context.getSharedPreferences(LEGACY, Context.MODE_PRIVATE)
            transaction(db) {
                if (!exists(db, CURRENT)) {
                    listOf(PREVIOUS, BASELINE, OWNER).forEach { key ->
                        prefs.getString(key, null)?.let { write(db, key, it) }
                    }
                    val raw = prefs.getString(CURRENT, "[]") ?: error("Eski arşiv okunamadı.")
                    // Preserve raw content even if it is malformed; writes stay blocked.
                    write(db, CURRENT, raw)
                }
            }
        }
        return db
    }

    @Synchronized fun current(context: Context): String = requireNotNull(read(database(context), CURRENT))
    @Synchronized fun previous(context: Context): String? = read(database(context), PREVIOUS)
    @Synchronized fun baseline(context: Context): String? = read(database(context), BASELINE)
    @Synchronized fun owner(context: Context): String? = read(database(context), OWNER)

    @Synchronized fun bindOwner(context: Context, owner: String) {
        val db = database(context)
        transaction(db) {
            val existing = read(db, OWNER)
            require(existing == null || existing == owner) { "Arşiv başka hesaba bağlı." }
            if (existing == null) write(db, OWNER, owner)
        }
    }

    /** A compare-and-set write, with exact previous snapshot retained. */
    @Synchronized fun replace(context: Context, expectedRaw: String, nextRaw: String,
        allowRecovery: Boolean = false, syncBaseline: String? = null) {
        val db = database(context)
        transaction(db) {
            val current = requireNotNull(read(db, CURRENT))
            check(current == expectedRaw) { "Arşiv eşzamanlı değişti." }
            require(allowRecovery || ExamArchiveIntegrity.isComplete(current))
            require(ExamArchiveIntegrity.isComplete(nextRaw))
            if (current != nextRaw) {
                write(db, PREVIOUS, current)
                write(db, CURRENT, nextRaw)
            }
            if (syncBaseline != null) {
                require(ExamArchiveIntegrity.isComplete(syncBaseline))
                write(db, BASELINE, syncBaseline)
            }
        }
    }
}
