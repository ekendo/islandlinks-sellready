package com.yournerds.sellready.database

import androidx.room.withTransaction
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class ExportKind(val filename: String, val mime: String) {
    BACKUP("SellReady.zip", "application/zip"),
    PRIVATE("SellReady-private.zip", "application/zip"),
    JSON("catalog.v1.json", "application/json"),
    CSV("catalog.csv", "text/csv"),
    EBAY("Create-Drafts.csv", "text/csv"),
    LISTING("listing.zip", "application/zip"),
    MARKDOWN("listing.md", "text/markdown"),
}

internal data class BundleRows(
    val item: CatalogItemEntity,
    val ledger: List<InventoryLedgerEntryEntity>,
    val media: List<MediaAsset>,
    val content: List<LocalizedContent>,
    val channels: List<ChannelDraft>,
    val sales: List<SaleEvent>,
) {
    fun ids() = listOf(item.id) + ledger.map { it.id } + media.map { it.id } + content.map { it.id } + channels.map { it.id } + sales.map { it.id }
}

private fun PortableData.rows(): List<BundleRows> {
    val events = sales.groupBy { it.itemId }
    val movements = ledger.groupBy { it.itemId }
    val photos = media.groupBy { it.itemId }
    val languages = content.groupBy { it.itemId }
    val projections = channels.groupBy { it.contentId }
    return items.map { item ->
        val texts = languages[item.id].orEmpty().sortedBy { it.id }
        BundleRows(item, movements[item.id].orEmpty().sortedBy { it.id }, photos[item.id].orEmpty().sortedBy { it.position },
            texts, texts.flatMap { projections[it.id].orEmpty() }.sortedBy { it.id },
            events[item.id].orEmpty().sortedWith(compareBy({ it.recordedAt }, { it.id })))
    }
}

class ImportPreview internal constructor(
    internal val staging: File,
    internal val local: PortableData,
    internal val incoming: PortableData,
    internal val additions: List<BundleRows>,
    internal val replacements: List<CatalogItemEntity>,
    val conflicts: List<String>,
    val identical: Int,
    val csv: Boolean,
) : java.io.Closeable {
    val newItems get() = additions.size
    val newNames get() = additions.map { it.item.sku + " · " + it.item.name }
    val replaceable get() = replacements.map { it.sku }
    val saleEventCount get() = additions.sumOf { it.sales.size }
    val movementCount get() = additions.sumOf { it.ledger.size }
    val imageCount get() = additions.sumOf { it.media.size }
    val draftCount get() = additions.sumOf { it.content.size + it.channels.size }
    val privateFiles get() = incoming.media.count { it.hasOriginal }
    override fun close() { staging.deleteRecursively() }
}

private fun previewRows(work: File, local: PortableData, incoming: PortableData, csv: Boolean): ImportPreview {
    val existing = local.rows()
    val byId = existing.associateBy { it.item.id }
    val bySku = existing.associateBy { it.item.normalizedSku }
    val ids = existing.flatMap { it.ids() }.toSet()
    val additions = mutableListOf<BundleRows>()
    val replacements = mutableListOf<CatalogItemEntity>()
    val conflicts = mutableListOf<String>()
    var identical = 0
    for (rows in incoming.rows()) {
        val item = rows.item
        val old = byId[item.id]
        val sku = bySku[item.normalizedSku]
        when {
            old == null && sku == null && rows.ids().none { it in ids } -> additions.add(rows)
            old == rows -> identical++
            old != null && old.copy(media = old.media.map { it.copy(hasOriginal = false) }) == rows -> identical++
            old != null && sku == old -> {
                val replacement = if (csv) old.item.copy(
                    sku = item.sku, name = item.name, updatedAt = item.updatedAt, archived = item.archived,
                    targetMinor = item.targetMinor,
                ) else item
                val compatible = if (csv) item.targetMinor == null || item.currency == old.item.currency
                    else old.copy(item = item) == rows
                if (compatible && old.item == replacement) identical++ else {
                    conflicts.add(item.sku)
                    if (compatible) replacements.add(replacement)
                }
            }
            else -> conflicts.add(item.sku)
        }
    }
    return ImportPreview(work, local, incoming, additions, replacements, conflicts, identical, csv)
}

class Portability internal constructor(private val database: SellReadyDatabase, private val root: File) {
    private val dao = database.portable()
    private suspend fun snapshot() = database.withTransaction { dao.snapshot().copy(exportedAt = "") }

