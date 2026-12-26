package com.yournerds.sellready.database

import android.graphics.BitmapFactory
import org.json.JSONArray
import java.io.File

internal fun MediaAsset.path() = "media/$sha256." + if (mimeType == "image/png") "png" else "jpg"
internal fun MediaAsset.original() = "originals/$sourceSha256.bin"

internal fun packageBackup(data: PortableData, root: File, work: File, target: File) {
    val files = sortedMapOf<String, File>()
    files["catalog.v1.json"] = work.resolve("catalog").also { encodeCatalog(data, it) }
    files["catalog.csv"] = work.resolve("summary").also { it.writeText(summary(data.items)) }
    for (asset in data.media) {
        files[asset.path()] = PhotoStore(root).shareable(asset.photo())
        if (asset.hasOriginal) {
            val original = root.resolve(asset.photo().originalKey)
            verifyImage(original, asset.sourceSha256)
            files[asset.original()] = original
        }
    }
    val records = JSONArray()
    for ((name, file) in files) {
        records.put(obj("path" to name, "role" to role(name), "byteLength" to file.length(), "sha256" to file.sha256()))
    }
    files["manifest.json"] = work.resolve("manifest").also {
        it.writeText(obj("format" to "sellready.catalog.zip", "version" to 1, "exportedAt" to data.exportedAt,
            "entries" to records).toString())
    }
    pack(files, target)
}

internal fun verifyArchive(parts: Map<String, File>): PortableData {
    val expected = (parts.keys - "manifest.json").sorted()
    var index = 0
    val head = StrictJson(parts.getValue("manifest.json"), MIB).read(mapOf("entries" to 999)) { _, e ->
        e.only("path role byteLength sha256")
        val path = e.str("path")
        require(expected[index++] == path && e.str("role") == role(path))
        val file = parts.getValue(path)
        require(file.length() == e.num("byteLength") && file.sha256() == e.str("sha256"))
    }
    head.only("format version exportedAt")
    require(index == expected.size && head.str("format") == "sellready.catalog.zip" && head.num("version") == 1L)
    val data = decodeCatalog(parts.getValue("catalog.v1.json"))
    require(head.str("exportedAt") == data.exportedAt)
    val summary = readSummary(parts.getValue("catalog.csv"))
    require(summary.size == data.items.size)
    val items = data.items.associateBy { it.id }
    require(summary.distinctBy { it.id }.size == summary.size)
    summary.forEach {
        val item = items.getValue(it.id)
        require(it.sku == item.sku && it.name == item.name && it.archived == item.archived &&
            it.updatedAt == item.updatedAt && it.targetMinor == item.targetMinor &&
            (it.targetMinor == null || it.currency == item.currency))
    }
    val paths = data.media.map { it.path() }.toMutableSet()
    paths.addAll(data.media.filter { it.hasOriginal }.map { it.original() })
    require(expected.filter { role(it) in setOf("media", "original") }.toSet() == paths)
    val channels = data.channels.filter { it.channel == "EBAY" }.associateBy { it.id }
    for (path in expected.filter { it.startsWith("drafts/") }) {
        val draft = channels.getValue(path.substringAfterLast('/').substringBefore('.'))
        val file = parts.getValue(path)
        if (path.endsWith(".csv")) {
            csvRows(file).forEach { row -> require(row.none(::suspicious)) }
        } else {
            val record = StrictJson(file, 2 * MIB).read(emptyMap()) { _, _ -> error("Invalid draft") }
            record.only("id itemId locale title description revision marketplace marketplaceSite price quantity mediaIds projectionOnly")
            require(record.str("id") == draft.id && record.str("title") == draft.title &&
                record.str("description") == draft.description && record.str("marketplace") == "ebay")
        }
    }
    return data
}

internal fun verifyImage(file: File, hash: String, asset: MediaAsset? = null) {
    require(file.length() in 1L..15L * MIB && file.sha256() == hash)
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, options)
    require(options.outMimeType in setOf("image/jpeg", "image/png"))
    require(options.outWidth in 1..8000 && options.outHeight in 1..8000 && options.outWidth * options.outHeight <= 32000000)
    if (asset != null) require(file.length() == asset.byteLength && options.outMimeType == asset.mimeType &&
        options.outWidth == asset.width && options.outHeight == asset.height)
    options.inJustDecodeBounds = false
    options.inSampleSize = 8
    requireNotNull(BitmapFactory.decodeFile(file.path, options)).recycle()
}

// Preserve already sanitized baseline JPEG bytes. Re-render other imports,
// including PNG, EXIF, comments, progressive scans and trailing data.
internal fun cleanJpeg(file: File): Boolean = file.inputStream().buffered().use { input ->
    val stream = java.io.DataInputStream(input)
    if (stream.readUnsignedShort() != 0xffd8) return@use false
    var baseline = false
    while (input.available() > 0) {
        val code = stream.readUnsignedShort()
        val length = stream.readUnsignedShort() - 2
        if (length < 0) return@use false
        when (code) {
            0xffe0 -> {
                if (length != 14 || stream.readInt() != 0x4a464946 || stream.readByte().toInt() != 0) return@use false
                if (stream.skipBytes(9) != 9) return@use false
                continue
            }
            // Android Skia includes an ICC profile in APP2 even on fresh JPEGs.
            // This is separate from APP1 (EXIF/XMP), which remains disallowed.
            0xffe2 -> {
                if (length < 14) return@use false
                val tag = ByteArray(12)
                stream.readFully(tag)
                if (tag.toString(Charsets.US_ASCII) != "ICC_PROFILE\u0000") return@use false
                val sequence = stream.readUnsignedByte()
                val count = stream.readUnsignedByte()
                if (sequence !in 1..count || stream.skipBytes(length - 14) != length - 14) return@use false
                continue
            }
            0xffc0 -> baseline = true
            0xffdb, 0xffc4, 0xffdd -> Unit
            0xffda -> {
                if (!baseline || stream.skipBytes(length) != length) return@use false
                while (true) {
                    val b = input.read()
                    if (b < 0) return@use false
                    if (b == 255) when (input.read()) {
                        0, in 208..215 -> Unit
                        217 -> return@use input.read() == -1
                        else -> return@use false
                    }
                }
            }
            else -> return@use false
        }
        if (stream.skipBytes(length) != length) return@use false
    }
    false
}
