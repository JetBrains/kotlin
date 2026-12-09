/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests

import org.jetbrains.kotlin.buildtools.api.ExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.SourcesChanges
import org.jetbrains.kotlin.buildtools.api.arguments.CommonToolArguments.Companion.VERBOSE
import org.jetbrains.kotlin.buildtools.api.daemonExecutionPolicy
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertCompiledSources
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogContainsPatterns
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertLogContainsSubstringExactlyTimes
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.assertOutputs
import org.jetbrains.kotlin.buildtools.tests.compilation.model.*
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.assertNoOutputSetChanges
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jvmScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.util.unwrap
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunAlways
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.condition.OS
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.absolute
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.exists
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.walk
import kotlin.io.path.writeText

@MustRunAlways
class IncrementalCompilationSmokeTest : BaseCompilationTest() {
    @DisplayName("IC works with the externally tracked changes, similarly to Gradle")
    @DefaultStrategyAndPlatformAgnosticScenarioTest
    @TestMetadata("basic-multimodule-project/module-1")
    fun multiModuleExternallyTracked(scenario: ScenarioCreator) {
        runMultiModuleTest(scenario, useTrackedModules = false)
    }

    @DisplayName("IC works with the changes tracking via our internal machinery, similarly to Maven")
    @DefaultStrategyAndPlatformAgnosticScenarioTest
    @TestMetadata("basic-multimodule-project/module-1")
    fun multiModuleInternallyTracked(scenario: ScenarioCreator) {
        runMultiModuleTest(scenario, useTrackedModules = true)
    }

    @DisplayName("IC works with a mixed Java+Kotlin project via our internal machinery, similarly to Maven")
    @DefaultStrategyAgnosticCompilationTest
    @TestMetadata("kotlin-java-mixed")
    fun mixedModuleInternallyTracked(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val kotlinToolchain = strategyConfig.first
        assumeTrue(
            KotlinToolingVersion(kotlinToolchain.getCompilerVersion()) >= KotlinToolingVersion(2, 1, 20, "Beta1"),
            "Internal tracking is supported only since Kotlin 2.1.20-Beta1: KT-70556, the current version is ${kotlinToolchain.getCompilerVersion()}"
        )
        runMixedModuleTest(strategyConfig, useTrackedModules = true)
    }

    @DisplayName("IC works with a mixed Java+Kotlin project with the externally tracked changes, similarly to Gradle")
    @DefaultStrategyAgnosticCompilationTest
    @TestMetadata("kotlin-java-mixed")
    fun mixedModuleExternallyTracked(strategyConfig: CompilerExecutionStrategyConfiguration) {
        runMixedModuleTest(strategyConfig, useTrackedModules = false)
    }

    @DisplayName("Basic history-based IC setup works for JS project")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata("js-ic-basic")
    fun jsBasicHistoryIcWorks(strategyConfig: CompilerExecutionStrategyConfiguration) {
        runJsBasicIcTest(strategyConfig, KlibIcMode.HISTORY)
    }

    @DisplayName("Basic snapshot-based IC setup works for JS project")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata("js-ic-basic")
    fun jsBasicSnapshotIcWorks(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeJsIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        runJsBasicIcTest(strategyConfig, KlibIcMode.SNAPSHOT)
    }

    @DisplayName("Switching between history-based and snapshot-based IC for JS project rebuilds the module")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata("js-ic-basic")
    fun jsIcModeSwitchRebuilds(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeJsIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        jsProject(strategyConfig) {
            val libModule = module("js-ic-basic-lib")
            val appModule = module("js-ic-basic-app", dependencies = listOf(libModule))
            val snapshotAppModule = appModule.withIcMode(KlibIcMode.SNAPSHOT)
            val noSourcesChanges = SourcesChanges.Known(emptyList(), emptyList())
            val allAppSources = setOf("useAInAppMain.kt", "DummyInAppMain.kt")

            libModule.compileIncrementally(SourcesChanges.ToBeCalculated)
            appModule.compileIncrementally(SourcesChanges.ToBeCalculated)

            snapshotAppModule.compileIncrementally(noSourcesChanges) {
                assertCompiledSources(allAppSources)
            }
            snapshotAppModule.compileIncrementally(noSourcesChanges) {
                assertCompiledSources(emptySet<String>())
            }

            appModule.compileIncrementally(noSourcesChanges) {
                assertCompiledSources(allAppSources)
            }
        }
    }

