package com.example.localgallery

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

// Bump the relevant key when the graph, pixel preparation or pooling changes.
private const val WD_KEY = "wd-vit-v3-6d1bef6b-v1"
private const val DINO_KEY = "dinov2-small-4449c5fa-combined-v1"
private const val CHUNK = 128
private const val MIN_BATCH = 32

private val TrialModel.cacheKey: String
    get() = when (this) {
        TrialModel.WD -> WD_KEY
        TrialModel.DINO -> DINO_KEY
        TrialModel.MOBILE -> error("MobileNet does not use the heart vector cache")
    }

private val TrialModel.dimensions: Int
    get() = if (this == TrialModel.DINO) 384 + 768 else WD_VECTOR_SIZE

private fun FloatArray.isUnitVector(): Boolean =
    abs(sumOf { it.toDouble() * it } - 1.0) < 0.001

// MediaStore can advance a whole library's generation in batches without changing
// any file metadata. Require a shared new generation, never a lone revision.
private fun onlyGenerationChanged(old: String, current: String): Boolean {
    if (old == current) return false
    val parts = current.split(':')
    if (parts.size != 4 || parts.any { (it.toLongOrNull() ?: -1L) < 0L }) return false
    val prefix = current.substringBeforeLast(':') + ":"
    if (!old.startsWith(prefix)) return false
    val before = old.substring(prefix.length).toLongOrNull() ?: return false
    val after = parts.last().toLong()
    return before > 0 && after > 0 && before != after
}

