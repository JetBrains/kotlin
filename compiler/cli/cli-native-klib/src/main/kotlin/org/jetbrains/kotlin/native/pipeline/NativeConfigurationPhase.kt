/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.native.pipeline

import com.intellij.openapi.Disposable
import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageDiagnostics
import org.jetbrains.kotlin.backend.common.linkage.partial.setupPartialLinkageConfig
import org.jetbrains.kotlin.backend.konan.NativeBackendDiagnostics
import org.jetbrains.kotlin.cli.CliDiagnostics.KONAN_ARGUMENT_ERROR
import org.jetbrains.kotlin.cli.CliDiagnostics.KONAN_ARGUMENT_STRONG_WARNING
import org.jetbrains.kotlin.cli.common.arguments.K2NativeCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.cli.common.arguments.isNativeSecondStage
import org.jetbrains.kotlin.cli.common.checkForUnexpectedKlibLibraries
import org.jetbrains.kotlin.cli.common.config.addKotlinSourceRoot
import org.jetbrains.kotlin.cli.common.config.kotlinSourceRoots
import org.jetbrains.kotlin.cli.common.createPhaseConfig
import org.jetbrains.kotlin.cli.common.prohibitExportKlibToOlderAbiVersionAtSecondStage
import org.jetbrains.kotlin.cli.common.setupCommonKlibArguments
import org.jetbrains.kotlin.cli.diagnosticFactoriesStorage
import org.jetbrains.kotlin.cli.pipeline.*
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.*
import org.jetbrains.kotlin.incremental.components.ExpectActualTracker
import org.jetbrains.kotlin.incremental.components.LookupTracker
import org.jetbrains.kotlin.incremental.js.IncrementalDataProvider
import org.jetbrains.kotlin.incremental.js.IncrementalNextRoundChecker
import org.jetbrains.kotlin.incremental.js.IncrementalResultsConsumer
import org.jetbrains.kotlin.ir.inline.diagnostics.IrInlinerErrors
import org.jetbrains.kotlin.konan.config.*
import org.jetbrains.kotlin.konan.target.CompilerOutputKind
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.target.NativeCustomSdk
import org.jetbrains.kotlin.konan.target.isCache
import org.jetbrains.kotlin.metadata.deserialization.BinaryVersion
import org.jetbrains.kotlin.metadata.deserialization.MetadataVersion
import org.jetbrains.kotlin.platform.konan.NativePlatforms
import org.jetbrains.kotlin.utils.KotlinNativePaths
import org.jetbrains.kotlin.utils.addIfNotNull
import java.io.File
import java.io.IOException

/**
 * Configuration phase for native klib compilation pipeline.
 * Sets up the compiler configuration from K2NativeKlibCompilerArguments.
 */
object NativeConfigurationPhase : AbstractConfigurationPhase<K2NativeCompilerArguments>(
    name = "NativeConfigurationPhase",
    preActions = setOf(PerformanceNotifications.InitializationStarted),
    postActions = setOf(PerformanceNotifications.InitializationFinished, CheckCompilationErrors.CheckDiagnosticCollector),
    configurationUpdaters = listOf(NativeKlibConfigurationUpdater)
) {
    override fun createMetadataVersion(versionArray: IntArray): BinaryVersion {
        return MetadataVersion(*versionArray)
    }
}

/**
 * Configuration updater that fills the CompilerConfiguration from K2NativeKlibCompilerArguments.
 */
object NativeKlibConfigurationUpdater : ConfigurationUpdater<K2NativeCompilerArguments>() {
    override fun fillConfiguration(
        input: ArgumentsPipelineArtifact<K2NativeCompilerArguments>,
        configuration: CompilerConfiguration,
    ) = fillConfiguration(input.arguments, input.services, input.rootDisposable, configuration)

