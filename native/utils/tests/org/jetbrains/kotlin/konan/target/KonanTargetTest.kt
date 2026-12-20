/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.nio.file.Path


class KonanTargetTest {
    @Test
    fun consoleTargetsRetainRuntimeConstraints() {
        val manager = HostManager()
        val switch = manager.targetByName("switch_arm64")
        val n64 = manager.targetByName("n64_mips32")

        for (target in listOf(switch, n64)) {
            assertTrue(target in manager.enabledByHost.getValue(KonanTarget.MACOS_ARM64))
            assertEquals(BinaryFormat.ELF, target.binaryFormat())
            assertTrue(target.supportsGccUnwind())
            assertFalse(target.supportsObjcInterop())
            assertFalse(target.supportsLibBacktrace())
        }
        assertEquals(64, switch.pointerBits())
        assertEquals(32, n64.pointerBits())
        assertTrue(n64 in manager.enabledByHost.getValue(KonanTarget.LINUX_X64))
        assertFalse(n64.supports64BitAtomics())
        assertFalse(n64.supportsUnalignedAccess())
    }

    @Test
    fun allPredefinedTargetsRegistered() {
        assertEquals(
            KonanTarget::class.sealedSubclasses.mapNotNull { it.objectInstance }.toSet(),
            KonanTarget.predefinedTargets.values.toSet(),
            "Some of predefined KonanTarget instances are not listed in 'KonanTarget.predefinedTargets'",
        )
    }

    @DisplayName("Test checks that all KonanTarget objects can be successfully serialized and deserialized")
    @Test
    fun checkKonanTargetsSerializationAndDeserialization(@TempDir serializedTargetsDir: Path) {
        val konanTargetsBeforeSerialization = KonanTarget::class.sealedSubclasses.mapNotNull { it.objectInstance }.toSet()

        val serializedTargetsFile = serializedTargetsDir.resolve("serializedTargets.txt")

        ObjectOutputStream(FileOutputStream(serializedTargetsFile.toFile())).use {
            it.writeObject(konanTargetsBeforeSerialization)
        }
        val konanTargetsAfterDeserialization = ObjectInputStream(FileInputStream(serializedTargetsFile.toFile())).use {
            it.readObject()
        }

        assertEquals(konanTargetsBeforeSerialization, konanTargetsAfterDeserialization)
    }
}
