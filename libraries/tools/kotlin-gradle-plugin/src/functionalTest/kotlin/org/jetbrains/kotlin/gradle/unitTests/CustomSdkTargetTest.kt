/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.abi.KlibTargetId
import org.jetbrains.kotlin.buildtools.api.abi.KlibTargetType
import org.jetbrains.kotlin.commonizer.LeafCommonizerTarget
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.NativeCacheKind
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.internal.properties.NativeProperties
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerArgumentsProducer.CreateCompilerArgumentsContext.Companion.lenient
import org.jetbrains.kotlin.gradle.plugin.abi.internal.toKlibTarget
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.KotlinTargetAlreadyDeclaredError
import org.jetbrains.kotlin.gradle.plugin.extraProperties
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinSharedNativeCompilation
import org.jetbrains.kotlin.gradle.plugin.mpp.getHostSpecificSourceSets
import org.jetbrains.kotlin.gradle.targets.metadata.findMetadataCompilation
import org.jetbrains.kotlin.gradle.targets.native.internal.commonizerTarget
import org.jetbrains.kotlin.gradle.targets.native.internal.retrievePlatformDependenciesWithNativeDistribution
import org.jetbrains.kotlin.gradle.targets.native.tasks.GenerateSdkBindings
import org.jetbrains.kotlin.gradle.targets.native.toolchain.KotlinNativeBundleBuildService
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeCompile
import org.jetbrains.kotlin.gradle.tasks.KotlinNativeLink
import org.jetbrains.kotlin.gradle.util.assertContainsDiagnostic
import org.jetbrains.kotlin.gradle.util.assertNoDiagnostics
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.main
import org.jetbrains.kotlin.gradle.util.runLifecycleAwareTest
import org.jetbrains.kotlin.konan.target.HostManager
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

@OptIn(ExperimentalKotlinGradlePluginApi::class)
class CustomSdkTargetTest {
    @OptIn(ExperimentalBuildToolsApi::class)
    @Test
    fun `ABI validation keeps configured SDK names and hides native profiles`() {
        val project = buildProjectWithMPP()
        val kotlin = project.multiplatformExtension
        val portable = kotlin.customSdk(name = "portable")
        val phone = kotlin.customSdk(project.createSdk("device"), name = "phone")
        val desktop = kotlin.linuxX64("desktop")
        project.evaluate()

        val sdk = KlibTargetType.fromCanonicalName("customSdk")
        assertEquals(KlibTargetId(sdk, "portable"), portable.toKlibTarget())
        assertEquals(KlibTargetId(sdk, "phone"), phone.toKlibTarget())
        assertEquals(KlibTargetId(KlibTargetType.LINUX_X64, "desktop"), desktop.toKlibTarget())
    }

    @Test
    fun `portable metadata uses the language settings of its own leaf`() {
        val project = buildProjectWithMPP()
        val kotlin = project.multiplatformExtension
        val portable = kotlin.customSdk()
        kotlin.compilerOptions.optIn.add("sample.Common")
        portable.compilerOptions.optIn.add("sample.Portable")
        portable.compilations.main.defaultSourceSet.languageSettings.optIn("sample.Leaf")
        project.evaluate()

        val metadata = project.tasks.named("compileCustomSdkMainKotlinMetadata", KotlinNativeCompile::class.java).get()
        val expected = setOf("sample.Common", "sample.Portable", "sample.Leaf")
        assertEquals(expected, portable.compilations.main.compileTaskProvider.get().compilerOptions.optIn.get().toSet())
        assertEquals(expected, metadata.compilerOptions.optIn.get().toSet())
    }

    @Test
    fun `a portable target publishes metadata even as the only target`() = buildProjectWithMPP().runLifecycleAwareTest {
        val kotlin = multiplatformExtension
        kotlin.customSdk()
        val sources = kotlin.awaitSourceSets()
        val hostSpecific = getHostSpecificSourceSets(this)
        for (name in listOf("commonMain", "customSdkMain")) {
            val source = sources.getByName(name)
            assertIs<KotlinSharedNativeCompilation>(findMetadataCompilation(source))
            assertFalse(source in hostSpecific)
        }
        assertNull(findMetadataCompilation(sources.getByName("customSdkTest")))
    }

    @Test
    fun `only the portable leaf needs metadata next to a stock target`() = buildProjectWithMPP().runLifecycleAwareTest {
        val kotlin = multiplatformExtension
        val portable = kotlin.customSdk()
        val linux = kotlin.linuxX64()
        assertIs<KotlinSharedNativeCompilation>(findMetadataCompilation(portable.compilations.main.defaultSourceSet))
        assertNull(findMetadataCompilation(linux.compilations.main.defaultSourceSet))
    }

