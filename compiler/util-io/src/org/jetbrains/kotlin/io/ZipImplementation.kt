/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.io

import java.lang.reflect.Method
import java.nio.ByteBuffer
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import java.util.zip.ZipException

class ZipEntryDescription(
    val relativePath: CharSequence,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val offsetInFile: Long,
    val compressionKind: CompressionKind,
) {

    enum class CompressionKind {
        PLAIN, DEFLATE
    }
}

private const val LOCAL_FILE_HEADER_SIGNATURE = 0x04034b50
private const val CENTRAL_DIRECTORY_HEADER_SIGNATURE = 0x02014b50
private const val CENTRAL_DIRECTORY_HEADER_SIZE = 46
private const val END_OF_CENTRAL_DIR_SIGNATURE = 0x06054b50
private const val END_OF_CENTRAL_DIR_SIZE = 22
private const val ZIP64_EOCD_LOCATOR_SIGNATURE = 0x07064b50
private const val ZIP64_EOCD_LOCATOR_SIZE = 20
private const val END_OF_CENTRAL_DIR_ZIP64_SIGNATURE = 0x06064b50
private const val END_OF_CENTRAL_DIR_ZIP64_SIZE = 56
private const val MAX_EOCD_COMMENT_SIZE = 0xFFFF
private const val ZIP64_EXTRA_FIELD_HEADER_ID = 0x0001
private const val LOCAL_FILE_HEADER_NAME_SIZE_OFFSET = 26
private const val LOCAL_FILE_HEADER_EXTRA_OFFSET = 28
private const val LOCAL_FILE_HEADER_SIZE = LOCAL_FILE_HEADER_EXTRA_OFFSET + 2

private val threadLocalInflater: ThreadLocal<Inflater> = ThreadLocal.withInitial { Inflater(true) }

// Inflater.setInput(ByteBuffer) was added in JDK 11; resolve reflectively so kotlin-util-io stays JDK 8-compatible
// while avoiding heap copies and GCLocker pinning on JDK 11+.
private val inflaterSetInputByteBuffer: Method? = try {
    Inflater::class.java.getMethod("setInput", ByteBuffer::class.java)
} catch (_: NoSuchMethodException) {
    null
}

private inline fun <R> LargeDynamicMappedBuffer.withLocalFileData(
    entry: ZipEntryDescription,
    crossinline block: LargeDynamicMappedBuffer.Mapping.(startPos: Int) -> R,
): R {
    if (entry.offsetInFile < 0L || entry.offsetInFile > dataSize - LOCAL_FILE_HEADER_SIZE) {
        throw ZipException(
            "Invalid Local File Header offset ${entry.offsetInFile} for '${entry.relativePath}' in archive of size $dataSize"
        )
    }
    return withMappedRangeFrom(entry.offsetInFile) {
        if (endOffset() < LOCAL_FILE_HEADER_SIZE || getInt(0) != LOCAL_FILE_HEADER_SIGNATURE) {
            throw ZipException("Invalid Local File Header signature for '${entry.relativePath}'")
        }
        val localFileNameSize = getUnsignedShort(LOCAL_FILE_HEADER_NAME_SIZE_OFFSET)
        val extraSize = getUnsignedShort(LOCAL_FILE_HEADER_EXTRA_OFFSET)
        val startPos = LOCAL_FILE_HEADER_SIZE + localFileNameSize + extraSize
        block(startPos)
    }
}

private fun requireMatchingPlainSizes(entry: ZipEntryDescription) {
    if (entry.compressedSize != entry.uncompressedSize) {
        throw ZipException(
            "Corrupt PLAIN entry '${entry.relativePath}': compressedSize=${entry.compressedSize} != uncompressedSize=${entry.uncompressedSize}"
        )
    }
}