    private fun runJsBasicIcTest(strategyConfig: CompilerExecutionStrategyConfiguration, icMode: KlibIcMode) {
        jsProject(strategyConfig, icMode = icMode) {
            val libModule = module("js-ic-basic-lib")
            val appModule = module("js-ic-basic-app", dependencies = listOf(libModule))

            val libSources = libModule.sourcesDirectory.walk().filter { it.name.endsWith(".kt") }.toList()

            libModule.compileIncrementally(SourcesChanges.ToBeCalculated)
            appModule.compileIncrementally(SourcesChanges.ToBeCalculated)

            val modifiedFile = libSources.find { file -> file.name == "A.kt" } ?: error("No A.kt file in test project")
            modifiedFile.writeText(
                """
                    class A {
                        val x = "a"
                    }
                """.trimIndent()
            )
            libModule.compileIncrementally(SourcesChanges.ToBeCalculated) {
                val expectedCompiledSources = setOf("A.kt", "useAInLibMain.kt")
                assertCompiledSources(expectedCompiledSources)
            }
            val appSourcesChanges = when (icMode) {
                KlibIcMode.HISTORY -> SourcesChanges.Known(libModule.outputDirectory.walk().map(Path::toFile).toList(), emptyList())
                // the sources of the module are not changed, the change of the dependency is found through its snapshot
                KlibIcMode.SNAPSHOT -> SourcesChanges.Known(emptyList(), emptyList())
            }
            appModule.compileIncrementally(appSourcesChanges) {
                val expectedCompiledSources = setOf("useAInAppMain.kt")
                assertCompiledSources(expectedCompiledSources)
            }
            if (icMode == KlibIcMode.SNAPSHOT) {
                assertTrue(appModule.icCachesDir.resolve("shrunk-classpath-snapshot.bin").exists()) {
                    "The snapshot-based incremental compilation must save the shrunk dependency snapshot"
                }
            }
        }
    }

    @DisplayName("Basic history-based IC setup works for Wasm project")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata("js-ic-basic")
    fun wasmBasicHistoryIcWorks(strategyConfig: CompilerExecutionStrategyConfiguration) {
        runWasmBasicIcTest(strategyConfig, KlibIcMode.HISTORY)
    }

    @DisplayName("IC caches produced with InProcess policy match IC caches produced with Daemon policy")
    @BtaV2PlatformAgnosticCompilationTest
    @TestMetadata("js-ic-basic")
    fun inProcessAndDaemonIcCachesMatch(projectCreator: ProjectWithPolicyCreator, toolchains: KotlinToolchains) {
        assumeTrue(KotlinToolingVersion(toolchains.getCompilerVersion()) >= KotlinToolingVersion(2, 5, 20, "snapshot"))

        fun collectCaches(cachesDir: Path): Map<String, ByteArray> {
            if (!cachesDir.exists()) return emptyMap()
            return cachesDir.walk()
                .filter { it.isRegularFile() }
                .associate { cachesDir.relativize(it).toString() to it.readBytes() }
        }

        fun executeScenario(policy: ExecutionPolicy): Pair<Map<String, ByteArray>, Map<String, ByteArray>> {
            var libCaches: Map<String, ByteArray> = emptyMap()
            var appCaches: Map<String, ByteArray> = emptyMap()
            projectCreator(policy) {
                assumeFalse(this is MetadataProject || this is NativeProject)
                val libModule = module("js-ic-basic-lib")
                val appModule = module("js-ic-basic-app", dependencies = listOf(libModule))

                val libSources = libModule.sourcesDirectory.walk().filter { it.name.endsWith(".kt") }.toList()

                libModule.compileIncrementally(SourcesChanges.ToBeCalculated)
                appModule.compileIncrementally(SourcesChanges.ToBeCalculated)

                val modifiedFile = libSources.find { file -> file.name == "A.kt" } ?: error("No A.kt file in test project")
                modifiedFile.writeText(
                    """
                        class A {
                            val x = "a"
                        }
                    """.trimIndent()
                )

                libModule.compileIncrementally(SourcesChanges.ToBeCalculated) {
                    val expectedCompiledSources = setOf("A.kt", "useAInLibMain.kt")
                    assertCompiledSources(expectedCompiledSources)
                }
                appModule.compileIncrementally(SourcesChanges.Known(libModule.outputDirectory.walk().map(Path::toFile).toList(), emptyList())) {
                    val expectedCompiledSources = setOf("useAInAppMain.kt")
                    assertCompiledSources(expectedCompiledSources)
                }

                libCaches = collectCaches(libModule.icCachesDir)
                appCaches = collectCaches(appModule.icCachesDir)
            }
            return libCaches to appCaches
        }

        fun assertCachesMatch(
            inProcessCaches: Map<String, ByteArray>,
            daemonCaches: Map<String, ByteArray>,
            moduleDescription: String,
        ) {
            assertTrue(inProcessCaches.isNotEmpty(), "Expected $moduleDescription IC caches to not be empty")
            assertEquals(inProcessCaches.keys, daemonCaches.keys, "Mismatch in cache files for $moduleDescription")
            for (key in inProcessCaches.keys) {
                // 'last-build.bin' and 'build-history.bin' store build timestamps and therefore differ between separate runs
                if (key.endsWith("last-build.bin") || key.endsWith("build-history.bin")) {
                    assertEquals(
                        inProcessCaches[key]?.size,
                        daemonCaches[key]?.size,
                        "Mismatch in size of $moduleDescription cache file $key",
                    )
                    continue
                }
                assertArrayEquals(
                    inProcessCaches[key],
                    daemonCaches[key],
                    "Mismatch in $moduleDescription cache file $key",
                )
            }
        }

        val inProcessPolicy = toolchains.createInProcessExecutionPolicy()
        (val inProcessLibCaches = first, val inProcessAppCaches = second) = executeScenario(inProcessPolicy)

        workingDirectory.listDirectoryEntries().forEach {
            it.toFile().deleteRecursively()
        }

        val daemonPolicy = toolchains.daemonExecutionPolicy {
            val newUserDir = Path(".").listDirectoryEntries().first { it.isDirectory() }
            this[ExecutionPolicy.WithDaemon.JVM_ARGUMENTS] = listOf(
                "Duser.dir=${newUserDir.absolute()}"
            )
        }
        (val daemonLibCaches = first, val daemonAppCaches = second) = executeScenario(daemonPolicy)

        assertCachesMatch(inProcessLibCaches, daemonLibCaches, "libModule")
        assertCachesMatch(inProcessAppCaches, daemonAppCaches, "appModule")
    }