    suspend fun export(kind: ExportKind, target: File, template: File? = null, draftId: String? = null) =
        withContext(Dispatchers.IO) {
            val work = tempDirectory()
            try {
                val data = snapshot().copy(exportedAt = stamp(System.currentTimeMillis()))
                when (kind) {
                    ExportKind.CSV -> target.writeText(summary(data.items))
                    ExportKind.JSON -> encodeCatalog(data.copy(media = emptyList(), channels = data.channels.map {
                        it.copy(snapshotMedia = it.snapshotMedia?.let { "" })
                    }), target)
                    ExportKind.BACKUP, ExportKind.PRIVATE -> packageBackup(
                        data.copy(media = data.media.map { it.copy(hasOriginal = kind == ExportKind.PRIVATE && it.hasOriginal) }),
                        root, work, target,
                    )
                    else -> writeListing(kind, target, data, root, template, requireNotNull(draftId))
                }
                if (kind == ExportKind.CSV || kind == ExportKind.EBAY) require(target.length() <= 2L * MIB)
                Unit
            } catch (error: Throwable) {
                target.delete()
                throw error
            } finally {
                work.deleteRecursively()
            }
        }

    private fun tempDirectory(): File {
        root.mkdirs()
        return java.nio.file.Files.createTempDirectory(root.toPath(), "transfer-").toFile()
    }

    suspend fun preview(open: () -> InputStream): ImportPreview = withContext(Dispatchers.IO) {
        val work = tempDirectory()
        try {
            val input = work.resolve("input")
            open().use { source -> input.outputStream().use { source.boundedCopy(it, 100L * MIB) } }
            val first = input.inputStream().buffered().use {
                var c = it.read()
                while (c in listOf(32, 9, 10, 13)) c = it.read()
                c.toChar()
            }
            val parts = if (first == 'P') unpack(input, work) else null
            val csv = parts == null && first != '{'
            val data = when {
                parts != null -> verifyArchive(parts)
                csv -> PortableData(readSummary(input)).checked()
                else -> decodeCatalog(input)
            }
            val checked = mutableMapOf<String, MediaAsset>()
            var expanded = 0L
            val media = data.media.map { asset ->
                val hash = requireNotNull(asset.sha256)
                if (asset.hasOriginal) {
                    val source = requireNotNull(parts).getValue(asset.original())
                    expanded += source.length()
                    require(expanded <= 250L * MIB)
                    verifyImage(source, asset.sourceSha256)
                    source.copyTo(work.resolve(asset.photoKey()))
                }
                val verified = checked.getOrPut(hash) {
                    val file = if (parts == null) root.resolve("$hash.jpg") else parts.getValue(asset.path())
                    expanded += file.length()
                    require(expanded <= 250L * MIB)
                    verifyImage(file, hash, asset)
                    if (asset.mimeType == "image/jpeg" && maxOf(asset.width, asset.height) <= 2048 && cleanJpeg(file)) {
                        file.copyTo(work.resolve("$hash.jpg"))
                        asset
                    } else {
                        val store = PhotoStore(work)
                        val photo = store.prepare(file, asset.id, asset.sourceSha256, asset.hasOriginal)
                        store.install(photo)
                        photo.asset(asset.itemId, asset.position)
                    }
                }
                verified.copy(id = asset.id, itemId = asset.itemId, position = asset.position,
                    sourceSha256 = asset.sourceSha256, hasOriginal = asset.hasOriginal)
            }
            previewRows(work, snapshot(), data.copy(media = media).checked(), csv)
        } catch (error: Throwable) {
            work.deleteRecursively()
            throw error
        }
    }

    suspend fun commit(plan: ImportPreview, keepConflicts: Boolean, replaceMatchingFields: Boolean) =
        withContext(Dispatchers.IO) {
            require(plan.staging.isDirectory && plan.staging.parentFile == root)
            require(plan.conflicts.isEmpty() || keepConflicts)
            // Finish the transaction and its filesystem bookkeeping together even if
            // Android disposes the screen after the seller confirms.
            withContext(NonCancellable) {
                val installed = mutableListOf<File>()
                try {
                    database.withTransaction {
                        check(dao.snapshot().copy(exportedAt = "") == plan.local)
                        val catalog = database.catalog()
                        fun install(name: String, hash: String) {
                            val target = root.resolve(name)
                            if (target.exists()) check(target.sha256() == hash) else {
                                val staged = plan.staging.resolve(name)
                                check(staged.sha256() == hash && staged.renameTo(target))
                                installed.add(target)
                            }
                        }
                        for (rows in plan.additions) {
                            catalog.insert(rows.item)
                            for (entry in rows.ledger.sortedWith(compareBy({ it.occurredAt }, { it.id }))) catalog.append(entry)
                            for (asset in rows.media) {
                                install("${asset.sha256}.jpg", requireNotNull(asset.sha256))
                                if (asset.hasOriginal) install(asset.photoKey(), asset.sourceSha256)
                            }
                            catalog.insertAssets(rows.media)
                            for (sale in rows.sales) database.sales().append(sale)
                            dao.insertContent(rows.content)
                            dao.insertChannels(rows.channels)
                        }
                        if (replaceMatchingFields) for (item in plan.replacements) catalog.update(item)
                        Unit
                    }
                } catch (failure: Throwable) {
                    installed.forEach { it.delete() }
                    throw failure
                } finally {
                    plan.close()
                }
            }
        }
}

private fun MediaAsset.photoKey() = "$sourceSha256-$id"