fun LargeDynamicMappedBuffer.contentsToByteArray(
    zipEntryDescription: ZipEntryDescription
): ByteArray {
    require(zipEntryDescription.compressedSize >= 0L && zipEntryDescription.uncompressedSize >= 0L) {
        "Invalid entry sizes for '${zipEntryDescription.relativePath}': " +
            "compressed=${zipEntryDescription.compressedSize}, uncompressed=${zipEntryDescription.uncompressedSize}"
    }
    if (zipEntryDescription.uncompressedSize == 0L) return ByteArray(0)
    return withLocalFileData(zipEntryDescription) { startPos ->
        require(
            startPos.toLong() + zipEntryDescription.compressedSize <= Int.MAX_VALUE.toLong() &&
                zipEntryDescription.uncompressedSize <= Int.MAX_VALUE.toLong()
        ) {
            "Reading entries whose local header + compressed payload exceed Int.MAX_VALUE is not supported: " +
                "startPos=$startPos, compressedSize=${zipEntryDescription.compressedSize}, uncompressedSize=${zipEntryDescription.uncompressedSize}"
        }
        if (startPos.toLong() + zipEntryDescription.compressedSize > endOffset().toLong()) {
            throw ZipException(
                "Truncated ZIP entry '${zipEntryDescription.relativePath}': needs ${startPos.toLong() + zipEntryDescription.compressedSize} bytes, got ${endOffset()}"
            )
        }

        val compressedSize = zipEntryDescription.compressedSize.toInt()
        when (zipEntryDescription.compressionKind) {
            ZipEntryDescription.CompressionKind.DEFLATE -> {
                val inflater = threadLocalInflater.get()
                inflater.reset()
                try {
                    val directSetInput = inflaterSetInputByteBuffer
                    if (directSetInput != null) {
                        directSetInput.invoke(inflater, slicedBuffer(startPos, compressedSize))
                    } else {
                        inflater.setInput(getBytes(startPos, compressedSize))
                    }

                    val result = ByteArray(zipEntryDescription.uncompressedSize.toInt())
                    var totalRead = 0
                    while (totalRead < result.size) {
                        val count = inflater.inflate(result, totalRead, result.size - totalRead)
                        if (count == 0) {
                            if (inflater.finished() || inflater.needsInput()) {
                                throw ZipException(
                                    "Truncated DEFLATE stream for '${zipEntryDescription.relativePath}': expected ${result.size} bytes, got $totalRead"
                                )
                            }
                            if (inflater.needsDictionary()) {
                                throw ZipException(
                                    "Unsupported preset dictionary in DEFLATE stream for '${zipEntryDescription.relativePath}'"
                                )
                            }
                        }
                        totalRead += count
                    }
                    if (!inflater.finished()) {
                        val probe = ByteArray(1)
                        val extra = inflater.inflate(probe)
                        if (extra > 0 || !inflater.finished()) {
                            throw ZipException(
                                "Corrupt or oversized DEFLATE stream for '${zipEntryDescription.relativePath}': expected ${result.size} bytes"
                            )
                        }
                    }
                    result
                } catch (e: DataFormatException) {
                    throw ZipException("Corrupt DEFLATE stream for '${zipEntryDescription.relativePath}': ${e.message}").apply {
                        initCause(e)
                    }
                } finally {
                    // Reset the inflater to release any direct ByteBuffer input reference immediately.
                    inflater.reset()
                }
            }

            ZipEntryDescription.CompressionKind.PLAIN -> {
                requireMatchingPlainSizes(zipEntryDescription)
                getBytes(startPos, compressedSize)
            }
        }
    }
}

fun LargeDynamicMappedBuffer.readEntryRangeBytes(
    zipEntryDescription: ZipEntryDescription,
    rangeOffset: Int,
    rangeLength: Int,
): ByteArray {
    require(rangeOffset >= 0 && rangeLength >= 0 && rangeOffset.toLong() <= zipEntryDescription.uncompressedSize) {
        "Requested range offset $rangeOffset with length $rangeLength is invalid for entry size ${zipEntryDescription.uncompressedSize}"
    }
    val actualLength = minOf(rangeLength.toLong(), zipEntryDescription.uncompressedSize - rangeOffset.toLong()).toInt()
    if (actualLength == 0) return ByteArray(0)
    return when (zipEntryDescription.compressionKind) {
        ZipEntryDescription.CompressionKind.PLAIN -> {
            requireMatchingPlainSizes(zipEntryDescription)
            withLocalFileData(zipEntryDescription) { startPos ->
                val endPos = startPos.toLong() + rangeOffset.toLong() + actualLength.toLong()
                require(endPos <= Int.MAX_VALUE.toLong()) {
                    "Range read exceeds Int.MAX_VALUE mapped window: endPos=$endPos"
                }
                if (endPos > endOffset().toLong()) {
                    throw ZipException(
                        "Truncated PLAIN entry '${zipEntryDescription.relativePath}' for range [$rangeOffset, +$actualLength)"
                    )
                }
                getBytes(startPos + rangeOffset, actualLength)
            }
        }

        ZipEntryDescription.CompressionKind.DEFLATE ->
            contentsToByteArray(zipEntryDescription).copyOfRange(rangeOffset, rangeOffset + actualLength)
    }
}

