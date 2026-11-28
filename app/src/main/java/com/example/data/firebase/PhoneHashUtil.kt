package com.example.data.firebase

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.abs

object PhoneHashUtil {

    /**
     * Normalizes local and international phone numbers into canonical E.164 format.
     * Supports Bangladesh local format (01XXXXXXXXX -> +8801XXXXXXXXX) and general E.164.
     */
    fun normalizePhoneNumber(raw: String, defaultCountryCode: String = "+880"): String {
        val cleaned = raw.trim().replace(Regex("[\\s\\-()\\.]"), "")
        if (cleaned.isEmpty()) return ""
        return when {
            cleaned.startsWith("+") -> "+" + cleaned.drop(1).filter { it.isDigit() }
            cleaned.startsWith("00") -> "+" + cleaned.drop(2).filter { it.isDigit() }
            cleaned.startsWith("0") && defaultCountryCode == "+880" && cleaned.length == 11 -> {
                "+880" + cleaned.drop(1)
            }
            cleaned.startsWith("880") && cleaned.length == 13 -> "+$cleaned"
            else -> {
                val digits = cleaned.filter { it.isDigit() }
                if (digits.isEmpty()) "" else "$defaultCountryCode${digits.trimStart('0')}"
            }
        }
    }

    /**
     * Computes privacy-preserving SHA-256 hex digest of a normalized phone number.
     */
    fun sha256Hex(normalizedPhone: String): String {
        if (normalizedPhone.isBlank()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(normalizedPhone.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Generates a deterministic, friendly unique Mamun Talk User ID (e.g. MT-482913) from Firebase UID.
     */
    fun generateUserHandle(uid: String): String {
        val hash = abs(uid.hashCode()) % 900000 + 100000
        return "MT-$hash"
    }

    fun sanitizeHandleKey(handle: String): String =
        handle.trim().lowercase().replace(Regex("[^a-z0-9_\\-]"), "")

    fun directChatId(uidA: String, uidB: String): String {
        val sorted = listOf(uidA, uidB).sorted()
        return "dm_${sorted[0]}_${sorted[1]}"
    }

    /**
     * Compresses a selected photo URI to a compact base64 JPEG thumbnail safe for Firestore sync.
     */
    fun compressImageToBase64(
        context: Context,
        uri: Uri,
        maxDimension: Int = 512,
        quality: Int = 68,
        maxBase64Length: Int = 220_000
    ): String? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, boundsOpts)
            }
            val origW = boundsOpts.outWidth.coerceAtLeast(1)
            val origH = boundsOpts.outHeight.coerceAtLeast(1)
            var sampleSize = 1
            while (origW / sampleSize > maxDimension * 2 || origH / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, decodeOpts)
            } ?: return null

            val scale = minOf(
                maxDimension.toFloat() / decoded.width.coerceAtLeast(1),
                maxDimension.toFloat() / decoded.height.coerceAtLeast(1),
                1f
            )
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
                    if (it != decoded) decoded.recycle()
                }
            } else decoded

            var currentQuality = quality
            var encoded = ""
            while (currentQuality >= 30) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, currentQuality, out)
                encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (encoded.length <= maxBase64Length) break
                currentQuality -= 12
            }
            scaled.recycle()
            if (encoded.length <= maxBase64Length) encoded else null
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts a compressed frame thumbnail and duration from a selected video URI.
     */
    fun extractVideoThumbnailAndDuration(context: Context, uri: Uri): Pair<String?, Long> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val frame = retriever.getFrameAtTime(500_000L)
            val encoded = frame?.let { bmp ->
                val scale = minOf(480f / bmp.width.coerceAtLeast(1), 480f / bmp.height.coerceAtLeast(1), 1f)
                val scaled = Bitmap.createScaledBitmap(
                    bmp,
                    (bmp.width * scale).toInt().coerceAtLeast(1),
                    (bmp.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 62, out)
                if (scaled != bmp) scaled.recycle()
                bmp.recycle()
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            }
            encoded to durationMs
        } catch (_: Exception) {
            null to 0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}