    @Test
    fun `portable libraries have their own variant and no platform libraries`() {
        val project = buildProjectWithMPP()
        val kotlin = project.multiplatformExtension
        val portable = kotlin.customSdk()
        val linux = kotlin.linuxX64()
        kotlin.linuxArm64()
        assertSame(portable, kotlin.customSdk())
        project.evaluate()

        val main = portable.compilations.main
        assertEquals("customSdkMain", main.defaultSourceSet.name)
        assertEquals(setOf("nativeMain"), main.defaultSourceSet.dependsOn.map { it.name }.toSet())
        assertEquals("custom_sdk", portable.attributes.getAttribute(KotlinNativeTarget.konanTargetAttribute))
        assertEquals("linux_x64", linux.attributes.getAttribute(KotlinNativeTarget.konanTargetAttribute))
        val compile = main.compileTaskProvider.get()
        val args = compile.createCompilerArguments(lenient)
        assertEquals("custom_sdk", args.target)
        assertNull(args.customSdk)
        assertEquals(emptySet(), compile.originalPlatformLibraries()?.files)
        assertIs<GenerateSdkBindings>(project.tasks.getByName("generateCustomSdkBindings"))
    }

    @Test
    fun `concrete targets use only the selected SDK for compilation and linking`() {
        val project = buildProjectWithMPP(preApplyCode = {
            file("dist/bin").mkdirs()
            file("dist/konan").mkdirs()
            extraProperties.set(NativeProperties.NATIVE_HOME.name, file("dist").path)
        })
        val sdk = project.createSdk("example")
        val platform = sdk.resolve("platformLibs/org.jetbrains.kotlin.native.platform.example").apply { mkdirs() }
        val kotlin = project.multiplatformExtension
        val target = kotlin.customSdk(sdk, "device") { binaries.executable() }
        assertFailsWith<IllegalArgumentException> { kotlin.customSdk(name = "device") }
        project.evaluate()

        assertEquals("custom_sdk.example.1", target.attributes.getAttribute(KotlinNativeTarget.konanTargetAttribute))
        val compile = target.compilations.main.compileTaskProvider.get()
        assertEquals(sdk.path, compile.createCompilerArguments(lenient).customSdk)
        assertEquals(setOf(platform), compile.originalPlatformLibraries()?.files)
        val link = target.binaries.getExecutable("DEBUG").linkTaskProvider.get()
        assertEquals(sdk.path, link.createCompilerArguments(lenient).customSdk)
        assertEquals(setOf(platform), link.excludeDependencies.files)
        assertIs<GenerateSdkBindings>(project.tasks.getByName("generateDeviceBindings"))
    }

    @Test
    fun `only concrete SDK targets use static caches by default`() {
        val project = buildProjectWithMPP()
        val target = project.multiplatformExtension.customSdk(project.createSdk("example")) { binaries.executable() }
        project.evaluate()

        val link = target.binaries.getExecutable("DEBUG").linkTaskProvider.get()
        assertEquals(NativeCacheKind.STATIC, link.konanCacheKind.get())
        assertEquals(KotlinNativeLink.CacheSettingsInput.Configured(NativeCacheKind.STATIC), link.effectiveCacheSettings.get())
        assertFalse(link.konanPropertiesService.get().cacheWorksFor(NativeCustomSdk.portableTarget))
    }

    @Test
    fun `SDK configuration does not require the native compiler to be installed`() {
        val project = buildProjectWithMPP(preApplyCode = {
            extraProperties.set(NativeProperties.KONAN_DATA_DIR.name, file("empty").path)
        })
        val target = project.multiplatformExtension.customSdk(project.createSdk("device"))
        project.evaluate()

        assertEquals("custom_sdk.device.1", target.attributes.getAttribute(KotlinNativeTarget.konanTargetAttribute))
        assertFalse(project.file("empty").exists())
    }

    @Test
    fun `shared source sets cannot use the platform libraries of an SDK profile`() = buildProjectWithMPP().runLifecycleAwareTest {
        val kotlin = multiplatformExtension
        val stock = kotlin.linuxX64()
        val sdk = kotlin.customSdk(createSdk("device"))
        val main = kotlin.awaitSourceSets().getByName("nativeMain")
        val shared = assertIs<KotlinSharedNativeCompilation>(findMetadataCompilation(main))

        assertNull(sdk.compilations.main.commonizerTarget.await())
        assertNull(main.commonizerTarget.await())
        assertNull(shared.commonizerTarget.await())
        assertEquals(emptySet(), shared.retrievePlatformDependenciesWithNativeDistribution().files)
        assertIs<LeafCommonizerTarget>(stock.compilations.main.commonizerTarget.await())
    }

