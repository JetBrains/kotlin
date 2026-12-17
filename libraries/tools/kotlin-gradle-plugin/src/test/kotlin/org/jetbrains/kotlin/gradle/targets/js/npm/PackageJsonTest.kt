/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.npm

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.FileSystemException

class PackageJsonTest {

    @Test
    fun `saveTo non-existing directory fails`(@TempDir tempDir: File) {
        val blockedParent = tempDir.resolve("blocked")
        // Create a file instead of a directory, so createDirectories() will fail
        blockedParent.createNewFile()

        val target = blockedParent.resolve("nested/package.json")

        val pj = PackageJson(name = "foo", version = "1.0.0")

        assertThrows<FileSystemException> {
            pj.saveTo(target)
        }

        assertFalse(target.parentFile.exists(), "Expect parent directory was not created.")
    }

    @Test
    fun `saveTo creates missing parent directories`(@TempDir tempDir: File) {
        val target = tempDir.resolve("a/b/c/package.json")

        PackageJson(name = "foo", version = "1.0.0").saveTo(target)

        assertTrue(target.isFile, "Expected $target to be a file.")
        val parsed = fromSrcPackageJson(target)
        assertEquals("foo", parsed?.name)
    }

    @Test
    fun `a package json with comments, trailing commas and a byte order mark is read`(@TempDir tempDir: File) {
        val target = tempDir.resolve("package.json")
        target.writeText(
            "\uFEFF" + """
            {
              // the main entry
              "name": "commented", /* no version */
              "main": "index.js",
              "dependencies": {
                "left-pad": "1.3.0",
              },
            }
            """.trimIndent()
        )

        assertEquals(
            buildJsonObject {
                put("name", "commented")
                put("main", "index.js")
                put("dependencies", buildJsonObject { put("left-pad", "1.3.0") })
            },
            parsePackageJsonObject(target),
        )
    }
}