internal fun LargeDynamicMappedBuffer.parseCentralDirectory(): List<ZipEntryDescription> {
    val (entriesNumber, offsetOfCentralDirectory) = parseCentralDirectoryRecordsNumberAndOffset()
    if (entriesNumber == 0L) return emptyList()
    val maxPossibleEntries = (dataSize - offsetOfCentralDirectory) / CENTRAL_DIRECTORY_HEADER_SIZE
    if (entriesNumber > maxPossibleEntries) {
        throw ZipException(
            "Invalid Central Directory entry count $entriesNumber for archive size $dataSize at offset $offsetOfCentralDirectory"
        )
    }

    var currentStart = offsetOfCentralDirectory
    val result = ArrayList<ZipEntryDescription>(minOf(entriesNumber, 4096L).toInt())
    for (i in 0L until entriesNumber) {
        if (currentStart < 0L || currentStart > dataSize - CENTRAL_DIRECTORY_HEADER_SIZE) {
            throw ZipException("Truncated Central Directory at entry $i (offset $currentStart, size $dataSize)")
        }
        withMappedRangeFrom(currentStart) {
            if (endOffset() < CENTRAL_DIRECTORY_HEADER_SIZE) {
                throw ZipException("Truncated Central Directory header at entry $i")
            }
            val headerConst = getInt(0)
            if (headerConst != CENTRAL_DIRECTORY_HEADER_SIGNATURE) {
                throw ZipException("Invalid Central Directory header signature at entry $i: 0x${Integer.toHexString(headerConst)}")
            }

            val compressionMethod = getUnsignedShort(10)
            val compressedSize32 = getInt(20)
            val uncompressedSize32 = getInt(24)
            val fileNameLength = getUnsignedShort(28)
            val extraLength = getUnsignedShort(30)
            val fileCommentLength = getUnsignedShort(32)
            val offsetOfFileData32 = getInt(42)

            val totalRecordSize = CENTRAL_DIRECTORY_HEADER_SIZE + fileNameLength + extraLength + fileCommentLength
            if (totalRecordSize > endOffset()) {
                throw ZipException("Truncated Central Directory entry $i: needs $totalRecordSize bytes, got ${endOffset()}")
            }

            val extraFieldOffset = CENTRAL_DIRECTORY_HEADER_SIZE + fileNameLength
            val extraEnd = extraFieldOffset + extraLength
            var zip64Cursor = -1
            var zip64PayloadEnd = -1
            var cursor = extraFieldOffset
            while (cursor + 4 <= extraEnd) {
                val headerId = getUnsignedShort(cursor)
                val fieldSize = getUnsignedShort(cursor + 2)
                val payloadStart = cursor + 4
                val payloadEnd = payloadStart + fieldSize
                if (payloadEnd > extraEnd) {
                    throw ZipException("Truncated ZIP extra field at entry $i")
                }
                if (headerId == ZIP64_EXTRA_FIELD_HEADER_ID) {
                    zip64Cursor = payloadStart
                    zip64PayloadEnd = payloadEnd
                    break
                }
                cursor = payloadEnd
            }

            fun readZip64Or32(value32: Int): Long {
                if (value32 != -1) return value32.toUInt().toLong()
                if (zip64Cursor < 0 || zip64Cursor + 8 > zip64PayloadEnd) {
                    throw ZipException("Missing or truncated ZIP64 extra field (0x0001) at entry $i")
                }
                return getLong(zip64Cursor).also { zip64Cursor += 8 }
            }

            // Order of ZIP64 fields per APPNOTE.TXT section 4.5.3: uncompressed size, compressed size, local header offset.
            val uncompressedSize = readZip64Or32(uncompressedSize32)
            val compressedSize = readZip64Or32(compressedSize32)
            val offsetOfFileData = readZip64Or32(offsetOfFileData32)
            if (uncompressedSize < 0L || compressedSize < 0L || offsetOfFileData < 0L) {
                throw ZipException("Negative ZIP64 entry metadata at entry $i")
            }

            val bytesForName = getBytes(CENTRAL_DIRECTORY_HEADER_SIZE, fileNameLength)
            val name =
                if (bytesForName.all { it >= 0 }) {
                    ByteArrayCharSequence(bytesForName)
                } else {
                    String(bytesForName, Charsets.UTF_8)
                }
            currentStart += totalRecordSize.toLong()

            val compressionKind = when (compressionMethod) {
                0 -> ZipEntryDescription.CompressionKind.PLAIN
                8 -> ZipEntryDescription.CompressionKind.DEFLATE
                else -> throw ZipException("Unsupported compression method ($compressionMethod) at $name")
            }

            result += ZipEntryDescription(
                name, compressedSize, uncompressedSize, offsetOfFileData, compressionKind
            )
        }
    }

    return result
}