    @DisplayName("Basic snapshot-based IC setup works for Wasm project")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata("js-ic-basic")
    fun wasmBasicSnapshotIcWorks(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeWasmIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        runWasmBasicIcTest(strategyConfig, KlibIcMode.SNAPSHOT)
    }

    @DisplayName("Switching between history-based and snapshot-based IC for Wasm project rebuilds the module")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata("js-ic-basic")
    fun wasmIcModeSwitchRebuilds(strategyConfig: CompilerExecutionStrategyConfiguration) {
        strategyConfig.first.assumeWasmIsSupported()
        strategyConfig.first.assumeKlibSnapshottingIsSupported()

        wasmProject(strategyConfig) {
            val libModule = module("js-ic-basic-lib")
            val appModule = module("js-ic-basic-app", dependencies = listOf(libModule))
            val snapshotAppModule = appModule.withIcMode(KlibIcMode.SNAPSHOT)
            val noSourcesChanges = SourcesChanges.Known(emptyList(), emptyList())
            val allAppSources = setOf("useAInAppMain.kt", "DummyInAppMain.kt")

            libModule.compileIncrementally(SourcesChanges.ToBeCalculated)
            appModule.compileIncrementally(SourcesChanges.ToBeCalculated)

            snapshotAppModule.compileIncrementally(noSourcesChanges) {
                assertCompiledSources(allAppSources)
            }
            snapshotAppModule.compileIncrementally(noSourcesChanges) {
                assertCompiledSources(emptySet<String>())
            }

            appModule.compileIncrementally(noSourcesChanges) {
                assertCompiledSources(allAppSources)
            }
        }
    }

    private fun runWasmBasicIcTest(strategyConfig: CompilerExecutionStrategyConfiguration, icMode: KlibIcMode) {
        wasmProject(strategyConfig, icMode = icMode) {
            val libModule = module("js-ic-basic-lib")
            val appModule = module("js-ic-basic-app", dependencies = listOf(libModule))

            val libSources = libModule.sourcesDirectory.walk().filter { it.name.endsWith(".kt") }.toList()

            libModule.compileIncrementally(SourcesChanges.ToBeCalculated)
            appModule.compileIncrementally(SourcesChanges.ToBeCalculated)

            val modifiedFile = libSources.find { file -> file.name == "A.kt" } ?: error("No A.kt file in test project")
            modifiedFile.writeText(
                """
                    class A {
                        val x = "a"
                    }
                """.trimIndent()
            )
            libModule.compileIncrementally(SourcesChanges.ToBeCalculated) {
                val expectedCompiledSources = setOf("A.kt", "useAInLibMain.kt")
                assertCompiledSources(expectedCompiledSources)
            }
            val appSourcesChanges = when (icMode) {
                KlibIcMode.HISTORY -> SourcesChanges.Known(libModule.outputDirectory.walk().map(Path::toFile).toList(), emptyList())
                // the sources of the module are not changed, the change of the dependency is found through its snapshot
                KlibIcMode.SNAPSHOT -> SourcesChanges.Known(emptyList(), emptyList())
            }
            appModule.compileIncrementally(appSourcesChanges) {
                val expectedCompiledSources = setOf("useAInAppMain.kt")
                assertCompiledSources(expectedCompiledSources)
            }
            if (icMode == KlibIcMode.SNAPSHOT) {
                assertTrue(appModule.icCachesDir.resolve("shrunk-classpath-snapshot.bin").exists()) {
                    "The snapshot-based incremental compilation must save the shrunk dependency snapshot"
                }
            }
        }
    }

