/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration.Companion.FORCE_RECOMPILATION
import org.jetbrains.kotlin.buildtools.api.CompilerMessageRenderer
import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.JvmCompilerArguments
import org.jetbrains.kotlin.buildtools.api.arguments.MetadataArguments
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JsModuleKind
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JvmTarget
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.api.js.operations.JsDtsGenerationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain.Companion.jvm
import org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.operations.DiscoverScriptExtensionsOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmClasspathSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.metadata.KotlinMetadataPlatformToolchain.Companion.metadata
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain.Companion.wasm
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaVersionsOnlyCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.DefaultStrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeJsDtsGenerationIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeJsIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeKlibSnapshottingIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.assumeWasmIsSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.model.supportsMetadata
import org.jetbrains.kotlin.buildtools.tests.compilation.util.unwrap
import org.jetbrains.kotlin.testFederation.MustRunAlways
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DisplayName
import java.nio.file.Paths
import kotlin.io.path.toPath
import kotlin.io.path.writeText

@MustRunAlways
class BuildersCompatibilitySmokeTest : BaseCompilationTest() {

    @DisplayName("Test builders produce independent operations")
    @DefaultStrategyAgnosticCompilationTest
    @OptIn(RemovedCompilerArgument::class)
    fun buildersProduceIndependentInstances(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = strategyConfig.first
        val sources = listOf("a.kt", "b.kt", "c.kt").map { Paths.get(it) }
        val destination = Paths.get("classes")
        val operationBuilder = toolchain.jvm.jvmCompilationOperationBuilder(sources, destination).apply {
            compilerArguments[JvmCompilerArguments.JVM_TARGET] = JvmTarget.JVM1_6
            compilerArguments[JvmCompilerArguments.MODULE_NAME] = "abc"
        }

        val operation1 = operationBuilder.build()
        val operation2 = operationBuilder.build()
        assertNotEquals(operation1, operation2)

        operationBuilder.compilerArguments[JvmCompilerArguments.JVM_TARGET] = JvmTarget.JVM_17
        val operation3 = operationBuilder.build()
        assertEquals(JvmTarget.JVM1_6, operation1.compilerArguments[JvmCompilerArguments.JVM_TARGET])
        assertEquals(JvmTarget.JVM_17, operation3.compilerArguments[JvmCompilerArguments.JVM_TARGET])
    }

    @DisplayName("Modifying WithDaemon builder after build does not affect the built policy")
    @BtaVersionsOnlyCompilationTest
    fun testWithDaemonBuilderImmutability(toolchain: KotlinToolchains) {
        val builder = toolchain.daemonExecutionPolicyBuilder().apply {
            this[ExecutionPolicy.WithDaemon.SHUTDOWN_DELAY_MILLIS] = 5000L
        }
        val policy1 = builder.build()

        builder[ExecutionPolicy.WithDaemon.SHUTDOWN_DELAY_MILLIS] = 10000L
        val policy2 = builder.build()

        assertEquals(5000L, policy1[ExecutionPolicy.WithDaemon.SHUTDOWN_DELAY_MILLIS])
        assertEquals(10000L, policy2[ExecutionPolicy.WithDaemon.SHUTDOWN_DELAY_MILLIS])
    }

