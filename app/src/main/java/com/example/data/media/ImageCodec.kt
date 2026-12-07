package com.example.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import com.example.data.model.PendingImageAttachment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

object ImageCodec {

    // Stays safely beneath Firestore's 350,000-character security rule ceiling and 1 MiB document cap.
    private const val MAX_FIRESTORE_BASE64_CHARS = 280_000
    private const val MAX_API_DIMENSION = 1024
    private const val MAX_THUMB_DIMENSION = 512

    private val bitmapCache = object : LruCache<Int, Bitmap>(16 * 1024) { // ~16 MB in KB
        override fun sizeOf(key: Int, value: Bitmap): Int = max(1, value.byteCount / 1024)
    }

    suspend fun prepareAttachmentFromUri(
        context: Context,
        uri: Uri
    ): Result<PendingImageAttachment> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected image."))

            val srcWidth = bounds.outWidth
            val srcHeight = bounds.outHeight
            if (srcWidth <= 0 || srcHeight <= 0) {
                return@withContext Result.failure(IllegalArgumentException("Unsupported image format."))
            }

            var sampleSize = 1
            while ((srcWidth / sampleSize) > MAX_API_DIMENSION * 2 || (srcHeight / sampleSize) > MAX_API_DIMENSION * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Unable to decode image."))

            val apiBitmap = scaleDown(decoded, MAX_API_DIMENSION)
            val apiBase64 = encodeJpegBase64(apiBitmap, quality = 82)
            val firestoreThumbBase64 = compressForFirestore(apiBitmap)

            val width = apiBitmap.width
            val height = apiBitmap.height
            if (apiBitmap !== decoded) decoded.recycle()

            Result.success(
                PendingImageAttachment(
                    uriString = uri.toString(),
                    apiBase64 = apiBase64,
                    firestoreThumbnailBase64 = firestoreThumbBase64,
                    width = width,
                    height = height
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun compressBitmapForFirestore(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        compressForFirestore(bitmap)
    }

    suspend fun decodeBitmapFromBase64(rawBase64: String?): Bitmap? = withContext(Dispatchers.IO) {
        if (rawBase64.isNullOrBlank()) return@withContext null
        try {
            val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun compressBase64ForFirestore(rawBase64: String): String = withContext(Dispatchers.IO) {
        val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("Failed to decode generated image.")
        try {
            compressForFirestore(decoded)
        } finally {
            decoded.recycle()
        }
    }

    fun decodeCachedBitmap(base64: String?): Bitmap? {
        if (base64.isNullOrBlank()) return null
        val key = base64.hashCode()
        bitmapCache.get(key)?.let { return it }
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            if (bmp != null) {
                bitmapCache.put(key, bmp)
            }
            bmp
        } catch (_: Exception) {
            null
        }
    }

    private fun compressForFirestore(source: Bitmap): String {
        var maxDim = MAX_THUMB_DIMENSION
        var quality = 74
        var currentBitmap = scaleDown(source, maxDim)
        var encoded = encodeJpegBase64(currentBitmap, quality)

        while (encoded.length > MAX_FIRESTORE_BASE64_CHARS && quality >= 35) {
            quality -= 12
            if (quality < 50 && maxDim > 320) {
                maxDim = 320
                val smaller = scaleDown(source, maxDim)
                if (currentBitmap !== source) currentBitmap.recycle()
                currentBitmap = smaller
            }
            encoded = encodeJpegBase64(currentBitmap, quality)
        }

        if (currentBitmap !== source) currentBitmap.recycle()
        return encoded
    }

    private fun scaleDown(source: Bitmap, maxDimension: Int): Bitmap {
        val largest = max(source.width, source.height)
        if (largest <= maxDimension) return source
        val scale = maxDimension.toFloat() / largest.toFloat()
        val newW = max(1, (source.width * scale).toInt())
        val newH = max(1, (source.height * scale).toInt())
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }

    private fun encodeJpegBase64(bitmap: Bitmap, quality: Int): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, min(100, max(20, quality)), baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }
}
