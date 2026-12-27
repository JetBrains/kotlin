/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import org.jetbrains.kotlin.konan.target.Architecture.X64
import org.jetbrains.kotlin.konan.target.Family.*
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.nio.file.Path


class KonanTargetTest {
    @Test
    fun allPredefinedTargetsRegistered() {
        assertEquals(
            KonanTarget::class.nestedClasses.mapNotNull { it.objectInstance as? KonanTarget }.toSet(),
            KonanTarget.predefinedTargets.values.toSet(),
            "Some of predefined KonanTarget instances are not listed in 'KonanTarget.predefinedTargets'",
        )
    }

    @Test
    fun targetOutsideOfThePredefinedList() {
        val riscv = KonanTarget("my_device", Family("MY_OS", BinaryFormat.ELF), Architecture("RISCV64", 64))
        assertEquals(BinaryFormat.ELF, riscv.binaryFormat())
        assertEquals(64, riscv.pointerBits())
        assertEquals("libexample.so", CompilerOutputKind.DYNAMIC.let { it.prefix(riscv) + "example" + it.suffix(riscv) })
        assertTrue(riscv.supports64BitAtomics())
        assertFalse(riscv.supportsUnalignedAccess())
        assertNotEquals(KonanTarget.LINUX_ARM64.family, riscv.family)

        val windows = KonanTarget("my_windows", Family("WINDOWS", BinaryFormat.PE_COFF), Architecture.X64)
        assertEquals("example.exe", "example" + CompilerOutputKind.PROGRAM.suffix(windows))
        assertFalse(windows.supportsMmap())
        assertTrue(windows.supportsUnalignedAccess())
    }

    @Test
    fun targetsAreEqualByValue() {
        fun target(family: String) = KonanTarget("my_device", Family(family, BinaryFormat.ELF), Architecture("RISCV64", 64))
        assertEquals(target("MY_OS"), target("MY_OS"))
        assertNotEquals(target("MY_OS"), target("OTHER_OS"))
        assertEquals(listOf(Family.LINUX, Architecture.X64), listOf(Family.valueOf("LINUX"), Architecture.valueOf("X64")))
    }

    /** For example, x32 is a 32-bit ABI of x86-64. */
    @Test
    fun knownNameWithOtherProperties() {
        val family = Family("LINUX", BinaryFormat.PE_COFF)
        val architecture = Architecture("X64", 32)
        assertNotEquals(Family.LINUX, family)
        assertNotEquals(Architecture.X64, architecture)
        assertEquals(listOf(Family.entries.size, Architecture.entries.size), listOf(family.ordinal, architecture.ordinal))

        val target = KonanTarget("my_device", family, architecture)
        val serialized = ByteArrayOutputStream().also { bytes -> ObjectOutputStream(bytes).use { it.writeObject(target) } }
        val deserialized = ObjectInputStream(serialized.toByteArray().inputStream()).use { it.readObject() } as KonanTarget
        assertEquals(target, deserialized)
        assertEquals(listOf(BinaryFormat.PE_COFF, 32), listOf(deserialized.binaryFormat(), deserialized.pointerBits()))
    }

    @Test
    @Suppress("DEPRECATION")
    fun formerEnumMembers() {
        // The imports of the constants are a part of this test.
        assertEquals(listOf(LINUX, X64), listOf(Family.LINUX, Architecture.X64))
        assertEquals(listOf(OSX, IOS, LINUX), listOf(LINUX, IOS, OSX).sorted())
        assertEquals(Family.entries, Family.getEntries())
        assertEquals(Architecture.entries, Architecture.getEntries())
    }

    /** Compiled `when (family)` indexes an array of the size of `values()` with `ordinal`, as if [Family] were an enum. */
    @Test
    @Suppress("DEPRECATION")
    fun oldBinariesCanSwitchOverNewFamilies() {
        fun check(size: Int, ordinals: List<Int>) {
            assertEquals(ordinals.distinct(), ordinals)
            assertTrue(ordinals.all { it in 0 until size })
        }
        check(Family.values().size, (Family.entries + Family("MY_OS", BinaryFormat.ELF)).map { it.ordinal })
        check(Architecture.values().size, (Architecture.entries + Architecture("RISCV64", 64)).map { it.ordinal })
    }

    @Test
    fun checkKonanTargetsSerializationAndDeserialization(@TempDir serializedTargetsDir: Path) {
        val konanTargetsBeforeSerialization = KonanTarget::class.nestedClasses.mapNotNull { it.objectInstance as? KonanTarget }.toSet()

        val serializedTargetsFile = serializedTargetsDir.resolve("serializedTargets.txt")

        ObjectOutputStream(FileOutputStream(serializedTargetsFile.toFile())).use {
            it.writeObject(konanTargetsBeforeSerialization)
        }
        val konanTargetsAfterDeserialization = ObjectInputStream(FileInputStream(serializedTargetsFile.toFile())).use {
            it.readObject()
        }

        assertEquals(konanTargetsBeforeSerialization, konanTargetsAfterDeserialization)
        // Java code can compare the constants with `==`, as if they were still entries of an enum.
        for (target in konanTargetsAfterDeserialization as Set<*>) {
            target as KonanTarget
            assertSame(Family.valueOf(target.family.name), target.family)
            assertSame(Architecture.valueOf(target.architecture.name), target.architecture)
        }
    }
}
