package com.denemelab.preview

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Android SAF (Storage Access Framework) & FileProvider coordinator for DenemeLab
 * full JSON backup export, atomic restore/merge, and external sharing.
 */
object BackupManager {
    private const val PREFS_NAME = "denemelab_local_v1"
    private const val FOCUS_KEY = "focus_completions_v1"
    private const val PUBLISHER_KEY = "publisher_catalog_v1"
    private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024

    fun defaultBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.ROOT).format(Date(nowMillis))
        return "denemelab_yedek_$stamp.json"
    }

    fun createSnapshot(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): BackupSnapshot {
        val raw = ExamArchiveStore.current(context)
        require(ExamArchiveIntegrity.isComplete(raw)) { "Deneme arşivi eksik okunuyor; orijinal kayıt korundu. Eksik yedek dışa aktarılmadı." }
        return BackupSnapshot(
        schemaVersion = BackupCodec.CURRENT_SCHEMA_VERSION,
        exportedAt = nowMillis,
        appVersion = BuildConfig.VERSION_NAME,
        exams = ExamJsonCodec.decode(raw),
        questions = LocalData.loadQuestions(context),
        focusCompletions = FocusJournal.load(context),
        target = LocalData.loadTarget(context),
        profile = LocalData.loadProfile(context)
        )
    }

    /**
     * Restores legacy metadata in preferences and commits exam records transactionally in SQLite,
     * registers any new publisher names into [PublisherCatalog], and invalidates cached catalog state.
     *
     * When [merge] is `true`, incoming records are merged with existing local records by ID
     * (conflicting IDs are rejected) rather than wiping existing records.
     */
    fun restoreSnapshot(
        context: Context,
        snapshot: BackupSnapshot,
        merge: Boolean = false
    ): BackupSummary = synchronized(LocalData) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val original = ExamArchiveStore.current(context)
        if (merge && !ExamArchiveIntegrity.isComplete(original)) throw IOException("Mevcut arşiv eksik okunuyor; birleştirme veri kaybına yol açabilir.")
        require(ExamArchiveIntegrity.canWrite(snapshot.exams)) { "Yedek deneme verileri eksiksiz doğrulanamadı." }
        val finalExams = if (merge) {
            val byId = LinkedHashMap<Long, ExamRecord>()
            snapshot.exams.forEach { byId[it.id] = it }
            ExamJsonCodec.decode(original).forEach { existing ->
                val incoming = byId[existing.id]
                require(incoming == null || incoming == existing) { "Aynı kimlikli farklı deneme kayıtları var; birleştirme durduruldu." }
                byId.putIfAbsent(existing.id, existing)
            }
            byId.values.sortedByDescending { it.createdAt }
        } else {
            snapshot.exams.sortedByDescending { it.createdAt }
        }

        val finalQuestions = if (merge) {
            val byId = LinkedHashMap<Long, QuestionRecord>()
            snapshot.questions.forEach { byId[it.id] = it }
            LocalData.loadQuestions(context).forEach { existing ->
                byId.putIfAbsent(existing.id, existing)
            }
            byId.values.sortedByDescending { it.createdAt }
        } else {
            snapshot.questions.sortedByDescending { it.createdAt }
        }

        val finalFocus = if (merge) {
            val byId = LinkedHashMap<String, FocusCompletion>()
            snapshot.focusCompletions.forEach { byId[it.id] = it }
            FocusJournal.load(context).forEach { existing ->
                byId.putIfAbsent(existing.id, existing)
            }
            byId.values.sortedByDescending { it.completedAt }
        } else {
            snapshot.focusCompletions.sortedByDescending { it.completedAt }
        }

        val currentTarget = LocalData.loadTarget(context)
        val finalTarget = if (merge &&
            snapshot.target.university.isBlank() &&
            snapshot.target.department.isBlank() &&
            snapshot.target.programCode <= 0L
        ) {
            currentTarget
        } else {
            snapshot.target
        }

        val currentProfile = LocalData.loadProfile(context)
        val finalProfile = if (merge &&
            snapshot.profile.firstName.isBlank() &&
            snapshot.profile.surname.isBlank()
        ) {
            currentProfile
        } else {
            snapshot.profile
        }

        val existingPublishers = PublisherCatalog.list(context)
        val publisherMap = LinkedHashMap<String, PublisherBrand>()
        existingPublishers.forEach { publisherMap[it.key] = it }
        finalExams.forEach { exam ->
            val pubName = exam.publisher.trim()
            val key = PublisherCatalog.normalize(pubName)
            if (key.isNotBlank() && !publisherMap.containsKey(key)) {
                publisherMap[key] = PublisherBrand(key = key, displayName = pubName, logoFile = "")
            }
        }
        val mergedPublishers = publisherMap.values.sortedBy {
            it.displayName.lowercase(Locale.forLanguageTag("tr-TR"))
        }

        require(ExamArchiveIntegrity.canWrite(finalExams)) { "Birleştirilen deneme verileri doğrulanamadı." }
        val committed = prefs.edit()
            .putString("questions", QuestionJsonCodec.encode(finalQuestions))
            .putString(FOCUS_KEY, FocusJournal.encode(finalFocus))
            .putString(PUBLISHER_KEY, PublisherCatalog.encode(mergedPublishers))
            .putString("university", finalTarget.university)
            .putString("department", finalTarget.department)
            .putString("targetRank", finalTarget.targetRank)
            .putString("schoolGrade", finalTarget.schoolGrade)
            .putLong("programCode", finalTarget.programCode)
            .putString("universityType", finalTarget.universityType)
            .putString("language", finalTarget.language)
            .putString("scholarship", finalTarget.scholarship)
            .putString("scoreType", finalTarget.scoreType)
            .putBoolean("brokenObp", finalTarget.brokenObp)
            .putString("studentFirstName", finalProfile.firstName)
            .putString("studentSurname", finalProfile.surname)
            .putString("studentGrade", finalProfile.grade.ifBlank { "Seçilmedi" })
            .putString("studentPictureUri", finalProfile.pictureUri)
            .commit()

        if (!committed) {
            throw IOException("Yedek verileri cihaza kaydedilemedi.")
        }

        ExamArchiveStore.replace(context, original, ExamJsonCodec.encode(finalExams), allowRecovery = !merge)
        PublisherCatalog.clearCache()

        BackupSummary(
            schemaVersion = snapshot.schemaVersion,
            exportedAt = snapshot.exportedAt,
            examCount = finalExams.size,
            questionCount = finalQuestions.size,
            focusCompletionCount = finalFocus.size,
            hasTarget = finalTarget.university.isNotBlank() || finalTarget.department.isNotBlank() || finalTarget.programCode > 0L,
            hasProfile = finalProfile.firstName.isNotBlank() || finalProfile.surname.isNotBlank()
        )
    }

    /**
     * Export exact raw bytes as JSON strings, even when the legacy decoder cannot read them.
     * This is a recovery bundle, not a normal restore file.
     */
    fun exportArchiveRecoveryToUri(context: Context, uri: Uri): Result<Unit> = runCatching {
        val bundle = synchronized(LocalData) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            org.json.JSONObject()
                .put("format", "denemelab-archive-recovery-v1")
                .put("exportedAt", System.currentTimeMillis())
                .put("currentArchiveRaw", runCatching { ExamArchiveStore.current(context) }.getOrNull() ?: org.json.JSONObject.NULL)
                .put("previousArchiveRaw", runCatching { ExamArchiveStore.previous(context) }.getOrNull() ?: org.json.JSONObject.NULL)
                .put("legacyArchiveRaw", prefs.getString("exams", "[]") ?: "[]")
                .put("legacyPreviousRaw", prefs.getString(ExamArchiveIntegrity.PREVIOUS_ARCHIVE_KEY, null) ?: org.json.JSONObject.NULL)
                .toString()
        }
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Kurtarma dosyası açılamadı.")
        out.use { it.write(bundle.toByteArray(StandardCharsets.UTF_8)); it.flush() }
    }

    fun exportToUri(context: Context, uri: Uri): Result<BackupSummary> = runCatching {
        val snapshot = createSnapshot(context)
        val json = BackupCodec.encode(snapshot)
        val out = context.contentResolver.openOutputStream(uri, "wt")
            ?: context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Yedek dosyası yazmak için açılamadı.")
        out.use { stream ->
            stream.write(json.toByteArray(StandardCharsets.UTF_8))
            stream.flush()
        }
        snapshot.summary()
    }

    fun importFromUri(
        context: Context,
        uri: Uri,
        merge: Boolean = false
    ): Result<BackupSummary> = runCatching {
        val json = readBoundedUtf8(context, uri)
        val root = org.json.JSONObject(json)
        require(root.has("exams") && !root.isNull("exams")) { "Bu dosyada deneme arşivi yok; mevcut arşiv değiştirilmedi." }
        if (root.has("exams") && !root.isNull("exams")) {
            val rawExams = root.getJSONArray("exams").toString()
            require(ExamArchiveIntegrity.isComplete(rawExams)) { "Yedek deneme listesi eksik veya bozuk; hiçbir kayıt değiştirilmedi." }
        }
        val snapshot = BackupCodec.decode(json)
        restoreSnapshot(context, snapshot, merge = merge)
    }

    /** Explicit recovery of exam records only, retaining the previous raw archive. */
    fun recoverExamsFromUri(context: Context, uri: Uri): Result<Unit> = runCatching {
        val root = org.json.JSONObject(readBoundedUtf8(context, uri))
        val raw = root.getJSONArray("exams").toString()
        require(ExamArchiveIntegrity.isComplete(raw)) { "Yedek deneme arşivi doğrulanamadı." }
        require(ExamArchiveIntegrity.canWrite(ExamJsonCodec.decode(raw))) { "Yedek kayıtları eksiksiz değil." }
        synchronized(LocalData) {
            val before = ExamArchiveStore.current(context)
            // The next cloud sync must be a deliberate manual operation.
            check(context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean("cloud_auto_foreground_v1", false).commit())
            ExamArchiveStore.replace(context, before, raw, allowRecovery = true)
        }
    }

    fun shareBackup(context: Context): Result<Unit> = runCatching {
        val snapshot = createSnapshot(context)
        val json = BackupCodec.encode(snapshot)
        val shareDir = File(context.cacheDir, "backup_share")
        if (!shareDir.exists() && !shareDir.mkdirs()) {
            throw IOException("Paylaşım klasörü oluşturulamadı.")
        }
        val shareFile = File(shareDir, "denemelab_yedek.json")
        shareFile.writeText(json, StandardCharsets.UTF_8)
        if (!shareFile.isFile || shareFile.length() == 0L) {
            throw IOException("Yedek dosyası oluşturulamadı.")
        }
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            shareFile
        )
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_SUBJECT, "DenemeLab Veri Yedeği (JSON)")
            putExtra(
                Intent.EXTRA_TEXT,
                "DenemeLab yedeği: ${snapshot.exams.size} deneme, ${snapshot.questions.size} soru."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, "DenemeLab yedeğini paylaş").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    @Throws(IOException::class)
    private fun readBoundedUtf8(context: Context, uri: Uri): String {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Seçilen yedek dosyası açılamadı.")
        val out = ByteArrayOutputStream()
        input.use { stream ->
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_BACKUP_BYTES) {
                    throw IOException("Yedek dosyası çok büyük (maksimum 16 MB).")
                }
                out.write(buffer, 0, read)
            }
        }
        return out.toString(StandardCharsets.UTF_8.name())
    }
}
