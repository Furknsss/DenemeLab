package com.denemelab.preview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Safe app-private image persistence with EXIF-aware orientation correction,
 * bounded downsampling, intermediate bitmap recycling, canonical path-traversal
 * guards, and FileProvider camera capture URIs.
 */
object AppImageStorage {
    private const val MAX_INPUT_BYTES = 24 * 1024 * 1024
    private val SUBDIR_PATTERN = Regex("[a-zA-Z0-9_-]+")
    private val PREFIX_SANITIZE = Regex("[^a-zA-Z0-9_-]")

    fun copyUriToInternal(
        context: Context,
        uri: Uri,
        subdir: String,
        maxSidePx: Int = 1600,
        quality: Int = 88
    ): String? {
        val cleanSubdir = subdir.trim()
        if (!cleanSubdir.matches(SUBDIR_PATTERN)) return null

        val bytes = readBoundedBytes(context, uri) ?: return null
        if (bytes.isEmpty()) return null

        val orientation = readExifOrientation(bytes)
        val targetMax = maxSidePx.coerceAtLeast(64)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        val longest = max(bounds.outWidth, bounds.outHeight)
        while (longest / (sampleSize * 2) >= targetMax) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null

        var rotated: Bitmap = decoded
        var finalBitmap: Bitmap = decoded
        var outFile: File? = null
        return try {
            rotated = applyExifOrientation(decoded, orientation)
            if (rotated !== decoded) {
                decoded.recycle()
            }

            finalBitmap = scaleDownIfNeeded(rotated, targetMax)
            if (finalBitmap !== rotated) {
                rotated.recycle()
            }

            val dir = File(context.filesDir, cleanSubdir)
            if (!dir.exists() && !dir.mkdirs()) return null

            val target = File(dir, "${UUID.randomUUID()}.jpg")
            outFile = target
            val compressed = FileOutputStream(target).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), out)
            }
            if (!compressed || !target.isFile || target.length() == 0L) {
                target.delete()
                null
            } else {
                "$cleanSubdir/${target.name}"
            }
        } catch (_: Exception) {
            outFile?.delete()
            null
        } finally {
            if (!finalBitmap.isRecycled) finalBitmap.recycle()
            if (rotated !== finalBitmap && !rotated.isRecycled) rotated.recycle()
            if (decoded !== rotated && decoded !== finalBitmap && !decoded.isRecycled) decoded.recycle()
        }
    }

    fun resolveFile(context: Context, relativePath: String): File? {
        val cleanPath = relativePath.trim()
        if (cleanPath.isEmpty()) return null
        if (cleanPath.startsWith("/") || cleanPath.startsWith("\\")) return null
        if (cleanPath.contains("..") || cleanPath.contains("\\") || cleanPath.contains('\u0000')) return null

        return runCatching {
            val baseDir = context.filesDir.canonicalFile
            val candidate = File(baseDir, cleanPath).canonicalFile
            val basePrefix = baseDir.path.trimEnd(File.separatorChar) + File.separator
            if (!candidate.path.startsWith(basePrefix)) return null
            candidate.takeIf { it.isFile }
        }.getOrNull()
    }

    fun deleteFile(context: Context, relativePath: String): Boolean {
        val file = resolveFile(context, relativePath) ?: return false
        return runCatching { file.delete() }.getOrDefault(false)
    }

    fun createCameraCaptureUri(context: Context, prefix: String = "capture"): Pair<Uri, File> {
        val safePrefix = prefix.replace(PREFIX_SANITIZE, "").take(32).ifBlank { "capture" }
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val file = File(
            dir,
            "${safePrefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.jpg"
        )
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return uri to file
    }

    private fun readBoundedBytes(context: Context, uri: Uri): ByteArray? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_INPUT_BYTES) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun readExifOrientation(bytes: ByteArray): Int = runCatching {
        ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, targetMax: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= targetMax) return bitmap
        val scale = targetMax.toFloat() / longest.toFloat()
        val scaledW = max(1, (bitmap.width * scale).roundToInt())
        val scaledH = max(1, (bitmap.height * scale).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, scaledW, scaledH, true)
    }
}
