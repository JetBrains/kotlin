/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.nativeDistribution

import org.jetbrains.kotlin.konan.TempFiles
import org.jetbrains.kotlin.konan.properties.KonanPropertiesLoader
import org.jetbrains.kotlin.konan.target.Architecture
import org.jetbrains.kotlin.konan.target.Distribution
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.LinkerArguments
import org.jetbrains.kotlin.konan.target.LinkerOutputKind
import org.jetbrains.kotlin.konan.target.Platform
import org.jetbrains.kotlin.konan.target.PlatformManager
import org.jetbrains.kotlin.konan.target.TargetDescription
import org.jetbrains.kotlin.konan.target.id
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.Properties

class CustomSdkDescriptionTest {
    @TempDir
    lateinit var root: File

    private fun parse(json: String): CustomSdkDescription =
            parseCustomSdkDescription(root.resolve("target.json").apply { writeText(json) })

    @Test
    fun onlyIdAndTripleAreRequired() {
        val sdk = parse("""{ "id": "my-device", "targetTriple": "aarch64-unknown-linux-ohos" }""")
        assertEquals("my-device", sdk.target.target.name)
        assertEquals("linux", sdk.target.target.family.id)
        assertEquals(Architecture.ARM64, sdk.target.target.architecture)
        assertEquals(root, sdk.directory)
        assertEquals(1, sdk.abiVersion)
        assertEquals(emptyList<File>(), sdk.externalInputs)
    }

    @Test
    fun allKeys() {
        val sdk = parse("""{
            "id": "my-device", "targetTriple": "aarch64-unknown-linux-ohos", "family": "openharmony", "abiVersion": 2,
            "runtimeCompilerArgs": ["-DA", "-I@SDK@/b c"], "compilerExtension": "port.MyPort",
            "targetSysRoot": "/opt/sysroot", "gccToolchain": "${'$'}gccToolchain.linux_arm64", "linker": "@SDK@/files/ld",
            "targetToolchain": "ndk-1/bin", "dependencies": "gcc-8 ndk-1"
        }""")
        assertEquals("openharmony", sdk.target.target.family.id)
        assertEquals(2, sdk.abiVersion)
        assertEquals(listOf("-DA", "-I@SDK@/b c"), sdk.runtimeCompilerArgs)
        assertEquals("port.MyPort", sdk.compilerExtension)
        assertEquals(setOf("targetTriple", "targetSysRoot", "gccToolchain", "linker", "targetToolchain", "dependencies"), sdk.target.properties.keys)
        // The other paths belong to the distribution and to the SDK.
        assertEquals(listOf(File("/opt/sysroot")), sdk.externalInputs)
    }

    @Test
    fun mistakesAreExplained() {
        fun check(message: String, keys: String) {
            val failure = assertThrows(IllegalArgumentException::class.java) {
                parse("""{ "id": "my-device", "targetTriple": "aarch64-unknown-linux-ohos", $keys }""").externalInputs
            }
            assertTrue(message in failure.message.orEmpty(), failure.message)
        }
        check("Expected a string for 'targetCpu'", """ "targetCpu": ["generic"] """)
        check("Expected an array of strings for 'runtimeCompilerArgs'", """ "runtimeCompilerArgs": "-DA" """)
        for (version in listOf("0", "1.5", "\"2\"")) check("Expected a positive integer for 'abiVersion'", """ "abiVersion": $version """)
        check("Unknown property 'targetCPU'", """ "targetCPU": "generic" """)
        check("an absolute path for the SDK property 'targetSysRoot'", """ "targetSysRoot": "sysroot" """)
    }

    @Test
    fun missingFilesAndPropertiesAreReported() {
        val konanProperties = Properties().apply { setProperty("libGcc.linux_arm64", "lib") }
        fun validate(vararg keys: String) =
                parse((listOf(""" "id": "my-device", "targetTriple": "aarch64-unknown-linux-ohos" """) + keys).joinToString(",", "{", "}"))
                        .validate(konanProperties)

        fun check(message: String, vararg keys: String) {
            val failure = assertThrows(IllegalArgumentException::class.java) { validate(*keys) }
            assertTrue(message in failure.message.orEmpty(), failure.message)
        }

        val sysroot = root.resolve("files/sysroot")
        check("Missing '$sysroot'. It is the value of 'targetSysRoot'")
        check("Missing '$root/files/sysrot'", """ "targetSysRoot": "@SDK@/files/sysrot" """)
        check("Missing '$root/other'", """ "targetSysRoot": "$root/other" """)

        sysroot.mkdirs()
        validate(""" "libGcc": "${'$'}libGcc.linux_arm64/8.3.0", "dynamicLinker": "${'$'}{libGcc.linux_arm64}.so" """)
        check("Unknown property 'libGcc.linux_arm65' in 'libGcc' of the target 'my-device'", """ "libGcc": "${'$'}libGcc.linux_arm65/8.3.0" """)
        check("Unknown property 'flags' in 'linkerKonanFlags'", """ "linkerKonanFlags": "-lc ${'$'}flags" """)
    }

