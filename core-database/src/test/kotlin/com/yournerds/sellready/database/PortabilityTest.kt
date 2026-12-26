package com.yournerds.sellready.database

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.yournerds.sellready.domain.*
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class PortabilityTest {
    @Test fun rejectHiddenFormulaAndMismatchedLocalHeader() {
        assertTrue(suspicious("\u200F\u2066=1+1"))
        assertFalse(suspicious("سلعة ١"))
        val part = work.resolve("part").apply { writeText("test") }
        pack(listOf("manifest.json", "catalog.csv", "catalog.v1.json").associateWith { part }, output)
        val bytes = output.readBytes()
        bytes[30] = 46 // first local name diverges from its central directory entry
        output.writeBytes(bytes)
        assertThrows(IllegalStateException::class.java) { unpack(output, work) }
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val work = java.nio.file.Files.createTempDirectory("transfer-test").toFile()
    private val root = work.resolve("media").apply { mkdirs() }
    private val source = Room.inMemoryDatabaseBuilder(context, SellReadyDatabase::class.java).build()
    private val target = Room.inMemoryDatabaseBuilder(context, SellReadyDatabase::class.java).build()
    private val repo = RoomCatalogRepository(source, PhotoStore(root))
    private val dest = RoomCatalogRepository(target, PhotoStore(work.resolve("restored")))
    private val output = work.resolve("backup.zip")
    private val draft = ItemDraft("CUP", "Tasse, \"bleue\"", "Good", "notes", 3,
        PricingInputs(CurrencyUnit.KWD, 1250, 3210, 500, 11, 22, 33, 44), "000123", specifications = "250 ml")

    @After fun close() {
        source.close()
        target.close()
        work.deleteRecursively()
    }

    private suspend fun preview() = dest.portability.preview { output.inputStream() }
    @Test fun salesRoundTripIdempotenceAndConflicts() = runBlocking<Unit> {
        val item = repo.save(draft).item
        val sold = repo.sales.record(item.id, "Local", "Line-01", "KWD", Settlement("2026-06-01", 2, 6420, 500, 100))
        val refund = repo.sales.revise(sold, SaleKind.REFUND, sold.settlement.copy(refundedMinor = 100), "shipping")
        val returned = repo.sales.revise(refund, SaleKind.RETURN, refund.settlement.copy(returned = 1), "returned")
        val correct = repo.sales.revise(returned, SaleKind.CORRECTION, returned.settlement.copy(quantity = 3), "count")
        repo.portability.export(ExportKind.JSON, output)
        val json = output.readText()
        assertTrue(json.contains("saleEvents"))
        output.writeText(json.replaceFirst("\"feeMinor\":500", "\"feeMinor\":501"))
        rejected()
        output.writeText(json.replaceFirst(sold.id, correct.id))
        rejected()
        output.writeText(json)
        val plan = preview()
        assertEquals(4, plan.saleEventCount)
        dest.portability.commit(plan, false, false)
        assertEquals(source.sales().all(), target.sales().all())
        assertEquals(repo.history(item.id), dest.history(item.id))
        assertEquals(1, dest.find(item.id)?.quantity)
        repo.portability.export(ExportKind.BACKUP, output)
        val duplicate = preview()
        assertEquals(1, duplicate.identical)
        dest.portability.commit(duplicate, false, false)
        repo.sales.revise(correct, SaleKind.REFUND, correct.settlement.copy(refundedMinor = 250), "partial")
        repo.portability.export(ExportKind.BACKUP, output)
        val conflict = preview()
        assertEquals(listOf(item.sku), conflict.conflicts)
        assertTrue(conflict.replaceable.isEmpty())
        dest.portability.commit(conflict, true, true)
        assertEquals(4, target.sales().all().size)
        assertEquals(1, dest.find(item.id)?.quantity)
    }

    private suspend fun rejected() {
        val error = runCatching { preview().close() }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(target.portable().items().isEmpty())
    }

    @Test fun sevenLanguagesPricesAndLedgerRoundTripWithoutDuplicateStock() = runBlocking<Unit> {
        val item = repo.save(draft).item
        for (locale in languages) {
            val text = generateListing(item, locale)
            for (channel in Channel.entries) {
                repo.saveDraft(DraftEditor(DraftKey(item.id, locale, channel), null, text), item.updatedAt)
            }
        }
        repo.adjustStock(item.id, -1, "Count")
        repo.portability.export(ExportKind.BACKUP, output)
        val plan = preview()
        assertTrue(target.portable().items().isEmpty())
        assertEquals(21, plan.draftCount)
        dest.portability.commit(plan, false, false)
        assertEquals(source.portable().snapshot().copy(exportedAt = ""), target.portable().snapshot().copy(exportedAt = ""))
        val duplicate = preview()
        assertEquals(1, duplicate.identical)
        assertEquals(0, duplicate.newItems)
        dest.portability.commit(duplicate, false, false)
        assertEquals(2, dest.find(item.id)?.quantity)
        assertEquals(2, dest.history(item.id).size)
    }

    @Test fun legacyJsonAndExplicitConflictResolution() = runBlocking<Unit> {
        val bytes = requireNotNull(javaClass.classLoader!!.getResourceAsStream("catalog.v1.json")).use { it.readBytes() }
        output.writeBytes(bytes)
        dest.portability.commit(preview(), false, false)
        val changed = bytes.decodeToString().replaceFirst("Sample ceramic mug", "Edited")
        output.writeText(changed)
        val conflict = preview()
        assertEquals(1, conflict.replaceable.size)
        assertTrue(runCatching { dest.portability.commit(conflict, false, true) }.isFailure)
        dest.portability.commit(conflict, true, true)
        assertEquals("Edited", target.portable().items().single().name)
        output.writeText(changed.replace("\"quantityDelta\": 3", "\"quantityDelta\": 9"))
        val unsafe = preview()
        assertTrue(unsafe.replaceable.isEmpty())
        dest.portability.commit(unsafe, true, true)
        assertEquals(3, target.portable().ledger().single().quantityDelta)
    }

    @Test fun csvEscapingRejectsFormulasAndNeverAddsStock() = runBlocking<Unit> {
        val item = repo.save(draft.copy(sku = "=1+2", name = "'blue, \"mug\"")).item
        repo.portability.export(ExportKind.CSV, output)
        val safe = output.readText()
        assertTrue(safe.contains("'=1+2"))
        output.writeText(safe.replace("'=1+2", "=1+2"))
        rejected()
        output.writeText(safe)
        dest.portability.commit(preview(), false, false)
        val restored = requireNotNull(dest.find(item.id))
        assertEquals(item.sku, restored.item.sku)
        assertEquals(item.name, restored.item.name)
        assertEquals(0, restored.quantity)
        assertEquals(CurrencyUnit.KWD, restored.item.pricing.currency)
    }

    @Test fun schemaTypesRelationshipsAndAuthorityFailClosed() = runBlocking<Unit> {
        val sample = requireNotNull(javaClass.classLoader!!.getResourceAsStream("catalog.v1.json")).bufferedReader().use { it.readText() }
        for (bad in listOf(
            sample.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2"),
            sample.replaceFirst("{", "{\"approvalEvents\":[],"),
            sample.replaceFirst("{", "{\"schemaVersion\":1,"),
            sample.replace("USD", "ZZZ"),
            sample.replace("2500", "1.2"),
            sample.replace("000000000004", "000000000003"),
            sample.replace("000000000001", "000000000099").replaceFirst("000000000099", "000000000001"),
            sample.replace("opening", "sale"),
            sample.replace("12:00:00Z", "32:00:00Z"),
        )) {
            output.writeText(bad)
            rejected()
        }
        repo.save(draft)
        val data = source.portable().snapshot()
        val duplicate = data.items.first().copy(id = UUID.randomUUID().toString())
        assertThrows(IllegalArgumentException::class.java) { data.copy(items = data.items + duplicate).checked() }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Test fun privateOriginalOptInPhotoHashesAndPublicBoundaries() = runBlocking<Unit> {
        val original = work.resolve("source.png")
        val bitmap = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.RED)
        original.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        val store = PhotoStore(root)
        val photo = store.prepare(original, UUID.randomUUID().toString(), original.sha256(), true)
        original.copyTo(root.resolve(photo.originalKey))
        val item = repo.save(draft.copy(photos = listOf(photo))).item
        val saved = repo.saveDraft(DraftEditor(DraftKey(item.id, "en", Channel.COMMON), null,
            ListingText("Mug", "Blue")), item.updatedAt)
        val jpeg = store.exportable(photo)
        val encoded = jpeg.readBytes()
        assertTrue("JPEG markers: " + (0 until encoded.lastIndex).filter { encoded[it].toInt() == -1 }
            .take(32).map { (encoded[it + 1].toInt() and 255).toString(16) }, cleanJpeg(jpeg))
        val withExif = work.resolve("tagged.jpg")
        withExif.writeBytes(encoded.take(2).toByteArray() + byteArrayOf(-1, -31, 0, 8) +
            "Exif\u0000\u0000".toByteArray() + encoded.copyOfRange(2, encoded.size))
        assertFalse(cleanJpeg(withExif))
        val forged = photo.copy(sha256 = withExif.sha256(), byteLength = withExif.length())
        withExif.copyTo(jpeg.parentFile!!.resolve("${forged.sha256}.jpg"))
        assertThrows(IllegalStateException::class.java) { store.shareable(forged) }
        repo.portability.export(ExportKind.LISTING, output, draftId = saved.id)
        ZipFile(output).use { zip ->
            assertEquals(setOf("listing.md", "photo-1.jpg"), zip.entries().asSequence().map { it.name }.toSet())
            assertArrayEquals(store.exportable(photo).readBytes(), zip.getInputStream(zip.getEntry("photo-1.jpg")).readBytes())
        }
        repo.portability.export(ExportKind.BACKUP, output)
        val parts = unpack(output, work)
        assertFalse(parts.keys.any { it.startsWith("originals/") })
        val image = parts.values.single { it.sha256() == photo.sha256 }
        image.appendText("bad")
        pack(parts, output)
        rejected()
        repo.portability.export(ExportKind.PRIVATE, output)
        val tampered = preview()
        tampered.staging.resolve(photo.originalKey).appendText("damaged")
        assertTrue(runCatching { dest.portability.commit(tampered, false, false) }.isFailure)
        assertTrue(target.portable().items().isEmpty())
        assertTrue(target.portable().ledger().isEmpty())
        assertFalse(work.resolve("restored").resolve("${photo.sha256}.jpg").exists())
        val plan = preview()
        assertEquals(1, plan.privateFiles)
        dest.portability.commit(plan, false, false)
        val restored = requireNotNull(dest.find(item.id)).item.photos.single()
        assertEquals(photo, restored)
        assertEquals(original.sha256(), work.resolve("restored").resolve(restored.originalKey).sha256())
        assertEquals(photo.sha256, PhotoStore(work.resolve("restored")).exportable(restored).sha256())
    }

    @Test fun maliciousArchivesAndStalePreviewAreRejected() = runBlocking<Unit> {
        for (name in listOf("../external", "/absolute", "media/../data", "nested.zip", "C:\\x", "catalog.csv")) {
            ZipOutputStream(output.outputStream()).use { zip ->
                for (path in listOf("manifest.json", "catalog.v1.json", name)) {
                    zip.putNextEntry(ZipEntry(path))
                    zip.write(if (path == "catalog.csv") ByteArray(400000) else byteArrayOf(1))
                    zip.closeEntry()
                }
            }
            rejected()
        }
        repo.save(draft)
        repo.portability.export(ExportKind.BACKUP, output)
        val bytes = output.readBytes()
        output.writeBytes(bytes.copyOf().also { it[30] = 'X'.code.toByte() })
        rejected()
        output.writeBytes(bytes)
        val plan = preview()
        dest.save(draft.copy(sku = "Other"))
        assertTrue(runCatching { dest.portability.commit(plan, false, false) }.isFailure)
        assertEquals("Other", target.portable().items().single().sku)
    }

    @Test fun sellerTemplateKeepsPreambleAndWritesOnlyDraft() = runBlocking<Unit> {
        repo.save(draft)
        val item = source.portable().items().single()
        val template = work.resolve("template.csv")
        val header = "#INFO,Version=1.0\r\nAction,Title,Price,Quantity,Description,Item photo URL\r\n"
        template.writeText(header + "Add,Example,9,1,X,http://invalid\r\n")
        writeSellerCsv(template, output, item, "Cup", "Blue", 3)
        assertEquals(header + "Draft,Cup,3.210,3,Blue,\r\n", output.readText())
        assertThrows(IllegalArgumentException::class.java) { writeSellerCsv(template, output, item, "=1", "Blue", 3) }
        template.writeText(header.replace("Title", "Title,*Unknown"))
        assertThrows(IllegalArgumentException::class.java) { writeSellerCsv(template, output, item, "Cup", "Blue", 3) }
        Unit
    }
}
