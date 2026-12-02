package com.denemelab.preview

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Opt-in cloud transport. An unconfigured build remains fully offline. */
object CloudArchiveSync {
    private const val PREFS = "denemelab_local_v1"
    private const val OWNER = "cloud_archive_owner_v1"
    private const val BASELINE = "cloud_archive_baseline_v1"
    private const val AUTO = "cloud_auto_foreground_v1"
    private const val MAX_BYTES = 600_000
    private val mutex = Mutex()
    data class Outcome(val count: Int, val changedLocally: Boolean)

    fun configured(context: Context): Boolean =
        FirebaseApp.getApps(context).any { it.name == FirebaseApp.DEFAULT_APP_NAME }

    fun auth(context: Context): FirebaseAuth? =
        if (configured(context)) FirebaseAuth.getInstance() else null

    fun autoEnabled(context: Context): Boolean = configured(context) &&
        auth(context)?.currentUser != null &&
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(AUTO, false)

    fun setAutoEnabled(context: Context, enabled: Boolean): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (enabled) {
            val user = auth(context)?.currentUser ?: return false
            val project = FirebaseApp.getInstance().options.projectId ?: return false
            if (!user.isEmailVerified || prefs.getString(OWNER, null) != "$project/${user.uid}" ||
                !prefs.contains(BASELINE)) return false
        }
        return prefs.edit().putBoolean(AUTO, enabled).commit()
    }

    suspend fun signIn(context: Context, email: String, password: String) {
        val auth = requireNotNull(auth(context)) { "Firebase yapılandırılmadı." }
        auth.signInWithEmailAndPassword(email.trim(), password).await()
    }

    suspend fun register(context: Context, email: String, password: String) {
        val auth = requireNotNull(auth(context)) { "Firebase yapılandırılmadı." }
        val user = requireNotNull(auth.createUserWithEmailAndPassword(email.trim(), password).await().user)
        user.sendEmailVerification().await()
    }

    suspend fun resendVerification(context: Context) {
        val user = requireNotNull(auth(context)?.currentUser) { "Önce giriş yap." }
        user.sendEmailVerification().await()
    }

    private data class LocalState(val raw: String, val records: List<ExamRecord>, val baseline: List<ExamRecord>)

    suspend fun sync(context: Context): Outcome = mutex.withLock {
        withContext(Dispatchers.IO) {
            val auth = requireNotNull(auth(context)) { "Firebase yapılandırılmadı." }
            val user = requireNotNull(auth.currentUser) { "Önce giriş yap." }
            user.reload().await()
            require(user.isEmailVerified) { "Bulut aktarımından önce e-posta adresini doğrula." }
            val uid = user.uid
            val project = requireNotNull(FirebaseApp.getInstance().options.projectId)
            val owner = "$project/$uid"
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val local = synchronized(LocalData) {
                val savedOwner = prefs.getString(OWNER, null)
                require(savedOwner == null || savedOwner == owner) {
                    "Yerel arşiv başka bir bulut hesabına bağlı. Hesaplar arası otomatik aktarım engellendi."
                }
                val raw = prefs.getString("exams", "[]") ?: error("Arşiv okunamadı.")
                val baseRaw = prefs.getString(BASELINE, "[]") ?: error("Eşitleme tabanı okunamadı.")
                require(ExamArchiveIntegrity.isComplete(raw) && ExamArchiveIntegrity.isComplete(baseRaw)) {
                    "Yerel arşiv eksik okunuyor; bulut işlemi durduruldu."
                }
                // Bind ownership before any cloud write. Never silently change accounts.
                check(prefs.edit().putString(OWNER, owner).commit()) { "Hesap bağlantısı saklanamadı." }
                LocalState(raw, ExamJsonCodec.decode(raw), ExamJsonCodec.decode(baseRaw))
            }
            val doc = FirebaseFirestore.getInstance().collection("users").document(uid)
                .collection("denemelab").document("examArchive")
            val mergedRaw = FirebaseFirestore.getInstance().runTransaction { tx ->
                val snapshot = tx.get(doc)
                require(snapshot.exists() || local.baseline.isEmpty()) { "Önceden eşitlenmiş bulut arşivi bulunamadı; silme yayılmadı." }
                if (snapshot.exists()) {
                    require(snapshot.getLong("schemaVersion") == 1L && snapshot.getString("owner") == uid) {
                        "Bulut arşiv sürümü veya sahibi doğrulanamadı."
                    }
                }
                val remoteRaw = if (snapshot.exists()) requireNotNull(snapshot.getString("archive")) else "[]"
                require(remoteRaw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES && ExamArchiveIntegrity.isComplete(remoteRaw)) {
                    "Bulut arşivi eksik veya desteklenen boyutun dışında; veri değiştirilmedi."
                }
                val remote = ExamJsonCodec.decode(remoteRaw)
                val merged = ExamSyncReconciler.merge(local.baseline, local.records, remote)
                require(merged.safeToCommit) {
                    "${merged.conflicts.size} denemede çakışan düzenleme var; iki kopya da korundu. Önce JSON yedeklerini sakla."
                }
                require(ExamArchiveIntegrity.canWrite(merged.records)) { "Birleştirilen arşiv doğrulanamadı." }
                val payload = ExamJsonCodec.encode(merged.records)
                require(payload.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) {
                    "Bulut arşiv boyut sınırı aşıldı. Yerel arşivin korundu."
                }
                if (!snapshot.exists() || merged.records.sortedBy { it.id } != remote.sortedBy { it.id }) {
                    tx.set(doc, mapOf("schemaVersion" to 1, "owner" to uid,
                        "archive" to payload, "updatedAt" to FieldValue.serverTimestamp()))
                }
                payload
            }.await()
            synchronized(LocalData) {
                check(auth.currentUser?.uid == uid) { "Hesap değişti; yerel arşiv güncellenmedi." }
                check(prefs.getString("exams", "[]") == local.raw) {
                    "Eşitleme sırasında yerel arşiv değişti. Yerel kayıtlar korundu; yeniden eşitle."
                }
                val result = ExamJsonCodec.decode(mergedRaw)
                val changed = local.records.sortedBy { it.id } != result.sortedBy { it.id }
                val editor = prefs.edit().putString(BASELINE, mergedRaw)
                if (changed) editor.putString(ExamArchiveIntegrity.PREVIOUS_ARCHIVE_KEY, local.raw).putString("exams", mergedRaw)
                check(editor.commit()) { "Bulut işlemi tamamlandı ancak yerel güncelleme kaydedilemedi." }
                Outcome(result.size, changed)
            }
        }
    }

    private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
        addOnCompleteListener { result ->
            if (!cont.isActive) return@addOnCompleteListener
            if (result.isSuccessful) cont.resume(result.result)
            else cont.resumeWithException(result.exception ?: IllegalStateException("Bulut işlemi tamamlanamadı."))
        }
    }
}
