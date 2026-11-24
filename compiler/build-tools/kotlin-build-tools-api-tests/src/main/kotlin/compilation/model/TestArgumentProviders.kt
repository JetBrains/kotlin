/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.buildtools.tests.compilation.model

import org.jetbrains.kotlin.buildtools.api.*
import org.jetbrains.kotlin.buildtools.api.nativeImageDaemonExecutionPolicy
import org.jetbrains.kotlin.buildtools.tests.compilation.BaseCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.Scenario
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jsScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.jvmScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.scenario.wasmScenario
import org.jetbrains.kotlin.buildtools.tests.compilation.util.btaClassloader
import org.jetbrains.kotlin.buildtools.tests.compilation.util.isKotlinNativeCompilerAvailable
import org.jetbrains.kotlin.buildtools.tests.compilation.util.isNativeImageDistAvailable
import org.jetbrains.kotlin.buildtools.tests.compilation.util.nativeImageDistPath
import org.jetbrains.kotlin.buildtools.tests.compilation.util.unwrap
import org.jetbrains.kotlin.testFederation.testFederationAllTestsRequested
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.jetbrains.kotlin.tooling.core.toKotlinVersion
import org.junit.jupiter.api.Named
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.api.extension.ExtensionContext
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.ArgumentsProvider
import org.junit.jupiter.params.support.ParameterDeclarations
import java.net.URL
import java.util.*
import java.util.stream.Stream

class BtaV2StrategyAgnosticCompilationTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<out Arguments> {
        return namedStrategyArguments().map { Arguments.of(it) }.stream()
    }

    companion object {
        fun namedStrategyArguments(): List<Named<Pair<KotlinToolchains, ExecutionPolicy>>> {
            val kotlinToolchains = KotlinToolchains.loadImplementation(btaClassloader)
            val v2Args: List<Named<Pair<KotlinToolchains, ExecutionPolicy>>> = buildList {
                add(
                    named(
                        "[v2][${kotlinToolchains.getCompilerVersion()}][in-process]",
                        kotlinToolchains to kotlinToolchains.createInProcessExecutionPolicy()
                    )
                )
                add(
                    named(
                        "[v2][${kotlinToolchains.getCompilerVersion()}][daemon]",
                        kotlinToolchains to kotlinToolchains.daemonExecutionPolicyBuilder().build()
                    )
                )

                if (kotlinToolchains.supportsNativeImageDaemonExecutionPolicy()) {
                    add(
                        named(
                            "[v2][${kotlinToolchains.getCompilerVersion()}][native-image-daemon]",
                            kotlinToolchains to kotlinToolchains.nativeImageDaemonExecutionPolicy(nativeImageDistPath)
                        )
                    )
                }
            }

            return v2Args
        }
    }
}

class BtaV2JpsStrategyAgnosticCompilationTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<out Arguments> {
        return BtaV2StrategyAgnosticCompilationTestArgumentProvider.namedStrategyArguments()
            .map { Arguments.of(it) }
            .stream()
    }
}

class BtaV2StrategyAndPlatformAgnosticCompilationTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<out Arguments> {
        return namedStrategyArguments().map { Arguments.of(it) }.stream()
    }

    companion object {
        fun namedStrategyArguments(): List<Named<ProjectCreator>> {
            return BtaV2StrategyAgnosticCompilationTestArgumentProvider.namedStrategyArguments().flatMap { strategy ->
                val toolchain = strategy.payload.first
                val policy = strategy.payload.second
                BtaV2PlatformAgnosticCompilationTestArgumentProvider.projectWithPolicyCreators(toolchain, strategy.name)
                    .map { platform ->
                        named(platform.name) { baseTest: BaseCompilationTest, testAction: ProjectAction ->
                            platform.payload(baseTest, policy, testAction)
                        }
                    }
            }
        }
    }
}

class DefaultStrategyAgnosticCompilationTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<Arguments> =
        namedStrategyProviders().map { Arguments.of(named(it.name, it.payload())) }.stream()

    companion object {
        fun namedStrategyProviders(): List<Named<() -> Pair<KotlinToolchains, ExecutionPolicy>>> {
            return BtaVersionsCompilationTestArgumentProvider.namedToolchainProviders().flatMap { namedArgument ->
                listOfNotNull(
                    named(
                        "${namedArgument.name}[in-process]"
                    ) {
                        namedArgument.payload().let { it to it.createInProcessExecutionPolicy() }
                    },

                    // We do not test the daemon when unless the AllTests subset is requested
                    if (testFederationAllTestsRequested) {
                        named(
                            "${namedArgument.name}[daemon]"
                        ) {
                            namedArgument.payload().let { it to it.daemonExecutionPolicy() }
                        }
                    } else null,

                    if (testFederationAllTestsRequested && isNativeImageDistAvailable && namedArgument.payload()
                            .supportsNativeImageDaemonExecutionPolicy()
                    ) {
                        named(
                            "${namedArgument.name}[native-image-daemon]"
                        ) {
                            namedArgument.payload().let { it to it.nativeImageDaemonExecutionPolicy(nativeImageDistPath) }
                        }
                    } else null,
                )
            }
        }
    }
}

/**
 * Fans out over every platform BTAv2 supports without fixing an
 * execution policy. Each argument is a [ProjectWithPolicyCreator] plus the [KotlinToolchains]; the test chooses the policy
 * itself (e.g. in-process) via the toolchain and passes it to the opener.
 */
class BtaV2PlatformAgnosticCompilationTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<out Arguments> {
        val toolchain = KotlinToolchains.loadImplementation(btaClassloader)
        return projectWithPolicyCreators(toolchain, "[v2][${toolchain.getCompilerVersion()}]")
            .map { Arguments.of(it, toolchain) }.stream()
    }

    companion object {
        fun projectWithPolicyCreators(toolchain: KotlinToolchains, labelPrefix: String): List<Named<ProjectWithPolicyCreator>> {
            return listOfNotNull(
                named("$labelPrefix[JVM]") { baseTest: BaseCompilationTest, policy: ExecutionPolicy, action: ProjectAction ->
                    baseTest.jvmProject(toolchain, policy, action)
                },
                *(if (toolchain.supportsJs()) {
                    toolchain.klibIcModes().map { icMode ->
                        named("$labelPrefix[JS]${icMode.label}") { baseTest: BaseCompilationTest, policy: ExecutionPolicy, action: ProjectAction ->
                            baseTest.jsProject(toolchain, policy, icMode = icMode, action = action)
                        }
                    }
                } else emptyList()).toTypedArray(),
                *(if (toolchain.supportsWasm()) {
                    toolchain.klibIcModes().map { icMode ->
                        named("$labelPrefix[Wasm]${icMode.label}") { baseTest: BaseCompilationTest, policy: ExecutionPolicy, action: ProjectAction ->
                            baseTest.wasmProject(toolchain, policy, icMode, action)
                        }
                    }
                } else emptyList()).toTypedArray(),
                if (toolchain.supportsMetadata()) named("$labelPrefix[Metadata]") { baseTest: BaseCompilationTest, policy: ExecutionPolicy, action: ProjectAction ->
                    baseTest.metadataProject(toolchain, policy, action)
                } else null,
                if (toolchain.supportsNative()) named("$labelPrefix[Native]") { baseTest: BaseCompilationTest, policy: ExecutionPolicy, action: ProjectAction ->
                    baseTest.nativeProject(toolchain, policy, action)
                } else null,
            )
        }
    }
}

