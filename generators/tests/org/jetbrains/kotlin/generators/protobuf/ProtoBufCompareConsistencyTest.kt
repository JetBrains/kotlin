/*
 * Copyright 2010-2022 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.generators.protobuf

import org.jetbrains.kotlin.test.TestDataAssertions
import org.jetbrains.kotlin.test.util.KtTestUtil
import org.jetbrains.kotlin.utils.FileUtilKt
import org.junit.jupiter.api.Test
import java.io.File

class ProtoBufCompareConsistencyTest {
    @Test
    fun testAlreadyGenerated() {
        val testDir = KtTestUtil.tmpDir("testDirectory")
        val newFile = File(testDir, "ProtoCompareGenerated.kt")
        GenerateProtoBufCompare.generate(newFile, forbidGenerationOnTeamcity = false)

        TestDataAssertions.assertEqualsToFile(newFile, FileUtilKt.loadFile(GenerateProtoBufCompare.DEST_FILE))
    }
}
