/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.statistics

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File


class BuildSessionLoggerTest {
    @Test
    fun testListProfileFilesForFile() {
        val file = File.createTempFile("files", "txt")
        BuildSessionLogger.listProfileFiles(file)
    }

    @Test
    fun testListProfileFilesForNotExistedFile() {
        BuildSessionLogger.listProfileFiles(File("does_not_exist"))
    }

    @Test
    fun testListProfileFilesAreSortedFromOldestToNewest(@TempDir statisticsFolder: File) {
        // The expected order differs from the order of creation, its reverse, and the order of the names.
        val (a, b, c) = listOf("a", "b", "c").map { it + BuildSessionLogger.FUS_KOTLIN_FILE_NAME_SUFFIX }
        statisticsFolder.resolve(a).createFileModifiedAt(1_030_000L)
        statisticsFolder.resolve(b).createFileModifiedAt(1_010_000L)
        statisticsFolder.resolve(c).createFileModifiedAt(1_020_000L)
        statisticsFolder.resolve("not-a-profile.txt").createFileModifiedAt(1L)

        assertEquals(listOf(b, c, a), BuildSessionLogger.listProfileFiles(statisticsFolder).map { it.name })
    }

    @Test
    fun testFilesOlderThanMaxFileAgeAreDeleted(@TempDir statisticsFolder: File) {
        val dayInMillis = 24 * 3600 * 1000L
        val now = System.currentTimeMillis()
        val oldFile = statisticsFolder.resolve("old" + BuildSessionLogger.FUS_KOTLIN_FILE_NAME_SUFFIX)
        val recentFile = statisticsFolder.resolve("recent" + BuildSessionLogger.FUS_KOTLIN_FILE_NAME_SUFFIX)
        oldFile.createFileModifiedAt(now - 2 * dayInMillis)
        recentFile.createFileModifiedAt(now - dayInMillis / 2)

        BuildSessionLogger(statisticsFolder, maxFileAge = dayInMillis).finishBuildSession()

        assertEquals(listOf(recentFile.name), statisticsFolder.list()?.toList())
    }

    private fun File.createFileModifiedAt(lastModified: Long) {
        assertTrue(createNewFile(), "Could not create $this")
        assertTrue(setLastModified(lastModified), "Could not set the modification time of $this")
    }
}