class DefaultStrategyAndPlatformAgnosticProjectTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<Arguments> =
        namedProjectProviders().map { Arguments.of(named(it.name, it.payload())) }.stream()

    companion object {
        fun namedProjectProviders(): List<Named<() -> ProjectCreator>> {
            return DefaultStrategyAgnosticCompilationTestArgumentProvider.namedStrategyProviders()
                .flatMap { executionStrategyConfiguration ->
                    val temporaryKotlinToolchains = executionStrategyConfiguration.payload().first
                    listOfNotNull(
                        named(
                            "${executionStrategyConfiguration.name}[JVM]"
                        ) {
                            { baseTest: BaseCompilationTest, testAction: ProjectAction ->
                                baseTest.jvmProject(executionStrategyConfiguration.payload(), testAction)
                            }
                        },
                        *(if (temporaryKotlinToolchains.supportsJs()) {
                            temporaryKotlinToolchains.klibIcModes().map { icMode ->
                                named(
                                    "${executionStrategyConfiguration.name}[JS]${icMode.label}"
                                ) {
                                    { baseTest: BaseCompilationTest, testAction: ProjectAction ->
                                        baseTest.jsProject(executionStrategyConfiguration.payload(), icMode = icMode, action = testAction)
                                    }
                                }
                            }
                        } else emptyList()).toTypedArray(),
                        *(if (temporaryKotlinToolchains.supportsWasm()) {
                            temporaryKotlinToolchains.klibIcModes().map { icMode ->
                                named(
                                    "${executionStrategyConfiguration.name}[Wasm]${icMode.label}"
                                ) {
                                    { baseTest: BaseCompilationTest, testAction: ProjectAction ->
                                        baseTest.wasmProject(executionStrategyConfiguration.payload(), icMode, testAction)
                                    }
                                }
                            }
                        } else emptyList()).toTypedArray(),
                        if (temporaryKotlinToolchains.supportsMetadata()) {
                            named(
                                "${executionStrategyConfiguration.name}[Metadata]"
                            ) {
                                { baseTest: BaseCompilationTest, testAction: ProjectAction ->
                                    baseTest.metadataProject(executionStrategyConfiguration.payload(), testAction)
                                }
                            }
                        } else null,
                        // Kotlin/Native compilation is not supported via the daemon yet, so only the in-process variants get [Native]
                        if (temporaryKotlinToolchains.supportsNative() && executionStrategyConfiguration.payload().second is ExecutionPolicy.InProcess) {
                            named(
                                "${executionStrategyConfiguration.name}[Native]"
                            ) {
                                { baseTest: BaseCompilationTest, testAction: ProjectAction ->
                                    baseTest.nativeProject(executionStrategyConfiguration.payload(), testAction)
                                }
                            }
                        } else null,
                    )
                }
        }
    }
}

class DefaultStrategyAndPlatformAgnosticScenarioTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<out Arguments> =
        namedScenarioProviders().map { Arguments.of(named(it.name, it.payload())) }.stream()

    companion object {
        fun namedScenarioProviders(): List<Named<() -> ScenarioCreator>> {
            return DefaultStrategyAgnosticCompilationTestArgumentProvider.namedStrategyProviders()
                .flatMap { executionStrategyConfiguration ->
                    val temporaryKotlinToolchains = executionStrategyConfiguration.payload().first

                    listOfNotNull(
                        named(
                            "${executionStrategyConfiguration.name}[JVM]"
                        ) {
                            { baseTest: BaseCompilationTest, testAction: ScenarioAction ->
                                baseTest.jvmScenario(executionStrategyConfiguration.payload(), testAction)
                            }
                        },
                        *(if (temporaryKotlinToolchains.supportsJs()) {
                            temporaryKotlinToolchains.klibIcModes().map { icMode ->
                                named(
                                    "${executionStrategyConfiguration.name}[JS]${icMode.label}"
                                ) {
                                    { baseTest: BaseCompilationTest, testAction: ScenarioAction ->
                                        baseTest.jsScenario(executionStrategyConfiguration.payload(), icMode, testAction)
                                    }
                                }
                            }
                        } else emptyList()).toTypedArray(),
                        *(if (temporaryKotlinToolchains.supportsWasm()) {
                            temporaryKotlinToolchains.klibIcModes().map { icMode ->
                                named(
                                    "${executionStrategyConfiguration.name}[Wasm]${icMode.label}"
                                ) {
                                    { baseTest: BaseCompilationTest, testAction: ScenarioAction ->
                                        baseTest.wasmScenario(executionStrategyConfiguration.payload(), icMode, testAction)
                                    }
                                }
                            }
                        } else emptyList()).toTypedArray(),
                    )
                }
        }
    }
}