    fun fillConfiguration(
        arguments: K2NativeCompilerArguments,
        services: Services,
        rootDisposable: Disposable,
        configuration: CompilerConfiguration,
    ) {
        configuration.diagnosticFactoriesStorage?.registerDiagnosticContainers(
            PartialLinkageDiagnostics,
            IrInlinerErrors,
            NativeBackendDiagnostics
        )

        configuration.setupCommonKlibArguments(arguments, canBeMetadataKlibCompilation = !arguments.isNativeSecondStage(), rootDisposable)
        configuration.setupSources(arguments)
        val outputKind = configuration.setupNativeBasicSettings(arguments)
        configuration.setupLibraries(arguments, outputKind)
        configuration.setupMisc(arguments)
        configuration.setupPartialLinkageConfig(arguments, KONAN_ARGUMENT_ERROR)
        configuration.setupKlibIncrementalCompilation(services)

        if (arguments.isNativeSecondStage()) {
            configuration.phaseConfig = createPhaseConfig(arguments)
            configuration.prohibitExportKlibToOlderAbiVersionAtSecondStage()
        }
    }

    private fun CompilerConfiguration.setupSources(arguments: K2NativeCompilerArguments) {
        val commonSources = arguments.commonSources.toSet().map { File(it).absoluteFile.normalize() }
        val hmppModuleStructure = this[CommonConfigurationKeys.HMPP_MODULE_STRUCTURE]
        arguments.freeArgs.forEach { path ->
            val normalizedFile = File(path).absoluteFile.normalize()
            addKotlinSourceRoot(path, normalizedFile in commonSources, hmppModuleStructure?.getModuleNameForSource(normalizedFile))
        }
    }

    private fun CompilerConfiguration.setupNativeBasicSettings(arguments: K2NativeCompilerArguments): CompilerOutputKind {
        val outputKind = CompilerOutputKind.valueOf((arguments.produce ?: "program").uppercase())
        konanProducedArtifactKind = outputKind

        arguments.kotlinHome?.let { konanHome = it }
        arguments.konanDataDir?.let { konanDataDir = it }

        arguments.moduleName?.let { moduleName = it }
        parseShortModuleName(arguments, outputKind)?.let { konanShortModuleName = it }

        setupTarget(arguments, outputKind)
        targetPlatform = customSdk?.let { NativePlatforms.nativePlatformBySingleTarget(it.target) }
            ?: konanTarget?.let { NativePlatforms.nativePlatformByTargetNames(listOf(it)) }
            ?: NativePlatforms.unspecifiedNativePlatform

        arguments.manifestNativeTargets.takeIf { it.isNotEmpty() }?.let {
            konanManifestNativeTargets = parseManifestNativeTargets(it)
        }

        arguments.outputName?.let { konanOutputPath = it }

        // We need to download dependencies only if we use them ( = there are files to compile).
        checkDependencies = kotlinSourceRoots.isNotEmpty() ||
                arguments.includes.isNotEmpty() ||
                arguments.exportedLibraries.isNotEmpty() ||
                (outputKind == CompilerOutputKind.PROGRAM && arguments.libraries.isNotEmpty()) ||
                outputKind.isCache ||
                arguments.checkDependencies

        konanRefinesModules = arguments.refinesPaths.filterNot(String::isEmpty)

        return outputKind
    }

