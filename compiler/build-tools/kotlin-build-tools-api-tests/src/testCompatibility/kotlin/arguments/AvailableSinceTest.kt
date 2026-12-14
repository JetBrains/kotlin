/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.arguments

import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation.Companion.COMPILER_ARGUMENTS_LOG_LEVEL
import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation.Companion.COMPILER_MESSAGE_RENDERER
import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation.Companion.COMPILER_REF_INDEX
import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation.Companion.GENERATE_COMPILER_REF_INDEX
import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation.Companion.LOOKUP_TRACKER
import org.jetbrains.kotlin.buildtools.api.arguments.ExperimentalCompilerArgument
import org.jetbrains.kotlin.buildtools.api.arguments.enums.JsModuleKind
import org.jetbrains.kotlin.buildtools.api.internal.BaseOption
import org.jetbrains.kotlin.buildtools.api.js.JsDtsCompilationStrategy
import org.jetbrains.kotlin.buildtools.api.js.JsDtsGranularity
import org.jetbrains.kotlin.buildtools.api.js.JsHistoryBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.js.JsPlatformToolchain.Companion.js
import org.jetbrains.kotlin.buildtools.api.js.jsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsDtsGenerationOperation
import org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.ClassSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.jvm.JvmIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.JvmPlatformToolchain.Companion.jvm
import org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.jvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.DiscoverScriptExtensionsOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmClasspathSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation.Companion.INCREMENTAL_COMPILATION
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation.Companion.KOTLINSCRIPT_EXTENSIONS
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotGranularity
import org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation
import org.jetbrains.kotlin.buildtools.api.trackers.BuildMetricsCollector
import org.jetbrains.kotlin.buildtools.api.trackers.CompilerLookupTracker
import org.jetbrains.kotlin.buildtools.api.wasm.WasmHistoryBasedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.wasm.WasmPlatformToolchain.Companion.wasm
import org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.api.wasm.wasmKlibCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.isKlibSnapshottingSupported
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.nio.file.Files
import java.nio.file.Paths
import java.util.jar.JarFile
import kotlin.io.path.Path

class AvailableSinceTest : BaseCompilationTest() {
    val versions = listOf(
        "2.2.0",
        "2.2.20",
        "2.3.0",
        "2.3.20",
        "2.4.0",
        "2.4.20",
    ) + KotlinToolchains.loadImplementation(btaClassloader).getCompilerVersion()

    val overrideVersionMethod: Method by lazy {
        btaClassloader.loadClass("org.jetbrains.kotlin.buildtools.internal.OptionsKt")
            .getDeclaredMethod("overrideVersionForOptionsCheck", String::class.java)
    }

