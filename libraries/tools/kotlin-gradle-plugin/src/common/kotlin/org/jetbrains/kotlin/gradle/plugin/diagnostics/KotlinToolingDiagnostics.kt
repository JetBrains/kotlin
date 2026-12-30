/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.plugin.diagnostics

import org.gradle.api.Project
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.buildtools.api.DeprecatedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.RemovedCompilerArgument
import org.jetbrains.kotlin.buildtools.api.abi.KlibTargetType
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinBrowserBundler
import org.jetbrains.kotlin.gradle.dsl.KotlinSourceSetConvention.isAccessedByKotlinSourceSetConventionAt
import org.jetbrains.kotlin.gradle.internal.properties.NativeProperties
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.Companion.KOTLIN_SUPPRESS_GRADLE_PLUGIN_WARNINGS_PROPERTY
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_ALLOW_INCOMPLETE_KOTLIN_ARCHIVE_PUBLICATION
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_INTERNAL_ALLOW_MULTIPLATFORM_PUBLICATIONS_ON_UNSUPPORTED_HOST
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_MPP_APPLY_DEFAULT_HIERARCHY_TEMPLATE
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_ENABLE_KLIBS_CROSSCOMPILATION
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider.PropertyNames.KOTLIN_NATIVE_IGNORE_DISABLED_TARGETS
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics.CompilationDependenciesPair.Companion.toFormattedString
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnosticsSeverity.*
import org.jetbrains.kotlin.gradle.plugin.diagnostics.checkers.NpmDependencyInGradleScopeUsage
import org.jetbrains.kotlin.gradle.plugin.diagnostics.checkers.UnresolvedKmpDependency.ResolvedVariant
import org.jetbrains.kotlin.gradle.plugin.diagnostics.checkers.UnresolvedKmpDependency.UnresolvedComponent
import org.jetbrains.kotlin.gradle.plugin.internal.KOTLIN_ECOSYSTEM_PLUGIN_ID
import org.jetbrains.kotlin.gradle.targets.jvm.JAVA_TEST_FIXTURES_PLUGIN_ID
import org.jetbrains.kotlin.gradle.targets.wasm.WasmCompilationMode
import org.jetbrains.kotlin.gradle.utils.appendLine
import org.jetbrains.kotlin.gradle.utils.prettyName
import org.jetbrains.kotlin.konan.target.Family
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.tooling.core.KotlinToolingVersion
import org.jetbrains.kotlin.util.removeSuffixIfPresent
import org.jetbrains.kotlin.utils.addToStdlib.flatGroupBy
import java.io.File
import java.net.URI
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.KotlinVersion as StdlibKotlinVersion

internal object KotlinToolingDiagnostics {
    /*
     * Configuration-time diagnostics.
     * They are reported through KotlinToolingDiagnosticsCollector with a ToolingDiagnosticsContext, for example with Project.reportDiagnostic.
     */

