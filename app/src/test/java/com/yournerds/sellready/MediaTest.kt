package com.yournerds.sellready

import android.graphics.Bitmap
import android.content.Intent
import android.media.ExifInterface
import com.yournerds.sellready.database.PhotoStore
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class MediaTest {
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun shareOnlyReadOnlyVerifiedListingFiles() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val root = context.filesDir.resolve("photos")
        val store = PhotoStore(root)
        fun capture(text: String): com.yournerds.sellready.domain.Photo {
            val input = ByteArrayOutputStream().apply {
                sample().compress(Bitmap.CompressFormat.PNG, 100, this)
                write(text.toByteArray())
            }.toByteArray()
            val photo = (processMedia(root, false, emptyList(), true) { input.inputStream() } as MediaResult.Image).photo
            store.install(photo)
            return photo
        }
        val one = capture("private one")
        val two = capture("private two")
        val single = imageIntent(context, listOf(one))
        assertEquals(Intent.ACTION_SEND, single.action)
        assertEquals("image/jpeg", single.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, single.flags)
        assertFalse(single.hasExtra(Intent.EXTRA_TEXT))
        val uri = requireNotNull(single.clipData!!.getItemAt(0).uri)
        assertEquals("content", uri.scheme)
        assertTrue(uri.path!!.startsWith("/listing/"))
        val shared = requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
        assertArrayEquals(store.exportable(one).readBytes(), shared)
        assertFalse(root.resolve(one.originalKey).readBytes().contentEquals(shared))
        val multiple = imageIntent(context, listOf(one, two))
        assertEquals(Intent.ACTION_SEND_MULTIPLE, multiple.action)
        assertEquals(2, multiple.clipData!!.itemCount)
        store.exportable(one).delete()
        assertThrows(IllegalStateException::class.java) { imageIntent(context, listOf(one)) }
        assertTrue(root.resolve(one.originalKey).exists())
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun listingIsOrientedCleanAndVerifiable() {
        val dir = Files.createTempDirectory("listing").toFile()
        try {
            val input = dir.resolve("source.jpg")
            val bitmap = Bitmap.createBitmap(320, 160, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.RED)
            val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLUE }
            android.graphics.Canvas(bitmap).drawRect(160f, 0f, 320f, 160f, paint)
            input.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 98, it)) }
            ExifInterface(input.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, "6")
                setAttribute(ExifInterface.TAG_MAKE, "PrivateCamera")
                setAttribute(ExifInterface.TAG_GPS_LATITUDE, "20/1,10/1,0/1")
                setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
                saveAttributes()
            }
            assertNotNull(ExifInterface(input.path).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
            val source = input.readBytes()
            val photo = (processMedia(dir, false, emptyList()) { input.inputStream() } as MediaResult.Image).photo
            val store = PhotoStore(dir)
            store.install(photo)
            val copy = store.exportable(photo)
            assertArrayEquals(source, input.readBytes())
            assertFalse(dir.resolve(photo.originalKey).exists())
            assertEquals(160, photo.width)
            assertEquals(320, photo.height)
            val decoded = android.graphics.BitmapFactory.decodeFile(copy.path)
            assertTrue(android.graphics.Color.red(decoded.getPixel(80, 50)) > 235)
            assertTrue(android.graphics.Color.blue(decoded.getPixel(80, 270)) > 235)
            val exif = ExifInterface(copy.path)
            assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
            assertNull(exif.getAttribute(ExifInterface.TAG_MAKE))
            assertFalse(copy.readBytes().toString(Charsets.ISO_8859_1).contains("Exif\u0000\u0000"))
            val damaged = copy.readBytes()
            damaged[50] = (damaged[50].toInt() xor 1).toByte()
            copy.writeBytes(damaged)
            assertThrows(IllegalStateException::class.java) { store.exportable(photo) }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun sample(format: BarcodeFormat = BarcodeFormat.CODE_128): Bitmap {
        val bits = MultiFormatWriter().encode("0012345678905", format, 480, 160)
        val pixels = IntArray(480 * 160) { if (bits[it % 480, it / 480]) -16777216 else -1 }
        return Bitmap.createBitmap(pixels, 480, 160, Bitmap.Config.ARGB_8888)
    }

    @Test fun decodeOfflinePreservesLeadingZeros() {
        assertEquals("0012345678905", decodeBarcode(sample()))
        assertEquals("012345678905", decodeBarcode(sample(BarcodeFormat.EAN_13)))
    }

    @Test fun rejectDuplicatesAndCleanUpFailedImports() {
        val dir = Files.createTempDirectory("photos").toFile()
        try {
            val bytes = ByteArrayOutputStream().apply {
                sample().compress(Bitmap.CompressFormat.PNG, 100, this)
            }.toByteArray()
            val key = (processMedia(dir, false, emptyList(), true) { bytes.inputStream() } as MediaResult.Image).photo
            assertArrayEquals(bytes, dir.resolve(key.originalKey).readBytes())
            assertThrows(DuplicatePhoto::class.java) {
                processMedia(dir, false, listOf(key)) { bytes.inputStream() }
            }
            assertThrows(java.io.IOException::class.java) {
                processMedia(dir, false, emptyList()) { throw java.io.IOException() }
            }
            com.yournerds.sellready.database.PhotoStore(dir).discard(key)
            assertTrue(dir.list()!!.isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
