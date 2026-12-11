/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.library

import org.jetbrains.kotlin.io.FastZipFileSystemAccessor
import org.jetbrains.kotlin.io.ZipFileSystemAccessor
import org.jetbrains.kotlin.io.deleteOnExitRecursively
import org.jetbrains.kotlin.io.normalizeEntryPath
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Files.createTempDirectory
import java.nio.file.Files.createTempFile
import java.nio.file.Path
import java.nio.file.Paths
import java.util.zip.ZipException
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.copyTo
import kotlin.io.path.copyToRecursively
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

/**
 * A class that allows reading from a specific [KlibComponent] using the corresponding [KlibComponentLayout].
 */
sealed class KlibLayoutReader<KCL : KlibComponentLayout> {
    abstract fun <T> readInPlace(readAction: (KCL) -> T): T

    fun <T> readInPlaceOrFallback(fallbackValueInCaseOfException: T, readAction: (KCL) -> T): T =
        try {
            readInPlace(readAction)
        } catch (_: IOException) {
            fallbackValueInCaseOfException
        }

    abstract fun readExtractingToTemp(readAction: (KCL) -> Path): Path

    open fun hasEntry(getPath: KCL.() -> Path): Boolean =
        readInPlaceOrFallback(false) { it.getPath().normalize().exists() }

    open fun listEntryNames(getDirectory: KCL.() -> Path): List<String> =
        readInPlace { layout ->
            val dir = layout.getDirectory().normalize()
            if (!dir.exists()) emptyList() else Files.list(dir).use { stream -> stream.map { it.name }.collect(java.util.stream.Collectors.toList()) }
        }

    open fun readEntryBytes(getFile: KCL.() -> Path): ByteArray =
        readInPlace { Files.readAllBytes(it.getFile().normalize()) }

    open fun readEntriesBytes(getFiles: KCL.() -> List<Path>): Map<Path, ByteArray?> =
        readInPlace { layout ->
            val files = layout.getFiles()
            val result = LinkedHashMap<Path, ByteArray?>(files.size)
            for (file in files) {
                val normalized = file.normalize()
                result[file] = if (normalized.exists() && normalized.isRegularFile()) Files.readAllBytes(normalized) else null
            }
            result
        }

    open fun readEntryRangeBytes(getFile: KCL.() -> Path, offset: Int, length: Int): ByteArray {
        val bytes = readEntryBytes(getFile)
        validateEntryRange(offset, length, bytes.size.toLong())
        val actualLength = minOf(length.toLong(), bytes.size.toLong() - offset.toLong()).toInt()
        if (actualLength == 0) return ByteArray(0)
        return bytes.copyOfRange(offset, offset + actualLength)
    }

    protected fun validateEntryRange(offset: Int, length: Int, entrySize: Long) {
        require(offset >= 0 && length >= 0 && offset.toLong() <= entrySize) {
            "Requested range offset $offset with length $length is invalid for entry size $entrySize"
        }
    }

    /**
     * Read from a directory on the file system.
     * Use the [klibDir] parameter as the [KlibComponentLayout.root].
     *
     * @param klibDir The Klib directory.
     * @param layoutBuilder A function that builds the [KlibComponentLayout].
     */
    class FromDirectory<KCL : KlibComponentLayout>(klibDir: Path, layoutBuilder: (Path) -> KCL) : KlibLayoutReader<KCL>() {
        private val layout = layoutBuilder(klibDir)
        override fun <T> readInPlace(readAction: (KCL) -> T): T = readAction(layout)
        override fun readExtractingToTemp(readAction: (KCL) -> Path): Path = readAction(layout)

        override fun readEntryRangeBytes(getFile: KCL.() -> Path, offset: Int, length: Int): ByteArray {
            java.io.RandomAccessFile(layout.getFile().normalize().toFile(), "r").use { raf ->
                val fileLength = raf.length()
                validateEntryRange(offset, length, fileLength)
                val actualLength = minOf(length.toLong(), fileLength - offset.toLong()).toInt()
                if (actualLength == 0) return ByteArray(0)
                val bytes = ByteArray(actualLength)
                raf.seek(offset.toLong())
                raf.readFully(bytes)
                return bytes
            }
        }
    }