    @Test
    fun clangHasToUseTheSamePlatform() {
        fun macros(pointerSize: Int = 8, byteOrder: String = "__ORDER_LITTLE_ENDIAN__", elf: Boolean = true) =
                mapOf("__SIZEOF_POINTER__" to "$pointerSize", "__BYTE_ORDER__" to byteOrder) + if (elf) mapOf("__ELF__" to "1") else emptyMap()

        fun check(triple: String, macros: Map<String, String>, defaults: Map<String, String> = macros) =
                checkClangMacros(parse("""{ "id": "my-device", "targetTriple": "$triple" }""").target, macros, defaults)

        fun checkFails(message: String, triple: String, macros: Map<String, String>, defaults: Map<String, String> = macros) {
            val failure = assertThrows(IllegalArgumentException::class.java) { check(triple, macros, defaults) }
            assertTrue(message in failure.message.orEmpty(), failure.message)
        }

        val bigEndian = macros(byteOrder = "__ORDER_BIG_ENDIAN__")
        check("x86_64-unknown-linux-gnu", macros())
        check("x86_64-pc-windows-msvc", macros(elf = false))
        check("s390x-unknown-linux-gnu", bigEndian)
        checkFails("pointer size for the target 'my-device': 32 and 64", "x86_64-unknown-linux-gnu", macros(pointerSize = 4))
        checkFails("byte order", "aarch64-unknown-linux-gnu", bigEndian, defaults = macros())
        checkFails("object file format", "powerpc64-ibm-aix", macros(elf = false))
        checkFails("object file format", "x86_64-pc-windows-msvc", macros())
    }

    @Test
    fun printedDescriptionCreatesTheSameTarget() {
        fun manager(vararg externalTargets: TargetDescription) = PlatformManager(Distribution(
                konanHome = File("..").canonicalPath,
                // The build chooses the version of LLVM.
                propertyOverrides = mapOf("llvmHome.${HostManager.hostName}" to root.resolve("llvm").path),
                konanDataDir = root.path,
                externalTargets = externalTargets.toList(),
        ))

        fun linkCommands(platform: Platform, kind: LinkerOutputKind): List<String> = with(platform.linker) {
            LinkerArguments(
                    tempFiles = TempFiles(root.path),
                    objectFiles = listOf("main.o"),
                    executable = root.resolve("main").path,
                    staticLibraries = listOf("library.a"),
                    dynamicLibraries = emptyList(),
                    linkerArgs = listOf("-lsample"),
                    optimize = true,
                    debug = false,
                    kind = kind,
                    outputDsymBundle = "",
            ).finalLinkCommands().flatMap { it.argsWithExecutable }
        }

        val manager = manager()
        for (target in manager.enabled.filter { !it.family.isAppleFamily }) {
            val sdk = parse(manager.describeTarget(target))
            sdk.validate((manager.loader(target) as KonanPropertiesLoader).properties)
            val description = sdk.target
            assertEquals(target.family, description.target.family)
            assertEquals(target.architecture, description.target.architecture)

            val platform = manager.platform(target)
            val external = manager(description).platform(description.target)
            // An SDK chooses the GCC installation explicitly and uses the tools from LLVM. The flags of ARM32 are the defaults of its triple.
            fun compilerArgs(platform: Platform) = platform.clang.clangXXArgs.filter {
                it !in setOf("-mfpu=vfp", "-mfloat-abi=hard", "-Wno-unused-command-line-argument") &&
                        !it.startsWith("--gcc-triple=") && !it.startsWith("-B")
            }
            assertEquals(compilerArgs(platform), compilerArgs(external), target.name)
            assertFalse(target.family != Family.ANDROID && "targetToolchain" in description.properties)
            fun relocationModes(platform: Platform) = with(platform.configurables) {
                listOf(executableRelocationMode, dynamicLibraryRelocationMode, staticLibraryRelocationMode)
            }
            assertEquals(relocationModes(platform), relocationModes(external), target.name)
            for (kind in listOf(LinkerOutputKind.EXECUTABLE, LinkerOutputKind.DYNAMIC_LIBRARY)) {
                assertEquals(linkCommands(platform, kind), linkCommands(external, kind), target.name)
            }
        }
    }
}
