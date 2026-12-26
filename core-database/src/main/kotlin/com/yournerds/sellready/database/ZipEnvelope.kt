package com.yournerds.sellready.database

import java.io.*
import java.util.zip.*

internal const val MIB = 1024 * 1024
internal const val UUID4 = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"
internal val digestPattern = Regex("[a-f0-9]{64}")
private val mediaPath = Regex("media/[a-f0-9]{64}\\.(jpg|png)")
private val draftPath = Regex("drafts/ebay/$UUID4\\.(json|csv)")
private val originalPath = Regex("originals/[a-f0-9]{64}\\.bin")

internal fun role(path: String) = when {
    path == "manifest.json" -> "manifest"
    path == "catalog.v1.json" -> "catalog"
    path == "catalog.csv" -> "summary"
    mediaPath.matches(path) -> "media"
    originalPath.matches(path) -> "original"
    draftPath.matches(path) -> if (path.endsWith(".csv")) "draftCsv" else "draftJson"
    else -> error("Unexpected archive path")
}

internal fun limit(path: String) = MIB * when (role(path)) {
    "manifest" -> 1
    "catalog" -> 16
    "media", "original" -> 15
    else -> 2
}

internal fun InputStream.boundedCopy(out: OutputStream, maximum: Long): Long {
    val buffer = ByteArray(65536)
    var size = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) return size
        size += n
        require(size <= maximum)
        out.write(buffer, 0, n)
    }
}

private fun RandomAccessFile.u16() = java.lang.Short.reverseBytes(readShort()).toInt() and 65535
private fun RandomAccessFile.u32() = Integer.reverseBytes(readInt()).toLong() and 0xffffffffL
private fun RandomAccessFile.name(n: Int): String {
    require(n in 1..100)
    return ByteArray(n).also { readFully(it) }.toString(Charsets.US_ASCII).also { role(it) }
}

private data class Header(
    val offset: Long, val flags: Int, val method: Int, val crc: Long,
    val compressed: Long, val size: Long, val name: String,
)

// Parse the central directory before opening a decompressor. Only single-disk,
// non-ZIP64 regular files are needed. No path from the sender becomes a filename.
private fun RandomAccessFile.headers(): List<Header> {
    require(length() in 22L..100L * MIB)
    seek(length() - 22)
    require(u32() == 0x06054b50L && u32() == 0L)
    val count = u16()
    require(count in 3..1000 && u16() == count)
    val bytes = u32()
    val start = u32()
    require(start + bytes == length() - 22 && u16() == 0)
    seek(start)
    var total = 0L
    val entries = List(count) {
        require(u32() == 0x02014b50L)
        skipBytes(4)
        val flags = u16()
        val method = u16()
        require(flags and 0x080e.inv() == 0 && method in listOf(0, 8))
        skipBytes(4)
        val crc = u32()
        val compressed = u32()
        val size = u32()
        val n = u16()
        val extra = u16()
        val comment = u16()
        require(u16() == 0)
        skipBytes(2)
        val attrs = u32()
        require((attrs shr 28) in listOf(0L, 8L) && attrs and 0x10L == 0L)
        val offset = u32()
        val path = name(n)
        skipBytes(extra + comment)
        total += size
        require(size in 1L..limit(path).toLong() && size <= 100 * compressed && total <= 250L * MIB)
        if (method == 0) require(size == compressed)
        Header(offset, flags, method, crc, compressed, size, path)
    }.sortedBy { it.offset }
    require(filePointer == start + bytes && entries.map { it.name }.distinct().size == count)
    seek(0)
    for (h in entries) {
        require(filePointer == h.offset && u32() == 0x04034b50L)
        skipBytes(2)
        require(u16() == h.flags && u16() == h.method)
        skipBytes(4)
        val crc = u32()
        val compressed = u32()
        val size = u32()
        val n = u16()
        val extra = u16()
        require(name(n) == h.name)
        seek(filePointer + extra + h.compressed)
        if (h.flags and 8 != 0) {
            require(crc == 0L && compressed == 0L && size == 0L)
            val first = u32()
            require((if (first == 0x08074b50L) u32() else first) == h.crc)
            require(u32() == h.compressed && u32() == h.size)
        } else require(crc == h.crc && compressed == h.compressed && size == h.size)
    }
    require(filePointer == start)
    return entries
}

internal fun unpack(file: File, staging: File): Map<String, File> {
    val headers = RandomAccessFile(file, "r").use { it.headers() }
    return ZipFile(file).use { zip ->
        headers.associate { h ->
            val entry = requireNotNull(zip.getEntry(h.name))
            require(entry.size == h.size && entry.compressedSize == h.compressed && entry.method == h.method)
            val output = File.createTempFile("part", null, staging)
            val crc = CRC32()
            zip.getInputStream(entry).use { source ->
                CheckedOutputStream(output.outputStream(), crc).use {
                    require(source.boundedCopy(it, h.size) == h.size)
                }
            }
            require(crc.value == h.crc)
            h.name to output
        }
    }
}

internal fun pack(files: Map<String, File>, output: File) {
    require(files.size <= 1000 && files.values.sumOf { it.length() } <= 250L * MIB)
    ZipOutputStream(output.outputStream().buffered()).use { zip ->
        zip.setLevel(1)
        for ((path, file) in files.toSortedMap()) {
            require(file.length() in 1L..limit(path).toLong())
            zip.putNextEntry(ZipEntry(path))
            file.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
    }
    RandomAccessFile(output, "r").use { it.headers() }
}