// Private, rebuildable data only. No photos, file names, album choices or heart flags.
internal class HeartVectorCache(
    context: Context,
    name: String = "heart-vectors.db",
    readOnly: Boolean = false
) : Closeable {
    private val db: SQLiteDatabase

    init {
        require(name.isNotBlank() && name == File(name).name && name != "." && name != "..")
        val file = File(context.noBackupFilesDir, name)
        db = if (readOnly) SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            else SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            if (!readOnly) db.execSQL(
                """CREATE TABLE IF NOT EXISTS vectors (
                    model TEXT NOT NULL, media_id INTEGER NOT NULL,
                    stamp TEXT NOT NULL, vector BLOB NOT NULL,
                    PRIMARY KEY(model, media_id)
                )"""
            )
        } catch (e: Exception) {
            db.close()
            throw e
        }
    }

    private fun hasLabels(): Boolean = db.rawQuery("PRAGMA table_info(vectors)", null).use { fields ->
        while (fields.moveToNext()) if (fields.getString(1) == "wd_tags") return@use true
        false
    }

    // No migration on application startup. A nullable column is created only by
    // explicit tag import. Replacing or pruning a vector also drops its old labels.
    fun savedWdTags(): Map<Long, Pair<String, List<String>>> {
        if (!hasLabels()) return emptyMap()
        val tags = mutableMapOf<Long, Pair<String, List<String>>>()
        db.rawQuery("SELECT media_id, stamp, wd_tags FROM vectors WHERE model = ? AND wd_tags IS NOT NULL",
            arrayOf(WD_KEY)).use { rows ->
            while (rows.moveToNext()) {
                val labels = rows.getString(2).split('\n').filter(String::isNotEmpty)
                tags[rows.getLong(0)] = rows.getString(1) to labels
            }
        }
        return tags
    }

    fun untaggedWdIds(): Set<Long> {
        val missing = if (hasLabels()) " AND wd_tags IS NULL" else ""
        val ids = mutableSetOf<Long>()
        db.rawQuery("SELECT media_id FROM vectors WHERE model = ?$missing", arrayOf(WD_KEY)).use { rows ->
            while (rows.moveToNext()) ids.add(rows.getLong(0))
        }
        return ids
    }

    fun saveWdTags(current: Map<Long, String>, changes: Map<Long, String>, tags: Map<Long, List<String>>) {
        if (tags.isEmpty()) return
        db.beginTransaction()
        try {
            if (!hasLabels()) db.execSQL("ALTER TABLE vectors ADD COLUMN wd_tags TEXT")
            // Bind the checked revision to the labels in the same transaction.
            // A later search may only have a subset of the original generation group.
            db.compileStatement(
                "UPDATE vectors SET wd_tags = ?, stamp = ? WHERE model = ? AND media_id = ? AND stamp = ? AND wd_tags IS NULL"
            ).use { update ->
                update.bindString(3, WD_KEY)
                for ((id, words) in tags) {
                    val stamp = current.getValue(id)
                    update.bindString(1, words.joinToString("\n"))
                    update.bindString(2, stamp)
                    update.bindLong(4, id)
                    update.bindString(5, changes[id] ?: stamp)
                    check(update.executeUpdateDelete() == 1)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // Each successful extraction is its own atomic checkpoint, independent of UI lifetime.
    fun put(model: TrialModel, id: Long, stamp: String, vector: FloatArray) {
        require(vector.size == model.dimensions && vector.isUnitVector())
        val bytes = ByteArray(vector.size * Float.SIZE_BYTES)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().put(vector)
        db.execSQL(
            "INSERT OR REPLACE INTO vectors(model, media_id, stamp, vector) VALUES (?, ?, ?, ?)",
            arrayOf(model.cacheKey, id, stamp, bytes)
        )
    }

    // Count overlap separately for each model. Uncached candidates must not dilute
    // the ratio for a model that was only partway through its first scan.
    fun batchChanges(model: TrialModel, current: Map<Long, String>): Map<Long, String> {
        if (current.size < MIN_BATCH) return emptyMap()
        val changed = mutableMapOf<Long, String>()
        var overlap = 0
        db.rawQuery("SELECT media_id, stamp FROM vectors WHERE model = ?", arrayOf(model.cacheKey)).use { rows ->
            while (rows.moveToNext()) {
                val id = rows.getLong(0)
                val stamp = current[id] ?: continue
                overlap++
                val old = rows.getString(1)
                if (onlyGenerationChanged(old, stamp)) changed[id] = old
            }
        }
        val required = maxOf(MIN_BATCH.toLong(), (overlap * 9L + 9) / 10) // At least 90% of overlapping rows.
        if (changed.size < required) return emptyMap()
        // A small WD cache may have only one member of a group. Count distinct
        // current images across the whole selected scope, never duplicate model rows.
        val groups = current.values.groupingBy { it.substringAfterLast(':') }.eachCount()
        val shared = changed.filterKeys { id -> groups.getValue(current.getValue(id).substringAfterLast(':')) > 1 }
        return if (shared.size >= required) shared else emptyMap()
    }

    // Only a user-initiated operation may advance the baseline. Require an actual
    // validated cache hit and compare the old stamp before writing metadata.
    fun confirmChanges(
        model: TrialModel, current: Map<Long, String>, previous: Map<Long, String>, hits: Set<Long>
    ) {
        if (previous.isEmpty()) return
        db.beginTransaction()
        try {
            db.compileStatement(
                "UPDATE vectors SET stamp = ? WHERE model = ? AND media_id = ? AND stamp = ?"
            ).use { update ->
                update.bindString(2, model.cacheKey)
                for ((id, old) in previous) {
                    if (id !in hits) continue
                    update.bindString(1, current.getValue(id))
                    update.bindLong(3, id)
                    update.bindString(4, old)
                    update.executeUpdateDelete()
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun read(
        model: TrialModel, stamps: Map<Long, String>, previous: Map<Long, String> = emptyMap(),
        onHit: (Long, FloatArray) -> Unit
    ) {
        val dimensions = model.dimensions
        // Stable input order for streaming preference groups. Keep each cursor well under
        // a CursorWindow even with the wider DINO vectors and a very large album.
        for (ids in stamps.keys.sorted().asSequence().chunked(CHUNK)) {
            val placeholders = ids.joinToString(",") { "?" }
            db.rawQuery(
                """SELECT media_id, stamp, vector FROM vectors
                   WHERE model = ? AND media_id IN ($placeholders)
                   AND length(vector) = ${dimensions * Float.SIZE_BYTES} ORDER BY media_id""",
                arrayOf(model.cacheKey, *ids.map(Long::toString).toTypedArray())
            ).use { rows ->
                while (rows.moveToNext()) {
                    val id = rows.getLong(0)
                    val stored = rows.getString(1)
                    if (stamps[id] != stored && previous[id] != stored) continue
                    val vector = FloatArray(dimensions)
                    ByteBuffer.wrap(rows.getBlob(2)).order(ByteOrder.LITTLE_ENDIAN)
                        .asFloatBuffer().get(vector)
                    if (vector.isUnitVector()) onHit(id, vector)
                }
            }
        }
    }

    // Pass the entire visible library, never just the selected candidate albums.
    fun prune(visibleIds: Set<Long>) {
        val obsolete = mutableListOf<Long>()
        db.beginTransaction()
        try {
            db.rawQuery("SELECT rowid, media_id, model FROM vectors", null).use { rows ->
                while (rows.moveToNext()) {
                    val key = rows.getString(2)
                    if ((key != WD_KEY && key != DINO_KEY) || rows.getLong(1) !in visibleIds) {
                        obsolete.add(rows.getLong(0))
                    }
                }
            }
            for (ids in obsolete.asSequence().chunked(CHUNK)) {
                db.delete("vectors", "rowid IN (${ids.joinToString(",") { "?" }})",
                    ids.map(Long::toString).toTypedArray())
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun close() = db.close()
}