    private fun CompilerConfiguration.setupTarget(arguments: K2NativeCompilerArguments, outputKind: CompilerOutputKind) {
        val target = arguments.target
        val path = arguments.customSdk
        if (path == null && target != NativeCustomSdk.PORTABLE_TARGET) {
            target?.let { konanTarget = it }
            return
        }

        if (arguments.manifestNativeTargets.isNotEmpty()) {
            report(KONAN_ARGUMENT_ERROR, "Cannot override the target list of a custom SDK library with '-Xmanifest-native-targets'.")
        }
        if (path == null) {
            if (outputKind != CompilerOutputKind.LIBRARY) {
                report(KONAN_ARGUMENT_ERROR, "Specify '-Xcustom-sdk' to produce a binary for 'custom_sdk'.")
            }
            if (arguments.nativeLibraries.isNotEmpty() || arguments.includeBinaries.isNotEmpty()) {
                report(KONAN_ARGUMENT_ERROR, "A portable 'custom_sdk' library cannot include native binaries or bitcode.")
            }
            konanTarget = NativeCustomSdk.PORTABLE_TARGET
            return
        }

        val sdk = try {
            NativeCustomSdk.load(path, konanHome?.let(::File) ?: KotlinNativePaths.homePath)
        } catch (e: IllegalArgumentException) {
            report(KONAN_ARGUMENT_ERROR, e.message ?: "Invalid Kotlin/Native SDK '$path'.")
            return
        } catch (e: IOException) {
            report(KONAN_ARGUMENT_ERROR, "Cannot read Kotlin/Native SDK '$path'. ${e.message}")
            return
        }
        if (target != null && target != NativeCustomSdk.PORTABLE_TARGET && target != sdk.id) {
            report(KONAN_ARGUMENT_ERROR, "The SDK is for the target '${sdk.id}', not '$target'.")
        }
        if (outputKind.isCache || arguments.runtimeFile != null) {
            report(KONAN_ARGUMENT_ERROR, "Custom SDKs do not support cache generation or runtime overrides.")
        }
        if (arguments.overrideKonanProperties.isNotEmpty()) {
            report(KONAN_ARGUMENT_ERROR, "Cannot use '-Xoverride-konan-properties' with a custom SDK.")
        }
        customSdk = sdk
        konanTarget = sdk.id
    }

    private fun CompilerConfiguration.setupLibraries(arguments: K2NativeCompilerArguments, outputKind: CompilerOutputKind) {
        val regularLibraries = arguments.libraries.toList()

        arguments.friendModules?.let {
            konanFriendLibraries = it.split(File.pathSeparator).filterNot(String::isEmpty)
            checkForUnexpectedKlibLibraries(
                librariesToCheck = konanFriendLibraries,
                librariesToCheckArgument = K2NativeCompilerArguments::friendModules.cliArgument,
                allLibraries = regularLibraries,
                allLibrariesArgument = K2NativeCompilerArguments::libraries.cliArgument
            )
        }

        exportedLibraries = parseSelectedLibraries(arguments, outputKind)
        checkForUnexpectedKlibLibraries(
            librariesToCheck = exportedLibraries,
            librariesToCheckArgument = K2NativeCompilerArguments::exportedLibraries.cliArgument,
            allLibraries = regularLibraries,
            allLibrariesArgument = K2NativeCompilerArguments::libraries.cliArgument
        )

        konanIncludedLibraries = parseIncludedLibraries(arguments, outputKind)

        parseLibraryToAddToCache(arguments, outputKind)?.let { konanLibraryToAddToCache = it }

        konanLibraries = buildList {
            this += regularLibraries
            this += konanIncludedLibraries
            addIfNotNull(konanLibraryToAddToCache)
        }

        konanNoDefaultLibs = arguments.nodefaultlibs
        konanNoStdlib = arguments.nostdlib

        konanDontCompressKlib = arguments.nopack
        arguments.manifestFile?.let { konanManifestAddend = it }

        konanIncludedBinaries = arguments.includeBinaries.toList()
        konanNativeLibraries = arguments.nativeLibraries.toList()

        arguments.headerKlibPath?.let { konanGeneratedHeaderKlibPath = it }

        arguments.writeDependenciesOfProducedKlibTo?.let { konanWriteDependenciesOfProducedKlibTo = it }
    }

    private fun CompilerConfiguration.setupMisc(arguments: K2NativeCompilerArguments) {
        konanPrintIr = arguments.printIr
        konanPrintFiles = arguments.printFiles
        konanPrintBitcode = arguments.printBitCode

        arguments.verifyCompiler?.let { verifyCompiler = it == "true" }
        verifyBitcode = arguments.verifyBitCode
    }

