package com.ciphertalk.app.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * Декодирует картинку из content-URI, ужимает по длинной стороне и
 * кодирует WebP. Качество понижается, пока файл не влезет в лимит.
 *
 * Bucket'ы `avatars` и `stickers` принимают только `image/webp`, поэтому
 * конвертация делается на клиенте до загрузки.
 */
fun compressImageToWebp(
    context: Context,
    uri: Uri,
    maxSide: Int,
    maxBytes: Int
): ByteArray? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    val original = input.use { BitmapFactory.decodeStream(it) } ?: return null

    val scale = minOf(1f, maxSide.toFloat() / maxOf(original.width, original.height))
    val scaled = if (scale < 1f) {
        Bitmap.createScaledBitmap(
            original,
            (original.width * scale).toInt().coerceAtLeast(1),
            (original.height * scale).toInt().coerceAtLeast(1),
            true
        )
    } else {
        original
    }

    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }

    var quality = 88
    var bytes: ByteArray
    do {
        val out = ByteArrayOutputStream()
        scaled.compress(format, quality, out)
        bytes = out.toByteArray()
        quality -= 10
    } while (bytes.size > maxBytes && quality >= 40)

    if (scaled !== original) scaled.recycle()
    original.recycle()

    return bytes.takeIf { it.size <= maxBytes }
}
