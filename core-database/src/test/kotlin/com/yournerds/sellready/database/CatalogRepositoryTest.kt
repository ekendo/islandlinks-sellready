package com.yournerds.sellready.database

import android.content.Context
import com.yournerds.sellready.domain.*
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.yournerds.sellready.domain.CatalogFailure
import com.yournerds.sellready.domain.CatalogRejected
import com.yournerds.sellready.domain.CurrencyUnit
import com.yournerds.sellready.domain.ItemDraft
import com.yournerds.sellready.domain.ItemRevision
import com.yournerds.sellready.domain.PricingInputs
import com.yournerds.sellready.domain.ProceedsEstimate
import com.yournerds.sellready.domain.estimate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class CatalogRepositoryTest {
    private val terms = Settlement("2026-04-30", 2, 5000, 500, 600)

    @Test fun saleAndSettlementPersistWithOriginalCost() = runBlocking<Unit> {
        val item = repository.save(draft).item
        val sale = repository.sales.record(item.id, "Market", "R001", "USD", terms)
        assertEquals(1, repository.find(item.id)?.quantity)
        assertEquals(3900L, sale.settlement.net)
        assertEquals(2300.toBigInteger(), sale.settlement.profit(sale.unitCostMinor))
        val movement = repository.history(item.id).last()
        assertEquals(sale.movementId, movement.id)
        assertEquals(-2, movement.quantityDelta)
        assertEquals(3900L, movement.actualNetMinor)
        val current = requireNotNull(repository.find(item.id)).item
        repository.save(draft.copy(quantity = 1, pricing = draft.pricing.copy(acquisitionMinor = 1)),
            ItemRevision(current.id, current.updatedAt))
        database.close()
        reopen()
        val persisted = repository.sales.history.first().single().event
        assertEquals(sale, persisted)
        assertEquals(2300.toBigInteger(), summarizeSales(listOf(persisted)).single().profit)
        assertEquals(1, repository.find(item.id)?.quantity)
    }

    @Test fun rejectDuplicateAndOversellWithoutPartialWrites() = runBlocking<Unit> {
        val id = repository.save(draft).item.id
        val sales = repository.sales
        sales.record(id, "Market", "R001", "USD", terms.copy(quantity = 3))
        assertEquals(0, repository.find(id)?.quantity)
        val duplicate = runCatching { sales.record(id, " market ", "r001", "USD", terms) }.exceptionOrNull()
        assertEquals(SaleFailure.DUPLICATE, (duplicate as SaleRejected).failure)
        val oversold = runCatching { sales.record(id, "Market", "R002", "USD", terms) }.exceptionOrNull()
        assertEquals(SaleFailure.STOCK, (oversold as SaleRejected).failure)
        assertEquals(1, database.sales().all().size)
        assertEquals(2, repository.history(id).size)
    }

    @Test fun refundAndReturnAreIndependentAndCorrectionsAppend() = runBlocking<Unit> {
        val id = repository.save(draft).item.id
        val sales = repository.sales
        val sold = sales.record(id, "Local", "A", "USD", terms)
        val refunded = sales.revise(sold, SaleKind.REFUND, terms.copy(refundedMinor = 2500), "partial")
        assertEquals(1, repository.find(id)?.quantity)
        assertEquals(1400L, refunded.settlement.net)
        assertNull(refunded.movementId)
        assertEquals(2, repository.history(id).size)
        val stale = runCatching { sales.revise(sold, SaleKind.REFUND, refunded.settlement, "again") }.exceptionOrNull()
        assertEquals(SaleFailure.STALE, (stale as SaleRejected).failure)
        val returned = sales.revise(refunded, SaleKind.RETURN, refunded.settlement.copy(returned = 1), "received")
        assertEquals(2, repository.find(id)?.quantity)
        assertEquals(600.toBigInteger(), returned.settlement.profit(returned.unitCostMinor))
        val fixed = sales.revise(returned, SaleKind.CORRECTION,
            returned.settlement.copy(quantity = 3, feeMinor = 400), "quantity and fee")
        assertEquals(1, repository.find(id)?.quantity)
        assertEquals(returned.movementId, repository.history(id).last().correctsEntryId)
        val feeOnly = sales.revise(fixed, SaleKind.CORRECTION, fixed.settlement.copy(feeMinor = 300), "rebate")
        assertNull(feeOnly.movementId)
        assertEquals(4, repository.history(id).size)
        assertEquals(sold, database.sales().all().first())
        val summary = summarizeSales(database.sales().all().reversed()).single()
        assertEquals(2L, summary.units)
        assertEquals(1600.toBigInteger(), summary.net)
        assertEquals(0.toBigInteger(), summary.profit)
        assertTrue(runCatching { sales.revise(feeOnly, SaleKind.RETURN, feeOnly.settlement.copy(returned = 4), "extra") }.isFailure)
        assertTrue(runCatching { sales.revise(feeOnly, SaleKind.REFUND, feeOnly.settlement.copy(refundedMinor = 5001), "extra") }.isFailure)
        assertTrue(runCatching { sales.revise(feeOnly, SaleKind.CORRECTION, feeOnly.settlement.copy(quantity = 5), "extra") }.isFailure)
        assertEquals(5, database.sales().all().size)
    }

    @Test fun missingCostAndDifferentCurrenciesStayUnknown() = runBlocking<Unit> {
        val item = repository.save(draft.copy(pricing = draft.pricing.copy(acquisitionMinor = null))).item
        val sales = repository.sales
        val loss = sales.record(item.id, "Local", "A", "USD", terms.copy(feeMinor = 4900))
        assertEquals(-500L, loss.settlement.net)
        assertNull(loss.settlement.profit(loss.unitCostMinor))
        val updated = requireNotNull(repository.find(item.id)).item
        repository.save(draft.copy(quantity = 1), ItemRevision(item.id, updated.updatedAt))
        val other = sales.record(item.id, "Local", "B", "JPY", terms.copy(quantity = 1))
        assertNull(other.unitCostMinor)
        val summaries = summarizeSales(database.sales().all())
        assertEquals(listOf("JPY", "USD"), summaries.map { it.currency })
        assertTrue(summaries.all { it.profit == null })
    }

    @Test fun migrateV5PreservesInventoryAndStartsEmptyHistory() = migrate(5)

    @Test fun migrateV3WithExistingPhotoBarcodeAndPrice() = migrate(3)
    @Test fun migrateV4PreservesDraftIds() = migrate(4)

    @Test fun independentStableDraftsLeaveCatalogAndLedgerUntouched() = runBlocking {
        val original = repository.save(draft.copy(specifications = "250 ml", barcode = "0001"))
        val item = original.item
        val history = repository.history(item.id)
        val key = DraftKey(item.id, "es", Channel.COMMON)
        val initial = generateListing(item, "es")
        val first = repository.saveDraft(DraftEditor(key, null, initial), item.updatedAt)
        val channel = key.copy(channel = Channel.EBAY)
        val custom = ListingText("Taza", "Texto manual")
        val projected = repository.saveDraft(DraftEditor(channel, null, initial, custom), item.updatedAt)
        val secondKey = key.copy(locale = "zh-Hans-CN")
        val chinese = repository.saveDraft(DraftEditor(secondKey, null, generateListing(item, secondKey.locale)), item.updatedAt)
        val edit = DraftEditor(key, first, initial, custom.copy(description = "Nuevo"))
        val updated = repository.saveDraft(edit, item.updatedAt)
        assertEquals(first.id, updated.id)
        assertTrue(chinese.id != updated.id)
        assertTrue(runCatching { repository.saveDraft(edit, item.updatedAt) }.exceptionOrNull() is CatalogRejected)
        database.close()
        reopen()
        assertEquals(updated, repository.loadDraft(key))
        assertEquals(chinese, repository.loadDraft(secondKey))
        assertEquals(projected, repository.loadDraft(channel))
        assertEquals(listOf(original), repository.observeActive().first())
        assertEquals(history, repository.history(item.id))
    }

    @Test fun barcodeAndPhotoOrderSurviveRestart() = runBlocking {
        val first = prepare(android.graphics.Color.RED)
        val second = prepare(android.graphics.Color.BLUE)
        val withMedia = draft.copy(barcode = "001234", photos = listOf(second, first))
        val item = repository.save(withMedia).item
        database.close()
        reopen()
        val loaded = requireNotNull(repository.find(item.id)).item
        assertEquals("001234", loaded.barcode)
        assertEquals(withMedia.photos, loaded.photos)
        val edited = repository.save(draft, ItemRevision(item.id, loaded.updatedAt))
        assertTrue(edited.item.photos.isEmpty())
        assertEquals("", edited.item.barcode)
        assertEquals(1, repository.history(item.id).size)
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dir = context.filesDir.resolve("photos").apply { mkdirs() }
    private val store = PhotoStore(dir)

    private fun source(color: Int): java.io.File {
        val image = android.graphics.Bitmap.createBitmap(80, 40, android.graphics.Bitmap.Config.ARGB_8888)
        image.eraseColor(color)
        val file = java.io.File.createTempFile("sample", ".png", dir)
        file.outputStream().use { check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        return file
    }

    private fun prepare(color: Int) = source(color).let {
        store.prepare(it, java.util.UUID.randomUUID().toString(), it.sha256(), false)
    }

    @Test fun sharedCopySurvivesUntilLastReferenceIsRemoved() = runBlocking {
        val a = prepare(android.graphics.Color.RED)
        val b = prepare(android.graphics.Color.RED)
        assertEquals(a.sha256, b.sha256)
        val first = repository.save(draft.copy(photos = listOf(a))).item
        val second = repository.save(draft.copy(sku = "B", photos = listOf(b))).item
        val jpeg = store.exportable(a)
        repository.save(draft, ItemRevision(first.id, first.updatedAt))
        assertEquals(jpeg, store.exportable(b))
        repository.save(draft.copy(sku = "B"), ItemRevision(second.id, second.updatedAt))
        assertTrue(!jpeg.exists())
    }

    @Test fun migrateV1WithInventory() = migrate(1)
    @Test fun migrateV2WithOrderedMediaAndInventory() = migrate(2)

    private fun migrate(version: Int) = runBlocking {
        database.close()
        context.deleteDatabase(file)
        val path = "com.yournerds.sellready.database.SellReadyDatabase/$version.json"
        val json = requireNotNull(javaClass.classLoader!!.getResourceAsStream(path)).bufferedReader().use { it.readText() }
        val tables = org.json.JSONObject(json).getJSONObject("database").getJSONArray("entities")
        val original = source(android.graphics.Color.BLUE)
        val key = original.sha256() + "-" + java.util.UUID.randomUUID()
        check(original.renameTo(dir.resolve(key)))
        val missing = "a".repeat(64) + "-" + java.util.UUID.randomUUID()
        context.openOrCreateDatabase(file, Context.MODE_PRIVATE, null).use { db ->
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                fun create(obj: org.json.JSONObject) {
                    db.execSQL(obj.getString("createSql").replace("\${TABLE_NAME}", table.getString("tableName")))
                }
                create(table)
                val indices = table.getJSONArray("indices")
                for (j in 0 until indices.length()) create(indices.getJSONObject(j))
            }
            db.execSQL("INSERT INTO catalog_items (id,sku,normalizedSku,name,condition,notes,currency,rateBasisPoints," +
                "fixedFeeMinor,buyerShippingMinor,shippingCostMinor,otherCostMinor,updatedAt,archived) " +
                "VALUES ('old','ABC','abc','Cup','','','USD',0,0,0,0,0,1,0)")
            db.execSQL("INSERT INTO inventory_ledger (id,itemId,occurredAt,kind,quantityDelta,reason) " +
                "VALUES ('entry','old',1,'OPENING',3,'initial')")
            if (version == 2) db.execSQL("UPDATE catalog_items SET barcode='0012', photoKeys=?", arrayOf("$key,$missing"))
            if (version == 3) {
                db.execSQL("UPDATE catalog_items SET barcode='0012', targetMinor=2500")
                val asset = store.migrate(key).asset("old", 0)
                db.execSQL("INSERT INTO media_assets VALUES (?,?,?,?,?,?,?,?,?,?)", arrayOf<Any?>(
                    asset.id, asset.itemId, 0, asset.sourceSha256, asset.sha256, asset.mimeType,
                    asset.byteLength, asset.width, asset.height, 1,
                ))
            }
            if (version >= 4) {
                db.execSQL("INSERT INTO localized_content VALUES ('parent','old','es','Taza','Texto',2)")
                db.execSQL("INSERT INTO channel_drafts (id,contentId,channel,title,description,revision) VALUES ('child','parent','EBAY','Taza','Manual',3)")
            }
            db.version = version
        }
        reopen()
        val result = requireNotNull(repository.find("old"))
        assertEquals(3, result.quantity)
        assertEquals("entry", repository.history("old").single().id)
        assertTrue(database.sales().all().isEmpty())
        if (version >= 4) {
            val saved = requireNotNull(repository.loadDraft(DraftKey("old", "es", Channel.EBAY)))
            assertEquals("child", saved.id)
            assertEquals("Manual", saved.text.description)
            assertEquals(3L, saved.revision)
        }
        if (version == 2) {
            assertEquals("0012", result.item.barcode)
            assertEquals(listOf(key, missing), result.item.photos.map { it.originalKey })
            assertTrue(store.exportable(result.item.photos.first()).exists())
            assertNull(result.item.photos.last().sha256)
            assertTrue(dir.resolve(key).exists())
        } else if (version == 3) {
            assertEquals("0012", result.item.barcode)
            assertEquals(2500L, result.item.pricing.targetMinor)
            assertEquals(key, result.item.photos.single().originalKey)
            assertTrue(store.exportable(result.item.photos.single()).exists())
            assertEquals("", result.item.specifications)
            val draftKey = DraftKey("old", "fr", Channel.COMMON)
            assertNull(repository.loadDraft(draftKey))
            val editor = DraftEditor(draftKey, null, generateListing(result.item, "fr"))
            assertEquals(repository.saveDraft(editor, 1), repository.loadDraft(draftKey))
        } else assertTrue(result.item.photos.isEmpty())
    }

    private val file = "catalog-restart-test.db"
    private lateinit var database: SellReadyDatabase
    private lateinit var repository: RoomCatalogRepository
    private val draft = ItemDraft(
        "MUG-01", "Sample mug", "Good", "Synthetic test item", 3,
        PricingInputs(CurrencyUnit.USD, 800, 2500, 1000, 30, 0, 500, 100),
    )

    @Before fun open() {
        context.deleteDatabase(file)
        reopen()
    }

    @After fun close() {
        database.close()
        context.deleteDatabase(file)
    }

    private fun reopen() {
        database = Room.databaseBuilder(context, SellReadyDatabase::class.java, file).addMigrations(MediaMigration(store)).build()
        repository = RoomCatalogRepository(database, store) { 1_700_000_000_000L }
    }

    @Test fun createEditAndArchivePreserveHistory() = runBlocking {
        assertTrue(repository.observeActive().first().isEmpty())
        val created = repository.save(draft)
        val id = created.item.id
        val updated = repository.save(
            draft.copy(name = "Edited mug", quantity = 5),
            ItemRevision(id, created.item.updatedAt),
        )
        assertEquals(updated, repository.find(id))
        assertEquals(5, repository.observeActive().first().single().quantity)
        assertEquals(listOf(3, 2), repository.history(id).map { it.quantityDelta })
        assertTrue(repository.history(id).all { it.actualNetMinor == null })
        repository.archive(ItemRevision(id, updated.item.updatedAt))
        assertTrue(repository.observeActive().first().isEmpty())
        assertTrue(repository.find(id)!!.item.archived)
        assertEquals(2, repository.history(id).size)
    }

    @Test fun fileRestartRetainsValuesAndEstimates() = runBlocking {
        val created = repository.save(draft)
        database.close()
        reopen()
        val id = created.item.id
        val reloaded = repository.find(id)!!
        assertEquals(created, reloaded)
        assertEquals(ProceedsEstimate(1620, 820), estimate(reloaded.item.pricing))
        val edited = repository.save(draft.copy(quantity = 2, pricing = draft.pricing.copy(acquisitionMinor = null)),
            ItemRevision(id, reloaded.item.updatedAt))
        database.close()
        reopen()
        assertEquals(edited, repository.find(id))
        assertNull(estimate(repository.find(id)!!.item.pricing)!!.profitMinor)
    }

    @Test fun normalizedSkuCannotBeDuplicatedEvenAfterArchiving() = runBlocking {
        val original = repository.save(draft)
        rejected(CatalogFailure.DUPLICATE_SKU) { repository.save(draft.copy(sku = " ｍｕｇ-01 ")) }
        assertEquals(1, repository.observeActive().first().size)
        repository.archive(ItemRevision(original.item.id, original.item.updatedAt))
        rejected(CatalogFailure.DUPLICATE_SKU) { repository.save(draft) }
    }

    @Test fun stockAdjustmentsAppendAndRejectNegativeAndStaleEdits() = runBlocking {
        val original = repository.save(draft)
        val id = original.item.id
        repository.adjustStock(id, -2, "Physical count")
        rejected(CatalogFailure.NEGATIVE_STOCK) { repository.adjustStock(id, -2, "Invalid count") }
        rejected(CatalogFailure.STALE_ITEM) {
            repository.save(draft.copy(quantity = 4), ItemRevision(id, original.item.updatedAt))
        }
        assertEquals(1, repository.find(id)!!.quantity)
        val events = repository.history(id)
        assertEquals(listOf(3, -2), events.map { it.quantityDelta })
        assertTrue(events[0].occurredAt < events[1].occurredAt)
    }

    @Test fun rejectedSkuEditDoesNotAppendProposedMovement() = runBlocking {
        repository.save(draft)
        val second = repository.save(draft.copy(sku = "MUG-02"))
        rejected(CatalogFailure.DUPLICATE_SKU) {
            repository.save(draft.copy(quantity = 12), ItemRevision(second.item.id, second.item.updatedAt))
        }
        assertEquals(second, repository.find(second.item.id))
        assertEquals(listOf(3), repository.history(second.item.id).map { it.quantityDelta })
    }

    @Test fun oldCurrencyAndMinorUnitsStayIntactWhenNewCodesAreSaved() = runBlocking {
        val existing = repository.save(draft.copy(pricing = draft.pricing.copy(currency = CurrencyUnit.KWD)))
        val newer = repository.save(draft.copy(sku = "XOF-01", pricing = draft.pricing.copy(currency = CurrencyUnit.valueOf("XOF"))))
        database.close()
        reopen()
        assertEquals(existing, repository.find(existing.item.id))
        assertEquals(newer, repository.find(newer.item.id))
        assertEquals(3, repository.find(existing.item.id)!!.item.pricing.currency.decimals)
        assertEquals(0, repository.find(newer.item.id)!!.item.pricing.currency.decimals)
    }

    private suspend fun rejected(expected: CatalogFailure, block: suspend () -> Unit) {
        try {
            block()
            throw AssertionError("Expected rejection: $expected")
        } catch (error: CatalogRejected) {
            assertEquals(expected, error.reason)
        }
    }
}