    /**
     * Read from a ZIP archive through a virtual file system.
     *
     * The virtual file system is created only on demand, when [readInPlace] is called.
     * Since we can't reason about whether the virtual file system will be cached for later reuse or not,
     * because that's controlled by the exact implementation of [ZipFileSystemAccessor], we have to make sure
     * that there are no links to the virtual file system left after the [readInPlace] call.
     *
     * Therefore, the instance of [KlibComponentLayout] is also created on demand and not cached anywhere.
     *
     * @param klibArchive The Klib archive.
     * @param zipFileSystemAccessor The [ZipFileSystemAccessor] to use.
     * @param layoutBuilder A function that builds the [KlibComponentLayout].
     */
    class FromZipArchive<KCL : KlibComponentLayout>(
        private val klibArchive: Path,
        private val zipFileSystemAccessor: ZipFileSystemAccessor,
        private val layoutBuilder: (Path) -> KCL
    ) : KlibLayoutReader<KCL>() {
        private val relativeLayout: KCL by lazy(LazyThreadSafetyMode.PUBLICATION) {
            layoutBuilder(Paths.get(""))
        }

        private fun Path.toArchiveRelativePath(): String = normalizeEntryPath(toString())

        override fun <T> readInPlace(readAction: (KCL) -> T): T =
            zipFileSystemAccessor.withZipFileSystem(klibArchive) { zipFileSystem ->
                readAction(layoutBuilder(zipFileSystem.getPath("/")))
            }

        override fun hasEntry(getPath: KCL.() -> Path): Boolean {
            val fastAccessor = zipFileSystemAccessor as? FastZipFileSystemAccessor
                ?: return super.hasEntry(getPath)
            return try {
                fastAccessor.hasEntry(klibArchive, relativeLayout.getPath().toArchiveRelativePath())
            } catch (_: IOException) {
                false
            }
        }

        override fun listEntryNames(getDirectory: KCL.() -> Path): List<String> {
            val fastAccessor = zipFileSystemAccessor as? FastZipFileSystemAccessor
                ?: return super.listEntryNames(getDirectory)
            return fastAccessor.listEntryNames(klibArchive, relativeLayout.getDirectory().toArchiveRelativePath())
        }

        override fun readEntryBytes(getFile: KCL.() -> Path): ByteArray {
            val fastAccessor = zipFileSystemAccessor as? FastZipFileSystemAccessor
                ?: return super.readEntryBytes(getFile)
            return fastAccessor.readEntryBytes(klibArchive, relativeLayout.getFile().toArchiveRelativePath())
        }

        override fun readEntriesBytes(getFiles: KCL.() -> List<Path>): Map<Path, ByteArray?> {
            val fastAccessor = zipFileSystemAccessor as? FastZipFileSystemAccessor
                ?: return super.readEntriesBytes(getFiles)
            val requestedPaths = relativeLayout.getFiles()
            val pathToRel = LinkedHashMap<Path, String>(requestedPaths.size)
            val uniqueRels = LinkedHashSet<String>(requestedPaths.size)
            for (path in requestedPaths) {
                val rel = path.toArchiveRelativePath()
                pathToRel[path] = rel
                uniqueRels.add(rel)
            }
            val bytesByRel = fastAccessor.readEntriesBytes(klibArchive, uniqueRels.toList())
            val result = LinkedHashMap<Path, ByteArray?>(requestedPaths.size)
            for ((path, rel) in pathToRel) {
                result[path] = bytesByRel[rel]
            }
            return result
        }

        override fun readEntryRangeBytes(getFile: KCL.() -> Path, offset: Int, length: Int): ByteArray {
            val fastAccessor = zipFileSystemAccessor as? FastZipFileSystemAccessor
                ?: return super.readEntryRangeBytes(getFile, offset, length)
            return fastAccessor.readEntryRangeBytes(
                klibArchive,
                relativeLayout.getFile().toArchiveRelativePath(),
                offset,
                length,
            )
        }

        override fun readExtractingToTemp(readAction: (KCL) -> Path): Path = readInPlace { layout ->
            val fileOrDirectory = readAction(layout)
            when {
                fileOrDirectory.isDirectory() -> {
                    val tempDir = createTempDirectory(fileOrDirectory.name)
                    tempDir.deleteOnExitRecursively()
                    @OptIn(ExperimentalPathApi::class)
                    fileOrDirectory.copyToRecursively(tempDir, followLinks = false, overwrite = true)
                    tempDir
                }

                fileOrDirectory.isRegularFile() -> {
                    val tempFile = createTempFile(fileOrDirectory.name, null)
                    tempFile.deleteOnExitRecursively()
                    fileOrDirectory.copyTo(tempFile, overwrite = true)
                    tempFile
                }

                fileOrDirectory.exists() -> throw ZipException("Non-existing file or directory in KLIB archive: $fileOrDirectory")

                else -> throw ZipException("Unsupported type of the file system object in KLIB archive: $fileOrDirectory")
            }
        }
    }
}

/**
 * The factory that allows creating instances of [KlibLayoutReader] for specific [KlibComponent]s.
 */
class KlibLayoutReaderFactory(
    private val klibFile: Path,
    private val zipFileSystemAccessor: ZipFileSystemAccessor,
) {
    fun <KCL : KlibComponentLayout> createLayoutReader(layoutBuilder: (Path) -> KCL): KlibLayoutReader<KCL> {
        return when (KlibFormat.guessBy(klibFile)) {
            KlibFormat.ZipArchive -> KlibLayoutReader.FromZipArchive(
                klibArchive = klibFile,
                zipFileSystemAccessor = zipFileSystemAccessor,
                layoutBuilder = layoutBuilder
            )

            KlibFormat.Directory -> KlibLayoutReader.FromDirectory(
                klibDir = klibFile,
                layoutBuilder = layoutBuilder
            )
        }
    }
}