    @DisplayName("Removing a public declaration from a dependency recompiles and fails its dependent usages")
    @DefaultStrategyAndPlatformAgnosticScenarioTest
    @TestMetadata("ic-scenarios/removed-declaration/lib")
    fun removedDeclarationRecompilesDependents(scenario: ScenarioCreator) {
        scenario {
            val lib = module("ic-scenarios/removed-declaration/lib")
            val app = module(
                "ic-scenarios/removed-declaration/app",
                dependencies = listOf(lib),
            )

            lib.replaceFileWithVersion("api.kt", "remove-fun")

            lib.compile {
                assertCompiledSources("api.kt")
            }
            app.compile {
                expectFail()
                assertLogContainsPatterns(
                    LogLevel.ERROR,
                    ".*[Uu]nresolved reference.*removedApi.*".toRegex(RegexOption.DOT_MATCHES_ALL),
                )
            }
        }
    }

    private fun runMixedModuleTest(strategyConfig: CompilerExecutionStrategyConfiguration, useTrackedModules: Boolean) {
        jvmScenario(strategyConfig) {
            val compilerArgumentsConf: (JvmCompilationOperation.Builder) -> Unit = {
                it.compilerArguments[VERBOSE] = true
            }
            val module1 = if (useTrackedModules) {
                trackedModule("kotlin-java-mixed", compilationConfigAction = compilerArgumentsConf)
            } else {
                module("kotlin-java-mixed", compilationConfigAction = compilerArgumentsConf)
            }

            module1.replaceFileWithVersion("main.kt", "add-argument")
            module1.replaceFileWithVersion("apkg/AClass.java", "add-argument")
            module1.compile {
                assertCompiledSources("main.kt", "bpkg/BClass.kt")
                assertOutputs("bpkg/MainKt.class", "bpkg/BClass.class")
                if (strategyConfig.first.unwrap()::class.simpleName != "KotlinToolchainsV1Adapter") { // v1 is not producing some logs and that's expected
                    val count = if (useTrackedModules) {
                        1
                    } else {
                        2 // the second occurrence is in the SourcesChanges log line
                    }
                    assertLogContainsSubstringExactlyTimes(LogLevel.DEBUG, "AClass.java", count) // no duplication of java sources
                }
            }
        }
    }

    private fun runMultiModuleTest(scenario: ScenarioCreator, useTrackedModules: Boolean) {
        scenario {
            assumeFalse(
                KotlinToolingVersion(kotlinToolchains.getCompilerVersion()) == KotlinToolingVersion("2.2.21") && OS.MAC.isCurrentOs,
                "Known failure on Mac with 2.2.21"
            )
            if (useTrackedModules) {
                assumeTrue(
                    KotlinToolingVersion(kotlinToolchains.getCompilerVersion()) >= KotlinToolingVersion(2, 1, 20, "Beta1"),
                    "Internal tracking is supported only since Kotlin 2.1.20-Beta1: KT-70556, the current version is ${kotlinToolchains.getCompilerVersion()}"
                )
            }
            val module1 = if (useTrackedModules) {
                trackedModule("basic-multimodule-project/module-1")
            } else {
                module("basic-multimodule-project/module-1")
            }

            val module2 = if (useTrackedModules) {
                trackedModule("basic-multimodule-project/module-2", listOf(module1))
            } else {
                module("basic-multimodule-project/module-2", listOf(module1))
            }

            module1.createPredefinedFile("secret.kt", "new-file")
            module1.replaceFileWithVersion("bar.kt", "add-default-argument")
            module1.deleteFile("baz.kt")
            module1.compile {
                assertCompiledSources("secret.kt", "bar.kt")
                if (this is JvmCompilationOperation.Builder) {
                    // SecretKt is added, BazKt is removed
                    assertOutputs("SecretKt.class", "Bar.class", "FooKt.class")
                }
            }
            module2.compile {
                assertCompiledSources("b.kt")
                assertNoOutputSetChanges()
            }
        }
    }
}