class BtaVersionsCompilationTestArgumentProvider : ArgumentsProvider {
    override fun provideArguments(parameters: ParameterDeclarations, context: ExtensionContext): Stream<Arguments> =
        namedToolchainProviders().map { Arguments.of(named(it.name, it.payload())) }.stream()

    companion object {
        fun namedToolchainProviders(): List<Named<() -> KotlinToolchains>> {
            return buildList {
                val kotlinToolchainsProvider = { KotlinToolchains.loadImplementation(btaClassloader) }
                val temporaryKotlinToolchains = kotlinToolchainsProvider()
                val version = temporaryKotlinToolchains.getCompilerVersion()

                val kotlinToolchainV1Adapter =
                    if (KotlinToolingVersion(version) < KotlinToolingVersion(2, 4, 0, null)) {
                        { KotlinToolchains.loadImplementation(btaClassloader.withoutV2Implementation()) }
                    } else null
                if (kotlinToolchainV1Adapter != null) {
                    add(
                        named("[v1][$version]", kotlinToolchainV1Adapter)
                    )
                }
                if (kotlinToolchainV1Adapter == null || kotlinToolchainV1Adapter().unwrap()::class != temporaryKotlinToolchains.unwrap()::class) {
                    add(
                        named("[v2][$version]", kotlinToolchainsProvider)
                    )
                }
            }
        }
    }
}

private fun ClassLoader.withoutV2Implementation(): ClassLoader = object : ClassLoader(this) {
    override fun getResources(name: String): Enumeration<URL> =
        if (name == "META-INF/services/${KotlinToolchains::class.java.name}") Collections.emptyEnumeration() else super.getResources(name)
}

typealias ProjectCreator = BaseCompilationTest.(ProjectAction) -> Unit
typealias ProjectWithPolicyCreator = BaseCompilationTest.(ExecutionPolicy, ProjectAction) -> Unit
typealias ProjectAction = AbstractProject<out BaseCompilationOperation, out BaseCompilationOperation.Builder, out BaseIncrementalCompilationConfiguration.Builder>.() -> Unit

typealias ScenarioCreator = BaseCompilationTest.(ScenarioAction) -> Unit
typealias ScenarioAction = Scenario<out BaseCompilationOperation.Builder, out BaseIncrementalCompilationConfiguration.Builder>.() -> Unit

/**
 * The incremental compilation modes that the platform-agnostic tests run a klib-producing platform in.
 */
private fun KotlinToolchains.klibIcModes(): List<KlibIcMode> =
    if (isKlibSnapshottingSupported()) KlibIcMode.entries else listOf(KlibIcMode.HISTORY)

private val KlibIcMode.label: String
    get() = "[${name.lowercase()}]"

fun KotlinToolchains.supportsJs() = KotlinToolingVersion(getCompilerVersion()).toKotlinVersion() >= KotlinVersion(2, 4, 20)
fun KotlinToolchains.supportsWasm() = KotlinToolingVersion(getCompilerVersion()).toKotlinVersion() >= KotlinVersion(2, 4, 20)
fun KotlinToolchains.supportsMetadata() = KotlinToolingVersion(getCompilerVersion()).toKotlinVersion() >= KotlinVersion(2, 4, 20)

/**
 * Kotlin/Native is only included when the Kotlin/Native compiler is on the classpath of the implementation under test,
 * see [isKotlinNativeCompilerAvailable].
 */
fun KotlinToolchains.supportsNative() =
    KotlinToolingVersion(getCompilerVersion()).toKotlinVersion() >= KotlinVersion(2, 5, 20) && isKotlinNativeCompilerAvailable

/**
 * The native image daemon execution policy is only included when the native image distribution is available,
 * see [isNativeImageDistAvailable].
 */
fun KotlinToolchains.supportsNativeImageDaemonExecutionPolicy() =
    KotlinToolingVersion(getCompilerVersion()) >= KotlinToolingVersion(2, 5, 20, "snapshot") && isNativeImageDistAvailable