    @Suppress("DEPRECATION")
    @DisplayName("Modifying IC configuration builder after build does not affect the built configuration")
    @DefaultStrategyAgnosticCompilationTest
    fun testICConfigBuilderImmutability(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = strategyConfig.first
        val sources = listOf(workingDirectory.resolve("a.kt").also { it.writeText("class A") })
        val destination = workingDirectory.resolve("classes")
        val operationBuilder = toolchain.jvm.jvmCompilationOperationBuilder(sources, destination)
        val icBuilder = operationBuilder.snapshotBasedIcConfigurationBuilder(
            workingDirectory = workingDirectory.resolve("ic-work"),
            sourcesChanges = SourcesChanges.Unknown,
            dependenciesSnapshotFiles = emptyList(),
        ).apply {
            this[FORCE_RECOMPILATION] = false
            this[JvmSnapshotBasedIncrementalCompilationConfiguration.BACKUP_CLASSES] = true
        }
        val icConfig1 = icBuilder.build()

        icBuilder[FORCE_RECOMPILATION] = true
        icBuilder[JvmSnapshotBasedIncrementalCompilationConfiguration.BACKUP_CLASSES] = false
        val icConfig2 = icBuilder.build()

        assertEquals(false, icConfig1[FORCE_RECOMPILATION])
        assertEquals(true, icConfig1[JvmSnapshotBasedIncrementalCompilationConfiguration.BACKUP_CLASSES])
        assertEquals(true, icConfig2[FORCE_RECOMPILATION])
        assertEquals(false, icConfig2[JvmSnapshotBasedIncrementalCompilationConfiguration.BACKUP_CLASSES])
    }

