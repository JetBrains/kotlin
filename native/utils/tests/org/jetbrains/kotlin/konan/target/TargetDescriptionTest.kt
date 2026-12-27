/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import org.jetbrains.kotlin.io.writeProperties
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.util.Properties

class TargetDescriptionTest {
    @TempDir
    lateinit var root: File

    private val sdk get() = root.resolve("my sdk")
    private val llvm get() = root.resolve("llvm")

    private fun describe(triple: String, vararg properties: Pair<String, String>, name: String = "my_target", family: String? = null) =
        TargetDescription(name, family, mapOf("targetTriple" to triple) + properties, sdk)

    private fun distribution(vararg targets: TargetDescription): Distribution {
        val host = HostManager.hostName
        root.resolve("dist/konan").mkdirs()
        Properties().apply {
            setProperty("dependenciesUrl", root.toURI().toString())
            setProperty("llvmHome.$host", llvm.path)
            setProperty("llvmVersion.$host", "21")
            setProperty("libffiDir.$host", "libffi")
            setProperty("gccToolchain.linux_x64", root.resolve("gcc").path)
            root.resolve("dist/konan/konan.properties").toPath().writeProperties(this)
        }
        return Distribution(root.resolve("dist").path, konanDataDir = root.resolve("data").path, externalTargets = targets.toList())
    }

    private fun configurables(description: TargetDescription) =
        PlatformManager(distribution(description)).platform(description.target).configurables

    @Test
    fun propertiesOfTheTargetFollowFromItsTriple() {
        fun check(triple: String, family: String, architecture: String, format: BinaryFormat, bits: Int, familyId: String? = null) {
            val target = describe(triple, family = familyId).target
            assertEquals(
                listOf(family, architecture, format, bits),
                listOf(target.family.name, target.architecture.name, target.binaryFormat(), target.pointerBits()),
                triple
            )
            assertFalse(target.isPredefined)
        }
        check("x86_64-unknown-linux-gnu", "LINUX", "X64", BinaryFormat.ELF, 64)
        check("aarch64-unknown-linux-ohos", "OPENHARMONY", "ARM64", BinaryFormat.ELF, 64, familyId = "openharmony")
        check("aarch64-unknown-linux-android", "ANDROID", "ARM64", BinaryFormat.ELF, 64)
        check("riscv64-unknown-linux-gnu", "LINUX", "RISCV64", BinaryFormat.ELF, 64)
        check("riscv32-unknown-none-elf", "NONE", "RISCV32", BinaryFormat.ELF, 32)
        check("thumbv7em-none-eabihf", "NONE", "ARM32", BinaryFormat.ELF, 32)
        check("i686-pc-windows-gnu", "MINGW", "X86", BinaryFormat.PE_COFF, 32)
        check("x86_64-pc-windows-msvc", "WINDOWS", "X64", BinaryFormat.PE_COFF, 64)
        check("x86_64-unknown-freebsd14.0", "FREEBSD", "X64", BinaryFormat.ELF, 64)
        // LLVM accepts these spellings as well.
        check("aarch64-linux-ohos", "LINUX", "ARM64", BinaryFormat.ELF, 64)
        check("riscv64-linux-gnu", "LINUX", "RISCV64", BinaryFormat.ELF, 64)
        check("aarch64-none-linux-gnu", "LINUX", "ARM64", BinaryFormat.ELF, 64)
        check("riscv32-unknown-elf", "NONE", "RISCV32", BinaryFormat.ELF, 32)
        check("riscv32-esp-elf", "NONE", "RISCV32", BinaryFormat.ELF, 32)
        check("x86_64-w64-mingw32", "MINGW", "X64", BinaryFormat.PE_COFF, 64)
        check("x86_64-w64-mingw32ucrt", "MINGW", "X64", BinaryFormat.PE_COFF, 64)
        check("x86_64-pc-cygwin", "CYGWIN", "X64", BinaryFormat.PE_COFF, 64)
        check("x86_64-pc-win32", "WINDOWS", "X64", BinaryFormat.PE_COFF, 64)

        assertSame(Family.LINUX, describe("x86_64-unknown-linux-gnu").target.family)
        assertEquals("aarch64-unknown-linux-ohos", describe("aarch64-linux-ohos").targetTriple.toString())
        assertEquals("x86_64-w64-windows-gnu", describe("x86_64-w64-mingw32").targetTriple.toString())
        assertEquals("windows", describe("x86_64-pc-windows-msvc").target.family.id)
    }

    @Test
    fun invalidDescriptions() {
        fun check(message: String, create: () -> TargetDescription) {
            val failure = assertThrows(IllegalArgumentException::class.java) { create() }
            assertTrue(message in failure.message.orEmpty(), failure.message)
        }
        for (name in listOf("linux_x64", "linux", "host", "custom_sdk")) {
            check("'$name' is a name of Kotlin/Native") { describe("x86_64-unknown-linux-gnu", name = name) }
        }
        check("Invalid target name") { describe("x86_64-unknown-linux-gnu", name = "a/b") }
        check("Invalid OS family") { describe("x86_64-unknown-linux-gnu", family = "My OS") }
        check("Unknown property 'targetCPU'") { describe("x86_64-unknown-linux-gnu", "targetCPU" to "generic") }
        check("targetCpu, targetCpuFeatures") { describe("x86_64-unknown-linux-gnu", "targetCPU" to "generic") }
        check("Invalid 'targetTriple' of the target") { describe("linux") }
        check("Missing 'targetTriple'") { TargetDescription("my_target", null, emptyMap(), sdk) }
        for (triple in listOf("arm64-apple-xros", "x86_64-unknown-darwin", "arm64-unknown-ios")) {
            check("Apple platforms") { describe(triple) }
        }
        for (triple in listOf("x86_64-unknown-linux-gnux32", "mips64el-unknown-linux-gnuabin32", "aarch64-unknown-linux-gnu_ilp32")) {
            check("32-bit pointers") { describe(triple) }
        }
        check("doesn't match 'aarch64-unknown-linux-android'") { describe("aarch64-unknown-linux-android", family = "device") }
        check("doesn't match 'aarch64-unknown-linux-gnu'") { describe("aarch64-unknown-linux-gnu", family = "android") }
        check("Use Kotlin/Wasm") { describe("wasm32-unknown-unknown") }
        check("Remove the version from 'aarch64-unknown-linux-android30'") { describe("aarch64-unknown-linux-android30") }
    }