private fun LargeDynamicMappedBuffer.parseCentralDirectoryRecordsNumberAndOffset(): Pair<Long, Long> {
    if (dataSize < END_OF_CENTRAL_DIR_SIZE) {
        throw ZipException("Archive too small to contain End of Central Directory: $dataSize bytes")
    }
    var zip64LocatorOffsetInFile: Long? = null
    val nonZip64Result = withMappedTail {
        val tailLength = endOffset()
        val tailStartInFile = dataSize - tailLength.toLong()
        val minSearchOffset = maxOf(0, tailLength - END_OF_CENTRAL_DIR_SIZE - MAX_EOCD_COMMENT_SIZE)
        var endOfCentralDirectoryOffset = tailLength - END_OF_CENTRAL_DIR_SIZE
        var foundEocd = false
        while (endOfCentralDirectoryOffset >= minSearchOffset) {
            if (getInt(endOfCentralDirectoryOffset) == END_OF_CENTRAL_DIR_SIGNATURE) {
                val commentLength = getUnsignedShort(endOfCentralDirectoryOffset + 20)
                if (endOfCentralDirectoryOffset + END_OF_CENTRAL_DIR_SIZE + commentLength == tailLength) {
                    foundEocd = true
                    break
                }
            }
            endOfCentralDirectoryOffset--
        }
        if (!foundEocd) {
            throw ZipException("End of Central Directory not found or invalid comment length")
        }

        val diskNumber = getUnsignedShort(endOfCentralDirectoryOffset + 4)
        val cdStartDisk = getUnsignedShort(endOfCentralDirectoryOffset + 6)
        if ((diskNumber != 0 && diskNumber != 0xFFFF) || (cdStartDisk != 0 && cdStartDisk != 0xFFFF)) {
            throw ZipException("Multi-disk ZIP archives are not supported")
        }

        val entriesNumber = getUnsignedShort(endOfCentralDirectoryOffset + 10)
        val cdSize32 = getInt(endOfCentralDirectoryOffset + 12)
        val offsetOfCentralDirectory = getInt(endOfCentralDirectoryOffset + 16)
        if (entriesNumber == 0xFFFF || cdSize32 == -1 || offsetOfCentralDirectory == -1) {
            val locatorOffset = endOfCentralDirectoryOffset - ZIP64_EOCD_LOCATOR_SIZE
            if (locatorOffset < 0 || getInt(locatorOffset) != ZIP64_EOCD_LOCATOR_SIGNATURE) {
                throw ZipException("ZIP64 End of Central Directory Locator not found")
            }
            val totalDisks = getInt(locatorOffset + 16)
            if (totalDisks != 1 && totalDisks != 0) {
                throw ZipException("Multi-disk ZIP64 archives are not supported")
            }
            val zip64EocdOffset = getLong(locatorOffset + 8)
            if (zip64EocdOffset < 0L || zip64EocdOffset > tailStartInFile + locatorOffset - END_OF_CENTRAL_DIR_ZIP64_SIZE) {
                throw ZipException("Invalid ZIP64 End of Central Directory offset: $zip64EocdOffset")
            }
            zip64LocatorOffsetInFile = zip64EocdOffset
            null
        } else {
            val offsetLong = offsetOfCentralDirectory.toUInt().toLong()
            if (offsetLong > dataSize || (entriesNumber > 0 && offsetLong >= dataSize)) {
                throw ZipException("Invalid Central Directory offset $offsetLong for archive size $dataSize")
            }
            Pair(entriesNumber.toLong(), offsetLong)
        }
    }
    if (nonZip64Result != null) return nonZip64Result

    val zip64EocdOffset = checkNotNull(zip64LocatorOffsetInFile)
    return withMappedRange(zip64EocdOffset, zip64EocdOffset + END_OF_CENTRAL_DIR_ZIP64_SIZE) {
        if (getInt(0) != END_OF_CENTRAL_DIR_ZIP64_SIGNATURE) {
            throw ZipException("ZIP64 End of Central Directory not found at offset $zip64EocdOffset")
        }
        val entriesNumber = getLong(32)
        val offsetOfCentralDirectory = getLong(48)
        if (entriesNumber < 0L || offsetOfCentralDirectory < 0L ||
            offsetOfCentralDirectory > dataSize || (entriesNumber > 0L && offsetOfCentralDirectory >= dataSize)
        ) {
            throw ZipException(
                "Invalid ZIP64 Central Directory metadata: entries=$entriesNumber, offset=$offsetOfCentralDirectory, size=$dataSize"
            )
        }
        Pair(entriesNumber, offsetOfCentralDirectory)
    }
}

private fun LargeDynamicMappedBuffer.Mapping.getUnsignedShort(offset: Int): Int =
    java.lang.Short.toUnsignedInt(getShort(offset))