    @DisplayName("Modifying JS snapshot-based IC configuration builder after build does not affect the built configuration")
    @BtaVersionsOnlyCompilationTest
    fun testJsSnapshotBasedIcConfigBuilderImmutability(kotlinToolchain: KotlinToolchains) {
        kotlinToolchain.assumeJsIsSupported()
        kotlinToolchain.assumeKlibSnapshottingIsSupported()

        val dependenciesSnapshotFiles = listOf(Paths.get("lib.snapshot"))
        val icBuilder = kotlinToolchain.js.jsKlibCompilationOperationBuilder(emptyList(), Paths.get("main.klib"))
            .snapshotBasedIcConfigurationBuilder(Paths.get("ic-work"), SourcesChanges.Unknown, dependenciesSnapshotFiles).apply {
                this[FORCE_RECOMPILATION] = false
                this[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = true
            }
        val icConfig1 = icBuilder.build()

        icBuilder[FORCE_RECOMPILATION] = true
        icBuilder[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = false
        val icConfig2 = icBuilder.build()

        val icBuilderFromConfig1 = icConfig1.toBuilder()
        icBuilderFromConfig1[FORCE_RECOMPILATION] = true

        assertEquals(false, icConfig1[FORCE_RECOMPILATION])
        assertEquals(true, icConfig1[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES])
        assertEquals(true, icConfig2[FORCE_RECOMPILATION])
        assertEquals(false, icConfig2[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES])
        assertEquals(true, icBuilderFromConfig1.build()[FORCE_RECOMPILATION])
        assertEquals(Paths.get("ic-work"), icConfig1.workingDirectory)
        assertEquals(SourcesChanges.Unknown, icConfig1.sourcesChanges)
        assertEquals(dependenciesSnapshotFiles, icConfig1.dependenciesSnapshotFiles)
    }

    @DisplayName("Modifying Wasm snapshot-based IC configuration builder after build does not affect the built configuration")
    @BtaVersionsOnlyCompilationTest
    fun testWasmSnapshotBasedIcConfigBuilderImmutability(kotlinToolchain: KotlinToolchains) {
        kotlinToolchain.assumeWasmIsSupported()
        kotlinToolchain.assumeKlibSnapshottingIsSupported()

        val dependenciesSnapshotFiles = listOf(Paths.get("lib.snapshot"))
        val icBuilder = kotlinToolchain.wasm.wasmKlibCompilationOperationBuilder(emptyList(), Paths.get("main.klib"))
            .snapshotBasedIcConfigurationBuilder(Paths.get("ic-work"), SourcesChanges.Unknown, dependenciesSnapshotFiles).apply {
                this[FORCE_RECOMPILATION] = false
                this[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = true
            }
        val icConfig1 = icBuilder.build()

        icBuilder[FORCE_RECOMPILATION] = true
        icBuilder[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = false
        val icConfig2 = icBuilder.build()

        val icBuilderFromConfig1 = icConfig1.toBuilder()
        icBuilderFromConfig1[FORCE_RECOMPILATION] = true

        assertEquals(false, icConfig1[FORCE_RECOMPILATION])
        assertEquals(true, icConfig1[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES])
        assertEquals(true, icConfig2[FORCE_RECOMPILATION])
        assertEquals(false, icConfig2[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES])
        assertEquals(true, icBuilderFromConfig1.build()[FORCE_RECOMPILATION])
        assertEquals(Paths.get("ic-work"), icConfig1.workingDirectory)
        assertEquals(SourcesChanges.Unknown, icConfig1.sourcesChanges)
        assertEquals(dependenciesSnapshotFiles, icConfig1.dependenciesSnapshotFiles)
    }

    @DisplayName("toBuilder round-trip: modifying builder from toBuilder does not affect the original operation")
    @DefaultStrategyAgnosticCompilationTest
    fun testToBuilderOperationImmutability(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = strategyConfig.first
        val sources = listOf(workingDirectory.resolve("a.kt").also { it.writeText("class A") })
        val destination = workingDirectory.resolve("classes")
        val original = toolchain.jvm.jvmCompilationOperationBuilder(sources, destination).apply {
            compilerArguments[JvmCompilerArguments.MODULE_NAME] = "original"
            compilerArguments[JvmCompilerArguments.JVM_TARGET] = JvmTarget.JVM_17
        }.build()

        val newBuilder = original.toBuilder()
        newBuilder.compilerArguments[JvmCompilerArguments.MODULE_NAME] = "modified"
        newBuilder.compilerArguments[JvmCompilerArguments.JVM_TARGET] = JvmTarget.JVM_21
        val modified = newBuilder.build()

        assertEquals("original", original.compilerArguments[JvmCompilerArguments.MODULE_NAME])
        assertEquals(JvmTarget.JVM_17, original.compilerArguments[JvmCompilerArguments.JVM_TARGET])
        assertEquals("modified", modified.compilerArguments[JvmCompilerArguments.MODULE_NAME])
        assertEquals(JvmTarget.JVM_21, modified.compilerArguments[JvmCompilerArguments.JVM_TARGET])
    }

    @DisplayName("Metadata: toBuilder round-trip does not affect the original operation")
    @DefaultStrategyAgnosticCompilationTest
    fun testMetadataToBuilderOperationImmutability(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = strategyConfig.first
        assumeTrue(toolchain.supportsMetadata())
        val sources = listOf(workingDirectory.resolve("common.kt").also { it.writeText("fun f() = 1") })
        val destination = workingDirectory.resolve("klib")
        val original = toolchain.metadata.metadataKlibCompilationOperationBuilder(sources, destination).apply {
            compilerArguments[MetadataArguments.MODULE_NAME] = "original"
        }.build()

        val newBuilder = original.toBuilder()
        newBuilder.compilerArguments[MetadataArguments.MODULE_NAME] = "modified"
        val modified = newBuilder.build()

        assertEquals("original", original.compilerArguments[MetadataArguments.MODULE_NAME])
        assertEquals("modified", modified.compilerArguments[MetadataArguments.MODULE_NAME])
    }

    @DisplayName("Modifying ClasspathSnapshottingOperation builder after build does not affect the built operation")
    @DefaultStrategyAgnosticCompilationTest
    fun testClasspathSnapshottingBuilderImmutability(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = strategyConfig.first
        val classpathEntry = KotlinVersion::class.java.protectionDomain.codeSource.location.toURI().toPath()
        val builder = toolchain.jvm.classpathSnapshottingOperationBuilder(classpathEntry).apply {
            this[JvmClasspathSnapshottingOperation.GRANULARITY] = ClassSnapshotGranularity.CLASS_LEVEL
            this[JvmClasspathSnapshottingOperation.PARSE_INLINED_LOCAL_CLASSES] = true
        }
        val operation1 = builder.build()

        builder[JvmClasspathSnapshottingOperation.GRANULARITY] = ClassSnapshotGranularity.CLASS_MEMBER_LEVEL
        builder[JvmClasspathSnapshottingOperation.PARSE_INLINED_LOCAL_CLASSES] = false
        val operation2 = builder.build()

        assertEquals(ClassSnapshotGranularity.CLASS_LEVEL, operation1[JvmClasspathSnapshottingOperation.GRANULARITY])
        assertEquals(true, operation1[JvmClasspathSnapshottingOperation.PARSE_INLINED_LOCAL_CLASSES])
        assertEquals(ClassSnapshotGranularity.CLASS_MEMBER_LEVEL, operation2[JvmClasspathSnapshottingOperation.GRANULARITY])
        assertEquals(false, operation2[JvmClasspathSnapshottingOperation.PARSE_INLINED_LOCAL_CLASSES])
    }

    @DisplayName("Modifying DiscoverScriptExtensionsOperation builder after build does not affect the built operation")
    @BtaVersionsOnlyCompilationTest
    fun testDiscoverScriptExtensionsBuilderImmutability(kotlinToolchain: KotlinToolchains) {
        val version = KotlinToolingVersion(kotlinToolchain.getCompilerVersion())
        assumeTrue(
            version >= KotlinToolingVersion(2, 4, 0, "snapshot")
                    || kotlinToolchain.unwrap()::class.simpleName == "KotlinToolchainsV1Adapter"
        )

        val classpath = listOf(workingDirectory.resolve("greet-script-template"))
        val builder = kotlinToolchain.jvm.discoverScriptExtensionsOperationBuilder(classpath)
        val renderer1 = object : CompilerMessageRenderer {
            override fun render(
                severity: CompilerMessageRenderer.Severity,
                message: String,
                location: CompilerMessageRenderer.SourceLocation?,
            ): String = "renderer1: $message"
        }
        val renderer2 = object : CompilerMessageRenderer {
            override fun render(
                severity: CompilerMessageRenderer.Severity,
                message: String,
                location: CompilerMessageRenderer.SourceLocation?,
            ): String = "renderer2: $message"
        }

        builder[DiscoverScriptExtensionsOperation.COMPILER_MESSAGE_RENDERER] = renderer1
        val operation1 = builder.build()
        builder[DiscoverScriptExtensionsOperation.COMPILER_MESSAGE_RENDERER] = renderer2
        val operation2 = builder.build()

        assertEquals(renderer1, operation1[DiscoverScriptExtensionsOperation.COMPILER_MESSAGE_RENDERER])
        assertEquals(renderer2, operation2[DiscoverScriptExtensionsOperation.COMPILER_MESSAGE_RENDERER])
    }

    @DisplayName("Modifying JsDtsGenerationOperation builder after build does not affect the built operation")
    @BtaVersionsOnlyCompilationTest
    fun testJsDtsGenerationBuilderImmutability(kotlinToolchain: KotlinToolchains) {
        kotlinToolchain.assumeJsDtsGenerationIsSupported()

        val builder = kotlinToolchain.js.jsDtsGenerationOperationBuilder(listOf(Paths.get("main.klib")), Paths.get("dts")).apply {
            this[JsDtsGenerationOperation.MODULE_KIND] = JsModuleKind.ES
            this[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT] = true
        }
        val operation1 = builder.build()

        builder[JsDtsGenerationOperation.MODULE_KIND] = JsModuleKind.COMMONJS
        builder[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT] = false
        val operation2 = builder.build()

        assertEquals(JsModuleKind.ES, operation1[JsDtsGenerationOperation.MODULE_KIND])
        assertEquals(true, operation1[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT])
        assertEquals(JsModuleKind.COMMONJS, operation2[JsDtsGenerationOperation.MODULE_KIND])
        assertEquals(false, operation2[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT])
    }

    @DisplayName("JsDtsGenerationOperation: toBuilder round-trip does not affect the original operation")
    @BtaVersionsOnlyCompilationTest
    fun testJsDtsGenerationToBuilderOperationImmutability(kotlinToolchain: KotlinToolchains) {
        kotlinToolchain.assumeJsDtsGenerationIsSupported()

        val original = kotlinToolchain.js.jsDtsGenerationOperationBuilder(listOf(Paths.get("main.klib")), Paths.get("dts")).apply {
            this[JsDtsGenerationOperation.MODULE_KIND] = JsModuleKind.ES
            this[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT] = true
        }.build()

        val newBuilder = original.toBuilder()
        newBuilder[JsDtsGenerationOperation.MODULE_KIND] = JsModuleKind.COMMONJS
        newBuilder[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT] = false
        val modified = newBuilder.build()

        assertEquals(JsModuleKind.ES, original[JsDtsGenerationOperation.MODULE_KIND])
        assertEquals(true, original[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT])
        assertEquals(JsModuleKind.COMMONJS, modified[JsDtsGenerationOperation.MODULE_KIND])
        assertEquals(false, modified[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT])
    }

    @DisplayName("Modifying KlibSnapshottingOperation builder after build does not affect the built operation")
    @BtaVersionsOnlyCompilationTest
    fun testKlibSnapshottingBuilderImmutability(kotlinToolchain: KotlinToolchains) {
        kotlinToolchain.assumeJsIsSupported()
        kotlinToolchain.assumeKlibSnapshottingIsSupported()

        val builder = kotlinToolchain.js.jsKlibSnapshottingOperationBuilder(Paths.get("main.klib")).apply {
            this[KlibSnapshottingOperation.GRANULARITY] = KlibSnapshotGranularity.FILE_LEVEL
        }
        val operation1 = builder.build()

        builder[KlibSnapshottingOperation.GRANULARITY] = KlibSnapshotGranularity.FILE_MEMBER_LEVEL
        val operation2 = builder.build()

        assertEquals(KlibSnapshotGranularity.FILE_LEVEL, operation1[KlibSnapshottingOperation.GRANULARITY])
        assertEquals(KlibSnapshotGranularity.FILE_MEMBER_LEVEL, operation2[KlibSnapshottingOperation.GRANULARITY])
    }

    @DisplayName("KlibSnapshottingOperation: toBuilder round-trip does not affect the original operation")
    @BtaVersionsOnlyCompilationTest
    fun testKlibSnapshottingToBuilderOperationImmutability(kotlinToolchain: KotlinToolchains) {
        kotlinToolchain.assumeJsIsSupported()
        kotlinToolchain.assumeKlibSnapshottingIsSupported()

        val original = kotlinToolchain.js.jsKlibSnapshottingOperationBuilder(Paths.get("main.klib")).apply {
            this[KlibSnapshottingOperation.GRANULARITY] = KlibSnapshotGranularity.FILE_LEVEL
        }.build()

        val newBuilder = original.toBuilder()
        newBuilder[KlibSnapshottingOperation.GRANULARITY] = KlibSnapshotGranularity.FILE_MEMBER_LEVEL
        val modified = newBuilder.build()

        assertEquals(KlibSnapshotGranularity.FILE_LEVEL, original[KlibSnapshottingOperation.GRANULARITY])
        assertEquals(KlibSnapshotGranularity.FILE_MEMBER_LEVEL, modified[KlibSnapshottingOperation.GRANULARITY])
    }

    @DisplayName("Modifying Wasm KlibSnapshottingOperation builder after build does not affect the built operation")
    @BtaVersionsOnlyCompilationTest
    fun testWasmKlibSnapshottingBuilderImmutability(kotlinToolchain: KotlinToolchains) {
        kotlinToolchain.assumeWasmIsSupported()
        kotlinToolchain.assumeKlibSnapshottingIsSupported()

        val builder = kotlinToolchain.wasm.wasmKlibSnapshottingOperationBuilder(Paths.get("main.klib")).apply {
            this[KlibSnapshottingOperation.GRANULARITY] = KlibSnapshotGranularity.FILE_LEVEL
        }
        val operation1 = builder.build()

        builder[KlibSnapshottingOperation.GRANULARITY] = KlibSnapshotGranularity.FILE_MEMBER_LEVEL
        val operation2 = builder.build()

        assertEquals(KlibSnapshotGranularity.FILE_LEVEL, operation1[KlibSnapshottingOperation.GRANULARITY])
        assertEquals(KlibSnapshotGranularity.FILE_MEMBER_LEVEL, operation2[KlibSnapshottingOperation.GRANULARITY])
    }
}
