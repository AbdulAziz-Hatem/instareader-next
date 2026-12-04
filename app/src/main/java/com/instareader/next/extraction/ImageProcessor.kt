package com.instareader.next.extraction

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Editable transform specification for a queued camera or gallery photo before OCR.
 */
data class QueuedPhotoItem(
    val file: File,
    val rotationDegrees: Int = 0,
    val leftFraction: Float = 0f,
    val topFraction: Float = 0f,
    val rightFraction: Float = 1f,
    val bottomFraction: Float = 1f
) {
    val isModified: Boolean
        get() = rotationDegrees % 360 != 0 ||
            leftFraction > 0.01f ||
            topFraction > 0.01f ||
            rightFraction < 0.99f ||
            bottomFraction < 0.99f
}

/**
 * Decodes, normalizes EXIF orientation, crops/rotates, and downscales photos for fast,
 * memory-safe on-device preview and Gemini Vision OCR upload.
 */
object ImageProcessor {

    private const val MAX_OCR_DIMENSION = 1600
    private const val MAX_PREVIEW_DIMENSION = 900
    private const val JPEG_OCR_QUALITY = 86

    fun renderPreviewBitmap(item: QueuedPhotoItem): Bitmap? =
        loadTransformedBitmap(item, MAX_PREVIEW_DIMENSION)

    fun prepareJpegBytesForOcr(item: QueuedPhotoItem): ByteArray {
        val bmp = loadTransformedBitmap(item, MAX_OCR_DIMENSION) ?: return item.file.readBytes()
        return try {
            ByteArrayOutputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.JPEG, JPEG_OCR_QUALITY, out)
                out.toByteArray()
            }
        } finally {
            bmp.recycle()
        }
    }

    private fun loadTransformedBitmap(item: QueuedPhotoItem, maxDimension: Int): Bitmap? {
        if (!item.file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(item.file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        val decoded = BitmapFactory.decodeFile(item.file.absolutePath, decodeOpts) ?: return null

        val exifAngle = readExifRotationDegrees(item.file)
        val totalRotation = ((exifAngle + item.rotationDegrees) % 360 + 360) % 360

        val rotated = if (totalRotation != 0) {
            val matrix = Matrix().apply { postRotate(totalRotation.toFloat()) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val leftFrac = item.leftFraction.coerceIn(0f, 0.9f)
        val rightFrac = item.rightFraction.coerceIn(leftFrac + 0.05f, 1f)
        val topFrac = item.topFraction.coerceIn(0f, 0.9f)
        val bottomFrac = item.bottomFraction.coerceIn(topFrac + 0.05f, 1f)

        val needsCrop = leftFrac > 0.01f || topFrac > 0.01f || rightFrac < 0.99f || bottomFrac < 0.99f
        val cropped = if (needsCrop) {
            val x = (leftFrac * rotated.width).roundToInt().coerceIn(0, (rotated.width - 1).coerceAtLeast(0))
            val y = (topFrac * rotated.height).roundToInt().coerceIn(0, (rotated.height - 1).coerceAtLeast(0))
            val w = ((rightFrac - leftFrac) * rotated.width).roundToInt().coerceIn(1, (rotated.width - x).coerceAtLeast(1))
            val h = ((bottomFrac - topFrac) * rotated.height).roundToInt().coerceIn(1, (rotated.height - y).coerceAtLeast(1))
            Bitmap.createBitmap(rotated, x, y, w, h).also {
                if (it !== rotated) rotated.recycle()
            }
        } else {
            rotated
        }

        val largest = max(cropped.width, cropped.height)
        if (largest <= maxDimension) return cropped
        val scale = maxDimension.toFloat() / largest.toFloat()
        val dstW = (cropped.width * scale).roundToInt().coerceAtLeast(1)
        val dstH = (cropped.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(cropped, dstW, dstH, true).also {
            if (it !== cropped) cropped.recycle()
        }
    }

    private fun readExifRotationDegrees(file: File): Int = runCatching {
        when (
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    }.getOrDefault(0)

    private fun calculateInSampleSize(rawWidth: Int, rawHeight: Int, reqMaxDim: Int): Int {
        var inSample = 1
        var longest = max(rawWidth, rawHeight)
        while (longest / inSample > reqMaxDim * 2) {
            inSample *= 2
        }
        return inSample.coerceAtLeast(1)
    }
}