    @Test
    fun `named SDKs share customSdk source sets without commonizing platforms`() = buildProjectWithMPP().runLifecycleAwareTest {
        val kotlin = multiplatformExtension
        val first = kotlin.customSdk(createSdk("first"), "phone")
        val second = kotlin.customSdk(createSdk("second"), "tablet")
        assertFailsWith<IllegalArgumentException> { kotlin.customSdk() }
        val shared = kotlin.awaitSourceSets().getByName("customSdkMain")
        assertNull(shared.commonizerTarget.await())
        assertEquals(NativeCustomSdk.portableTarget, assertIs<KotlinSharedNativeCompilation>(findMetadataCompilation(shared)).konanTarget)
        for (target in listOf(first, second)) {
            assertNull(findMetadataCompilation(target.compilations.main.defaultSourceSet))
            assertEquals(setOf(shared), target.compilations.main.defaultSourceSet.dependsOn)
            assertEquals(setOf("customSdkTest"), kotlin.sourceSets.getByName("${target.name}Test").dependsOn.map { it.name }.toSet())
        }
        assertEquals(setOf("nativeMain"), shared.dependsOn.map { it.name }.toSet())
    }

    @Test
    fun `different SDKs sharing a native profile can be published together`() {
        val project = buildProjectWithMPP()
        val kotlin = project.multiplatformExtension
        kotlin.customSdk(project.createSdk("first"), "phone")
        kotlin.customSdk(project.createSdk("second"), "tablet")
        kotlin.customSdk(name = "portable")
        project.evaluate()

        project.assertNoDiagnostics(KotlinTargetAlreadyDeclaredError)
    }

    @Test
    fun `SDKs with the same ID need different ABI versions`() {
        fun projectWithSdks(abiVersion: Int, vararg properties: String): Project = buildProjectWithMPP().also { project ->
            val first = project.createSdk("device", "first")
            val second = project.createSdk("device", "second", abiVersion, *properties)
            project.multiplatformExtension.customSdk(first, "phone")
            project.multiplatformExtension.customSdk(second, "tablet")
            project.evaluate()
        }

        // Libraries for both SDKs would have the same variant, even if the SDKs differ.
        for (property in listOf("konan.targetCpu=other", "family=other", "konan.targetTriple=aarch64-example-linux-gnu")) {
            projectWithSdks(1, property).assertContainsDiagnostic(KotlinTargetAlreadyDeclaredError("customSdk"))
        }
        projectWithSdks(2).assertNoDiagnostics(KotlinTargetAlreadyDeclaredError)
    }

    @Test
    fun `the default SDK name cannot be reused as a group`() {
        val project = buildProjectWithMPP()
        val kotlin = project.multiplatformExtension
        kotlin.customSdk()
        assertFailsWith<IllegalArgumentException> { kotlin.customSdk(project.createSdk("other"), "device") }
        project.evaluate()
    }

    @Test
    fun `every version of an SDK gets its own dependencies`() {
        val project = buildProjectWithMPP()
        val host = HostManager.hostName
        val sdks = listOf(1, 2).map { version ->
            project.createSdk("device", "$version/device", version, "konan.dependencies=gcc-$version")
        }
        val data = project.file("data")
        // Nothing is downloaded, because all dependencies are there.
        val dependencies = listOf("llvm", "libffi", "gcc-1", "gcc-2")
        for (name in dependencies) data.resolve("dependencies/$name/file").apply { parentFile.mkdirs() }.writeText("")
        data.resolve("dependencies/.extracted").writeText(dependencies.joinToString("\n"))
        project.file("native/konan").mkdirs()
        project.file("native/konan/konan.properties").writeText(
            """
                airplaneMode=true
                dependenciesUrl=https://example.invalid
                dependencyProfiles=default
                predefinedLlvmDistributions=llvm
                llvmHome.$host=llvm
                predefinedLibffiVersions=libffi
                libffiDir.$host=libffi
            """.trimIndent() + dependencies.joinToString("") { "\n$it.default=remote:public" }
        )

        val service = KotlinNativeBundleBuildService.registerIfAbsent(project).get()
        val targets = sdks.map { NativeCustomSdk.read(it.path).target }
        assertEquals(2, targets.toSet().size)
        for (order in listOf(targets, targets.reversed())) {
            assertEquals(dependencies.toSet(), service.downloadNativeDependencies(project.file("native"), data.path, order.toSet(), sdks.toSet()))
        }
        assertEquals(
            setOf("llvm", "libffi", "gcc-2"),
            service.downloadNativeDependencies(project.file("native"), data.path, setOf(targets[1]), sdks.toSet())
        )
    }

    private fun Project.createSdk(
        id: String,
        path: String = id,
        abiVersion: Int = 1,
        vararg properties: String,
    ): File = file("$path.knsdk").apply {
        mkdirs()
        resolve("manifest.properties").writeText(
            """
                formatVersion=${NativeCustomSdk.FORMAT_VERSION}
                id=$id
                abiVersion=$abiVersion
                mode=release
                family=linux
                konan.targetTriple=x86_64-example-linux-gnu
            """.trimIndent() + properties.joinToString("") { "\n$it" }
        )
    }
}
