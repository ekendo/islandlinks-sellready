package com.yournerds.sellready.database

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import com.yournerds.sellready.domain.Photo
import java.io.File
import java.security.MessageDigest

fun preview(file: File, limit: Int): Bitmap {
    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        inSampleSize = 1
    }
    BitmapFactory.decodeFile(file.path, options)
    require(options.outWidth > 0 && options.outHeight > 0)
    options.inJustDecodeBounds = false
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > limit * 3 / 2) {
        options.inSampleSize *= 2
    }
    val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path, options))
    val orientation = runCatching {
        ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
    }.getOrDefault(1)
    val transform = Matrix().apply {
        when (orientation) {
            2 -> setScale(-1f, 1f)
            3 -> setRotate(180f)
            4 -> setScale(1f, -1f)
            5, 7 -> {
                setRotate(if (orientation == 5) 90f else -90f)
                postScale(-1f, 1f)
            }
            6 -> setRotate(90f)
            8 -> setRotate(-90f)
            else -> Unit
        }
    }
    val edge = maxOf(bitmap.width, bitmap.height)
    if (edge > limit) {
        val scale = limit.toFloat() / edge
        transform.postScale(scale, scale)
    }
    if (transform.isIdentity) return bitmap
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, transform, true)
        .also { if (it !== bitmap) bitmap.recycle() }
}

fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

class PhotoStore(internal val root: File) {
    private fun staged(id: String) = root.resolve("$id.pending")
    private fun listing(photo: Photo) = root.resolve("${requireNotNull(photo.sha256)}.jpg")

    fun shareable(photo: Photo): File = exportable(photo).also { check(cleanJpeg(it)) }

    fun exportable(photo: Photo): File = listing(photo).also {
        check(it.length() == photo.byteLength && it.sha256() == photo.sha256)
    }

    fun thumbnail(photo: Photo): Bitmap {
        val pending = staged(photo.id)
        val file = if (pending.exists()) pending else exportable(photo)
        return preview(file, 512)
    }

    fun prepare(source: File, id: String, hash: String, original: Boolean): Photo {
        require(id == java.util.UUID.fromString(id).toString())
        val bitmap = preview(source, 2048)
        val output = staged(id)
        try {
            // JPEG has no alpha. Composite transparent source pixels onto white.
            val flat = if (!bitmap.hasAlpha()) bitmap else {
                Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888).also {
                    val canvas = Canvas(it)
                    canvas.drawColor(Color.WHITE)
                    canvas.drawBitmap(bitmap, 0f, 0f, null)
                }
            }
            try {
                output.outputStream().use { check(flat.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            } finally {
                if (flat !== bitmap) flat.recycle()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(output.path, bounds)
            check(bounds.outWidth == bitmap.width && bounds.outHeight == bitmap.height)
            return Photo(id, hash, output.sha256(), output.length(), bitmap.width, bitmap.height, original)
        } catch (failure: Exception) {
            output.delete()
            throw failure
        } finally {
            bitmap.recycle()
        }
    }

    fun install(photo: Photo) {
        val pending = staged(photo.id)
        val target = listing(photo)
        if (pending.exists()) {
            check(pending.length() == photo.byteLength && pending.sha256() == photo.sha256)
            if (!target.exists() || target.sha256() != photo.sha256) {
                check(pending.renameTo(target))
            } else pending.delete()
        }
        exportable(photo)
    }

    fun discard(photo: Photo) {
        staged(photo.id).delete()
        if (photo.hasOriginal) root.resolve(photo.originalKey).delete()
    }

    internal fun remove(photo: Photo, unreferenced: Boolean) {
        discard(photo)
        if (unreferenced && photo.sha256 != null) listing(photo).delete()
    }

    internal fun migrate(key: String): Photo {
        val id = key.drop(65)
        val hash = key.take(64)
        val missing = Photo(id, hash, null, 0, 0, 0, true)
        require(key == missing.originalKey)
        val source = root.resolve(key)
        if (!source.isFile || source.sha256() != hash) return missing
        return try {
            prepare(source, id, hash, true).also { install(it) }
        } catch (_: IllegalArgumentException) {
            missing
        }
    }
}
