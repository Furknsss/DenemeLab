package com.denemelab.preview

data class ExamSyncConflict(
    val id: Long,
    val baseline: ExamRecord?,
    val local: ExamRecord?,
    val remote: ExamRecord?
)

data class ExamSyncMerge(
    val records: List<ExamRecord>,
    val conflicts: List<ExamSyncConflict>
) {
    val safeToCommit: Boolean get() = conflicts.isEmpty()
}

/**
 * Three-way merge for a known shared baseline. A missing record in one side
 * means a deletion only if it was present in that baseline. Divergent edits
 * and delete/edit conflicts must be resolved by the user, never last-writer-wins.
 */
object ExamSyncReconciler {
    fun merge(
        baseline: List<ExamRecord>,
        local: List<ExamRecord>,
        remote: List<ExamRecord>
    ): ExamSyncMerge {
        fun index(records: List<ExamRecord>): Map<Long, ExamRecord> {
            val byId = records.associateBy { it.id }
            require(byId.size == records.size) { "Yinelenen deneme kimliği" }
            return byId
        }
        val b = index(baseline)
        val l = index(local)
        val r = index(remote)
        val merged = mutableListOf<ExamRecord>()
        val conflicts = mutableListOf<ExamSyncConflict>()
        for (id in (b.keys + l.keys + r.keys).sorted()) {
            val base = b[id]
            val left = l[id]
            val right = r[id]
            val record = when {
                left == right -> left
                left == base -> right
                right == base -> left
                else -> {
                    conflicts.add(ExamSyncConflict(id, base, left, right))
                    left // provisional only; safeToCommit is false
                }
            }
            if (record != null) merged.add(record)
        }
        return ExamSyncMerge(merged.sortedWith(compareByDescending<ExamRecord> { it.examDate }
            .thenByDescending { it.createdAt }.thenByDescending { it.id }), conflicts)
    }
}