    // TODO: Support short names for current module in ObjC export and lift this limitation.
    private fun CompilerConfiguration.parseShortModuleName(
        arguments: K2NativeCompilerArguments,
        outputKind: CompilerOutputKind
    ): String? {
        val input = arguments.shortModuleName ?: return null

        return if (outputKind != CompilerOutputKind.LIBRARY) {
            report(
                KONAN_ARGUMENT_STRONG_WARNING,
                "${K2NativeCompilerArguments::shortModuleName.cliArgument} CLI argument is only supported when producing a Kotlin library, " +
                        "but the compiler is producing ${outputKind.name.lowercase()}"
            )
            null
        } else input
    }

    private fun CompilerConfiguration.parseManifestNativeTargets(targetStrings: Array<String>): List<KonanTarget> {
        val trimmedTargetStrings = targetStrings.map { it.trim() }
        val [recognizedTargetNames, unrecognizedTargetNames] = trimmedTargetStrings.partition {
            it in KonanTarget.predefinedTargets.keys
        }

        if (unrecognizedTargetNames.isNotEmpty()) {
            report(
                KONAN_ARGUMENT_STRONG_WARNING,
                """
                    The following target names passed to the -Xmanifest-native-targets are not recognized:
                    ${unrecognizedTargetNames.joinToString(separator = ", ")}

                    List of known target names:
                    ${KonanTarget.predefinedTargets.keys.joinToString(separator = ", ")}
                """.trimIndent()
            )
        }

        return recognizedTargetNames.map { KonanTarget.predefinedTargets[it]!! }
    }

    private fun CompilerConfiguration.parseSelectedLibraries(
        arguments: K2NativeCompilerArguments,
        outputKind: CompilerOutputKind,
    ): List<String> {
        val exportedLibraries = arguments.exportedLibraries.toList()

        return if (exportedLibraries.isNotEmpty() &&
            outputKind != CompilerOutputKind.FRAMEWORK &&
            outputKind != CompilerOutputKind.STATIC &&
            outputKind != CompilerOutputKind.DYNAMIC
        ) {
            report(
                KONAN_ARGUMENT_STRONG_WARNING,
                "${K2NativeCompilerArguments::exportedLibraries.cliArgument} CLI argument is only supported when producing frameworks or native libraries, " +
                        "but the compiler is producing ${outputKind.name.lowercase()}"
            )

            emptyList()
        } else {
            exportedLibraries
        }
    }

    private fun CompilerConfiguration.parseIncludedLibraries(
        arguments: K2NativeCompilerArguments,
        outputKind: CompilerOutputKind
    ): List<String> {
        val includes = arguments.includes.toList()

        return if (includes.isNotEmpty() && outputKind == CompilerOutputKind.LIBRARY) {
            report(
                KONAN_ARGUMENT_ERROR,
                "${K2NativeCompilerArguments::includes.cliArgument} CLI argument is not supported when producing ${outputKind.name.lowercase()}"
            )
            emptyList()
        } else {
            includes
        }
    }

    private fun CompilerConfiguration.parseLibraryToAddToCache(
        arguments: K2NativeCompilerArguments,
        outputKind: CompilerOutputKind,
    ): String? {
        val input = arguments.libraryToAddToCache ?: return null

        return if (!outputKind.isCache) {
            report(
                KONAN_ARGUMENT_ERROR,
                "${K2NativeCompilerArguments::libraryToAddToCache.cliArgument} can't be used when not producing cache"
            )
            null
        } else if (!arguments.outputName.isNullOrEmpty()) {
            report(
                KONAN_ARGUMENT_ERROR,
                "${K2NativeCompilerArguments::libraryToAddToCache.cliArgument} already implicitly sets output file name"
            )
            null
        } else input
    }

    private fun CompilerConfiguration.setupKlibIncrementalCompilation(services: Services) {
        incrementalDataProvider = services[IncrementalDataProvider::class.java]
        incrementalResultsConsumer = services[IncrementalResultsConsumer::class.java]
        incrementalNextRoundChecker = services[IncrementalNextRoundChecker::class.java]
        lookupTracker = services[LookupTracker::class.java]
        expectActualTracker = services[ExpectActualTracker::class.java]
    }
}
