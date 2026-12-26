package com.example.localgallery

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.google.gson.Gson
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class PhotoPoint(val x: Float, val y: Float)

internal data class BrushStyle(
    val color: Int = 0xFF56E7FF.toInt(),
    val width: Float = 0.0055f,
    val opacity: Float = 1f
)

internal data class BoxDefaults(
    val color: Int = 0xFFFFBC4A.toInt(),
    val opacity: Float = 0.86f,
    val dimensions: BoxVector = BoxVector(0.22f, 0.22f, 0.17f)
)

internal data class PhotoInk(
    val eraser: Boolean,
    val style: BrushStyle,
    val points: List<PhotoPoint>
)

internal data class PhotoAnalysisDocument(
    val ink: List<PhotoInk> = emptyList(),
    val boxes: List<PhotoBox> = emptyList(),
    val inkVisible: Boolean = true,
    val boxesVisible: Boolean = true,
    val rotation: Int = 0
)

internal class PhotoAnalysisStore(context: Context, scope: CoroutineScope) {
    private val directory = File(context.filesDir, "photo-analysis")
    private val preferences = context.getSharedPreferences("photo_analysis", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val pending = ConcurrentHashMap<String, PhotoAnalysisDocument>()
    private val wakeWriter = Channel<Unit>(Channel.CONFLATED)
    private val failedWrites = MutableStateFlow<Set<String>>(emptySet())
    val writeErrors = failedWrites.asStateFlow()

    init {
        scope.launch(Dispatchers.IO) {
            for (signal in wakeWriter) {
                for ((key, document) in pending.entries.toList()) {
                    try {
                        synchronized(fileLock) { write(fileFor(key), document) }
                        pending.remove(key, document)
                        failedWrites.update { it - key }
                    } catch (error: IOException) {
                        Log.e("PhotoAnalysis", "Could not save analysis", error)
                        failedWrites.update { it + key }
                    }
                }
            }
        }
    }

    fun brush(): BrushStyle {
        val defaults = BrushStyle()
        return BrushStyle(
            color = preferences.getInt("color", defaults.color),
            width = preferences.getFloat("width", defaults.width),
            opacity = preferences.getFloat("opacity", defaults.opacity)
        )
    }

    fun saveBrush(brush: BrushStyle) {
        preferences.edit().putInt("color", brush.color).putFloat("width", brush.width)
            .putFloat("opacity", brush.opacity).apply()
    }

    fun boxDefaults(): BoxDefaults {
        val defaults = BoxDefaults()
        return BoxDefaults(
            preferences.getInt("box_color", defaults.color),
            preferences.getFloat("box_opacity", defaults.opacity),
            BoxVector(
                preferences.getFloat("box_width", defaults.dimensions.x),
                preferences.getFloat("box_height", defaults.dimensions.y),
                preferences.getFloat("box_depth", defaults.dimensions.z)
            )
        )
    }

    fun saveBoxDefaults(box: PhotoBox) {
        val typical = box.dimensions.scaled((0.75f / maxOf(
            box.dimensions.x, box.dimensions.y, box.dimensions.z
        )).coerceAtMost(1f))
        preferences.edit().putInt("box_color", box.color).putFloat("box_opacity", box.opacity)
            .putFloat("box_width", typical.x.coerceAtLeast(MinBoxSize))
            .putFloat("box_height", typical.y.coerceAtLeast(MinBoxSize))
            .putFloat("box_depth", typical.z.coerceAtLeast(MinBoxSize)).apply()
    }

    suspend fun load(key: String): PhotoAnalysisDocument = withContext(Dispatchers.IO) {
        pending[key]?.let { return@withContext it }
        val document = synchronized(fileLock) {
            try {
                fileFor(key).openRead().bufferedReader(Charsets.UTF_8).use { reader ->
                    gson.fromJson(reader, PhotoAnalysisDocument::class.java)
                        ?: throw IOException("Empty analysis document")
                }
            } catch (_: FileNotFoundException) {
                PhotoAnalysisDocument()
            }
        }
        pending[key] ?: document
    }

    fun save(key: String, document: PhotoAnalysisDocument) {
        pending[key] = document
        wakeWriter.trySend(Unit)
    }

    private fun fileFor(key: String): AtomicFile {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return AtomicFile(File(directory, "$hash.json"))
    }

    private fun write(file: AtomicFile, document: PhotoAnalysisDocument) {
        val data = gson.toJson(document).toByteArray(Charsets.UTF_8)
        val stream = file.startWrite()
        try {
            stream.write(data)
            file.finishWrite(stream)
        } catch (error: IOException) {
            file.failWrite(stream)
            throw error
        }
    }

    private companion object {
        // AtomicFile requires readers and writers to coordinate even across store instances.
        val fileLock = Any()
    }
}