    @Test
    fun testBaseAndJvmCompilationOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())
        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.jvm.jvmCompilationOperation(emptyList(), Path("")) {
                    trySet(LOOKUP_TRACKER.availableSinceVersion) {
                        this[LOOKUP_TRACKER] = object : CompilerLookupTracker {
                            override fun recordLookup(
                                filePath: String,
                                scopeFqName: String,
                                scopeKind: CompilerLookupTracker.ScopeKind,
                                name: String,
                            ) {
                            }

                            override fun clear() {}
                        }
                    }
                    trySet(COMPILER_ARGUMENTS_LOG_LEVEL.availableSinceVersion) {
                        this[COMPILER_ARGUMENTS_LOG_LEVEL] = JvmCompilationOperation.CompilerArgumentsLogLevel.DEBUG
                    }
                    @Suppress("DEPRECATION")
                    trySet(GENERATE_COMPILER_REF_INDEX.availableSinceVersion) {
                        @Suppress("DEPRECATION")
                        this[GENERATE_COMPILER_REF_INDEX] = false
                    }
                    trySet(COMPILER_REF_INDEX.availableSinceVersion) {
                        this[COMPILER_REF_INDEX] = null
                    }
                    trySet(COMPILER_MESSAGE_RENDERER.availableSinceVersion) {
                        this[COMPILER_MESSAGE_RENDERER] = object : CompilerMessageRenderer {
                            override fun render(
                                severity: CompilerMessageRenderer.Severity,
                                message: String,
                                location: CompilerMessageRenderer.SourceLocation?,
                            ): String {
                                return message
                            }
                        }
                    }
                    trySet(INCREMENTAL_COMPILATION.availableSinceVersion) {
                        this[INCREMENTAL_COMPILATION] = object : JvmIncrementalCompilationConfiguration {}
                    }
                    trySet(KOTLINSCRIPT_EXTENSIONS.availableSinceVersion) { this[KOTLINSCRIPT_EXTENSIONS] = arrayOf() }
                    @Suppress("DEPRECATION_ERROR")
                    trySet(JvmCompilationOperation.LOOKUP_TRACKER.availableSinceVersion) {
                        @Suppress("DEPRECATION_ERROR")
                        this[JvmCompilationOperation.LOOKUP_TRACKER] = object : CompilerLookupTracker {
                            override fun recordLookup(
                                filePath: String,
                                scopeFqName: String,
                                scopeKind: CompilerLookupTracker.ScopeKind,
                                name: String,
                            ) {
                            }

                            override fun clear() {}
                        }
                    }
                    @Suppress("DEPRECATION_ERROR")
                    trySet(JvmCompilationOperation.COMPILER_ARGUMENTS_LOG_LEVEL.availableSinceVersion) {
                        @Suppress("DEPRECATION_ERROR")
                        this[JvmCompilationOperation.COMPILER_ARGUMENTS_LOG_LEVEL] = JvmCompilationOperation.CompilerArgumentsLogLevel.DEBUG
                    }
                    @Suppress("DEPRECATION_ERROR")
                    trySet(JvmCompilationOperation.GENERATE_COMPILER_REF_INDEX.availableSinceVersion) {
                        @Suppress("DEPRECATION_ERROR")
                        this[JvmCompilationOperation.GENERATE_COMPILER_REF_INDEX] = false
                    }
                }
            }
        }
    }

    @Test
    fun testBuildOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.jvm.jvmCompilationOperationBuilder(emptyList(), Path("")).apply {
                    trySet(BuildOperation.METRICS_COLLECTOR.availableSinceVersion) {
                        this[BuildOperation.METRICS_COLLECTOR] = null as BuildMetricsCollector?
                    }
                }
            }
        }
    }

    @Test
    fun testBaseIncrementalCompilationConfiguration() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.jvm.jvmCompilationOperationBuilder(emptyList(), Path(""))
                    .snapshotBasedIcConfigurationBuilder(Path(""), SourcesChanges.Unknown, emptyList()).apply {
                        trySet(BaseIncrementalCompilationConfiguration.ROOT_PROJECT_DIR.availableSinceVersion) {
                            this[BaseIncrementalCompilationConfiguration.ROOT_PROJECT_DIR] = null
                        }
                        trySet(BaseIncrementalCompilationConfiguration.MODULE_BUILD_DIR.availableSinceVersion) {
                            this[BaseIncrementalCompilationConfiguration.MODULE_BUILD_DIR] = null
                        }
                        trySet(BaseIncrementalCompilationConfiguration.BACKUP_CLASSES.availableSinceVersion) {
                            this[BaseIncrementalCompilationConfiguration.BACKUP_CLASSES] = false
                        }
                        trySet(BaseIncrementalCompilationConfiguration.KEEP_IC_CACHES_IN_MEMORY.availableSinceVersion) {
                            this[BaseIncrementalCompilationConfiguration.KEEP_IC_CACHES_IN_MEMORY] = false
                        }
                        trySet(BaseIncrementalCompilationConfiguration.FORCE_RECOMPILATION.availableSinceVersion) {
                            this[BaseIncrementalCompilationConfiguration.FORCE_RECOMPILATION] = false
                        }
                        trySet(BaseIncrementalCompilationConfiguration.OUTPUT_DIRS.availableSinceVersion) {
                            this[BaseIncrementalCompilationConfiguration.OUTPUT_DIRS] = null
                        }
                        @OptIn(ExperimentalCompilerArgument::class)
                        trySet(BaseIncrementalCompilationConfiguration.UNSAFE_INCREMENTAL_COMPILATION_FOR_MULTIPLATFORM.availableSinceVersion) {
                            @OptIn(ExperimentalCompilerArgument::class)
                            this[BaseIncrementalCompilationConfiguration.UNSAFE_INCREMENTAL_COMPILATION_FOR_MULTIPLATFORM] = false
                        }
                        @OptIn(ExperimentalCompilerArgument::class)
                        trySet(BaseIncrementalCompilationConfiguration.MONOTONOUS_INCREMENTAL_COMPILE_SET_EXPANSION.availableSinceVersion) {
                            @OptIn(ExperimentalCompilerArgument::class)
                            this[BaseIncrementalCompilationConfiguration.MONOTONOUS_INCREMENTAL_COMPILE_SET_EXPANSION] = true
                        }
                        trySet(BaseIncrementalCompilationConfiguration.TRACK_CONFIGURATION_INPUTS.availableSinceVersion) {
                            this[BaseIncrementalCompilationConfiguration.TRACK_CONFIGURATION_INPUTS] = false
                        }
                    }
            }
        }
    }

    @Test
    @Suppress("DEPRECATION_ERROR")
    fun testJvmSnapshotBasedIncrementalCompilationConfiguration() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.jvm.jvmCompilationOperationBuilder(emptyList(), Path(""))
                    .snapshotBasedIcConfigurationBuilder(Path(""), SourcesChanges.Unknown, emptyList()).apply {
                        trySet(JvmSnapshotBasedIncrementalCompilationConfiguration.PRECISE_JAVA_TRACKING.availableSinceVersion) {
                            this[JvmSnapshotBasedIncrementalCompilationConfiguration.PRECISE_JAVA_TRACKING] = false
                        }
                        trySet(JvmSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_CLASSPATH_SNAPSHOT_CHANGES.availableSinceVersion) {
                            this[JvmSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_CLASSPATH_SNAPSHOT_CHANGES] = false
                        }
                        @OptIn(ExperimentalCompilerArgument::class)
                        trySet(JvmSnapshotBasedIncrementalCompilationConfiguration.USE_FIR_RUNNER.availableSinceVersion) {
                            @OptIn(ExperimentalCompilerArgument::class)
                            this[JvmSnapshotBasedIncrementalCompilationConfiguration.USE_FIR_RUNNER] = false
                        }
                        @OptIn(ExperimentalCompilerArgument::class)
                        trySet(JvmSnapshotBasedIncrementalCompilationConfiguration.ENABLE_ERROR_RECOVERY_ROUND.availableSinceVersion) {
                            @OptIn(ExperimentalCompilerArgument::class)
                            this[JvmSnapshotBasedIncrementalCompilationConfiguration.ENABLE_ERROR_RECOVERY_ROUND] = true
                        }
                    }
            }
        }
    }

    @Test
    fun testJvmClasspathSnapshottingOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.jvm.classpathSnapshottingOperationBuilder(Path("")).apply {
                    trySet(JvmClasspathSnapshottingOperation.GRANULARITY.availableSinceVersion) {
                        this[JvmClasspathSnapshottingOperation.GRANULARITY] = ClassSnapshotGranularity.CLASS_LEVEL
                    }
                    trySet(JvmClasspathSnapshottingOperation.PARSE_INLINED_LOCAL_CLASSES.availableSinceVersion) {
                        this[JvmClasspathSnapshottingOperation.PARSE_INLINED_LOCAL_CLASSES] = false
                    }
                    trySet(JvmClasspathSnapshottingOperation.EXPAND_TYPE_ALIASES.availableSinceVersion) {
                        this[JvmClasspathSnapshottingOperation.EXPAND_TYPE_ALIASES] = true
                    }
                }
            }
        }
    }

    @Test
    fun testDiscoverScriptExtensionsOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.jvm.discoverScriptExtensionsOperationBuilder(emptyList()).apply {
                    trySet(DiscoverScriptExtensionsOperation.COMPILER_MESSAGE_RENDERER.availableSinceVersion) {
                        this[DiscoverScriptExtensionsOperation.COMPILER_MESSAGE_RENDERER] = object : CompilerMessageRenderer {
                            override fun render(
                                severity: CompilerMessageRenderer.Severity,
                                message: String,
                                location: CompilerMessageRenderer.SourceLocation?,
                            ): String {
                                return message
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun testJsKlibCompilationOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.js.jsKlibCompilationOperation(emptyList(), Path("")) {
                    trySet(JsKlibCompilationOperation.INCREMENTAL_COMPILATION.availableSinceVersion) {
                        this[JsKlibCompilationOperation.INCREMENTAL_COMPILATION] = null
                    }
                }
            }
        }
    }

    @Test
    fun testJsHistoryBasedIncrementalCompilationConfiguration() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.js.jsKlibCompilationOperationBuilder(emptyList(), Path(""))
                    .historyBasedIcConfigurationBuilder(Path(""), Path(""), SourcesChanges.Unknown, emptyList()).apply {
                        trySet(JsHistoryBasedIncrementalCompilationConfiguration.ROOT_PROJECT_BUILD_DIR.availableSinceVersion) {
                            this[JsHistoryBasedIncrementalCompilationConfiguration.ROOT_PROJECT_BUILD_DIR] = null
                        }
                        trySet(JsHistoryBasedIncrementalCompilationConfiguration.HISTORY_FILE_DIR.availableSinceVersion) {
                            this[JsHistoryBasedIncrementalCompilationConfiguration.HISTORY_FILE_DIR] = null
                        }
                    }
            }
        }
    }

    @Test
    fun testJsSnapshotBasedIncrementalCompilationConfiguration() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.isKlibSnapshottingSupported())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.js.jsKlibCompilationOperationBuilder(emptyList(), Path(""))
                    .snapshotBasedIcConfigurationBuilder(Path(""), SourcesChanges.Unknown, emptyList()).apply {
                        trySet(KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES.availableSinceVersion) {
                            this[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = true
                        }
                    }
            }
        }
    }

    @Test
    fun testWasmKlibCompilationOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasWasmOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.wasm.wasmKlibCompilationOperation(emptyList(), Path("")) {
                    trySet(WasmKlibCompilationOperation.INCREMENTAL_COMPILATION.availableSinceVersion) {
                        this[WasmKlibCompilationOperation.INCREMENTAL_COMPILATION] = null
                    }
                }
            }
        }
    }

    @Test
    fun testWasmHistoryBasedIncrementalCompilationConfiguration() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasWasmOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.wasm.wasmKlibCompilationOperationBuilder(emptyList(), Path(""))
                    .historyBasedIcConfigurationBuilder(Path(""), Path(""), SourcesChanges.Unknown, emptyList()).apply {
                        trySet(WasmHistoryBasedIncrementalCompilationConfiguration.ROOT_PROJECT_BUILD_DIR.availableSinceVersion) {
                            this[WasmHistoryBasedIncrementalCompilationConfiguration.ROOT_PROJECT_BUILD_DIR] = null
                        }
                        trySet(WasmHistoryBasedIncrementalCompilationConfiguration.HISTORY_FILE_DIR.availableSinceVersion) {
                            this[WasmHistoryBasedIncrementalCompilationConfiguration.HISTORY_FILE_DIR] = null
                        }
                    }
            }
        }
    }

    @Test
    fun testWasmSnapshotBasedIncrementalCompilationConfiguration() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.isKlibSnapshottingSupported())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.wasm.wasmKlibCompilationOperationBuilder(emptyList(), Path(""))
                    .snapshotBasedIcConfigurationBuilder(Path(""), SourcesChanges.Unknown, emptyList()).apply {
                        trySet(KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES.availableSinceVersion) {
                            this[KlibSnapshotBasedIncrementalCompilationConfiguration.ASSURED_NO_DEPENDENCY_SNAPSHOT_CHANGES] = true
                        }
                    }
            }
        }
    }

    @Test
    fun testJsDtsGenerationOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasJsDtsOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.js.jsDtsGenerationOperationBuilder(emptyList(), Path("")).apply {
                    trySet(JsDtsGenerationOperation.MODULE_KIND.availableSinceVersion) {
                        this[JsDtsGenerationOperation.MODULE_KIND] = JsModuleKind.ES
                    }
                    trySet(JsDtsGenerationOperation.GRANULARITY.availableSinceVersion) {
                        this[JsDtsGenerationOperation.GRANULARITY] = JsDtsGranularity.PER_FILE
                    }
                    trySet(JsDtsGenerationOperation.TS_COMPILATION_STRATEGY.availableSinceVersion) {
                        this[JsDtsGenerationOperation.TS_COMPILATION_STRATEGY] = JsDtsCompilationStrategy.EACH_FILE
                    }
                    trySet(JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT.availableSinceVersion) {
                        this[JsDtsGenerationOperation.COMPILE_LONG_AS_BIG_INT] = true
                    }
                    trySet(JsDtsGenerationOperation.IMPLEMENT_INTERFACES.availableSinceVersion) {
                        this[JsDtsGenerationOperation.IMPLEMENT_INTERFACES] = true
                    }
                    trySet(JsDtsGenerationOperation.EXPORT_SUSPEND_LAMBDAS.availableSinceVersion) {
                        this[JsDtsGenerationOperation.EXPORT_SUSPEND_LAMBDAS] = true
                    }
                    trySet(JsDtsGenerationOperation.COMPILE_SUSPEND_AS_JS_GENERATOR.availableSinceVersion) {
                        this[JsDtsGenerationOperation.COMPILE_SUSPEND_AS_JS_GENERATOR] = true
                    }
                    trySet(JsDtsGenerationOperation.DATA_CLASS_COPY_RESPECTS_CONSTRUCTOR_VISIBILITY.availableSinceVersion) {
                        this[JsDtsGenerationOperation.DATA_CLASS_COPY_RESPECTS_CONSTRUCTOR_VISIBILITY] = true
                    }
                    trySet(JsDtsGenerationOperation.USE_UNKNOWN_INSTEAD_ANY.availableSinceVersion) {
                        this[JsDtsGenerationOperation.USE_UNKNOWN_INSTEAD_ANY] = true
                    }
                    trySet(JsDtsGenerationOperation.OUTPUT_NAME.availableSinceVersion) {
                        this[JsDtsGenerationOperation.OUTPUT_NAME] = "ir-output-name"
                    }
                    trySet(JsDtsGenerationOperation.MAIN_MODULE_NAME.availableSinceVersion) {
                        this[JsDtsGenerationOperation.MAIN_MODULE_NAME] = "ir-module-name"
                    }
                }
            }
        }
    }

    @Test
    fun testKlibSnapshottingOperation() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.isKlibSnapshottingSupported())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.js.jsKlibSnapshottingOperationBuilder(Path("")).apply {
                    trySet(KlibSnapshottingOperation.GRANULARITY.availableSinceVersion) {
                        this[KlibSnapshottingOperation.GRANULARITY] = KlibSnapshotGranularity.FILE_LEVEL
                    }
                }
            }
        }
    }

    @Test
    fun testWithDaemon() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.daemonExecutionPolicyBuilder().apply {
                    trySet(ExecutionPolicy.WithDaemon.JVM_ARGUMENTS.availableSinceVersion) {
                        this[ExecutionPolicy.WithDaemon.JVM_ARGUMENTS] = null
                    }
                    trySet(ExecutionPolicy.WithDaemon.SHUTDOWN_DELAY_MILLIS.availableSinceVersion) {
                        this[ExecutionPolicy.WithDaemon.SHUTDOWN_DELAY_MILLIS] = null
                    }
                    @OptIn(DelicateBuildToolsApi::class)
                    trySet(ExecutionPolicy.WithDaemon.DAEMON_RUN_DIR_PATH.availableSinceVersion) {
                        @OptIn(DelicateBuildToolsApi::class)
                        this[ExecutionPolicy.WithDaemon.DAEMON_RUN_DIR_PATH] = Path("")
                    }
                    trySet(ExecutionPolicy.WithDaemon.LOGS_PATH.availableSinceVersion) {
                        this[ExecutionPolicy.WithDaemon.LOGS_PATH] = Path("")
                    }
                    trySet(ExecutionPolicy.WithDaemon.LOGS_FILE_SIZE_LIMIT.availableSinceVersion) {
                        this[ExecutionPolicy.WithDaemon.LOGS_FILE_SIZE_LIMIT] = null
                    }
                    trySet(ExecutionPolicy.WithDaemon.LOGS_FILE_COUNT_LIMIT.availableSinceVersion) {
                        this[ExecutionPolicy.WithDaemon.LOGS_FILE_COUNT_LIMIT] = null
                    }
                }
            }
        }
    }

    @Test
    fun testNativeImageDaemon() {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasNativeImageOptionVersionChecking())

        versions.forEach { version ->
            overrideVersionMethod.invoke(null, version)
            with(KotlinToolingVersion(version)) {
                toolchains.nativeImageDaemonExecutionPolicyBuilder(Path("native-image-dist")).apply {
                    trySet(ExecutionPolicy.NativeImageDaemon.SHUTDOWN_DELAY_MILLIS.availableSinceVersion) {
                        this[ExecutionPolicy.NativeImageDaemon.SHUTDOWN_DELAY_MILLIS] = null
                    }
                    trySet(ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE.availableSinceVersion) {
                        this[ExecutionPolicy.NativeImageDaemon.MAX_HEAP_SIZE] = null
                    }
                    trySet(ExecutionPolicy.NativeImageDaemon.JDK_HOME.availableSinceVersion) {
                        this[ExecutionPolicy.NativeImageDaemon.JDK_HOME] = null
                    }
                    trySet(ExecutionPolicy.NativeImageDaemon.DAEMON_RUN_DIR_PATH.availableSinceVersion) {
                        this[ExecutionPolicy.NativeImageDaemon.DAEMON_RUN_DIR_PATH] = Path("")
                    }
                    trySet(ExecutionPolicy.NativeImageDaemon.LOGS_PATH.availableSinceVersion) {
                        this[ExecutionPolicy.NativeImageDaemon.LOGS_PATH] = Path("")
                    }
                    trySet(ExecutionPolicy.NativeImageDaemon.LOGS_FILE_SIZE_LIMIT.availableSinceVersion) {
                        this[ExecutionPolicy.NativeImageDaemon.LOGS_FILE_SIZE_LIMIT] = null
                    }
                    trySet(ExecutionPolicy.NativeImageDaemon.LOGS_FILE_COUNT_LIMIT.availableSinceVersion) {
                        this[ExecutionPolicy.NativeImageDaemon.LOGS_FILE_COUNT_LIMIT] = null
                    }
                }
            }
        }
    }

    /**
     * Sanity check: reflection-based discovery must find at least one option holder.
     */
    @Test
    fun testOptionHoldersAreDiscovered() {
        val holders = discoverOptionHoldersOrSkip()
        assertTrue(holders.isNotEmpty()) {
            "Expected to discover at least one option holder in the `org.jetbrains.kotlin.buildtools.api` package"
        }
    }

    /**
     * Checks that the manually maintained registry of option holders stays in sync with reflection-based discovery:
     * every expected holder is discovered, and every discovered holder is registered. Problems are aggregated so that
     * one mismatch does not hide the others.
     */
    @Test
    fun testOptionHoldersMatchKnownSets() {
        val holders = discoverOptionHoldersOrSkip()
        val discoveredOptionsHolders = holders.map { it.name }.toSet()
        val expectedOptionsHolders = knownVersionedOptionHolders + knownUnversionedOptionHolders

        val problems = buildList {
            val notDiscovered = expectedOptionsHolders - discoveredOptionsHolders
            if (notDiscovered.isNotEmpty()) {
                add(
                    "Reflection-based discovery did not find expected option holder(s): $notDiscovered.\n" +
                            "Either the holder was removed/renamed, or the discovery criteria in `discoverOptionHolders()` broke."
                )
            }

            val unregistered = discoveredOptionsHolders - expectedOptionsHolders
            if (unregistered.isNotEmpty()) {
                add(
                    "New option holder(s) discovered but not registered: $unregistered.\n" +
                            "Add each to `knownVersionedOptionHolders` (and `trySet(...)` coverage in a dedicated test above), " +
                            "or to `knownUnversionedOptionHolders` if `availableSinceVersion` adoption is postponed."
                )
            }
        }

        assertTrue(problems.isEmpty()) {
            "The set of registered option holders is out of sync with reflection-based discovery:\n" + problems.joinToString("\n")
        }
    }

    /**
     * A holder must appear in exactly one of the registry sets. Temporary: this check goes away together with
     * `knownUnversionedOptionHolders`.
     */
    @Test
    fun testKnownOptionHolderSetsDoNotOverlap() {
        val overlap = knownVersionedOptionHolders intersect knownUnversionedOptionHolders
        assertTrue(overlap.isEmpty()) {
            "Option holder(s) listed both as versioned and unversioned: $overlap.\n" +
                    "Each holder must appear in exactly one of `knownVersionedOptionHolders` / `knownUnversionedOptionHolders`."
        }
    }

    /**
     * Every option of a holder registered in [knownVersionedOptionHolders] must declare an `availableSinceVersion`.
     */
    @Test
    fun testKnownVersionedOptionHoldersHaveAvailableSinceVersion() {
        val versionedHolders = discoverOptionHoldersOrSkip().filter { it.name in knownVersionedOptionHolders }
        val problems = versionedHolders.mapNotNull { holder ->
            val options = holder.declaredOptions()
            val optionsMissingVersion = options.filterNot { it.hasAvailableSinceVersion() }
            when {
                optionsMissingVersion.isEmpty() -> null
                optionsMissingVersion.size < options.size -> {
                    "${holder.name} is only partially versioned, options without an `availableSinceVersion`: ${optionsMissingVersion.map { it.id }}. " +
                            "Declare it for all options and add `trySet(...)` coverage in a dedicated test above"
                }
                else -> {
                    "${holder.name} declares options without an `availableSinceVersion`: ${optionsMissingVersion.map { it.id }}. " +
                            "Declare it and add `trySet(...)` coverage in a dedicated test above"
                }
            }
        }

        assertTrue(problems.isEmpty()) {
            "The Build Tools API option version checking is inconsistent:\n" + problems.joinToString("\n")
        }
    }

    /**
     * Holders registered in [knownUnversionedOptionHolders] postponed `availableSinceVersion` adoption and must not
     * declare it yet. Temporary: this check goes away once the adoption is complete. Once a holder adopts
     * `availableSinceVersion`, it must be moved to [knownVersionedOptionHolders].
     */
    @Test
    fun testKnownUnversionedOptionHoldersDoNotHaveAvailableSinceVersion() {
        val unversionedHolders = discoverOptionHoldersOrSkip().filter { it.name in knownUnversionedOptionHolders }
        val problems = unversionedHolders.mapNotNull { holder ->
            val options = holder.declaredOptions()
            val stillUnversionedOptions = options.filterNot { it.hasAvailableSinceVersion() }
            when {
                stillUnversionedOptions.isEmpty() -> {
                    "${holder.name} is versioned now: remove it from `knownUnversionedOptionHolders` " +
                            "and add `trySet(...)` coverage for its options in a dedicated test above"
                }
                stillUnversionedOptions.size < options.size -> {
                    "${holder.name} is only partially versioned, options without an `availableSinceVersion`: ${stillUnversionedOptions.map { it.id }}. " +
                            "Declare it for all options and add `trySet(...)` coverage in a dedicated test above"
                }
                else -> null
            }
        }

        assertTrue(problems.isEmpty()) {
            "The Build Tools API option version checking is inconsistent:\n" + problems.joinToString("\n")
        }
    }

    private fun discoverOptionHolders(): List<Class<*>> {
        val apiLoader = BaseOption::class.java.classLoader
        val location = Paths.get(BaseOption::class.java.protectionDomain.codeSource.location.toURI())
        val classFilePaths = if (Files.isDirectory(location)) {
            location.toFile().walkTopDown().map { location.relativize(it.toPath()).joinToString("/") }.toList()
        } else {
            JarFile(location.toFile()).use { jar -> jar.entries().asSequence().map { it.name }.toList() }
        }
        // Derived from a real class in the target package instead of a hardcoded path, so a typo or
        // a future package rename cannot silently make discovery return nothing
        val packagePrefix = BuildOperation::class.java.name.substringBeforeLast('.').replace('.', '/') + "/"
        return classFilePaths
            .filter { it.startsWith(packagePrefix) && it.endsWith(".class") }
            .mapNotNull { runCatching { apiLoader.loadClass(it.removeSuffix(".class").replace('/', '.')) }.getOrNull() }
            .filter { it.declaredOptionFields().isNotEmpty() }
    }

    /**
     * Loads the implementation, skips the test if the loaded compiler version has no option version checking, and
     * returns the discovered option holders.
     */
    private fun discoverOptionHoldersOrSkip(): List<Class<*>> {
        val toolchains = KotlinToolchains.loadImplementation(btaClassloader)
        assumeTrue(toolchains.hasOptionVersionChecking())
        return discoverOptionHolders()
    }

    /**
     * Option holders that adopt `availableSinceVersion`.
     * Manually maintained registry, cross-checked against reflection-based discovery.
     */
    private val knownVersionedOptionHolders: Set<String> = setOf(
        "org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation",
        "org.jetbrains.kotlin.buildtools.api.BuildOperation",
        "org.jetbrains.kotlin.buildtools.api.BaseIncrementalCompilationConfiguration",
        $$"org.jetbrains.kotlin.buildtools.api.ExecutionPolicy$WithDaemon",
        $$"org.jetbrains.kotlin.buildtools.api.ExecutionPolicy$NativeImageDaemon",
        "org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation",
        "org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmClasspathSnapshottingOperation",
        "org.jetbrains.kotlin.buildtools.api.jvm.operations.DiscoverScriptExtensionsOperation",
        "org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationConfiguration",
        "org.jetbrains.kotlin.buildtools.api.js.operations.JsDtsGenerationOperation",
        "org.jetbrains.kotlin.buildtools.api.js.operations.JsKlibCompilationOperation",
        "org.jetbrains.kotlin.buildtools.api.klib.operations.KlibSnapshottingOperation",
        "org.jetbrains.kotlin.buildtools.api.klib.KlibSnapshotBasedIncrementalCompilationConfiguration",
        "org.jetbrains.kotlin.buildtools.api.js.JsHistoryBasedIncrementalCompilationConfiguration",
        "org.jetbrains.kotlin.buildtools.api.wasm.operations.WasmKlibCompilationOperation",
        "org.jetbrains.kotlin.buildtools.api.wasm.WasmHistoryBasedIncrementalCompilationConfiguration",
        $$"org.jetbrains.kotlin.buildtools.api.jvm.KaptConfiguration$AptPhase",
        $$"org.jetbrains.kotlin.buildtools.api.jvm.KaptConfiguration$StubsPhase",
        "org.jetbrains.kotlin.buildtools.api.jvm.KaptConfiguration",
    )

    /**
     * Option holders that intentionally do not adopt `availableSinceVersion`: either the adoption is postponed
     * (tracked by a ticket), or the holder is deprecated to error for removal.
     * Manually maintained registry, cross-checked against reflection-based discovery.
     */
    private val knownUnversionedOptionHolders: Set<String> = setOf(
        // deprecated with `DeprecationLevel.ERROR`, awaiting removal
        "org.jetbrains.kotlin.buildtools.api.jvm.JvmSnapshotBasedIncrementalCompilationOptions",
        // `availableSinceVersion` adoption is postponed
        "org.jetbrains.kotlin.buildtools.api.abi.AbiFilters",
        "org.jetbrains.kotlin.buildtools.api.abi.operations.DumpJvmAbiToStringOperation",
        "org.jetbrains.kotlin.buildtools.api.abi.operations.DumpKlibAbiToStringOperation",
    )

    private fun Class<*>.declaredOptionFields(): List<Field> =
        declaredFields.filter { Modifier.isStatic(it.modifiers) && BaseOption::class.java.isAssignableFrom(it.type) }

    private fun Class<*>.declaredOptions(): List<BaseOption<*>> =
        declaredOptionFields().map { field ->
            field.isAccessible = true
            field.get(null) as BaseOption<*>
        }

    private fun BaseOption<*>.hasAvailableSinceVersion(): Boolean =
        this::class.java.methods.find { it.name == "getAvailableSinceVersion" }?.invoke(this) != null

    private fun KotlinToolchains.hasOptionVersionChecking(): Boolean =
        KotlinToolingVersion(getCompilerVersion()) >= KotlinToolingVersion(2, 4, 20, "snapshot")

    private fun KotlinToolchains.hasWasmOptionVersionChecking(): Boolean =
        KotlinToolingVersion(getCompilerVersion()) >= KotlinToolingVersion(2, 5, 0, "snapshot")

    private fun KotlinToolchains.hasJsDtsOptionVersionChecking(): Boolean =
        KotlinToolingVersion(getCompilerVersion()) >= KotlinToolingVersion(2, 5, 0, "snapshot")

    private fun KotlinToolchains.hasNativeImageOptionVersionChecking(): Boolean =
        KotlinToolingVersion(getCompilerVersion()) >= KotlinToolingVersion(2, 5, 20, "snapshot")

    context(currentVersion: KotlinToolingVersion)
    fun trySet(availableSince: KotlinReleaseVersion, action: () -> Unit) {
        val shouldBeAllowedToSet = currentVersion >= availableSince.toKotlinToolingVersion()
        if (shouldBeAllowedToSet) {
            action()
        } else {
            val exception = assertThrows<IllegalStateException>(action)
            assertTrue(exception.message?.contains("is available only since $availableSince") == true) { "Exception message does not contain ' is available only since $availableSince'" }
        }
    }
}

private fun KotlinReleaseVersion.toKotlinToolingVersion() = KotlinToolingVersion(this.major, this.minor, this.patch, "snapshot")