    /**
     * This diagnostic is suppressed in kotlin-test and kotlin-stdlib.
     * We should migrate the stdlib and kotlin-test from deprecated flags and then completely remove the support.
     * ETA: 2.0-M1
     *
     * P.s. Some tests also suppress this diagnostic -- these tests should be removed together with the flags support
     */
    object PreHMPPFlagsError : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(usedDeprecatedFlags: List<String>) = build {
            title("Deprecated Kotlin Multiplatform Properties")
                .description {
                    """
                    The following properties are obsolete and no longer supported:
                    ${usedDeprecatedFlags.joinToString()}
                    """.trimIndent()
                }
                .solution {
                    "Please remove the deprecated properties from the project."
                }
                .documentationLink(URI("https://kotlinlang.org/docs/multiplatform-compatibility-guide.html#deprecate-hmpp-properties")) { url ->
                    "Read the details here: $url"
                }
        }
    }

    object PartiallyResolvedKmpDependencies : ConfigurationTimeDiagnosticFactory(STRONG_WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_GRAPH_RESOLUTION) {
        data class UnresolvedKmpDependency(
            val displayName: String,
            var resolvedMetadataComponentIdentifier: ComponentIdentifier?,
            val unresolvedComponents: List<UnresolvedComponent>,
            val resolvedVariants: List<ResolvedVariant>,
        ) {
            val allTargets: List<String> = (unresolvedComponents.map { it.targetName } + resolvedVariants.map { it.targetName })
        }

        fun failureMessage(
            sourceSetName: String,
            unresolvedDependency: UnresolvedKmpDependency,
            isInfoLoggingEnabled: Boolean,
            emitAdditionalInformationInEachFailure: Boolean,
        ): String = buildString {
            appendLine("Couldn't resolve dependency '${unresolvedDependency.displayName}' in '${sourceSetName}' for all target platforms.")
            appendLine("The dependency should target platforms: ${unresolvedDependency.allTargets.sorted()}")
            appendLine("Unresolved platforms: ${unresolvedDependency.unresolvedComponents.map { it.targetName }.sorted()}")
            if (emitAdditionalInformationInEachFailure) {
                appendLine()
                appendLine(solution)
            }
            if (isInfoLoggingEnabled) {
                appendLine()
                appendLine("Detailed log:")
                appendLine("Dependency '${unresolvedDependency.displayName}':")
                appendLine("Unresolved platforms:".prependIndent(" ".repeat(2)))
                unresolvedDependency.unresolvedComponents.forEach {
                    appendLine(
                        "Compilation ${it.compilationName} resolved configuration '${it.configurationName}' with resolution failure: ${it.failureDescription}".prependIndent(
                            " ".repeat(4)
                        )
                    )
                }
                if (unresolvedDependency.resolvedVariants.isNotEmpty()) {
                    appendLine("Resolved platforms:".prependIndent(" ".repeat(2)))
                    unresolvedDependency.resolvedVariants.forEach {
                        appendLine(
                            "Compilation ${it.compilationName} resolved configuration '${it.configurationName}' with variant: ${it.variant}".prependIndent(
                                " ".repeat(4)
                            )
                        )
                    }
                }
            } else if (emitAdditionalInformationInEachFailure) {
                appendLine()
                appendLine(extendedDetailsLogInInfo)
            }
        }

        operator fun invoke(
            sourceSetName: String,
            unresolvedDependencies: List<UnresolvedKmpDependency>,
        ) =
            build {
                title("KMP Dependencies Resolution Failure")
                    .descriptionBuilder {
                        buildString {
                            appendLine("Source set '${sourceSetName}' couldn't resolve dependencies for all target platforms")
                            unresolvedDependencies.forEach {
                                appendLine(
                                    failureMessage(
                                        sourceSetName = sourceSetName,
                                        unresolvedDependency = it,
                                        isInfoLoggingEnabled = isInfoLoggingEnabled,
                                        emitAdditionalInformationInEachFailure = false,
                                    )
                                )
                                appendLine()
                            }
                            if (!isInfoLoggingEnabled) {
                                appendLine(extendedDetailsLogInInfo)
                                appendLine()
                            }
                        }
                    }
                    .solution(solution)
            }

        private val isInfoLoggingEnabled
            get() = org.slf4j.LoggerFactory.getLogger(PartiallyResolvedKmpDependencies::class.java).isInfoEnabled

        private val solution: String
            get() = "Make sure you are using a dependency that targets all required platforms or move your dependency and relevant code to a more applicable source set: https://kotl.in/57b2-source-set-dependencies"

        val extendedDetailsLogInInfo: String
            get() = "Run the build with '--info' for more details."
    }

    internal object PublishingDisabledOnUnsupportedHost : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke(projectName: String, hostName: String, supportedHosts: List<String>) =
            build {
                val supportedHostsList = supportedHosts
                    .sorted()
                    .joinToString(separator = "\n* ", prefix = "* ")

                title("Kotlin Multiplatform publishing is disabled")
                    .description(
                        """
                        |The Kotlin/Native compiler does not support your current host platform: $hostName.
                        |Consequently, publishing for project '$projectName' has been disabled to prevent incomplete artifacts.
                        |
                        |Compilation and publication of Kotlin/Native targets is only possible on the following host platforms:
                        |$supportedHostsList
                        """.trimMargin()
                    )
                    .solutions {
                        listOf(
                            "Run the publish task on one of the supported host platforms (listed above).",
                            "If using a CI/CD service, ensure the agent runs a supported OS (e.g., a Linux x86_64 agent).",
                            "To force publishing (only for non-native targets), add '$KOTLIN_INTERNAL_ALLOW_MULTIPLATFORM_PUBLICATIONS_ON_UNSUPPORTED_HOST=true' to your Gradle properties."
                        )
                    }
                    .documentationLink(URI("https://kotlinlang.org/docs/native-target-support.html"))
            }
    }

    internal object NativeHostNotSupportedError : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(platform: String, supportedHosts: List<String>) =
            build {
                val supportedHostsList = supportedHosts
                    .sorted()
                    .joinToString(separator = "\n* ", prefix = "* ")

                title("The host platform is not supported by Kotlin/Native")
                    .description(
                        """
                        |The Kotlin/Native compiler does not support your current host platform: $platform.
                        |
                        |Compilation of Kotlin/Native targets is only possible on the following host platforms:
                        |$supportedHostsList
                        |
                        |Your platform is not on this list, so the Kotlin/Native compiler cannot be executed.
                        """.trimMargin()
                    )
                    .solutions {
                        listOf(
                            "Run your build on one of the supported host platforms (listed above).",
                            "If using a CI/CD service, configure your build pipeline to use a supported runner (e.g., a Linux x86_64 agent)."
                        )
                    }
                    .documentationLink(URI("https://kotlinlang.org/docs/native-target-support.html"))
            }
    }

    object CrossCompilationWithCinterops : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.COMPILATION_KOTLIN) {
        operator fun invoke(projectName: String, target: String, interops: List<String>, hostname: String) =
            build {
                title("Cross Compilation with Cinterop Not Supported")
                    .description {
                        """
                    In project '$projectName', cross compilation to target '$target' has been disabled because it contains cinterops: '${
                            interops.joinToString(
                                "', '"
                            )
                        }' which cannot be processed on host '$hostname'.
                    Cinterop libraries require platform-specific native toolchains that aren't available on the current host system.
                    """.trimIndent()
                    }
                    .solutions {
                        listOf(
                            "Remove the cinterop dependencies '${interops.joinToString("', '")}' from target '$target'",
                            "Build on a compatible host platform for this target/cinterop combination",
                            "To disable klib cross compilation entirely, add '$KOTLIN_NATIVE_ENABLE_KLIBS_CROSSCOMPILATION=false' to your Gradle properties"
                        )
                    }
            }
    }

    internal object IncompatibleBinaryConfiguration : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PACKAGING_NATIVE_LINKING) {
        operator fun invoke(projectPath: String, binaryName: String, debuggable: Boolean, optimized: Boolean) =
            build(
                builder = incompatibleBinaryConfigurationDiagnostic(
                    binaryName = binaryName,
                    debuggable = debuggable,
                    optimized = optimized,
                    contextDescription = "in project '$projectPath'",
                    contextSolution = "in project '$projectPath'"
                )
            )
    }

    /**
     * Builds the common message of [IncompatibleBinaryConfiguration] and [IncompatibleBinaryTaskConfiguration]
     * using context-specific phrases.
     *
     * @param binaryName The name of the binary.
     * @param debuggable The 'debuggable' status.
     * @param optimized The 'optimized' status.
     * @param contextDescription A phrase describing the context (e.g., "in project '...'").
     * @param contextSolution A phrase for the solution (e.g., "in project '...'" or "(... affecting task '...')").
     */
    private fun incompatibleBinaryConfigurationDiagnostic(
        binaryName: String,
        debuggable: Boolean,
        optimized: Boolean,
        contextDescription: String,
        contextSolution: String,
    ): ToolingDiagnostics.TitleStep.() -> ToolingDiagnostics.NoOpStep = {
        title("Incompatible Binary Configuration")
            .description {
                when {
                    debuggable && optimized -> {
                        """
                    Binary '$binaryName' $contextDescription has incompatible configuration: debuggable=true and optimized=true.
                    This configuration is not recommended. Optimization significantly increases compile time
                    and makes debugging difficult, which defeats the purpose of a debuggable build.
                    """.trimIndent()
                    }
                    else -> { // !debuggable && !optimized
                        """
                    Binary '$binaryName' $contextDescription has incompatible configuration: debuggable=false and optimized=false.
                    This build is not optimized, which will result in poor runtime performance (like a debug build),
                    but it also lacks debug symbols, making it unsuitable for debugging.
                    This configuration is not recommended for either development or production use.
                    """.trimIndent()
                    }
                }
            }
            .solutions {
                when {
                    debuggable && optimized -> {
                        listOf(
                            "Set 'optimized = false' for binary '$binaryName' $contextSolution to create a standard debug build.",
                            "If optimization is required, use a release build (debuggable=false, optimized=true)."
                        )
                    }
                    else -> { // !debuggable && !optimized
                        listOf(
                            "Set 'optimized = true' for binary '$binaryName' $contextSolution to create a standard release build.",
                            "Set 'debuggable = true' for binary '$binaryName' $contextSolution to create a standard debug build."
                        )
                    }
                }
            }
    }

    object DeprecatedKotlinNativeTargetsDiagnostic : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.OTHERS_DEPRECATION) {
        operator fun invoke(usedTargetIds: List<String>) = buildDiagnostic(
            title = "Deprecated Kotlin/Native Targets",
            description = "The following removed Kotlin/Native targets were used in the project: ${usedTargetIds.joinToString()}",
            solution = "Please update the project to use the new Kotlin/Native targets."
        )
    }

    object DeprecatedNativeHostDiagnostic : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(hostName: String) = build {
            title("Deprecated Kotlin/Native Host")
                .description {
                    "The current host platform '$hostName' is deprecated and will be removed in a future Kotlin release. " +
                            "The Kotlin/Native compiler will no longer be distributed for this host."
                }
                .solution("Migrate your build to a non-deprecated supported host platform for Kotlin/Native.")
                .documentationLink(URI("https://kotl.in/native-targets-tiers")) { url ->
                    "Learn more about Kotlin/Native target support and migration: $url"
                }
        }
    }

    object InvalidKotlinNativeMaxWorkers : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        fun gradleProperty(propertyName: String, value: String) = buildDiagnostic(
            title = "Invalid Kotlin/Native Max Workers Value",
            description = "Gradle property '$propertyName' has the invalid value '$value'.",
            solution = "Set '$propertyName' to a positive integer in gradle.properties or with the -P command-line option."
        )

        fun settingsDsl(dslName: String, value: Int) = buildDiagnostic(
            title = "Invalid Kotlin/Native Max Workers Value",
            description = "Settings DSL value 'kotlin { native { $dslName } }' is invalid: $value.",
            solution = "Set '$dslName' to a positive integer in settings.gradle(.kts)."
        )
    }

    object CommonMainOrTestWithDependsOnDiagnostic : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(suffix: String) = buildDiagnostic(
            title = "Invalid `dependsOn` Configuration in Common Source Set",
            description = "common$suffix can't declare dependsOn on other source sets",
            solution = "Please remove the `dependsOn` configuration from the common$suffix source set"
        )
    }

    object NativeStdlibIsMissingDiagnostic : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(changedKotlinNativeHomeProperty: String?) = build {
            title("Missing Kotlin/Native Standard Library")
                .description {
                    "The Kotlin/Native distribution used in this build does not provide the standard library."
                }
                .solution {
                    if (changedKotlinNativeHomeProperty != null) {
                        "Make sure that the '$changedKotlinNativeHomeProperty' property points to a valid Kotlin/Native distribution."
                    } else {
                        "Make sure the Kotlin/Native distribution is installed and provides the standard library."
                    }
                }
        }
    }

    object MavenPublicationIgnoredForTargetInKotlinArchive : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke(targetName: String, trace: Throwable) = build(throwable = trace) {
            title("Target Maven Publication Configuration Is Ignored")
                .description(
                    """
                            |Target '$targetName' is published as part of Kotlin archive (.kar). 
                            |Kotlin Gradle Plugin does not create a dedicated Maven publication for this target.
                            |The 'mavenPublication {}' call for this target has no effect. 
                            """.trimMargin()
                )
                .solution("Configure the root 'kotlinMultiplatform' publication, or remove the 'mavenPublication {}' call.")
        }
    }

    /**
     * Configuration-time counterpart of [UnsupportedKotlinArchiveUsage], reported during IDE dependency resolution.
     */
    object UnsupportedKotlinArchiveUsageAtConfiguration : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_ARTIFACT_RESOLUTION) {
        override val id: String = UnsupportedKotlinArchiveUsage.id

        operator fun invoke(
            libraries: Collection<File>,
            resolvedByMavenCoordinates: String? = null,
        ) = build(
            idSuffix = unsupportedKotlinArchiveUsageIdSuffix(libraries, resolvedByMavenCoordinates),
            builder = unsupportedKotlinArchiveUsageDiagnostic(libraries, resolvedByMavenCoordinates),
        )
    }

    /* Reporting the diagnostic only once per build requires a good 'id' including the params as input */
    private fun unsupportedKotlinArchiveUsageIdSuffix(libraries: Collection<File>, resolvedByMavenCoordinates: String?): String {
        var idHash = resolvedByMavenCoordinates.hashCode()
        libraries.forEach { path ->
            idHash = 31 * idHash + path.path.hashCode()
        }
        return idHash.toString()
    }

    private fun unsupportedKotlinArchiveUsageDiagnostic(
        libraries: Collection<File>,
        resolvedByMavenCoordinates: String?,
    ): ToolingDiagnostics.TitleStep.() -> ToolingDiagnostics.NoOpStep = {
        title("Unsupported Kotlin Archive (.kar) used")
            .description(buildString {
                appendLine("${libraries.size} use(s) the '.kar' format, which is not supported by this version of Kotlin.")
                if (resolvedByMavenCoordinates != null) {
                    appendLine("Resolved by: '$resolvedByMavenCoordinates'")
                }

                libraries.forEach { library ->
                    appendLine("  - ${library.path}")
                }
            })
            .solution("Upgrade Kotlin or downgrade the associated dependency")
            .documentationLink(URI("https://kotl.in/kar"))
    }

    object NewNativeVersionDiagnostic : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(nativeVersion: KotlinToolingVersion?, kotlinVersion: KotlinToolingVersion) = build {
            title("Kotlin/Native and Kotlin Versions Incompatible")
                .description {
                    "'$nativeVersion' Kotlin/Native is being used with an older '$kotlinVersion' Kotlin."
                }
                .solution {
                    "Please adjust versions to avoid incompatibilities."
                }
        }
    }

    object OldNativeVersionDiagnostic : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(nativeVersion: KotlinToolingVersion?, kotlinVersion: KotlinToolingVersion) = build {
            title("Kotlin/Native and Kotlin Versions Incompatible")
                .description {
                    "'$nativeVersion' Kotlin/Native is being used with an newer '$kotlinVersion' Kotlin."
                }
                .solution {
                    "Please adjust versions to avoid incompatibilities."
                }
        }
    }

    object DeprecatedJvmWithJavaPresetDiagnostic : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke() = build {
            title("Deprecated 'jvmWithJava' Preset")
                .description {
                    """
                    The 'jvmWithJava' preset is deprecated and will be removed soon.
                    Please use an ordinary JVM target with Java support:
                    ```
                    kotlin {
                        jvm {
                            withJava()
                        }
                    }
                    ```
                    After this change, please move the Java sources to the Kotlin source set directories.
                    For example, if the JVM target is given the default name 'jvm':
                     * instead of 'src/main/java', use 'src/jvmMain/java'
                     * instead of 'src/test/java', use 'src/jvmTest/java'
                    """.trimIndent()
                }
                .solution {
                    "Please migrate to the new JVM target with Java support."
                }
        }
    }

    object UnusedSourceSetsWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(sourceSetNames: Collection<String>) = build {
            title("Unused Kotlin Source Sets")
                .description {
                    if (sourceSetNames.size == 1) {
                        "The Kotlin source set ${sourceSetNames.single()} was configured but not added to any Kotlin compilation.\n"
                    } else {
                        val sourceSetNamesString = sourceSetNames.joinToString("\n") { " * $it" }
                        "The following Kotlin source sets were configured but not added to any Kotlin compilation:\n" +
                                sourceSetNamesString
                    }
                }
                .solution {
                    "You can add a source set to a target's compilation by connecting it with the compilation's default source set using 'dependsOn'."
                }
                .documentationLink(URI("https://kotl.in/connecting-source-sets")) { url ->
                    "See $url"
                }
        }
    }

    object MultipleSourceSetRootsInCompilation : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        private const val DIAGNOSTIC_NAME = "Missing 'dependsOn' in Source Sets"

        operator fun invoke(
            kotlinCompilation: KotlinCompilation<*>,
            unexpectedSourceSetRoot: String,
            expectedRoot: String,
        ) = build {
            title(DIAGNOSTIC_NAME)
                .description {
                    """
                    Kotlin Source Set '$unexpectedSourceSetRoot' is included to '${kotlinCompilation.name}' compilation of '${kotlinCompilation.target.name}' target,
                    but it doesn't depend on '$expectedRoot'.
                    
                    Please remove '$unexpectedSourceSetRoot' and include its sources to the compilation's default source set:
                    
                        kotlin.sourceSets["${kotlinCompilation.defaultSourceSet.name}"].kotlin.srcDir() // <-- pass sources directory of '$unexpectedSourceSetRoot'
                    
                    Or provide explicit dependency if the solution above is not applicable
                    
                        kotlin.sourceSets["$unexpectedSourceSetRoot"].dependsOn($expectedRoot)
                    """.trimIndent()
                }
                .solution {
                    "Please remove '$unexpectedSourceSetRoot' and include its sources to the compilation's default source set."
                }
                .documentationLink(URI("https://kotl.in/connecting-source-sets"))
        }

        operator fun invoke(
            targetNames: Collection<String>,
            unexpectedSourceSetRoot: String,
            expectedRoot: String,
        ) = build {
            title(DIAGNOSTIC_NAME)
                .description {
                    """
                    Kotlin Source Set '$unexpectedSourceSetRoot' is included in compilations of Kotlin Targets: ${targetNames.joinToString(", ") { "'$it'" }}
                    but it doesn't depend on '$expectedRoot'
                    
                    Please remove '$unexpectedSourceSetRoot' and include its sources to one of the default source set: https://kotl.in/hierarchy-template
                    For example:
    
                        kotlin.sourceSets.commonMain.kotlin.srcDir() // <-- pass here sources directory
    
                    Or add explicit dependency if the solution above is not applicable:
    
                        kotlin.sourceSets["$unexpectedSourceSetRoot"].dependsOn($expectedRoot)
                    """.trimIndent()
                }
                .solution {
                    "Please remove '$unexpectedSourceSetRoot' and include its sources to one of the default source set."
                }
                .documentationLink(URI("https://kotl.in/connecting-source-sets"))
        }

        operator fun invoke(kotlinCompilation: KotlinCompilation<*>, sourceSetRoots: Collection<String>) = build {
            title(DIAGNOSTIC_NAME)
                .description {
                    """
                    Kotlin Source Sets: ${sourceSetRoots.joinToString(", ") { "'$it'" }}
                    are included to '${kotlinCompilation.name}' compilation of '${kotlinCompilation.target.name}' target.
                    However, they have no common source set root between them.
                    
                    Please remove these kotlin source sets and include their source directories to the compilation's default source set.
                    
                        kotlin.sourceSets["${kotlinCompilation.defaultSourceSet.name}"].kotlin.srcDir() // <-- pass sources directories here
                    
                    Or, if the solution above is not applicable, specify `dependsOn` edges between these source sets so that there are no multiple roots.
                    """.trimIndent()
                }
                .solution {
                    "Please remove these kotlin source sets and include their source directories to the compilation's default source set."
                }
                .documentationLink(URI("https://kotl.in/connecting-source-sets")) { url ->
                    "See $url for more details."
                }
        }
    }

    object AndroidStyleSourceDirUsageWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(androidStyleSourceDirInUse: String, kotlinStyleSourceDirToUse: String) = build {
            title("Deprecated 'Android Style' Source Directory")
                .description {
                    """
                    Usage of 'Android Style' source directory $androidStyleSourceDirInUse is deprecated.
                    Use $kotlinStyleSourceDirToUse instead.
                    
                    To suppress this warning: put the following in your gradle.properties:
                    ${PropertiesProvider.PropertyNames.KOTLIN_MPP_ANDROID_SOURCE_SET_LAYOUT_ANDROID_STYLE_NO_WARN}=true
                    """.trimIndent()
                }
                .solution {
                    "Please migrate to the new source directory: $kotlinStyleSourceDirToUse"
                }
                .documentationLink(URI("https://kotl.in/android-source-set-layout-v2")) { url ->
                    "Learn more: $url"
                }
        }
    }

    object IncompatibleGradleVersionTooLowFatalError : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.BUILD_LOGIC) {
        operator fun invoke(
            currentGradleVersion: GradleVersion,
            minimallySupportedGradleVersion: GradleVersion,
        ) = build {
            title("Gradle Version Incompatible with Kotlin Gradle Plugin")
                .description {
                    """
                    Kotlin Gradle Plugin <-> Gradle compatibility issue:
                    The applied Kotlin Gradle is not compatible with the used Gradle version ($currentGradleVersion).
                    """.trimIndent()
                }
                .solution {
                    "Please update the Gradle version to at least $minimallySupportedGradleVersion."
                }
        }
    }

    object IncompatibleAgpVersionTooLowFatalError : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(
            androidGradlePluginVersionString: String,
            minSupported: String,
        ) = build {
            title("Android Gradle Plugin Version Incompatible with Kotlin Gradle Plugin")
                .description {
                    """
                    Kotlin Gradle Plugin <-> Android Gradle Plugin compatibility issue:
                    The applied Android Gradle Plugin version ($androidGradlePluginVersionString) is lower than the minimum supported $minSupported.
                    """.trimIndent()
                }
                .solution {
                    "Please update the Android Gradle Plugin version to at least $minSupported."
                }
        }
    }

    object FailedToGetAgpVersionWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(agpPluginId: String) = build {
            title("Failed to Retrieve Android Gradle Plugin Version")
                .description {
                    "Failed to get Android Gradle Plugin version (for '$agpPluginId' plugin)."
                }
                .solution {
                    "Please make sure that the Android Gradle Plugin is applied to the project."
                }
                .documentationLink(URI("https://kotl.in/issue")) { url ->
                    "Please report a new Kotlin issue via $url."
                }
        }
    }

    object KotlinJvmMainRunTaskConflict : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(targetName: String, taskName: String) = build {
            title("JVM Main Run Task Conflict")
                .description {
                    "Target '$targetName': Unable to create run task '$taskName' as there is already such a task registered"
                }
                .solution {
                    "Please remove the conflicting task or rename the new task"
                }
        }
    }

    object DeprecatedPropertyWithReplacement : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(deprecatedPropertyName: String, replacement: String) = build {
            title("Deprecated Project Property")
                .description {
                    "Project property '$deprecatedPropertyName' is deprecated."
                }
                .solution {
                    "Please use '$replacement' instead."
                }
        }
    }

    object AndroidTargetIsMissing : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(projectName: String, projectPath: String, androidPluginId: String) = build {
            title("Missing `androidTarget()` in Kotlin Multiplatform Project")
                .description {
                    """
                    Missing `androidTarget()` Kotlin target in multiplatform project '$projectName ($projectPath)'.
                    The Android Gradle plugin was applied without creating a corresponding `androidTarget()` Kotlin Target
                    ```
                    plugins {
                        id("$androidPluginId")
                        kotlin("multiplatform")
                    }
                    
                    kotlin {
                        androidTarget() // <-- please register this Android target
                    }
                    ```
                    """.trimIndent()
                }
                .solution {
                    "Please register the Android target."
                }
        }
    }

    object AndroidGradlePluginIsMissing : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(trace: Throwable? = null) = build(throwable = trace) {
            title("Missing Android Gradle Plugin")
                .description {
                    """
                    The Android target requires a 'Android Gradle Plugin' to be applied to the project.
                    ```
                    plugins {
                        kotlin("multiplatform")
                    
                        /* Android Gradle Plugin missing */
                        id("com.android.library") /* <- Android Gradle Plugin for libraries */
                        id("com.android.application") <* <- Android Gradle Plugin for applications */
                    }
                    
                    kotlin {
                        androidTarget() /* <- requires Android Gradle Plugin to be applied */
                    }
                    ```
                    """.trimIndent()
                }
                .solution {
                    "Please apply the Android Gradle Plugin to the project."
                }
        }
    }

    object NoKotlinTargetsDeclared : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(projectName: String, projectPath: String) = build {
            title("No Kotlin Targets Declared")
                .description {
                    "Please initialize at least one Kotlin target in '${projectName} (${projectPath})'."
                }
                .solution {
                    "Please declare at least one Kotlin target."
                }
                .documentationLink(URI("https://kotl.in/set-up-targets")) { url ->
                    "Read more $url"
                }
        }
    }

    object DisabledCinteropsCommonizationInHmppProject : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Experimental) {
        operator fun invoke(affectedSourceSetsString: String, affectedCinteropsString: String) = build {
            title("CInterop Commonization Disabled")
                .description {
                    """
                    The project is using Kotlin Multiplatform with hierarchical structure and disabled 'cinterop commonization'
                    
                    'cinterop commonization' can be enabled in your 'gradle.properties'
                    kotlin.mpp.enableCInteropCommonization=true
                    
                    To hide this message, add to your 'gradle.properties'
                    ${PropertiesProvider.PropertyNames.KOTLIN_MPP_ENABLE_CINTEROP_COMMONIZATION}.nowarn=true 
                
                    The following source sets are affected: 
                    $affectedSourceSetsString
                    
                    The following cinterops are affected: 
                    $affectedCinteropsString
                    """.trimIndent()
                }
                .solution {
                    "Please enable 'cinterop commonization' in your 'gradle.properties'"
                }
                .documentationLink(URI("https://kotlinlang.org/docs/mpp-share-on-platforms.html#use-native-libraries-in-the-hierarchical-structure")) { url ->
                    "See: $url"
                }
        }
    }

    object DisabledKotlinNativeTargets : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(disabledTargetNames: Collection<String>): ConfigurationTimeDiagnostic = build {
            title("Disabled Kotlin/Native Targets")
                .description {
                    """
                    The following Kotlin/Native targets cannot be built on this machine and are disabled:
                    ${disabledTargetNames.joinToString()}
                    """.trimIndent()
                }
                .solution {
                    "To hide this message, add '$KOTLIN_NATIVE_IGNORE_DISABLED_TARGETS=true' to the Gradle properties."
                }
        }
    }

    object DisabledNativeTargetTaskWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(
            taskName: String,
            targetName: String,
            currentHost: String,
            reason: String,
        ): ConfigurationTimeDiagnostic = build(taskName.toIdSuffix()) {
            title("Native task is disabled")
                .description {
                    """
                    Task '$taskName' for target '$targetName' cannot run on the current host ($currentHost).
                    Reason: $reason
                    """.trimIndent()
                }
                .solution {
                    "To suppress this warning, add '$KOTLIN_NATIVE_IGNORE_DISABLED_TARGETS=true' to gradle.properties."
                }
        }
    }

    abstract class JsLikeEnvironmentNotChosenExplicitly(
        private val environmentName: String,
        private val targetType: String,
    ) : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(availableEnvironments: List<String>) = build {
            title("JS Environment Not Selected")
                .description {
                    """
                    |Please choose a $environmentName environment to build distributions and run tests.
                    |Not choosing any of them will be an error in the future releases.
                    |kotlin {
                    |    $targetType {
                    |        // To build distributions for and run tests use one or several of:
                    |        ${availableEnvironments.joinToString(separator = "\n        ")}
                    |    }
                    |}
                    """.trimMargin()
                }
                .solution {
                    "Please choose a $environmentName environment to build distributions and run tests."
                }
        }
    }

    object JsEnvironmentNotChosenExplicitly : JsLikeEnvironmentNotChosenExplicitly("JavaScript", "js")

    object WasmJsEnvironmentNotChosenExplicitly : JsLikeEnvironmentNotChosenExplicitly("WebAssembly-JavaScript", "wasmJs")

    object WasmWasiEnvironmentNotChosenExplicitly : JsLikeEnvironmentNotChosenExplicitly("WebAssembly WASI", "wasmWasi")

    object ConfigurationOnDemandNotSupported : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.INVOCATION) {
        operator fun invoke(
            projectDisplayName: String,
            namesOfUnsupportedTargets: Set<String>,
        ) = build {
            title("Kotlin targets do not support Configuration on Demand")
                .description {
                    """
                    |Gradle Configuration on Demand is enabled, but $projectDisplayName has Kotlin targets that do not support this feature.
                    |This may lead to unpredictable and inconsistent behaviour during a Gradle build.
                    |
                    |Unsupported targets: $namesOfUnsupportedTargets
                    |
                    |See https://youtrack.jetbrains.com/issue/KT-52074 for the status of Configuration on Demand support.
                    """.trimMargin()
                }
                .solution { "Do not enable Configuration on Demand" }
                .documentationLink(URI("https://docs.gradle.org/current/userguide/configuration_on_demand.html"))
        }
    }

    object PreHmppDependenciesUsedInBuild : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(dependencyName: String) = build {
            title("Deprecated Legacy Mode Dependency")
                .description {
                    "The dependency '$dependencyName' was published in the legacy mode. Support for such dependencies will be removed in the future."
                }
                .solution {
                    "Please update the dependency to the new mode."
                }
                .documentationLink(URI("https://kotl.in/0b5kn8")) { url ->
                    "See: $url"
                }
        }
    }

    object ExperimentalTryNextWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Experimental) {
        operator fun invoke() = build {
            title("Experimental 'kotlin.experimental.tryNext' Option Enabled")
                .description {
                    "ATTENTION: 'kotlin.experimental.tryNext' is an experimental option enabled in the project for trying out the next Kotlin compiler language version only."
                }
                .solution {
                    "Please refrain from using it in production code and provide feedback to the Kotlin team for any issues encountered via https://kotl.in/issue"
                }
        }
    }

    object KotlinSourceSetTreeDependsOnMismatch : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        private fun diagnosticName() = "Invalid Source Set Dependency Across Trees"

        operator fun invoke(dependeeName: String, dependencyName: String) = build {
            title(::diagnosticName)
                .description {
                    "Kotlin Source Set '$dependeeName' can't depend on '$dependencyName' as they are from different Source Set Trees."
                }
                .solution {
                    "Please remove this dependency edge."
                }
        }

        operator fun invoke(dependents: Map<String, List<String>>, dependencyName: String) = build {
            title(::diagnosticName)
                .description {
                    """
                    Following Kotlin Source Set groups can't depend on '$dependencyName' together as they belong to different Kotlin Source Set Trees.
                    ${renderSourceSetGroups(dependents).indentLines(16)}
                    """.trimIndent()
                }
                .solution {
                    "Please keep dependsOn edges only from one group and remove the others. "
                }
        }

        private fun renderSourceSetGroups(sourceSetGroups: Map<String, List<String>>) = buildString {
            for ((sourceSetTreeName, sourceSets) in sourceSetGroups) {
                appendLine("Source Sets from '$sourceSetTreeName' Tree:")
                appendLine(sourceSets.joinToString("\n") { "  * '$it'" })
            }
        }
    }

    object KotlinSourceSetDependsOnDefaultCompilationSourceSet : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(dependeeName: String, dependencyName: String) = build {
            title("Invalid Dependency on Default Compilation Source Set")
                .description {
                    """
                    Kotlin Source Set '$dependeeName' can't depend on '$dependencyName' which is a default source set for compilation.
                    None of source sets can depend on the compilation default source sets.
                    """.trimIndent()
                }
                .solution {
                    "Please remove this dependency edge."
                }
        }
    }

    object PlatformSourceSetConventionUsedWithCustomTargetName : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(sourceSet: KotlinSourceSet, target: KotlinTarget, expectedTargetName: String) =
            build(throwable = sourceSet.isAccessedByKotlinSourceSetConventionAt) {
                title("Source Set used with custom target name")
                    .description {
                        """
                        Accessed '$sourceSet', but $expectedTargetName target used a custom name '${target.name}' (expected '$expectedTargetName'):
                        
                        Replace:
                        ```
                        kotlin {
                            $expectedTargetName("${target.name}") /* <- custom name used */
                        }
                        ```
                        
                        With:
                        ```
                        kotlin {
                            $expectedTargetName()
                        }
                        ```
                        """.trimIndent()
                    }
                    .solution {
                        "Please use the $expectedTargetName() target name."
                    }
            }
    }

    object PlatformSourceSetConventionUsedWithoutCorrespondingTarget :
        ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(sourceSet: KotlinSourceSet, expectedTargetName: String) =
            build(throwable = sourceSet.isAccessedByKotlinSourceSetConventionAt) {
                title("Source Set Used Without a Corresponding Target")
                    .description {
                        """
                        Accessed '$sourceSet' without the registering the $expectedTargetName target:
                        kotlin {
                            $expectedTargetName() /* <- register the '$expectedTargetName' target */
                        
                            sourceSets.${sourceSet.name}.dependencies {
                        
                            }
                        }
                        """.trimIndent()
                    }
                    .solution {
                        "Please register the $expectedTargetName target."
                    }
            }
    }

    object AndroidMainSourceSetConventionUsedWithoutAndroidTarget : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(sourceSet: KotlinSourceSet) = build(throwable = sourceSet.isAccessedByKotlinSourceSetConventionAt) {
            title("Android Source Set Used Without an Android Target")
                .description {
                    """
                    Accessed '$sourceSet' without registering the Android target
                    Please apply a given Android Gradle plugin (e.g. com.android.library) and register an Android target
                    
                    Example using the 'com.android.library' plugin:
                    
                        plugins {
                            id("com.android.library")
                        }
                    
                        android {
                            namespace = "org.sample.library"
                            compileSdk = 33
                        }
                    
                        kotlin {
                            androidTarget() /* <- register the androidTarget */
                        }
                    """.trimIndent()
                }
                .solution {
                    "Please register the Android target."
                }
        }
    }

    object IosSourceSetConventionUsedWithoutIosTarget : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(sourceSet: KotlinSourceSet) = build(throwable = sourceSet.isAccessedByKotlinSourceSetConventionAt) {
            title("iOS Source Set Used Without an iOS Target")
                .description {
                    """
                    Accessed '$sourceSet' without registering any ios target:
                    kotlin {
                        /* Register at least one of the following targets */
                        iosX64()
                        iosArm64()
                        iosSimulatorArm64()
                    
                        /* Use convention */
                        sourceSets.${sourceSet.name}.dependencies {
                    
                        }
                    }
                    """.trimIndent()
                }
                .solution {
                    "Please register at least one of the iOS targets."
                }
        }
    }

    object KotlinDefaultHierarchyFallbackDependsOnUsageDetected : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(project: Project, sourceSetsWithDependsOnEdges: Iterable<KotlinSourceSet>) = build {
            title("Default Kotlin Hierarchy Template Not Applied Correctly")
                .description {
                    """
                    The Default Kotlin Hierarchy Template was not applied to '${project.displayName}':
                    Explicit .dependsOn() edges were configured for the following source sets:
                    ${sourceSetsWithDependsOnEdges.toSet().map { it.name }}
                    
                    Consider removing dependsOn-calls or disabling the default template by adding
                        '$KOTLIN_MPP_APPLY_DEFAULT_HIERARCHY_TEMPLATE=false'
                    to your gradle.properties
                    """.trimIndent()
                }
                .solution {
                    "Please remove the dependsOn-calls or disable the default template."
                }
                .documentationLink(URI("https://kotl.in/hierarchy-template")) { url ->
                    "Learn more about hierarchy templates: $url"
                }
        }
    }

    object KotlinDefaultHierarchyFallbackIllegalTargetNames : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(project: Project, illegalTargetNamesUsed: Iterable<String>) = build {
            title("Default Kotlin Hierarchy Template Misconfiguration Due to Illegal Target Names")
                .description {
                    """
                    The Default Kotlin Hierarchy Template was not applied to '${project.displayName}':
                    Source sets created by the following targets will clash with source sets created by the template:
                    ${illegalTargetNamesUsed.toSet()}
                    
                    Consider renaming the targets or disabling the default template by adding
                        '$KOTLIN_MPP_APPLY_DEFAULT_HIERARCHY_TEMPLATE=false'
                    to your gradle.properties
                    """.trimIndent()
                }
                .solution {
                    "Please rename the targets or disable the default template."
                }
                .documentationLink(URI("https://kotl.in/hierarchy-template")) { url ->
                    "Learn more about hierarchy templates: $url"
                }
        }
    }

    object UnknownAppleFrameworkBuildType : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.INVOCATION) {
        operator fun invoke(envConfiguration: String) = build {
            title("Unable to Detect Apple Framework Build Type")
                .description {
                    """
                    Unable to detect Kotlin framework build type for CONFIGURATION=$envConfiguration automatically.
                    Specify 'KOTLIN_FRAMEWORK_BUILD_TYPE' to 'debug' or 'release'
                    """.trimIndent()
                }
                .solution {
                    "To suppress this warning add 'KOTLIN_FRAMEWORK_BUILD_TYPE' to 'debug' or 'release' to your gradle.properties"
                }
        }
    }

    object JvmWithJavaIsIncompatibleWithAndroid : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(androidPluginId: String, trace: Throwable?) = build(throwable = trace) {
            title("`withJava()` in JVM Target Incompatible with Android Plugins")
                .description {
                    """
                    'withJava()' is not compatible with Android Plugins
                    Incompatible Android Plugin applied: '$androidPluginId'
                    
                    kotlin {
                        jvm {
                            withJava() /* <- cannot be used when the Android Plugin is present */
                        }
                    }
                    """.trimIndent()
                }
                .solution {
                    "Please remove the 'withJava()' call from the JVM target configuration."
                }
        }
    }

    abstract class KotlinTargetAlreadyDeclared(severity: KotlinToolingDiagnosticsSeverity) :
        ConfigurationTimeDiagnosticFactory(severity, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(targetDslFunctionName: String) = build {
            title("Kotlin Target Already Declared")
                .description {
                    "Declaring multiple Kotlin Targets of the same type is not supported: `$targetDslFunctionName()` is already declared."
                }
                .solution {
                    "Please remove the duplicate target declaration."
                }
                .documentationLink(URI("https://kotl.in/declaring-multiple-targets"))
        }
    }

    object KotlinTargetAlreadyDeclaredWarning : KotlinTargetAlreadyDeclared(WARNING)
    object KotlinTargetAlreadyDeclaredError : KotlinTargetAlreadyDeclared(ERROR)

    object CircularDependsOnEdges : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(sourceSetsOnCycle: Collection<String>) = build {
            title("Circular dependsOn Relationship Detected in Kotlin Source Sets")
                .description {
                    "Circular dependsOn hierarchy found in the Kotlin source sets: ${sourceSetsOnCycle.joinToString(" -> ")}"
                }
                .solution {
                    "Please remove the circular dependsOn hierarchy from the Kotlin source sets."
                }
        }
    }

    object InternalKotlinGradlePluginPropertiesUsed : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(propertiesUsed: Collection<String>) = build {
            title("Usage of Internal Kotlin Gradle Plugin Properties Detected")
                .description {
                    """
                    |ATTENTION! This build uses the following Kotlin Gradle Plugin properties:
                    |
                    |${propertiesUsed.joinToString(separator = "\n")}
                    |
                    |Internal properties are not recommended for production use.
                    |Stability and future compatibility of the build is not guaranteed.
                    """.trimMargin()
                }
                .solution {
                    "Please consider using the public API instead of internal properties."
                }
        }
    }

    object WasmSourceSetsNotFoundError : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(nameOfRequestedSourceSet: String) = build {
            title("Wasm Source Sets Missing Due to Renaming in Kotlin 1.9.20")
                .description {
                    """
                    KotlinSourceSet with name '$nameOfRequestedSourceSet' not found:
                    The SourceSet requested ('$nameOfRequestedSourceSet') was renamed in Kotlin 1.9.20
                    
                    In order to migrate you might want to replace: 
                    val wasmMain by getting -> val wasmJsMain by getting
                    val wasmTest by getting -> val wasmJsTest by getting
                    """.trimIndent()
                }
                .solution {
                    "Please update the source set name to the new one."
                }
        }
    }

    object DuplicateSourceSetsError : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(duplicatedSourceSets: Map<String, List<String>>): ConfigurationTimeDiagnostic {
            val duplicatesGroupsString = duplicatedSourceSets
                .map { entry -> entry.value.joinToString(", ") }
                .joinToString("], [", "[", "]")
            return build {
                title("Duplicate Kotlin Source Sets Detected")
                    .description {
                        "Duplicate Kotlin source sets have been detected: $duplicatesGroupsString." +
                                " Keep in mind that source set names are case-insensitive," +
                                " which means that `srcMain` and `sRcMain` are considered the same source set."
                    }
                    .solution {
                        "Please rename the duplicated source sets."
                    }
            }
        }
    }

    object CInteropRequiredParametersNotSpecifiedError : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke() = build {
            title("CInterop Task Missing Required Parameters")
                .description {
                    "For the Cinterop task, either the `definitionFile` or `packageName` parameter must be specified, however, neither has been provided."
                }
                .solution {
                    "Please specify either the `definitionFile` or `packageName` parameter for the Cinterop task."
                }
                .documentationLink(URI("https://kotlinlang.org/docs/multiplatform-dsl-reference.html#cinterops")) { url ->
                    "More info here: $url"
                }
        }
    }

    object SwiftPMImportLockFileSync : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_LOCKING) {
        operator fun invoke() = build {
            title("Invalid SwiftPM package lock synchronization configuration")

                .description {
                    "The 'packageResolvedSynchronization' property for SwiftPM import was modified after the project was evaluated. " +
                            "This property must be configured during the configuration phase."
                }

                .solution {
                    "Move the configuration of 'packageResolvedSynchronization' to the project configuration phase (e.g., directly in the build script), " +
                            "and avoid changing it after evaluation (e.g., inside 'afterEvaluate')."
                }
        }
    }

    data class CompilationDependenciesPair(
        val compilation: KotlinCompilation<*>,
        val dependencyCoords: List<String>,
    ) {
        companion object {
            fun List<CompilationDependenciesPair>.toFormattedString(): String =
                flatGroupBy(
                    keySelector = { it.dependencyCoords },
                    keyTransformer = { it },
                    valueTransformer = { it.compilation.defaultSourceSet.name },
                )
                    .map { (dependency, sourceSetNames) ->
                        "$dependency (source sets: ${sourceSetNames.joinToString()})"
                    }
                    .distinct()
                    .sorted()
                    .joinToString("\n") { "    - $it" }
        }
    }

    object IncorrectCompileOnlyDependencyWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_DECLARATION) {

        operator fun invoke(
            compilationsWithCompileOnlyDependencies: List<CompilationDependenciesPair>,
        ): ConfigurationTimeDiagnostic {

            val formattedPlatformNames = compilationsWithCompileOnlyDependencies
                .map { it.compilation.platformType.prettyName }
                .distinct()
                .sorted()
                .joinToString()

            val formattedDeps = compilationsWithCompileOnlyDependencies.toFormattedString()

            return build {
                title("Unsupported `compileOnly` Dependencies in Kotlin Targets")
                    .description {
                        """
                        |A compileOnly dependency is used in targets: $formattedPlatformNames.
                        |Dependencies:
                        |$formattedDeps
                        |
                        |Using compileOnly dependencies in these targets is not currently supported, because compileOnly dependencies must be present during the compilation of projects that depend on this project.
                        |
                        |To ensure consistent compilation behaviour, compileOnly dependencies should be exposed as api dependencies.
                        |
                        |Example:
                        |
                        |    kotlin {
                        |        sourceSets {
                        |            nativeMain {
                        |                dependencies {
                        |                    compileOnly("org.example:lib:1.2.3")
                        |                    // additionally add the compileOnly dependency as an api dependency:
                        |                    api("org.example:lib:1.2.3")
                        |                }
                        |            }
                        |        }
                        |    }
                        |
                        |This warning can be suppressed in gradle.properties:
                        |
                        |    ${KOTLIN_SUPPRESS_GRADLE_PLUGIN_WARNINGS_PROPERTY}=$id
                        |
                        """.trimMargin()
                    }
                    .solution {
                        "Please expose compileOnly dependencies as api dependencies."
                    }
            }
        }
    }

    object TestApiDependencyWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_DECLARATION) {

        operator fun invoke(
            testCompilationsWithApiDependencies: List<CompilationDependenciesPair>,
        ): ConfigurationTimeDiagnostic {

            val formattedDeps = testCompilationsWithApiDependencies.toFormattedString()

            return build {
                title("Unsupported API dependency types in test source sets")
                    .description {
                        """
                        |API dependency types are used in test source sets
                        |Dependencies:
                        |$formattedDeps
                        |
                        |Adding API dependency types to test source sets is not supported and will removed in a future version of Kotlin.
                        |
                        |API dependencies are transitively exposed to consumers, but test source sets should not be consumable.
                        """.trimMargin()
                    }
                    .solutions(
                        "Replace API dependency types in test source sets with implementation dependencies.",
                        "For Kotlin/JVM projects, consider using Test Fixtures https://docs.gradle.org/current/userguide/java_testing.html#sec:java_test_fixtures",
                        "For Test Fixtures support in non-Kotlin/JVM projects, please add your use-case to https://youtrack.jetbrains.com/issue/KT-63142",
                    )
            }
        }
    }

    private val BUG_REPORT_URL = URI("https://kotl.in/issue")
    private fun resourcesBugReportRequest(url: String) =
        "This is likely a bug in Kotlin Gradle Plugin configuration. Please report this issue to $url"

    object ResourcePublishedMoreThanOncePerTarget : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke(targetName: String) = build {
            title("Multiple Resource Publications Detected for Target")
                .description {
                    "Only one resources publication per target $targetName is allowed."
                }
                .solution {
                    "Please remove the duplicate resources publication."
                }
                .documentationLink(BUG_REPORT_URL, ::resourcesBugReportRequest)
        }
    }

    object AssetsPublishedMoreThanOncePerTarget : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke() = build {
            title("Multiple Assets Publications Detected for Android Target")
                .description {
                    "Only one assets publication per android target is allowed."
                }
                .solution {
                    "Please remove the duplicate assets publication."
                }
                .documentationLink(BUG_REPORT_URL, ::resourcesBugReportRequest)
        }
    }

    object ResourceMayNotBePublishedForTarget : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke(targetName: String) = build {
            title("Resource Publication Not Supported for Target")
                .description {
                    "Resources publication for target $targetName is not supported yet."
                }
                .solution {
                    "Please remove the resources publication."
                }
                .documentationLink(BUG_REPORT_URL, ::resourcesBugReportRequest)
        }
    }

    object ResourceMayNotBeResolvedForTarget : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(targetName: String) = build {
            title("Resource Resolution Not Supported for Target")
                .description {
                    "Resources resolution for target $targetName is not supported."
                }
                .solution {
                    "Please remove the resources resolution."
                }
                .documentationLink(BUG_REPORT_URL, ::resourcesBugReportRequest)
        }
    }

    object MissingRuntimeDependencyConfigurationForWasmTarget : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(targetName: String) = build {
            title("Missing Runtime Dependency Configuration for Wasm Target")
                .description {
                    "Resources will not be resolved for $targetName as it is missing runtimeDependencyConfiguration."
                }
                .solution {
                    "Please add runtimeDependencyConfiguration to the target."
                }
                .documentationLink(BUG_REPORT_URL, ::resourcesBugReportRequest)
        }
    }

    object ExperimentalFeatureWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Experimental) {
        operator fun invoke(featureName: String, youtrackUrl: String, extraSolution: String? = null) = build(featureName.toIdSuffix()) {
            title("Experimental Feature Notice")
                .description {
                    "$featureName is an experimental feature and subject to change in any future releases."
                }
                .solutions {
                    listOfNotNull(
                        "It may not function as you expect and you may encounter bugs. Use it at your own risk.",
                        extraSolution
                    )
                }
                .documentationLink(URI(youtrackUrl)) { url ->
                    "Thank you for your understanding. We would appreciate your feedback on this feature in YouTrack $url."
                }
        }
    }

    object DeprecatedWarningGradleProperties : DeprecatedGradleProperties(WARNING)
    object DeprecatedErrorGradleProperties : DeprecatedGradleProperties(ERROR)

    open class DeprecatedGradleProperties(
        severity: KotlinToolingDiagnosticsSeverity,
    ) : ConfigurationTimeDiagnosticFactory(severity, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(
            usedDeprecatedProperty: String,
            details: String?,
        ) = build {
            title("Deprecated Gradle Property Used")
                .description("The `$usedDeprecatedProperty` deprecated property is used in your build.")
                .solutions {
                    listOfNotNull(
                        "It is unsupported, please stop using it.",
                        details
                    )
                }
        }
    }

    object RedundantDependsOnEdgesFound : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        data class RedundantEdge(val from: String, val to: String)

        operator fun invoke(redundantEdges: List<RedundantEdge>) = build {
            title("Redundant dependsOn Kotlin Source Sets found")
                .description {
                    val redundantEdgesString = buildString {
                        redundantEdges.forEach { edge -> appendLine(" * ${edge.from}.dependsOn(${edge.to})") }
                    }

                    """
                    |Redundant dependsOn edges between Kotlin Source Sets found.
                    |Please remove the following dependsOn invocations from your build scripts:
                    |$redundantEdgesString
                    """.trimMargin()
                }
                .solution {
                    "Please remove the redundant dependsOn invocations from your build scripts."
                }
                .documentationLink(URI("https://kotl.in/hierarchy-template")) { url ->
                    "They are already added from Kotlin Target Hierarchy template $url"
                }
        }
    }

    object BrokenKotlinNativeBundleError : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(kotlinNativeHomePropertyValue: String?, kotlinNativeHomeProperty: String) =
            build {
                title("Kotlin/Native Distribution Missing Required Subdirectories")
                    .description {
                        "The Kotlin/Native distribution ($kotlinNativeHomePropertyValue) used in this build does not provide required subdirectories."
                    }
                    .solution {
                        "Make sure that the '$kotlinNativeHomeProperty' property points to a valid Kotlin/Native distribution."
                    }
            }
    }

    object KonanHomeConflictDeclaration : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(konanDataDirPropertyValue: File?, kotlinNativeHomeProperty: String?) =
            build {
                title("Both ${NativeProperties.KONAN_DATA_DIR.name} and ${NativeProperties.NATIVE_HOME.name} Properties Declared")
                    .description {
                        """
                        Both ${NativeProperties.KONAN_DATA_DIR.name}=${konanDataDirPropertyValue} and ${NativeProperties.NATIVE_HOME.name}=${kotlinNativeHomeProperty} are declared.
                        The ${NativeProperties.KONAN_DATA_DIR.name}=${konanDataDirPropertyValue} path will be given the highest priority.
                        """.trimIndent()
                    }
                    .solution {
                        "Please remove the ${NativeProperties.NATIVE_HOME.name} property from your build script."
                    }
            }
    }

    object NoComposeCompilerPluginAppliedWarning : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke() = build {
            title("Compose Compiler Plugin Not Applied")
                .description {
                    "The Compose compiler plugin is now a part of Kotlin."
                }
                .solution {
                    "Please apply the 'org.jetbrains.kotlin.plugin.compose' Gradle plugin to enable the Compose compiler plugin."
                }
                .documentationLink(URI("https://kotl.in/compose-plugin")) { url ->
                    "Learn more about this at $url"
                }
        }
    }

    object KMPJavaPluginsIncompatibilityDiagnostic : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {

        operator fun invoke(
            pluginId: String,
        ): ConfigurationTimeDiagnostic = when (pluginId) {
            "application" -> buildDiagnosticForApplicationPlugin()
            "java-library" -> buildDiagnosticForJavaPlugin(
                pluginId = pluginId,
                pluginString = "'$pluginId' (also applies 'java' plugin)",
            )
            else -> buildDiagnosticForJavaPlugin(
                pluginId = pluginId,
                pluginString = "'$pluginId'",
            )
        }

        private fun buildDiagnosticForJavaPlugin(
            pluginId: String,
            pluginString: String,
        ) = build {
            title(DIAGNOSTIC_TITLE)
                .description(diagnosticDescription(pluginString))
                .solution {
                    "Consider adding a new subproject with '$pluginId' plugin where the KMP project is added as a dependency."
                }
        }

        private fun buildDiagnosticForApplicationPlugin() = build {
            title(DIAGNOSTIC_TITLE)
                .description(diagnosticDescription("'application' (also applies 'java' plugin)"))
                .solution {
                    "Consider the new KMP/JVM binaries DSL as a replacement: https://kotl.in/jvm-binaries-dsl"
                }
        }

        private const val DIAGNOSTIC_TITLE = "Java Plugin Incompatible with 'org.jetbrains.kotlin.multiplatform' Plugin"
        private fun diagnosticDescription(pluginString: String) =
            "$pluginString Gradle plugin is not compatible with 'org.jetbrains.kotlin.multiplatform' plugin."
    }

    internal object KMPWithJavaDiagnostic : ConfigurationTimeDiagnosticFactory(predefinedSeverity = ERROR, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(): ConfigurationTimeDiagnostic {
            return build {
                title("'org.jetbrains.kotlin.multiplatform' plugin 'withJava()' configuration deprecation.")
                    .description {
                        "Kotlin multiplatform plugin always configures Java sources compilation and 'withJava()' configuration is deprecated."
                    }
                    .solution {
                        "Please remove 'withJava()' method call from build configuration."
                    }
            }
        }
    }

    object AndroidPublicationNotConfigured : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke(componentName: String, publicationName: String) = build(throwable = Throwable()) {
            title("Android Publication Misconfigured")
                .description {
                    """
                    Android Publication '$publicationName' for variant '$componentName' was not configured properly:
                    
                    To avoid this warning, please create and configure Android publication variant with name '$componentName'.
                    Example:
                    ```
                    android {
                        publishing {
                            singleVariant("$componentName") {}
                        }
                    }
                    ```
                    """.trimIndent()
                }
                .solution {
                    "Please configure Android publication '$publicationName' for variant '$componentName'."
                }
                .documentationLink(URI("https://kotl.in/oe70nr"))
        }
    }

    object KotlinCompilerEmbeddableIsPresentInClasspath : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.BUILD_LOGIC) {
        operator fun invoke() = build {
            title("'org.jetbrains.kotlin:kotlin-compiler-embeddable' Artifact Present in Build Classpath")
                .description {
                    """
                    The artifact `org.jetbrains.kotlin:kotlin-compiler-embeddable` is present in the build classpath along Kotlin Gradle plugin.
                    This may lead to unpredictable and inconsistent behavior.
                    """.trimIndent()
                }
                .solution {
                    "Please remove the `org.jetbrains.kotlin:kotlin-compiler-embeddable` artifact from the build classpath."
                }
                .documentationLink(URI("https://kotl.in/gradle/internal-compiler-symbols"))
        }
    }

    internal object KotlinScriptingMisconfiguration : ConfigurationTimeDiagnosticFactory(
        predefinedSeverity = WARNING,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration
    ) {
        operator fun invoke(
            taskPath: String,
            discoveryResultsConfigurationName: String,
        ) = build {
            title("Kotlin scripting misconfiguration")
                .description {
                    "Scripting configuration for task '${taskPath}' is not found: $discoveryResultsConfigurationName"
                }
                .solution {
                    "Please create a new Kotlin issue with reproduction project: https://kotl.in/issue"
                }
        }
    }

    /**
     * Reported during configuration. See [SwiftExportInvalidModuleNameAtExecution] for the execution-time counterpart.
     */
    object SwiftExportInvalidModuleName : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        /**
         * @param module the project path or coordinates of the module the name is for
         * @param dsl where to provide a name instead of the one generated from [module], `null` if the name was provided
         */
        operator fun invoke(
            moduleName: String,
            module: String,
            dsl: String? = null,
        ) = build(builder = swiftExportInvalidModuleNameDiagnostic(moduleName, module, dsl))
    }

    private fun swiftExportInvalidModuleNameDiagnostic(
        moduleName: String,
        module: String,
        dsl: String?,
    ): ToolingDiagnostics.TitleStep.() -> ToolingDiagnostics.NoOpStep = {
        title("Invalid Swift Module Name")
            .description {
                if (dsl == null) "The provided Swift module name '$moduleName' for module '$module' is invalid."
                else "The Swift module name '$moduleName' generated for module '$module' is invalid."
            }
            .solution {
                val requirement = "The module name should be a valid Swift identifier, see https://kotl.in/swift-identifiers."
                if (dsl == null) "$requirement Please change the module name to a valid one."
                else "$requirement Please rename the module, or provide a valid module name using the $dsl DSL."
            }
    }

    object SwiftPackageBlankProductName : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        /**
         * @param project the path of the project that exports the Swift package
         */
        operator fun invoke(project: String) = build {
            title("Blank Swift Package Product Name")
                .description("The Swift package product name of project '$project' is blank.")
                .solution(
                    "Set 'productName' in the 'swiftPackageIntegration' DSL to a name that is not blank, " +
                            "or remove it to use the default one."
                )
        }
    }

    /**
     * Reported during configuration. See [SwiftExportReservedModuleNameAtExecution] for the execution-time counterpart.
     */
    object SwiftExportReservedModuleName : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        /**
         * @param reservedModuleName the reserved Swift module name
         * @param module the project path or coordinates of the module the name is for
         * @param integrationDsl the DSL block of the integration that exports the module, such as `xcodeIntegration`;
         * `null` when no single integration is in play, such as during configuration
         */
        operator fun invoke(
            reservedModuleName: String,
            module: String,
            integrationDsl: String? = null,
        ) = build(builder = swiftExportReservedModuleNameDiagnostic(reservedModuleName, module, integrationDsl))
    }

    private fun swiftExportReservedModuleNameDiagnostic(
        reservedModuleName: String,
        module: String,
        integrationDsl: String?,
    ): ToolingDiagnostics.TitleStep.() -> ToolingDiagnostics.NoOpStep = {
        title("Reserved Swift Module Name")
            .description("The Swift module name '$reservedModuleName' for module '$module' is reserved by Swift Export.")
            .solution {
                "Set a different module name with 'export { swift { moduleName = \"...\" } }' for the module being exported" +
                        if (integrationDsl == null) "."
                        else ", or with 'export { swift { $integrationDsl { configure(dependency) { moduleName = \"...\" } } } }' for a dependency."
            }
    }

    object SwiftExportWithoutAppleTargets : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke() = build {
            title("Swift Export Configured Without Apple Targets")
                .description("'export.swift { }' is configured, but the project declares no Apple target, so there is nothing to export.")
                .solution("Declare an Apple target, such as 'iosArm64()', or remove the 'export.swift { }' block.")
        }
    }

    internal object SwiftPackageExportUnsupportedHost : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(currentHost: String) = build {
            title("Swift Package Export Is Not Supported on This Host")
                .description(
                    "'swiftPackageIntegration { }' is configured, but the current host ($currentHost) is not macOS. " +
                            "The Swift package export tasks require Xcode, so they are skipped on this host."
                )
                .solutions {
                    listOf(
                        "Run the Swift package export on a macOS host.",
                        "To suppress this warning, add '$KOTLIN_NATIVE_IGNORE_DISABLED_TARGETS=true' to gradle.properties.",
                    )
                }
        }
    }

    internal object DeprecatedSwiftExportDsl : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke() = build {
            title("Deprecated 'swiftExport { }' DSL")
                .description(
                    "The 'swiftExport { }' DSL is deprecated. It will become an error in Kotlin 2.5.20 " +
                            "and will be removed in Kotlin 2.6.0."
                )
                .solution(
                    "Move the configuration to 'export { swift { } }'. Rename 'flattenPackage' to 'rootPackage' " +
                            "and call 'xcodeIntegration()' to register the task that embeds Swift Export's " +
                            "output into your Xcode project."
                )
                .documentationLink(URI("https://kotl.in/swift-export-dsl-migration"))
        }
    }

    internal object ConflictingSwiftExportDsls : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(projectPath: String) = build {
            title("Both Swift Export DSLs are configured")
                .description(
                    "Project '$projectPath' configures both the deprecated 'swiftExport { }' DSL and the " +
                            "'export { swift { } }' DSL. Only one of them is applied, so part of the " +
                            "configuration is silently ignored."
                )
                .solution("Remove the 'swiftExport { }' block and keep the configuration in 'export { swift { } }'.")
                .documentationLink(URI("https://kotl.in/swift-export-dsl-migration"))
        }
    }

    object AbiValidationNoPublishPlugin : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Experimental) {
        operator fun invoke(): ConfigurationTimeDiagnostic = build {
            title("ABI Validation: no Maven publishing plugin")
                .description {
                    "The binaries source is set to Maven publications, but the Maven publishing plugin is not applied."
                }
                .solution {
                    "Apply the `maven-publish` plugin and create a Maven publication, or specify `kotlin.abiValidation { binariesSource = MAIN_COMPILATION }` to use the output of the main compilation tasks."
                }
        }
    }

    object AbiValidationAndroidPublicationNotSupported : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Experimental, PredefinedProblemGroup.VERIFICATION_CODE_QUALITY) {
        operator fun invoke(): ConfigurationTimeDiagnostic = build {
            title("ABI Validation: Android target unsupported with Maven binary sources mode")
                .description {
                    "Android targets are not supported by ABI validation when the Maven binary sources mode is enabled"
                }
                .solution {
                    "Specify `kotlin.abiValidation { binariesSource = MAIN_COMPILATION }` to use the output of the main compilation tasks."
                }
        }
    }

    object PublishAllAndroidLibraryVariantsDeprecated : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke() = build {
            title("publishAllLibraryVariants() is deprecated")
                .description("Publishing all Android Variants implicitly is not recommended.")
                .solution("Please specify variants you want to publish explicitly with publishLibraryVariants()")
        }
    }

    internal object WarnFailToConfigureJavaTestFixturesPlugin : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.BUILD_LOGIC) {
        operator fun invoke(
            testFixturesSourceSetName: String,
        ) = build {
            title("Failed to configure '$JAVA_TEST_FIXTURES_PLUGIN_ID' plugin")
                .description("Failed to add to '$JAVA_TEST_FIXTURES_PLUGIN_ID' plugin source set $testFixturesSourceSetName Kotlin outputs.")
                .solution("Please create a new Kotlin issue for this problem: https://kotl.in/issue")
        }
    }

    internal object AgpWithBuiltInKotlinIsAlreadyApplied : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(
            buildFile: File,
            trace: Throwable,
        ) = build(throwable = trace) {
            title("Failed to apply plugin 'org.jetbrains.kotlin.android'")
                .description("The 'org.jetbrains.kotlin.android' plugin is no longer required for Kotlin support since AGP 9.0.")
                .solution("Remove the 'org.jetbrains.kotlin.android' plugin from this project's build file: ${buildFile}.")
                .documentationLink(URI("https://kotl.in/gradle/agp-built-in-kotlin"))
        }
    }

    internal object KotlinAndroidIsIncompatibleWithTheNewAgpDsl :
        ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(
            trace: Throwable,
        ) = build(throwable = trace) {
            title("Failed to apply plugin 'org.jetbrains.kotlin.android'")
                .description("The 'org.jetbrains.kotlin.android' plugin is not compatible with AGP's 9.0 new DSL (`android.newDsl=true` is enabled by default).")
                .solution("Set `android.builtInKotlin=true` in `gradle.properties` and migrate to built-in Kotlin (see https://kotl.in/gradle/agp-built-in-kotlin for guidance), or set `android.newDsl=false` in `gradle.properties` to temporarily bypass this issue.")
                .documentationLink(URI("https://kotl.in/gradle/agp-new-dsl"))
        }
    }

    internal object KMPIsIncompatibleWithTheNewAgpDsl :
        ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(
            androidPluginId: String,
            trace: Throwable,
        ) = build(throwable = trace) {
            title("Failed to apply plugin 'org.jetbrains.kotlin.multiplatform'")
                .description("The 'org.jetbrains.kotlin.multiplatform' plugin with `androidTarget()` enabled is not compatible with AGP's 9.0 new DSL (`android.newDsl=true` is enabled by default).")
                .solution {
                    if (androidPluginId == "com.android.library") {
                        "Please use the 'com.android.kotlin.multiplatform.library' plugin instead of 'com.android.library' (read more: https://kotl.in/gradle/agp-new-kmp)," +
                                " or set `android.newDsl=false` in `gradle.properties` to temporarily bypass this issue."
                    } else {
                        "Please change the structure of your project and move the usage of '$androidPluginId' into a separate subproject. " +
                                "Then migrate this KMP subproject to the 'com.android.kotlin.multiplatform.library' plugin instead of '$androidPluginId' (see https://kotl.in/gradle/agp-new-kmp for guidance). " +
                                "Or set `android.newDsl=false` in `gradle.properties` to temporarily bypass this issue."
                    }
                }
                .documentationLink(URI("https://kotl.in/gradle/agp-new-kmp"))
        }
    }

    internal object KMPAndroidTargetIsIncompatibleWithTheNewAgpKMPPlugin :
        ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(
            trace: Throwable,
        ) = build(throwable = trace) {
            title("Failed to create 'androidTarget()'")
                .description("Enabled `androidTarget()` target is not compatible with 'com.android.kotlin.multiplatform.library' plugin.")
                .solution {
                    "Please migrate your project from using 'androidTarget()' to 'android()' DSL provided by " +
                            "'com.android.kotlin.multiplatform.library' plugin (see https://kotl.in/gradle/agp-new-kmp for guidance)."
                }
                .documentationLink(URI("https://kotl.in/gradle/agp-new-kmp"))
        }
    }

    internal object NonKmpAgpIsDeprecated : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.OTHERS_DEPRECATION) {
        operator fun invoke(androidPluginId: String, alreadyOnAgp9: Boolean) = build {
            val titleStep = title(
                "The 'org.jetbrains.kotlin.multiplatform' plugin deprecated compatibility with Android Gradle plugin"
            )

            val solutionStep = if (androidPluginId == "com.android.library") {
                titleStep
                    .description(
                        """
                        |The 'org.jetbrains.kotlin.multiplatform' plugin is not compatible with 'com.android.library' starting with Android Gradle Plugin 9.0.0.
                        """.trimMargin()
                    )
                    .run {
                        if (alreadyOnAgp9) {
                            solution("Please use the 'com.android.kotlin.multiplatform.library' plugin instead of 'com.android.library'.")
                        } else {
                            solution(
                                "Please update your project to AGP 9.0 or newer (see https://kotl.in/agp9-blog) and " +
                                        "use the 'com.android.kotlin.multiplatform.library' plugin instead of 'com.android.library'."
                            )
                        }
                    }
            } else {
                titleStep
                    .description(
                        """
                        |The 'org.jetbrains.kotlin.multiplatform' plugin is not compatible with '$androidPluginId' starting with Android Gradle Plugin 9.0.0.
                        |
                        |Please change the structure of the your project and move the usage of '$androidPluginId' into a separate subproject. The new subproject should add a dependency on this KMP subproject.
                        |
                        |Read more: https://kotl.in/kmp-project-structure-migration
                        """.trimMargin()
                    )
                    .run {
                        if (alreadyOnAgp9) {
                            solution("Please change the structure of your project and move the usage of '$androidPluginId' into a separate subproject.")
                        } else {
                            solution(
                                "Please update your project to AGP 9.0 or newer (see https://kotl.in/agp9-blog), change the " +
                                        "structure of your project and move the usage of '$androidPluginId' into a separate subproject."
                            )
                        }
                    }
            }
            solutionStep.documentationLink(URI("https://kotl.in/gradle/agp-new-kmp"))
        }
    }

    internal object DeprecatedKotlinAndroidPlugin : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Deprecation) {
        operator fun invoke(
            projectPath: String,
            alreadyOnAgp9: Boolean,
        ) = build {
            title("Deprecated 'org.jetbrains.kotlin.android' plugin usage")
                .description("The 'org.jetbrains.kotlin.android' plugin in project '$projectPath' is no longer required for Kotlin support since AGP 9.0.")
                .run {
                    if (alreadyOnAgp9) {
                        solution("Remove both `android.builtInKotlin=true` and `android.newDsl=false` from `gradle.properties`, then migrate to built-in Kotlin.")
                    } else {
                        solution("Update your project to AGP 9.0 or newer (see https://kotl.in/agp9-blog) and migrate to built-in Kotlin.")
                    }
                }
                .documentationLink(URI("https://kotl.in/gradle/agp-built-in-kotlin"))
        }
    }

    internal object KotlinCompilerVersionWithKotlinDslPlugin : ConfigurationTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(compilerVersion: String, pluginVersion: String) = build {
            title { "Custom Kotlin compiler version with the 'kotlin-dsl' plugin" }
                .description {
                    "Kotlin compiler version '$compilerVersion' set via 'kotlin.compilerVersion' differs from " +
                            "Kotlin Gradle Plugin version '$pluginVersion' in a project that applies the 'kotlin-dsl' plugin.\n" +
                            "The 'kotlin-dsl' plugin relies on the Kotlin version embedded in Gradle. Compiling with a different " +
                            "Kotlin compiler version is experimental and may fail depending on the Gradle and Kotlin versions."
                }
                .solution { "Remove 'kotlin.compilerVersion' from projects that apply the 'kotlin-dsl' plugin." }
                .documentationLink(URI("https://kotl.in/build-tools-api-compiler-versions")) { url ->
                    "Learn more about using a different Kotlin compiler version: $url"
                }
        }
    }

    internal object JvmSourceSetCreatedBeforeCompilation : ConfigurationTimeDiagnosticFactory(
        FATAL,
        DiagnosticGroup.Kgp.Misconfiguration
    ) {
        operator fun invoke(targetName: String, sourceSetName: String, compilationName: String) = build {
            title { "The compilation cannot be created after its default source set" }
                .description {
                    """
                        The source set '$sourceSetName' is already created and conflicts with the compilation '$compilationName'.
                        
                        Instead of creating the source set '$sourceSetName' manually, consider creating the 'compilation' and resolving
                        the source set from there.
                    
                        kotlin {
                            val compilation = $targetName().compilations.create("$compilationName")
                            val sourceSet = compilation.defaultSourceSet
                        }
                        """.trimIndent()
                }
                .solution("Use the source set created by the compilation instead of creating it manually")
        }
    }

    internal object SourceSetsAccessInAndroidExtension : ConfigurationTimeDiagnosticFactory(
        ERROR,
        DiagnosticGroup.Kgp.Deprecation
    ) {
        operator fun invoke(trace: Throwable? = null) = build(throwable = trace) {
            title { "sourceSets collection in Kotlin Android is deprecated" }
                .description {
                    """
                        Kotlin Source Sets collection in Android extension should not be used and is deprecated now.
                    """.trimIndent()
                }
                .solution { "Use source set alternative provided by Android Gradle Plugin: https://kotl.in/b2vftz" }
                .documentationLink(URI("https://youtrack.jetbrains.com/issue/KT-74451"))
        }
    }

    internal object KotlinCompilerVersionNotFound : ConfigurationTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.COMPILATION_KOTLIN) {
        operator fun invoke(compilerVersion: String, attemptedVersion: String, resolutionFailure: String?) = build {
            val message = if (attemptedVersion == compilerVersion) {
                "Could not find Kotlin compiler version '$attemptedVersion' set via 'kotlin.compilerVersion'."
            } else {
                "Could not find Kotlin compiler version '$attemptedVersion'. " +
                        "A dependency resolution rule replaced version '$compilerVersion' set via 'kotlin.compilerVersion'."
            }
            title { "Kotlin compiler version not found" }
                .description { message + resolutionFailure?.let { "\n$it" }.orEmpty() }
                .solution {
                    "Check that Kotlin compiler version '$attemptedVersion' exists and that a repository hosting it is configured."
                }
        }
    }

    internal object KotlinCompilerVersionNotAppliedToNativeTargets : ConfigurationTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.COMPILATION_KOTLIN) {
        operator fun invoke(compilerVersion: String, pluginVersion: String, nativeTargets: List<String>) = build {
            title { "Kotlin compiler version cannot be applied to all targets" }
                .description {
                    "Kotlin compiler version '$compilerVersion' set via 'kotlin.compilerVersion' cannot be applied " +
                            "to Kotlin/Native targets: ${nativeTargets.joinToString { "'$it'" }}.\n" +
                            "Kotlin/Native compilation currently does not run through the Build Tools API, so these targets compile " +
                            "with Kotlin compiler version '$pluginVersion' of the Kotlin Gradle Plugin."
                }
                .solution { "Remove 'kotlin.compilerVersion' to compile all targets with the same Kotlin compiler version." }
                .documentationLink(URI("https://kotl.in/build-tools-api-compiler-versions")) { url ->
                    "Learn more about using a different Kotlin compiler version: $url"
                }
        }
    }

    internal object KotlinCompilerPlatformUnsupported : ToolingDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.COMPILATION_KOTLIN) {
        operator fun invoke(
            taskPath: String,
            platform: String,
            compilerVersion: String,
            pluginVersion: String,
            cause: Throwable? = null,
        ) = build(throwable = cause) {
            title { "Kotlin compiler version does not support the platform" }
                .description {
                    "Task '$taskPath' cannot run because Kotlin compiler version '$compilerVersion' " +
                            "does not support $platform compilation through the Build Tools API.\n" +
                            "The compiler version comes from 'kotlin.compilerVersion' or a dependency resolution rule " +
                            "for 'kotlin-build-tools-impl'. By default, it is Kotlin Gradle Plugin version '$pluginVersion'."
                }
                .solution { "Use a Kotlin compiler version that supports $platform compilation." }
                .documentationLink(URI("https://kotl.in/build-tools-api-compiler-versions")) { url ->
                    "Learn more about using a different Kotlin compiler version: $url"
                }
        }
    }

    internal object NativeImageDaemonUnsupportedCompilerVersion : ToolingDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(taskPath: String, compilerVersion: String, pluginVersion: String) = build {
            title { "Kotlin compiler version does not support the native image daemon" }
                .description {
                    "Task '$taskPath' cannot run with 'kotlin.compiler.execution.strategy=native-daemon' because " +
                            "Kotlin compiler version '$compilerVersion' does not support the native image daemon. " +
                            "The native image daemon is available since Kotlin compiler version '$NATIVE_IMAGE_DAEMON_MIN_COMPILER_VERSION'.\n" +
                            "The compiler version comes from 'kotlin.compilerVersion' or a dependency resolution rule " +
                            "for 'kotlin-build-tools-impl'. By default, it is Kotlin Gradle Plugin version '$pluginVersion'."
                }
                .solutions {
                    listOf(
                        "Use Kotlin compiler version '$NATIVE_IMAGE_DAEMON_MIN_COMPILER_VERSION' or later.",
                        "Set 'kotlin.compiler.execution.strategy' to 'daemon' or 'in-process'.",
                    )
                }
                .documentationLink(URI("https://kotl.in/build-tools-api-compiler-versions")) { url ->
                    "Learn more about using a different Kotlin compiler version: $url"
                }
        }

        const val NATIVE_IMAGE_DAEMON_MIN_COMPILER_VERSION = "2.5.20"
    }

    internal object KotlinCompilerVersionWithoutBuildToolsApi : ToolingDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.COMPILATION_KOTLIN) {
        operator fun invoke(taskPath: String, compilerVersion: String, pluginVersion: String, propertyName: String) = build {
            title { "Kotlin compiler version cannot be applied without the Build Tools API" }
                .description {
                    "Task '$taskPath' cannot use Kotlin compiler version '$compilerVersion' set via 'kotlin.compilerVersion' " +
                            "because '$propertyName=false' disables the Build Tools API.\n" +
                            "Such a task can only use version '$pluginVersion', which matches the Kotlin Gradle Plugin."
                }
                .solutions {
                    listOf(
                        "To use Kotlin compiler version '$compilerVersion', remove '$propertyName=false'.",
                        "To keep the Build Tools API disabled, remove 'kotlin.compilerVersion'.",
                    )
                }
                .documentationLink(URI("https://kotl.in/build-tools-api-compiler-versions")) { url ->
                    "Learn more about using a different Kotlin compiler version: $url"
                }
        }
    }

    internal object DuplicateJsBrowserTestFrameworkConfiguration : ConfigurationTimeDiagnosticFactory(
        predefinedSeverity = ERROR,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.VERIFICATION_TESTING,
    ) {
        operator fun invoke() = build {
            title { "Duplicate JS browser test framework configuration" }
                .description {
                    "JS browser test framework has been configured using both the new test {} DSL and the old testTask {} " +
                            "DSL. The behavior in this scenario is undefined."
                }
                .solution { "Please use either the old DSL or the new one, but not both" }
                .documentationLink(URI("https://kotl.in/new-js-browser-test-dsl"))
        }
    }

    internal object NonExistentCustomBrowserExecutable : ConfigurationTimeDiagnosticFactory(
        predefinedSeverity = ERROR,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.VERIFICATION_TESTING,
    ) {
        operator fun invoke(runnerName: String, executable: File) = build {
            title { "Non-existent custom browser executable" }
                .description {
                    "Custom browser executable for runner '$runnerName' does not exist at path: $executable"
                }
                .solution {
                    "Specify a path to an existing browser executable for runner '$runnerName'"
                }
        }
    }

    internal object NoBrowserSpecifiedForJsBrowserTestFramework : ConfigurationTimeDiagnosticFactory(
        predefinedSeverity = WARNING,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.VERIFICATION_TESTING,
    ) {
        operator fun invoke(targetName: String) = build {
            title { "No browser runner is specified for the browser test configuration" }
                .description {
                    """
                    No browser runner is specified for the $targetName browser test configuration.
                    Chromium runner will be used as default.
                    
                    kotlin {
                      $targetName {
                        browser {
                          test {
                            // no browser runners configured
                            // chromium() will be used as default
                          }
                        }
                      }
                    }
                    """.trimIndent()
                }
                .solution { "Please specify at least one browser runner explicitly" }
                .documentationLink(URI("https://kotl.in/new-js-browser-test-dsl"))
        }
    }

    internal object UnsupportedJsBrowserTestRunnerType : ConfigurationTimeDiagnosticFactory(
        predefinedSeverity = ERROR,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.VERIFICATION_TESTING,
    ) {
        operator fun invoke(runnerName: String, runnerType: String) = build {
            title { "Unsupported browser test runner type" }
                .description {
                    "Browser test runner '$runnerName' of type '$runnerType' cannot be added to the 'browserRunners' collection. " +
                            "Only runners declared via chromium(), firefox(), or webkit() are supported. " +
                            "Custom browser test runners are not supported yet. " +
                            "Follow https://youtrack.jetbrains.com/issue/KT-86706 for updates on custom browser test runner support."
                }
                .solution { "Declare browser test runners using chromium(), firefox(), or webkit() in the 'test {}' block." }
                .documentationLink(URI("https://kotl.in/new-js-browser-test-dsl"))
        }
    }

    internal object ConflictingJsBrowserTestRunnerName : ConfigurationTimeDiagnosticFactory(
        predefinedSeverity = ERROR,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.VERIFICATION_TESTING,
    ) {
        operator fun invoke(runnerName: String) = build {
            title { "Conflicting browser test runner name" }
                .description {
                    "Cannot declare browser test runner with name '$runnerName': " +
                            "a browser test runner with the same name is already declared via different runner type. "
                }
                .solution { "Use different name for the runner." }
                .documentationLink(URI("https://kotl.in/new-js-browser-test-dsl"))
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    internal object BrowserBundlerAlreadyDefined : ConfigurationTimeDiagnosticFactory(
        predefinedSeverity = ERROR,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
    ) {
        operator fun invoke(
            targetName: String,
            definedBundler: KotlinBrowserBundler,
            requestedBundler: KotlinBrowserBundler,
        ) = build {
            title { "Browser bundler is already defined" }
                .description {
                    """
                    The '$definedBundler' bundler is already defined for the browser execution environment of the '$targetName' target,
                    so it can't be changed to '$requestedBundler'.
                    The bundler is chosen when the 'browser { }' block is configured for the first time and can't be changed afterwards,
                    because the corresponding bundler tasks are already registered.
                    """.trimIndent()
                }
                .solution {
                    "Please declare the same bundler in all 'browser(${requestedBundler.name}) { }' blocks of the '$targetName' target"
                }
        }
    }

    internal object SwiftPMLinkagePackageNotIntegratedInXcodeProject : ConfigurationTimeDiagnosticFactory(
        FATAL,
        DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.OTHERS_XCODE,
    ) {
        operator fun invoke(integrationName: String, command: String) = build {
            title { "SwiftPM linkage package not integrated into Xcode project" }
                .description { "You have SwiftPM dependencies with $integrationName integration." }
                .solution { "Please integrate with synthetic import linkage project by running the following command: $command" }
        }
    }

    internal object WasmCompilationModeInvalidValue : ConfigurationTimeDiagnosticFactory(
        WARNING,
        DiagnosticGroup.Kgp.Misconfiguration,
    ) {
        operator fun invoke(value: String, propertyName: String, validValues: List<String>) = build {
            title { "Invalid Wasm compilation mode property value" }
                .description {
                    "The value '$value' is invalid for the '$propertyName' property. " +
                            "Falling back to the default value: ${WasmCompilationMode.MONOLITH}."
                }
                .solution {
                    "Please use one of the valid values: ${validValues.joinToString(", ")}."
                }
        }
    }

    internal object PluginLoadedInMultipleProjectsError : ConfigurationTimeDiagnosticFactory(
        ERROR,
        DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.BUILD_LOGIC,
    ) {
        operator fun invoke(loadedInProjectsByVersion: Map<String, List<String>>) = build {
            title {
                "The Kotlin Gradle plugin was loaded multiple times in different subprojects, " +
                        "which is not supported and may break the build."
            }
                .description {
                    "The Kotlin plugin was loaded in the following projects:" +
                            loadedInProjectsByVersion.toSortedMap().entries
                                .joinToString(prefix = "\n", separator = "\n", postfix = "\n") { (version, projects) ->
                                    projects.sorted().joinToString(limit = 4, prefix = "- ", postfix = " (version $version)") { "'$it'" }
                                } +
                            "This might happen in subprojects that apply the Kotlin plugins with the Gradle " +
                            "'plugins { ... }' DSL if they specify explicit versions, even if the versions are equal."
                }
                .solution {
                    "Please add the Kotlin plugin to the common parent project or the root project, then remove " +
                            "the versions in the subprojects. If the parent project does not need the plugin, add " +
                            "'apply false' to the plugin line. As a last resort, set the " +
                            "kotlin.pluginLoadedInMultipleProjects.ignore=true property to suppress the error. " +
                            "See: https://docs.gradle.org/current/userguide/plugins.html#sec:subprojects_plugins_dsl"
                }
        }
    }

    internal object SharedNpmProjectRegisteredTooLate : ConfigurationTimeDiagnosticFactory(
        WARNING,
        DiagnosticGroup.Kgp.Misconfiguration,
    ) {
        operator fun invoke(projectPath: String) = build {
            title { "Project is not added to the shared npm project" }
                .description {
                    "Project '$projectPath' has a JS or WasmJS target, but it was configured after the shared npm project collected its projects. " +
                            "Its npm dependencies are not added to the shared npm project."
                }
                .solution {
                    "Do not resolve the shared npm project's dependencies before all projects are configured."
                }
        }
    }

    internal object SharedNpmProjectEcosystemPluginMissing : ConfigurationTimeDiagnosticFactory(
        WARNING,
        DiagnosticGroup.Kgp.Misconfiguration,
    ) {
        operator fun invoke(isolatedProjectsEnabled: Boolean) = build(severity = if (isolatedProjectsEnabled) ERROR else WARNING) {
            title { "Kotlin ecosystem plugin is not applied" }
                .description {
                    if (isolatedProjectsEnabled) {
                        "The shared npm project requires the '$KOTLIN_ECOSYSTEM_PLUGIN_ID' settings plugin when Isolated Projects is enabled. " +
                                "Without it, projects with JS or WasmJS targets cannot be added to the shared npm project."
                    } else {
                        "The shared npm project requires the '$KOTLIN_ECOSYSTEM_PLUGIN_ID' settings plugin. " +
                                "Without it, the Kotlin Gradle plugin sets up the shared npm project in the root project " +
                                "from other projects, which is incompatible with Isolated Projects."
                    }
                }
                .solution {
                    "Apply the '$KOTLIN_ECOSYSTEM_PLUGIN_ID' plugin in the settings script: plugins { id(\"$KOTLIN_ECOSYSTEM_PLUGIN_ID\") }"
                }
        }
    }

    internal object NpmDependencyInGradleScope : ConfigurationTimeDiagnosticFactory(
        WARNING,
        DiagnosticGroup.Kgp.Deprecation,
        predefinedProblemGroup = PredefinedProblemGroup.DEPENDENCIES_DECLARATION,
    ) {
        operator fun invoke(usages: List<NpmDependencyInGradleScopeUsage>) = build {
            val deprecatedDeclarations = usages
                .map { "    - '${it.sourceSetName}' source set: ${it.dependencyScope}(${it.deprecatedDeclaration})" }
                .distinct()
                .sorted()
                .joinToString("\n")

            val replacements = usages
                .map {
                    "Replace '${it.dependencyScope}(${it.deprecatedDeclaration})' with '${it.replacement}' " +
                            "in the '${it.sourceSetName}' source set."
                }
                .distinct()
                .sorted()

            title("NPM dependencies are declared in Gradle dependency scopes")
                .description {
                    """
                    |NPM dependencies are passed to Gradle dependency scopes:
                    |$deprecatedDeclarations
                    |
                    |This is deprecated. Declare NPM dependencies just by calling npm, npmDev, npmOptional and so on.
                    |Don't wrap them to Gradle dependency scopes api, implementation, runtimeOnly etc.
                    """.trimMargin()
                }
                .solutions { replacements }
        }
    }

    /*
     * Execution-time diagnostics.
     * They are reported from tasks, work actions, transforms, and build services through the APIs in UsesKotlinToolingDiagnostics.kt.
     */

    internal object IncompatibleBinaryTaskConfiguration : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PACKAGING_NATIVE_LINKING) {
        operator fun invoke(taskPath: String, binaryName: String, debuggable: Boolean, optimized: Boolean) =
            build(
                builder = incompatibleBinaryConfigurationDiagnostic(
                    binaryName = binaryName,
                    debuggable = debuggable,
                    optimized = optimized,
                    contextDescription = "built by task '$taskPath'",
                    contextSolution = "(in the build script affecting '$taskPath')"
                )
            )
    }

    object NoApplicationTargetFoundDiagnostic : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.OTHERS_XCODE) {
        operator fun invoke(xcodeProject: File) = buildDiagnostic(
            title = "No application target found in Xcode project",
            description = "Could not find any application target in '${xcodeProject.path}'. The Kotlin plugin cannot verify framework integration.",
            solution = "Please create an application target in your Xcode project to consume the Kotlin framework.",
            documentationUrl = URI("https://kotl.in/xcode-target-setup"),
        )
    }

    object MissingXcodeTargetDiagnostic : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.OTHERS_XCODE) {
        operator fun invoke(missingTargets: List<KonanTarget>, xcodeProject: File) = build {
            title("Kotlin targets not configured in Xcode")
                .description {
                    val missingTargetsString = missingTargets.joinToString("\n") { " - '${it.name}'" }
                    """
                    |The following Kotlin targets are not linked to any Xcode application target in '${xcodeProject.name}':
                    |$missingTargetsString
                    """.trimMargin()
                }
                .solutions {
                    missingTargets.map {
                        when (it.family) {
                            Family.WATCHOS -> "'watchOS Application'"
                            Family.TVOS -> "'tvOS Application'"
                            Family.OSX -> "'macOS Application'"
                            Family.IOS -> "'iOS Application'"
                            else -> null
                        }
                    }.distinct().mapNotNull { app ->
                        "Add the following new application targets to your Xcode project: $app and setup embedAndSign task invocation for it."
                    }
                }
                .documentationLink(URI("https://kotl.in/xcode-target-setup")) { url ->
                    "Learn how to set up an application target in your Xcode project: $url"
                }
        }
    }

    /**
     * Reported by compile tasks. See [UnsupportedKotlinArchiveUsageAtConfiguration] for the configuration-time counterpart.
     */
    object UnsupportedKotlinArchiveUsage : ExecutionTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_ARTIFACT_RESOLUTION) {
        operator fun invoke(
            libraries: Collection<File>,
            resolvedByMavenCoordinates: String? = null,
        ) = build(
            idSuffix = unsupportedKotlinArchiveUsageIdSuffix(libraries, resolvedByMavenCoordinates),
            builder = unsupportedKotlinArchiveUsageDiagnostic(libraries, resolvedByMavenCoordinates),
        )
    }

    internal object IncompleteKotlinArchivePublication : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke(missingTargetNames: Collection<String>, hostName: String) =
            build {
                val targetsList = missingTargetNames.sorted().joinToString(separator = "\n* ", prefix = "* ")

                title("Kotlin Archive publication is incomplete")
                    .description(
                        """
                        |The Kotlin Archive keeps several targets in one artifact, so it must be built on a host that supports all of them.
                        |These targets are not publishable on the current host platform ($hostName), but configured to be stored in Kotlin Archive:
                        |$targetsList
                        """.trimMargin()
                    )
                    .solutions {
                        listOf(
                            "Run the publish task on a host platform that supports all targets of the project.",
                            "If you need it for testing purposes, and plan to publish only to local repositories, add " +
                                    "'$KOTLIN_ALLOW_INCOMPLETE_KOTLIN_ARCHIVE_PUBLICATION=true' to your local Gradle properties.",
                        )
                    }
                    .documentationLink(URI("https://kotl.in/kar"))
            }
    }

    internal object NativeCacheDisabledDiagnostic : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PACKAGING_NATIVE_LINKING) {
        operator fun invoke(
            kotlinVersion: StdlibKotlinVersion,
            buildType: String,
            binaryName: String,
            targetName: String,
            reason: String,
            issueUrl: URI?,
        ) = build {
            title("Kotlin/Native cache is disabled")
                .description {
                    """
                    The Kotlin/Native cache has been disabled for the $buildType binary '$binaryName' on target '$targetName'.
                    Build times for '$targetName' ($buildType) may be slower as a result.
                    
                    Reason: $reason
                    """.trimIndent()
                }
                .solution {
                    "Investigate if '$reason' is still relevant for $kotlinVersion to re-enable caching for '$targetName'."
                }
                .documentationLink(issueUrl ?: URI("https://kotl.in/disable-native-cache"))
        }
    }

    internal object NativeCacheRedundantDiagnostic : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PACKAGING_NATIVE_LINKING) {
        operator fun invoke(
            buildType: String,
            binaryName: String,
            targetName: String,
            hostName: String,
        ) = build {
            title("Kotlin/Native cache disable configuration is redundant")
                .description {
                    """
                    The Kotlin/Native cache has been explicitly disabled for the $buildType binary '$binaryName' on target '$targetName'.
                    However, this target does not support caching on the current host '$hostName' regardless of configuration.
                    """.trimIndent()
                }
                .solution {
                    "Remove the configuration that disables the cache for '$binaryName'. " +
                            "Since caching is not supported for this target on this host, this configuration has no effect."
                }
                .documentationLink(URI("https://kotl.in/disable-native-cache"))
        }
    }

    object InconsistentTargetCompatibilityForKotlinAndJavaTasks : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(
            javaTaskName: String,
            targetCompatibility: String,
            kotlinTaskName: String,
            jvmTarget: String,
            severity: KotlinToolingDiagnosticsSeverity,
        ) = build(severity = severity) {
            title("Inconsistent JVM Target Compatibility Between Java and Kotlin Tasks")
                .description {
                    """
                    Inconsistent JVM-target compatibility detected for tasks '$javaTaskName' ($targetCompatibility) and '$kotlinTaskName' ($jvmTarget).
                    """.trimIndent()
                }
                .solution {
                    "Consider using JVM Toolchain: https://kotl.in/gradle/jvm/toolchain"
                }
                .documentationLink(URI("https://kotl.in/gradle/jvm/target-validation")) { url ->
                    "Learn more about JVM-target validation: $url"
                }
        }
    }

    object XCFrameworkDifferentInnerFrameworksName : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PACKAGING_DISTRIBUTIONS) {
        operator fun invoke(xcFramework: String, innerFrameworks: String) = build {
            title("XCFramework Name Mismatch with Inner Frameworks")
                .description {
                    "Name of XCFramework '$xcFramework' differs from inner frameworks name '$innerFrameworks'! Framework renaming is not supported yet"
                }
                .solution {
                    "Please make sure that the name of the XCFramework matches the name of the inner frameworks"
                }
        }
    }

    object XcodeArchitectureNotConfiguredInGradle : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.INVOCATION) {
        operator fun invoke(missingTargets: List<String>, frameworkName: String) = build {
            val renderedTargets = missingTargets.sorted().joinToString(separator = ", ")
            title("Xcode Requested Architecture Not Configured in Gradle")
                .description {
                    """
                    Xcode requested target architectures that are not configured in your Gradle build: $renderedTargets.
                    The framework '$frameworkName' cannot be built for these target architectures.
                    """.trimIndent()
                }
                .solutions(
                    "Add the missing Kotlin/Native target(s) to your kotlin {} block in build.gradle.kts",
                    "Or exclude unsupported architectures in your Xcode project's Build Settings by setting EXCLUDED_ARCHS"
                )
        }
    }

    object DependencyDoesNotPhysicallyExist : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_ARTIFACT_RESOLUTION) {
        operator fun invoke(dependency: File) = build {
            title("Specified Dependency Does Not Exist")
                .description {
                    "Unable to find the dependency at the location '${dependency.absolutePath}'."
                }
                .solution {
                    "Please make sure that the dependency exists at the specified location or ensure that dependency declarations are correct in your project."
                }
        }
    }

    object XcodeVersionTooHighWarning : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke(xcodeVersionString: String, maxTested: String) = build {
            title("Xcode Version Too High for Kotlin Gradle Plugin")
                .description {
                    """
                    Kotlin <-> Xcode compatibility issue:
                    The selected Xcode version ($xcodeVersionString) is higher than the maximum known to the Kotlin Gradle Plugin.
                    Stability in such configuration hasn't been tested, please report encountered issues to https://kotl.in/issue
                    
                    Maximum tested Xcode version: $maxTested
                    """.trimIndent()
                }
                .solution {
                    "To suppress this message add '${PropertiesProvider.PropertyNames.KOTLIN_APPLE_XCODE_COMPATIBILITY_NOWARN}=true' to your gradle.properties"
                }
        }
    }

    object XcodeUserScriptSandboxingDiagnostic : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.OTHERS_XCODE) {
        operator fun invoke(userScriptSandboxingEnabled: Boolean) = build {
            title("User Script Sandboxing Enabled in Xcode Project")
                .description {
                    """
                    ${if (userScriptSandboxingEnabled) "You" else "BUILT_PRODUCTS_DIR is not accessible, probably you"} have sandboxing for user scripts enabled.
                    
                    In your Xcode project, navigate to "Build Setting",
                    and under "Build Options" set "User script sandboxing" (ENABLE_USER_SCRIPT_SANDBOXING) to "NO".
                    Then, run "./gradlew --stop" to stop the Gradle daemon
                    """.trimIndent()
                }
                .solution {
                    "Please disable user script sandboxing in your Xcode project."
                }
                .documentationLink(URI("https://kotl.in/iq4uke")) { url ->
                    "For more information, see documentation: $url"
                }
        }
    }

    /**
     * Execution-time counterpart of [SwiftExportInvalidModuleName], reported as FATAL while the Swift Export task runs,
     * where an ERROR is only logged.
     */
    object SwiftExportInvalidModuleNameAtExecution : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        override val id: String = SwiftExportInvalidModuleName.id

        /**
         * @param module the project path or coordinates of the module the name is for
         * @param dsl where to provide a name instead of the one generated from [module], `null` if the name was provided
         */
        operator fun invoke(
            moduleName: String,
            module: String,
            dsl: String? = null,
        ) = build(builder = swiftExportInvalidModuleNameDiagnostic(moduleName, module, dsl))
    }

    /**
     * Execution-time counterpart of [SwiftExportReservedModuleName], reported as FATAL while the Swift Export task runs,
     * where an ERROR is only logged.
     */
    object SwiftExportReservedModuleNameAtExecution : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        override val id: String = SwiftExportReservedModuleName.id

        /**
         * @param reservedModuleName the reserved Swift module name
         * @param module the project path or coordinates of the module the name is for
         * @param integrationDsl the DSL block of the integration that exports the module, such as `xcodeIntegration`;
         * `null` when no single integration is in play
         */
        operator fun invoke(
            reservedModuleName: String,
            module: String,
            integrationDsl: String? = null,
        ) = build(builder = swiftExportReservedModuleNameDiagnostic(reservedModuleName, module, integrationDsl))
    }

    object SwiftExportModuleResolutionError : ExecutionTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_GRAPH_RESOLUTION) {
        /**
         * @param modules the modules that were requested but not found, rendered for the user
         * @param dsl the DSL snippet the request came from, so the message points at the right place
         * @param severity FATAL for a missing `export()` module. The diagnostic is reported while the Swift Export task
         * runs, after `checkKotlinGradlePluginConfigurationErrors`, so an ERROR is only logged and the build goes on.
         */
        operator fun invoke(
            modules: List<String>,
            dsl: String = "swiftExport { export() }",
            severity: KotlinToolingDiagnosticsSeverity = ERROR,
        ) = build(severity = severity) {
            title("Swift Module Resolution Error")
                .description {
                    "The following modules specified in $dsl were not found in the resolved components: ${
                        modules.joinToString(
                            ", "
                        )
                    }"
                }
                .solution {
                    "Please check the module name and ensure it is correct."
                }
        }
    }

    /**
     * FATAL because it is reported after `checkKotlinGradlePluginConfigurationErrors` has run, where an ERROR would
     * only be logged.
     */
    object SwiftExportDuplicateModuleNames : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        /**
         * @param duplicates final Swift module name to the components that produced it
         * @param integrationDsl the DSL block of the integration that exports them, such as `xcodeIntegration`
         */
        operator fun invoke(duplicates: Map<String, List<String>>, integrationDsl: String) = build {
            title("Duplicate Swift Module Names")
                .description {
                    "The following Swift module names are produced by more than one module (compared ignoring case):\n" +
                            duplicates.entries.joinToString("\n") { (moduleName, owners) ->
                                "  '$moduleName': ${owners.joinToString(", ")}"
                            }
                }
                .solution {
                    "Give each module a distinct name with " +
                            "export { swift { $integrationDsl { configure(dependency) { moduleName = \"...\" } } } }. " +
                            "If the collision is with the root module's own name, rename the root module instead with " +
                            "export { swift { moduleName = \"...\" } }."
                }
        }
    }

    object SwiftExportUnsupportedMetadataSchemaVersion : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_ARTIFACT_RESOLUTION) {
        /**
         * @param component the dependency that published the metadata, rendered for the user
         * @param foundSchemaVersion the schema version found in the published metadata
         * @param supportedSchemaVersion the schema version supported by this Kotlin Gradle plugin
         */
        operator fun invoke(component: String, foundSchemaVersion: Int, supportedSchemaVersion: Int) = build {
            title("Unsupported Swift Export Metadata Schema Version")
                .description {
                    "The Swift Export metadata published by '$component' uses schema version $foundSchemaVersion, " +
                            "but this version of the Kotlin Gradle plugin only supports schema version $supportedSchemaVersion. " +
                            "The metadata is ignored and default Swift Export options are used for this module."
                }
                .solution {
                    "Please update the Kotlin Gradle plugin to a version that supports schema version $foundSchemaVersion."
                }
        }
    }

    object SwiftExportMalformedMetadata : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_ARTIFACT_RESOLUTION) {
        /**
         * @param component the dependency that published the metadata, rendered for the user
         * @param reason the underlying decoding failure message, if available
         */
        operator fun invoke(component: String, reason: String?) = build {
            title("Malformed Swift Export Metadata")
                .description {
                    "The Swift Export metadata published by '$component' could not be read because it is malformed" +
                            (reason?.let { ": $it" } ?: ".")
                }
                .solution {
                    "This is likely a bug, please report it to the relevant issue tracker for '$component'."
                }
        }
    }

    object SwiftExportMinimumDeployTargetError : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(
            deploymentTargetSettingName: String,
            actualDeploymentTarget: String,
            minimumDeploymentTarget: String,
        ) = build {
            title("Swift Export Deployment Target Too Low")
                .description {
                    """
                    Swift Export needs $deploymentTargetSettingName to be $minimumDeploymentTarget or newer, but the Xcode target is built with $actualDeploymentTarget.
                    The generated Swift code uses APIs that only exist since $minimumDeploymentTarget, so it cannot compile against $actualDeploymentTarget.
                    """.trimIndent()
                }
                .solution {
                    "Raise $deploymentTargetSettingName to $minimumDeploymentTarget or newer in the build settings of your Xcode target."
                }
        }
    }

    object SwiftPMLocalPackageDirectoryNotFound : ExecutionTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_DECLARATION) {
        operator fun invoke(resolvedPath: String, originalPath: String) = build {
            title("Local SwiftPM Package Directory Not Found")
                .description {
                    "Local SwiftPM package directory does not exist: $resolvedPath\n" +
                            "Path was resolved from: layout.projectDirectory.dir(\"$originalPath\")"
                }
                .solutions {
                    listOf(
                        "Verify the path '$originalPath' is correct relative to the project directory",
                        "Create the SwiftPM package directory at: $resolvedPath"
                    )
                }
        }
    }

    object SwiftPMLocalPackageMissingManifest : ExecutionTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_DECLARATION) {
        operator fun invoke(resolvedPath: File) = build {
            title("Local SwiftPM Package Missing Package.swift")
                .description { "Local SwiftPM package is missing Package.swift manifest: ${resolvedPath.absolutePath}" }
                .solutions {
                    listOf(
                        "Create a Package.swift file in: ${resolvedPath.absolutePath}",
                        "Initialize a new SwiftPM package using 'swift package init'"
                    )
                }
        }
    }

    object SwiftPMLocalPackageInvalidName : ExecutionTimeDiagnosticFactory(ERROR, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DEPENDENCIES_DECLARATION) {
        operator fun invoke(originalPath: String) = build {
            title("Cannot Infer SwiftPM Package Name")
                .description { "Cannot infer package name from path '$originalPath'" }
                .solution { "Provide an explicit packageName parameter in the localPackage() call" }
        }
    }

    object IcFirMisconfigurationLV : ExecutionTimeDiagnosticFactory(
        predefinedSeverity = FATAL,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.COMPILATION_KOTLIN,
    ) {
        operator fun invoke(
            taskPath: String,
            languageVersion: KotlinVersion,
        ) = build {
            title("FIR based incremental compilation Kotlin version 1.x compatibility")
                .description {
                    "FIR based incremental compilation is enabled for '$taskPath'," +
                            " but 'compilerOptions.languageVersion' is set to '${languageVersion.stringValue}'."
                }
                .solution {
                    "Set 'compilerOptions.languageVersion' to 2.0 or higher."
                }
        }
    }

    object BlankFreeCompilerArgs : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.COMPILATION_KOTLIN) {
        operator fun invoke(taskPath: String) = build {
            title("Blank Free Compiler Arguments")
                .description {
                    "Task '$taskPath' has blank values in 'freeCompilerArgs'. " +
                            "The Kotlin compiler can interpret them as source paths, " +
                            "which can fail the compilation or compile unrelated files."
                }
                .solution { "Remove blank values from 'freeCompilerArgs'" }
        }
    }

    object KaptClassLoadersCacheWithCompileClasspathDiscovery : ExecutionTimeDiagnosticFactory(
        predefinedSeverity = WARNING,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.COMPILATION_KOTLIN,
    ) {
        operator fun invoke(classLoadersCacheSize: Int) = build {
            title("Kapt annotation processor classloaders cache is disabled")
                .description(
                    "The cache cannot be used together with annotation processor discovery from the compilation classpath," +
                            " which is deprecated. 'kapt.classloaders.cache.size=$classLoadersCacheSize' has no effect" +
                            " until 'kapt.include.compile.classpath=false' is also set."
                )
                .solutions(
                    "Set 'kapt.include.compile.classpath=false' together with 'kapt.classloaders.cache.size' in 'gradle.properties'.",
                    "If you disable discovery, declare every annotation processor in a 'kapt' configuration.",
                )
        }
    }

    object KaptMemoryLeakDetectionWithClassLoadersCache : ExecutionTimeDiagnosticFactory(
        predefinedSeverity = WARNING,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.COMPILATION_KOTLIN,
    ) {
        operator fun invoke() = build {
            title("Kapt memory leak detection may report false positives")
                .description(
                    "Cached annotation processor classloaders are kept alive between builds on purpose, so the 'standard'" +
                            " memory leak detection mode cannot tell them from leaked ones and reports suspicious static fields" +
                            " of cached processors as the 'paranoid' mode does."
                )
                .solutions(
                    "Set 'kapt.classloaders.cache.size=0' in 'gradle.properties' to disable the classloaders cache.",
                    "Set 'detectMemoryLeaks = \"none\"' in the 'kapt' extension to disable memory leak detection.",
                )
        }
    }

    object AbiValidationUnsupportedTarget : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Experimental, PredefinedProblemGroup.VERIFICATION_CODE_QUALITY) {
        operator fun invoke(targetType: KlibTargetType): ExecutionTimeDiagnostic = build {
            title("ABI Validation: unsupported target")
                .description {
                    "Target ${targetType.canonicalName} is not supported by the host compiler and a KLib ABI dump could not be directly generated for it."
                }
                .solution {
                    "Build project on suitable machine"
                }
        }
    }

    internal object PomMisconfigured : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.DELIVERY_PUBLISHING) {
        operator fun invoke(description: String, solution: String, link: String? = null) = build {
            title("There was a problem with the Maven POM file configuration.")
                .description(description)
                .solution(solution)
                .apply {
                    link?.let { documentationLink(URI(it)) }
                }
        }
    }

    internal object SigningMisconfigured : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PACKAGING_SIGNING) {
        operator fun invoke(description: String, solution: String, link: String? = null) = build {
            title("There was a problem with the artifact signing configuration.")
                .description(description)
                .solution(solution)
                .apply {
                    link?.let { documentationLink(URI(it)) }
                }
        }
    }

    object SomePublicationsNotSigned : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PACKAGING_SIGNING) {
        operator fun invoke(publications: List<String>) = build {
            title("Signing is not enabled for some publications.")
                .description("Publishing unsigned publications to Maven Central will fail validation.")
                .solution("Configure signing for the following publications if you plan to publish them to Maven Central: ${publications.joinToString()}")
                .documentationLink(URI("https://kotl.in/9l92c3"))
        }
    }

    object DeprecatedKotlinVersionKotlinDsl : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.OTHERS_DEPRECATION) {
        internal class VersionMetadata(
            val version: KotlinVersion,
            val type: String,
            val accessor: String,
            val languageVersionUnsupportedLevel: KotlinToolingDiagnosticsSeverity,
        )

        operator fun invoke(versionMetadata: List<VersionMetadata>, nonDeprecatedVersion: KotlinVersion?): ExecutionTimeDiagnostic {
            val level = versionMetadata.maxOfOrNull { it.languageVersionUnsupportedLevel }
            val accessors = versionMetadata.joinToString(" and ") { "`compilerOptions.${it.accessor}`" }
            return build(severity = level) {
                title("Unsupported Kotlin plugin version")
                    .description {
                        val isPlural = versionMetadata.size > 1
                        val entries = versionMetadata.joinToString("\n") { meta ->
                            "|- ${meta.type} version: ${meta.version.stringValue} (set via `compilerOptions.${meta.accessor}`)"
                        }

                        val overrideHint = nonDeprecatedVersion?.let { version ->
                            val accessorsSnippet = versionMetadata.joinToString("\n") { meta ->
                                val nestedLevel = 8
                                // Old versions need an opt-in, or the snippet doesn't compile
                                val optIn = version.optInMarker?.let { "@OptIn(${it.name}::class) " }.orEmpty()
                                "|${" ".repeat(nestedLevel)}$optIn${meta.accessor}.set(${KotlinVersion::class.java.name}.$version)"
                            }

                            val configureSnippet =
                                """
                                |tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
                                |    compilerOptions {
                                        $accessorsSnippet
                                |    }
                                |}
                                """.trimMargin()

                            "\n\n" + """
                                |You can set $accessors to ${version.stringValue} or higher, overriding `kotlin-dsl` behavior, with the following snippet:
                                |$configureSnippet
                                |Note that this may lead to some hard to predict behavior and in general should be avoided, see documentation for more information.
                            """.trimMargin()
                        }.orEmpty()

                        """
                            |The Kotlin Gradle plugin detected incompatible Kotlin ${if (isPlural) "versions" else "version"} in the `kotlin-dsl` plugin. This may lead to a compilation failure.
                            |
                            |Detected unsupported Kotlin ${if (isPlural) "versions" else "version"} in `kotlin-dsl`:
                            $entries
                            |
                            |The `kotlin-dsl` plugin relies on the Gradle-embedded Kotlin version. Using `kotlin-dsl` plugin together with a different Kotlin version (for example by using Kotlin Gradle plugin (`kotlin(jvm)`)) in the same module is not recommended.
                            |
                            |If you are writing a convention plugin (or a precompiled script plugin in general) it’s recommended to only use the `kotlin-dsl` plugin and use the embedded Kotlin version. If you are writing a binary plugin it’s recommended to not use the `kotlin-dsl` plugin and use the Kotlin Gradle plugin (`kotlin(jvm)`).
                            |To upgrade the embedded Kotlin Language version a Gradle update is required. Please find the required Gradle version in the following table:
                            |https://docs.gradle.org/current/userguide/compatibility.html#kotlin
                            """.trimMargin() + overrideHint
                    }
                    .solutions {
                        listOfNotNull(
                            "Do not use `kotlin(jvm)` explicitly in this module and allow `kotlin-dsl` to auto-provide a compatible version on its own. If you prefer staying explicit, consider using the `embeddedKotlinVersion` constant.",
                            "Do not use `kotlin-dsl` in this module.",
                            nonDeprecatedVersion?.let { "Set $accessors to ${it.stringValue} or higher to override `kotlin-dsl` behavior (not recommended)." },
                        )
                    }
                    .documentationLink(URI("https://kotl.in/gradle/kotlin-dsl-version-compatibility"))
            }
        }

        /**
         * [RemovedCompilerArgument] or [DeprecatedCompilerArgument] if this entry has one.
         */
        private val KotlinVersion.optInMarker: Class<out Annotation>?
            get() {
                val entry = KotlinVersion::class.java.getField(name)
                return listOf(RemovedCompilerArgument::class.java, DeprecatedCompilerArgument::class.java)
                    .firstOrNull { entry.isAnnotationPresent(it) }
            }
    }

    object LanguageOrApiVersionInFreeCompilerArgs : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Kgp.Misconfiguration) {
        operator fun invoke(argument: String, compilerOption: String, freeArgsValue: String, overriddenVersionSource: String?) = build {
            title("Language or API Version in Free Compiler Arguments")
                .description {
                    val overrides = overriddenVersionSource?.let {
                        ", which overrides 'compilerOptions.$compilerOption' set by $it"
                    }.orEmpty()
                    "'freeCompilerArgs' contains '$argument=$freeArgsValue'$overrides."
                }
                .solution {
                    "Set 'compilerOptions.$compilerOption' instead and remove '$argument' from 'freeCompilerArgs'"
                }
        }
    }

    internal object GeneratingCompilerRefIndexWithoutBuildToolsApi : ExecutionTimeDiagnosticFactory(
        WARNING,
        DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.COMPILATION_KOTLIN,
    ) {
        operator fun invoke(projectName: String, projectPath: String) = build {
            title("Skipping the Compiler Reference Index data generation")
                .description(
                    "Skipping the Compiler Reference Index data generation in '$projectName' ('$projectPath'). " +
                            "Compiler Reference Index data can be generated only when compilation is performed via Build Tools API."
                )
                .solution("Please disable the Compiler Reference Index data generation by setting `kotlin.compiler.generateCompilerRefIndex=false`.")
        }
    }

    internal object XCFrameworkWithSwiftPMDependencies : ExecutionTimeDiagnosticFactory(
        WARNING,
        DiagnosticGroup.Kgp.Experimental,
        predefinedProblemGroup = PredefinedProblemGroup.PACKAGING_DISTRIBUTIONS,
    ) {
        operator fun invoke() = build() {
            title { "XCFramework has SwiftPM dependencies" }
                .description { "A SwiftPM package has been generated alongside the XCFramework to describe its SwiftPM dependencies" }
                .solution { "Please publish the XCFramework with the generated SwiftPM package" }
                .documentationLink(URI("https://kotl.in/xcframework-with-swiftpm-dependencies"))
        }
    }

    internal object KotlinCompilationInDaemonHasFailed : ExecutionTimeDiagnosticFactory(
        WARNING,
        DiagnosticGroup.Compiler.Warning
    ) {
        operator fun invoke(
            trace: Throwable?,
            withFallback: Boolean,
            daemonLogPath: Path? = null,
        ): ExecutionTimeDiagnostic {
            val (severity, group) = if (withFallback) {
                WARNING to DiagnosticGroup.Compiler.Warning
            } else {
                ERROR to DiagnosticGroup.Compiler.Error
            }

            return build(severity = severity, group = group, throwable = trace) {
                val failDetailsFallback = if (daemonLogPath != null) {
                    "- check the build logs or the following daemon logs ${daemonLogPath.toAbsolutePath()}/kotlin-daemon.*.log."
                } else {
                    "check the build logs for the exact reason."
                }
                val failDetails = trace?.message?.removeSuffixIfPresent("\n")?.let { ": $it" }
                    ?: failDetailsFallback

                title { "Compilation in Kotlin daemon has failed" }
                    .description {
                        val base = "Failed to compile with Kotlin daemon $failDetails\n"
                        val fallback = if (withFallback) {
                            "Using fallback strategy (kotlin.daemon.useFallbackStrategy=true): Compile without Kotlin daemon."
                        } else {
                            "Fallback strategy (kotlin.daemon.useFallbackStrategy=false, compiling without Kotlin daemon) is turned off."
                        }
                        base + fallback
                    }
                    .solution {
                        "Check the Kotlin daemon or compiler error message for details about the failure and possible ways to fix it. " +
                                "If the problem persists, run './gradlew --stop' and try again. " +
                                "If the problem does not seem to be caused by your build configuration, please report it at https://kotl.in/issue and attach the logs." +
                                if (!withFallback) {
                                    " You can also remove 'kotlin.daemon.useFallbackStrategy=false' from 'gradle.properties' to enable fallback compilation."
                                } else ""
                    }
            }
        }
    }

    internal object KotlinCompilerArgumentsRejected : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Compiler.Warning) {
        operator fun invoke(rejection: String?, compilerVersion: String, pluginVersion: String) = build {
            title { "Kotlin compiler rejected compiler arguments" }
                .description {
                    val versions = "This build uses Kotlin compiler $compilerVersion with Kotlin Gradle Plugin $pluginVersion."
                    if (rejection != null) {
                        "$rejection\n$versions"
                    } else {
                        "Kotlin compiler failed without reporting a source error, so a compiler argument is likely unsupported. " +
                                "See the errors above.\n$versions"
                    }
                }
                .solution {
                    "Remove the unsupported compiler argument, or align 'kotlin.compilerVersion' with the Kotlin Gradle Plugin version."
                }
        }
    }

    internal object KotlinCompilerArgumentsIgnored : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Compiler.Warning) {
        operator fun invoke(ignoredArguments: Set<String>, compilerVersion: String, pluginVersion: String) = build {
            title { "Kotlin compiler ignored compiler arguments" }
                .description {
                    "Kotlin compiler ignored unsupported arguments: ${ignoredArguments.joinToString { "'$it'" }}. " +
                            "Errors above may come from the features these arguments enable.\n" +
                            "This build uses Kotlin compiler $compilerVersion with Kotlin Gradle Plugin $pluginVersion."
                }
                .solution {
                    "Remove the unsupported arguments, or align 'kotlin.compilerVersion' with the Kotlin Gradle Plugin version."
                }
        }
    }

    internal object KotlinCompilerArgumentsUnavailable : ExecutionTimeDiagnosticFactory(WARNING, DiagnosticGroup.Compiler.Warning) {
        /**
         * @param unavailableArguments Build Tools API ids of the arguments mapped to the compiler versions they are available since
         */
        operator fun invoke(
            unavailableArguments: Map<String, String>,
            compilerVersion: String
        ) = build {
            title { "Kotlin compiler arguments are unavailable" }
                .description {
                    val arguments = unavailableArguments.entries.joinToString { (name, sinceVersion) -> "'$name' (since $sinceVersion)" }
                    "Kotlin compiler $compilerVersion used in this build does not support compiler arguments: $arguments. " +
                            "These arguments were not passed to the compiler."
                }
                .solution {
                    "Set 'kotlin.compilerVersion' to a version that supports these arguments, or stop configuring them."
                }
        }
    }

    internal object KotlinCompilerPlatformUnsupported : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.COMPILATION_KOTLIN) {
        operator fun invoke(
            taskPath: String,
            platform: String,
            compilerVersion: String,
            pluginVersion: String,
            cause: Throwable? = null,
        ) = build(throwable = cause) {
            title { "Kotlin compiler version does not support the platform" }
                .description {
                    "Task '$taskPath' cannot run because Kotlin compiler version '$compilerVersion' " +
                            "does not support $platform compilation through the Build Tools API.\n" +
                            "The compiler version comes from 'kotlin.compilerVersion' or a dependency resolution rule " +
                            "for 'kotlin-build-tools-impl'. By default, it is Kotlin Gradle Plugin version '$pluginVersion'."
                }
                .solution { "Use a Kotlin compiler version that supports $platform compilation." }
                .documentationLink(URI("https://kotl.in/build-tools-api-compiler-versions")) { url ->
                    "Learn more about using a different Kotlin compiler version: $url"
                }
        }
    }

    internal object JsBrowserTestDebugRequiresChromiumRunner : ExecutionTimeDiagnosticFactory(
        predefinedSeverity = FATAL,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.VERIFICATION_TESTING,
    ) {
        operator fun invoke(taskPath: String, runnerNames: List<String>) = build {
            title { "Debugging Kotlin/JS browser tests requires a Chromium browser runner" }
                .description {
                    "The '$taskPath' task was launched with debugger. But none of $runnerNames is Chromium."
                }
                .solution { "Please configure a chromium() browser runner, or run the tests without a debugger" }
                .documentationLink(URI("https://kotl.in/new-js-browser-test-dsl"))
        }
    }

    internal object JsBrowserTestDebugUsesFirstChromiumRunner : ExecutionTimeDiagnosticFactory(
        predefinedSeverity = WARNING,
        predefinedGroup = DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.VERIFICATION_TESTING,
    ) {
        operator fun invoke(taskPath: String, chromiumRunnerNames: List<String>) = build {
            title { "Only the first Chromium browser runner is debugged" }
                .description {
                    "The '$taskPath' task was launched with debugger. But multiple Chromium runners $chromiumRunnerNames are configured. " +
                            "Only the first one '${chromiumRunnerNames.first()}' is launched."
                }
                .solution { "To debug another runner, declare it as the first chromium() runner in the DSL block" }
                .documentationLink(URI("https://kotl.in/new-js-browser-test-dsl"))
        }
    }

    internal object NodeJsExecutableNotProvisioned : ExecutionTimeDiagnosticFactory(FATAL, DiagnosticGroup.Kgp.Misconfiguration, PredefinedProblemGroup.PROVISIONING_TOOLS_AND_TOOLCHAINS) {
        operator fun invoke() = build {
            title("Node.js executable is not provisioned")
                .description {
                    "The Node.js toolchain service did not provide an executable for the requested Node.js version."
                }
                .solution {
                    "Check the configuration of the Node.js toolchain, or set 'kotlin.js.nodeJsToolchainMode=download' to let the Kotlin Gradle Plugin download Node.js."
                }
        }
    }

    internal object SharedNpmProjectInvalidNpmDependencyReport : ExecutionTimeDiagnosticFactory(
        FATAL,
        DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.DEPENDENCIES_ARTIFACT_RESOLUTION,
    ) {
        operator fun invoke(files: List<File>) = build {
            title { "Invalid npm dependency reports" }
                .description {
                    "These files could not be parsed or have a compilation without a name, so their npm dependencies would be missing from the shared npm project:\n" +
                            files.joinToString("\n") { "  - $it" }
                }
                .solution { "Rebuild the projects that produced them, declared on the 'kotlinNpmSharedDependenciesJs' / 'kotlinNpmSharedDependenciesWasmJs' configurations." }
        }
    }

    internal object NodeJsToolchainDisabled : ExecutionTimeDiagnosticFactory(
        FATAL,
        DiagnosticGroup.Kgp.Misconfiguration,
    ) {
        operator fun invoke() = build {
            title { "Node.js toolchain is disabled" }
                .description { "The task requires Node.js, but the Node.js toolchain is disabled." }
                .solution { "Set the Gradle property 'kotlin.js.nodeJsToolchainMode' to 'download' or 'preinstalled'." }
        }
    }

    internal object RichTypeScriptDeclarationsUnsupportedBuildToolsApiVersion : ExecutionTimeDiagnosticFactory(
        FATAL,
        DiagnosticGroup.Kgp.Misconfiguration,
        predefinedProblemGroup = PredefinedProblemGroup.COMPILATION_KOTLIN,
    ) {
        operator fun invoke(buildToolsApiVersion: String, minimalSupportedVersion: String) = build {
            title { "Rich TypeScript declarations generation is not supported by the Kotlin Build Tools API version" }
                .description {
                    "The Kotlin Build Tools API version $buildToolsApiVersion configured for the project " +
                            "supports only the legacy TypeScript declarations generation. " +
                            "The rich TypeScript declarations generation requires Kotlin Build Tools API $minimalSupportedVersion or higher."
                }
                .solution {
                    "Either opt in to the legacy TypeScript declarations generation by setting " +
                            "'${PropertiesProvider.PropertyNames.KOTLIN_JS_GENERATE_RICH_TYPESCRIPT_DECLARATIONS}=false' in your gradle.properties, " +
                            "or bump the Kotlin Build Tools API version to $minimalSupportedVersion or higher."
                }
        }
    }
}

private fun String.indentLines(nSpaces: Int = 4, skipFirstLine: Boolean = true): String {
    val spaces = String(CharArray(nSpaces) { ' ' })

    return lines()
        .withIndex()
        .joinToString(separator = "\n") { (index, line) ->
            if (skipFirstLine && index == 0) return@joinToString line
            if (line.isNotBlank()) "$spaces$line" else line
        }
}

internal fun String.toIdSuffix(): String {
    return when {
        // Use original name if it's short and alphanumeric
        length <= 20 && matches(Regex("[a-zA-Z0-9_-]+")) -> this
        // Otherwise use truncated hash
        else -> md5().take(8)
    }
}

private fun String.md5(): String {
    val digest = MessageDigest.getInstance("MD5")
    val hashBytes = digest.digest(this.toByteArray())
    return hashBytes.joinToString("") { "%02x".format(it) }
}