    @Test
    fun defaultsUseTheBundledLlvm() {
        val description = describe("riscv64-unknown-linux-gnu", "targetCpu" to "generic-rv64")
        val configurables = configurables(description) as GccConfigurables
        assertEquals("generic-rv64", configurables.targetCpu)
        assertEquals("-O3", configurables.clangOptFlags.single())
        assertEquals(sdk.resolve("files/sysroot").path, configurables.absoluteTargetSysRoot)
        assertEquals("${llvm.path}/bin/ld.lld", configurables.absoluteLinker)
        val args = ClangArgs.Native(configurables).clangCXX()
        assertTrue("riscv64-unknown-linux-gnu" in args)
        assertFalse(args.any { it.startsWith("--gcc-triple=") })

        assertTrue(configurables(describe("x86_64-pc-windows-msvc")) is MingwConfigurables)
    }

    @Test
    fun androidUsesTheNamesFromTheNdk() {
        val description = describe("armv7a-linux-androideabi", "targetToolchain" to "/ndk", "targetSysRoot" to "/ndk-sysroot")
        val args = ClangArgs.Native(configurables(description)).clangCXX()
        assertTrue("armv7a-unknown-linux-androideabi" in args)
        assertTrue("--sysroot=/ndk-sysroot/android-21/arch-arm" in args)
        assertTrue("-I/ndk/sysroot/usr/include/arm-linux-androideabi" in args)
    }

    @Test
    fun valuesReferToOptionsOfTheDistribution() {
        val description = describe(
            "x86_64-sample-linux-gnu",
            "gccToolchain" to "\$gccToolchain.linux_x64",
            "targetSysRoot" to "\$gccToolchain.linux_x64/sysroot",
            "libGcc" to "../lib/gcc/x86_64-unknown-linux-gnu/8.3.0",
        )
        val configurables = configurables(description)
        assertEquals(root.resolve("gcc/sysroot").path, configurables.absoluteTargetSysRoot)
        // Clang would look for a toolchain of 'x86_64-sample-linux-gnu'.
        assertTrue("--gcc-triple=x86_64-unknown-linux-gnu" in ClangArgs.Native(configurables).clangCXX())
    }

    @Test
    fun optionsSupportSpacesInThePath() {
        val configurables = configurables(describe(
            "x86_64-unknown-linux-gnu", "clangDriverFlags" to "-D_MT -idirafter @SDK@/headers", "targetSysRoot" to "@SDK@",
            "linkerKonanFlags" to "-L@SDK@/lib -lc", "linkerHostSpecificFlags" to "-T @SDK@/script", "linker" to "@SDK@/ld",
        )) as GccConfigurables
        assertEquals(listOf("-L${sdk.path}/lib", "-lc"), configurables.linkerKonanFlags)
        assertEquals(listOf("-T", "${sdk.path}/script"), configurables.linkerHostSpecificFlags)
        assertEquals("${sdk.path}/ld", configurables.absoluteLinker)
        val expected = listOf("-D_MT", "-idirafter", "${sdk.path}/headers")
        val clang = ClangArgs.Native(configurables)
        for (args in listOf(clang.clangC(), clang.clangCXX(), clang.libclangArgs, clang.libclangXXArgs)) {
            assertTrue(expected in args.windowed(expected.size))
        }
        // Neither JNI libraries of the host nor C stubs without headers depend on the target.
        for (args in listOf(ClangArgs.Jni(configurables).clangCXX(), ClangArgs.CStubs(configurables).clangC())) {
            assertFalse("-D_MT" in args)
        }
    }

    @Test
    fun managersKnowExternalTargets() {
        val description = describe("riscv64-unknown-linux-gnu")
        val target = description.target
        val distribution = distribution(description)

        fun check(manager: PlatformManager) {
            assertEquals(target, manager.targetByName("my_target"))
            assertEquals(target, manager.targetManager("my_target").target)
            assertTrue(target in manager.enabled)
            assertEquals(target, manager.platform(target).target)
        }
        val manager = PlatformManager(distribution)
        check(manager)
        val bytes = ByteArrayOutputStream().also { ObjectOutputStream(it).writeObject(manager) }.toByteArray()
        check(ObjectInputStream(ByteArrayInputStream(bytes)).readObject() as PlatformManager)

        assertThrows(IllegalArgumentException::class.java) { distribution(description, describe("aarch64-unknown-linux-ohos")) }

        assertEquals(KonanTarget.predefinedTargets.values.toList(), HostManager().targetValues)
        assertTrue(HostManager().isEnabled(target))

        assertEquals(sdk.resolve("runtime").path, distribution.defaultNatives(target))
        assertEquals(sdk.resolve("platformLibs").path, distribution.platformLibs(target))
        assertTrue("dist/konan/targets/linux_x64/native" in distribution.defaultNatives(KonanTarget.LINUX_X64))
    }
}
