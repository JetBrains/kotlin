/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.target

import org.jetbrains.kotlin.io.writeProperties
import org.jetbrains.kotlin.konan.library.KLIB_PROPERTY_SDK_PROVIDERS
import org.jetbrains.kotlin.konan.library.KLIB_PROPERTY_SDK_REQUIREMENTS
import org.jetbrains.kotlin.konan.library.KlibNativeDistributionLibraryProvider
import org.jetbrains.kotlin.konan.library.SdkFunctionSignature
import org.jetbrains.kotlin.konan.library.SdkKlibPlatformChecker
import org.jetbrains.kotlin.konan.library.generateSdkBindingsTemplate
import org.jetbrains.kotlin.konan.properties.targetString
import org.jetbrains.kotlin.library.KLIB_PROPERTY_NATIVE_TARGETS
import org.jetbrains.kotlin.library.KlibMockDSL.Companion.mockKlib
import org.jetbrains.kotlin.library.KotlinAbiVersion
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.KotlinLibraryVersioning
import org.jetbrains.kotlin.library.impl.BuiltInsPlatform
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.library.manifest
import org.jetbrains.kotlin.library.uniqueName
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.Properties
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.moveTo
import kotlin.io.path.pathString
import kotlin.io.path.writeText

class NativeCustomSdkTest {
    @TempDir
    lateinit var root: Path

    private val dist get() = root.resolve("dist")
    private val sdk get() = root.resolve("test.knsdk")

    @BeforeEach
    fun setup() {
        dist.resolve("konan").createDirectories()
        dist.resolve("konan/compiler.fingerprint").writeText("compiler-1")
        dist.resolve("konan/compiler.revision").writeText("revision=revision-1\nclean=true")
        sdk.createDirectories()
        writeManifest()
    }

    private fun writeManifest(vararg changes: Pair<String, String>) {
        val properties = Properties().apply {
            setProperty("formatVersion", NativeCustomSdk.FORMAT_VERSION)
            setProperty("id", "example")
            setProperty("abiVersion", "1")
            setProperty("mode", "release")
            setProperty("revision", "revision-1")
            setProperty("family", "my-os.v2")
            setProperty("konan.targetTriple", "x86_64-example-linux-gnu")
            setProperty("konan.targetSysRoot", "@SDK@/files/sysroot")
            putAll(changes.toMap())
        }
        sdk.resolve("manifest.properties").writeProperties(properties)
    }

    private fun load(path: Path = sdk) = NativeCustomSdk.load(path.pathString, dist.toFile())

    private fun assertRejected(message: String) {
        val failure = assertThrows(IllegalArgumentException::class.java) { load() }
        assertTrue(message in failure.message.orEmpty(), failure.message)
        // Gradle can still select the variant.
        NativeCustomSdk.read(sdk.pathString)
    }

    @Test
    fun relocation() {
        val first = load()
        assertEquals("example", first.target.name)
        assertEquals("custom_sdk.example.1", first.target.klibTarget)
        assertEquals("my-os.v2", first.target.family.id)
        assertEquals(Architecture.X64, first.target.architecture)

        val second = load(sdk.moveTo(root.resolve("new SDK location")))
        assertEquals(first.target, second.target)
        val properties = Properties().apply { putAll(second.description.konanProperties()) }
        assertEquals("${second.root.path}/files/sysroot", properties.targetString("targetSysRoot", second.target))
    }

    @Test
    fun cacheFingerprint() {
        val runtime = sdk.resolve("runtime").createDirectories().resolve("runtime.bc")
        runtime.writeText("first")
        val original = load().cacheFingerprint
        runtime.writeText("other")
        val rebuilt = load().cacheFingerprint
        assertNotEquals(original, rebuilt)

        writeManifest("abiVersion" to "2")
        val upgraded = load().cacheFingerprint
        assertNotEquals(rebuilt, upgraded)
        assertEquals(upgraded, load(sdk.moveTo(root.resolve("moved.knsdk"))).cacheFingerprint)
    }

    @Test
    fun otherFormatsAreRejected() {
        writeManifest("formatVersion" to "2")
        val failure = assertThrows(IllegalArgumentException::class.java) { NativeCustomSdk.read(sdk.pathString) }
        assertTrue("has the format version '2'" in failure.message.orEmpty(), failure.message)
    }

    @Test
    fun releaseSdkRequiresTheSameRevisionWithoutModifications() {
        load()
        // Two builds of one revision are interchangeable.
        dist.resolve("konan/compiler.fingerprint").writeText("compiler-2")
        load()
        val marker = dist.resolve("konan/compiler.revision")
        for (other in listOf("revision=revision-1\nclean=false", "revision=revision-2\nclean=true")) {
            marker.writeText(other)
            assertRejected("revision 'revision-1'")
        }
        marker.deleteExisting()
        assertRejected("revision 'revision-1'")
    }

    @Test
    fun localSdkRequiresTheSameCompiler() {
        writeManifest("mode" to "local", "compilerFingerprint" to "compiler-1")
        assertEquals("custom_sdk.example.1.local.compiler-1", load().target.klibTarget)
        dist.resolve("konan/compiler.fingerprint").writeText("compiler-2")
        assertRejected("Rebuild the SDK")
    }

