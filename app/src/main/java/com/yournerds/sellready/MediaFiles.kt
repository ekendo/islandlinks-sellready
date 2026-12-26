package com.yournerds.sellready

import android.graphics.Bitmap
import com.yournerds.sellready.database.PhotoStore
import com.yournerds.sellready.database.preview
import com.yournerds.sellready.domain.Photo
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID

internal class DuplicatePhoto : Exception()

internal fun decodeBarcode(bitmap: Bitmap): String {
    val w = bitmap.width
    val h = bitmap.height
    val pixels = IntArray(w * h)
    bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
    val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, h, pixels)))
    val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    return MultiFormatReader().decode(image, hints).text.also {
        require(it.isNotBlank() && it.length <= 128 && it.none(Char::isISOControl))
    }
}

internal sealed interface MediaResult {
    data class Code(val text: String) : MediaResult
    data class Image(val photo: Photo) : MediaResult
}

internal fun processMedia(
    dir: File,
    scan: Boolean,
    existing: List<Photo>,
    retainCameraOriginal: Boolean = false,
    open: () -> InputStream,
): MediaResult {
    dir.mkdirs()
    val temp = File.createTempFile("incoming", ".tmp", dir)
    try {
        val digest = MessageDigest.getInstance("SHA-256")
        open().use { input ->
            temp.outputStream().use { output ->
                val bytes = ByteArray(65536)
                var size = 0L
                while (true) {
                    val count = input.read(bytes)
                    if (count < 0) break
                    size += count
                    require(size <= 25L * 1024 * 1024)
                    output.write(bytes, 0, count)
                    digest.update(bytes, 0, count)
                }
            }
        }
        if (scan) {
            val bitmap = preview(temp, 2048)
            try {
                return MediaResult.Code(decodeBarcode(bitmap))
            } finally {
                bitmap.recycle()
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (existing.any { it.sourceSha256 == hash }) throw DuplicatePhoto()
        val store = PhotoStore(dir)
        val photo = store.prepare(temp, UUID.randomUUID().toString(), hash, retainCameraOriginal)
        if (retainCameraOriginal && !temp.renameTo(dir.resolve(photo.originalKey))) {
            store.discard(photo)
            error("Camera original could not be stored")
        }
        return MediaResult.Image(photo)
    } finally {
        temp.delete()
    }
}
