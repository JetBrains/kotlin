/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.library

import org.jetbrains.kotlin.io.FastZipFileSystemAccessor
import org.jetbrains.kotlin.io.ZipFileSystemInPlaceAccessor
import org.jetbrains.kotlin.library.components.KlibMetadataComponentLayout
import org.jetbrains.kotlin.library.components.metadata
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FastZipKlibReaderTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `KlibLayoutReader fast zip and directory parity supports normalization and range reads`() {
        val klibDir = tempDir.resolve("sample_dir")
        Files.createDirectories(klibDir.resolve("default/linkdata/package_com.example"))
        val manifest = "unique_name=sample_klib\nabi_version=2.4.0\n".toByteArray()
        val moduleHeader = byteArrayOf(10, 20, 30, 40, 50, 60, 70, 80)
        val fragment = byteArrayOf(1, 2, 3, 4)
        Files.write(klibDir.resolve("default/manifest"), manifest)
        Files.write(klibDir.resolve("default/linkdata/module"), moduleHeader)
        Files.write(klibDir.resolve("default/linkdata/package_com.example/0_example.knm"), fragment)

        val klibArchive = tempDir.resolve("sample.klib")
        ZipOutputStream(Files.newOutputStream(klibArchive)).use { zip ->
            listOf(
                Triple("default/manifest", manifest, ZipEntry.DEFLATED),
                Triple("default/linkdata/module", moduleHeader, ZipEntry.STORED),
                Triple("default/linkdata/package_com.example/0_example.knm", fragment, ZipEntry.DEFLATED),
            ).forEach { (name, bytes, method) ->
                val entry = ZipEntry(name).apply {
                    this.method = method
                    if (method == ZipEntry.STORED) {
                        size = bytes.size.toLong()
                        compressedSize = bytes.size.toLong()
                        crc = CRC32().apply { update(bytes) }.value
                    }
                }
                zip.putNextEntry(entry)
                zip.write(bytes)
                zip.closeEntry()
            }
        }

        val fastAccessor = FastZipFileSystemAccessor(cacheLimit = 4)
        try {
            val zipReader = KlibLayoutReaderFactory(klibArchive, fastAccessor).createLayoutReader(::KlibMetadataComponentLayout)
            val dirReader = KlibLayoutReaderFactory(klibDir, ZipFileSystemInPlaceAccessor).createLayoutReader(::KlibMetadataComponentLayout)

            assertTrue(zipReader.hasEntry { moduleHeaderFile })
            assertTrue(dirReader.hasEntry { moduleHeaderFile })
            assertTrue(zipReader.hasEntry { root.resolve("./default//linkdata/./module") })
            assertFalse(zipReader.hasEntry { root.resolve("/default/linkdata/nonexistent") })

            assertEquals(dirReader.listEntryNames { metadataDir }.toSet(), zipReader.listEntryNames { metadataDir }.toSet())
            assertArrayEquals(dirReader.readEntryBytes { moduleHeaderFile }, zipReader.readEntryBytes { moduleHeaderFile })
            assertArrayEquals(
                dirReader.readEntryRangeBytes({ moduleHeaderFile }, offset = 2, length = 4),
                zipReader.readEntryRangeBytes({ moduleHeaderFile }, offset = 2, length = 4),
            )

            val loaded = KlibLoader {
                libraryPaths(klibArchive)
                zipFileSystemAccessor(fastAccessor)
            }.load()
            assertTrue(loaded.problematicLibraries.isEmpty())
            val lib = loaded.librariesStdlibFirst.single()
            assertEquals("sample_klib", lib.uniqueName)
            assertArrayEquals(moduleHeader, lib.metadata.moduleHeaderData)
            assertEquals(setOf("com.example"), lib.metadata.getPackageNames())
            assertEquals(setOf("0_example"), lib.metadata.getPackageFragmentNames("com.example"))
            assertArrayEquals(fragment, lib.metadata.getPackageFragment("com.example", "0_example"))

            // Also verify missing optional module header returns null safely.
            val noHeaderArchive = tempDir.resolve("no_header.klib")
            ZipOutputStream(Files.newOutputStream(noHeaderArchive)).use { zip ->
                zip.putNextEntry(ZipEntry("default/manifest"))
                zip.write(manifest)
                zip.closeEntry()
            }
            val noHeaderLib = KlibLoader {
                libraryPaths(noHeaderArchive)
            }.load().librariesStdlibFirst.single()
            assertNull(noHeaderLib.metadata.moduleHeaderData)
        } finally {
            fastAccessor.reset()
        }
    }
}