    @Test
    fun hostToolsRequireTheSameHost() {
        writeManifest("host" to "other")
        assertRejected("requires host 'other'")
        writeManifest("host" to HostManager.hostName)
        load()
    }

    class Extension : NativeSdkExtension() {
        override fun createTargetAbi(sdk: NativeCustomSdk) = object : TargetAbi() {
            override val exceptionModel = ExceptionModel.MICROSOFT
        }
    }

    @Test
    fun compilerExtension() {
        assertNull(load().createExtension())
        writeManifest("compilerExtension" to Extension::class.java.name)
        val sdk = load()
        val extension = checkNotNull(sdk.createExtension())
        assertEquals(TargetAbi.ExceptionModel.MICROSOFT, extension.createTargetAbi(sdk).exceptionModel)
        assertNotSame(extension, sdk.createExtension())
    }

    @Test
    fun libraryCompatibility() {
        val selected = load()
        val portable = SdkKlibPlatformChecker(NativeCustomSdk.portableTarget)
        val concrete = SdkKlibPlatformChecker(selected.target)
        val stdlib = library("stdlib", KonanTarget.LINUX_ARM64.name)
        val generic = library("generic", NativeCustomSdk.PORTABLE_TARGET)
        val specific = library("specific", selected.target.klibTarget)
        val other = library("other", "custom_sdk.example.2")
        val local = library("local", selected.target.klibTarget + ".local.compiler-1")
        val stock = library("stock", KonanTarget.LINUX_X64.name)
        for (checker in listOf(portable, concrete)) {
            assertNull(checker.check(stdlib))
            assertNull(checker.check(generic))
            assertNotNull(checker.check(stock))
            assertNotNull(checker.check(other))
            assertNotNull(checker.check(local))
        }
        assertNull(concrete.check(specific))
        assertNotNull(portable.check(specific))

        val metadata = SdkKlibPlatformChecker(selected.target, metadata = true)
        val shared = library("shared", "")
        assertNull(metadata.check(shared))
        assertNotNull(concrete.check(shared))
        for (usable in listOf(stdlib, generic, specific)) assertNull(metadata.check(usable))
        for (unusable in listOf(stock, other)) assertNotNull(metadata.check(unusable))
    }

    @Test
    fun sdkPlatformLibrariesReplaceDefaultPlatformLibraries() {
        val selected = load()
        val provider = KlibNativeDistributionLibraryProvider(dist) { withPlatformLibs(selected) }
        assertEquals(emptyList<String>(), provider.getLibraryPaths())
        val stock = dist.resolve("klib/platform/${selected.id}")
        stock.resolve("org.jetbrains.kotlin.native.platform.stock").createDirectories()
        val platform = selected.platformLibraries.toPath().resolve("org.jetbrains.kotlin.native.platform.example").createDirectories()
        assertEquals(listOf(platform.toRealPath().pathString), provider.getLibraryPaths())
    }

    @Test
    fun bindingTemplates() {
        val getTime = "clock.time():kotlin.Long"
        val format = "clock.format(kotlin.Long,kotlin.String?):kotlin.String"
        val read = "telemetry.in.read(telemetry.in.Packet?):RootReport"
        val first = library("first", NativeCustomSdk.PORTABLE_TARGET) { setProperty(KLIB_PROPERTY_SDK_REQUIREMENTS, "$format $getTime $read") }
        val second = library("second", NativeCustomSdk.PORTABLE_TARGET) { setProperty(KLIB_PROPERTY_SDK_REQUIREMENTS, format) }
        val provider = library("provider", load().target.klibTarget) { setProperty(KLIB_PROPERTY_SDK_PROVIDERS, getTime) }
        val actual = generateSdkBindingsTemplate(listOf(first, second, provider))
        assertEquals(
            """
                @file:OptIn(kotlin.experimental.ExperimentalNativeApi::class)

                @kotlin.native.ProvidesSdkFunction("clock.format")
                public fun provide_format(arg0: kotlin.Long, arg1: kotlin.String?): kotlin.String =
                    TODO("Implement clock.format")

                @kotlin.native.ProvidesSdkFunction("telemetry.in.read")
                public fun provide_read(arg0: telemetry.`in`.Packet?): RootReport =
                    TODO("Implement telemetry.in.read")
            """.trimIndent() + "\n",
            actual
        )
        assertEquals(actual, generateSdkBindingsTemplate(listOf(provider, second, first)))
        assertThrows(IllegalArgumentException::class.java) { SdkFunctionSignature.parse("clock.f():kotlin.Int\nfun bad()") }
    }

    private fun library(name: String, target: String, configure: Properties.() -> Unit = {}): KotlinLibrary {
        val path = mockKlib(root.resolve(name)) {
            manifest(
                uniqueName = name,
                builtInsPlatform = BuiltInsPlatform.NATIVE,
                versioning = KotlinLibraryVersioning(null, KotlinAbiVersion.CURRENT, MetadataVersion.INSTANCE),
            ) {
                setProperty(KLIB_PROPERTY_NATIVE_TARGETS, target)
                configure()
            }
        }
        return KlibLoader { libraryPaths(path) }.load().librariesStdlibFirst.single().also { assertEquals(name, it.uniqueName) }
    }
}
