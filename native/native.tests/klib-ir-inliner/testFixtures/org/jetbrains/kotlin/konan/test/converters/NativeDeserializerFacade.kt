/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.converters

import org.jetbrains.kotlin.backend.common.IrBuiltInsForLinker
import org.jetbrains.kotlin.backend.common.IrModuleDependencies
import org.jetbrains.kotlin.backend.common.IrModuleInfo
import org.jetbrains.kotlin.backend.common.KlibDAG
import org.jetbrains.kotlin.backend.common.KlibDAGBuilder
import org.jetbrains.kotlin.backend.common.LoadedNativeKlibs
import org.jetbrains.kotlin.backend.common.linkage.partial.PartialLinkageDiagnostics
import org.jetbrains.kotlin.backend.common.reverseTopoSortUsingKlibDAG
import org.jetbrains.kotlin.backend.common.serialization.DeserializationStrategy
import org.jetbrains.kotlin.backend.common.serialization.kotlinLibrary
import org.jetbrains.kotlin.backend.common.serialization.signature.IdSignatureDescriptor
import org.jetbrains.kotlin.backend.konan.library.createSignatureExtractorForKotlinNative
import org.jetbrains.kotlin.backend.konan.library.isSynthesizedByKotlinNativeIrLinker
import org.jetbrains.kotlin.backend.konan.serialization.CInteropModuleDeserializerFactory
import org.jetbrains.kotlin.backend.konan.serialization.KonanIrLinker
import org.jetbrains.kotlin.backend.konan.serialization.KonanManglerDesc
import org.jetbrains.kotlin.backend.konan.serialization.loadNativeKlibs
import org.jetbrains.kotlin.builtins.DefaultBuiltIns
import org.jetbrains.kotlin.builtins.KotlinBuiltIns
import org.jetbrains.kotlin.cli.common.diagnosticsCollector
import org.jetbrains.kotlin.cli.parseTreeKind
import org.jetbrains.kotlin.cli.report
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.languageVersionSettings
import org.jetbrains.kotlin.descriptors.ModuleDescriptor
import org.jetbrains.kotlin.descriptors.impl.ModuleDescriptorImpl
import org.jetbrains.kotlin.ir.InternalSymbolFinderAPI
import org.jetbrains.kotlin.ir.KtDiagnosticReporterWithImplicitIrBasedContext
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.impl.IrFactoryImpl
import org.jetbrains.kotlin.ir.objcinterop.IrObjCOverridabilityCondition
import org.jetbrains.kotlin.ir.util.SymbolTable
import org.jetbrains.kotlin.konan.config.konanIncludedLibraries
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.metadata.*
import org.jetbrains.kotlin.library.uniqueName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.native.pipeline.NativeLoadedIrArtifact
import org.jetbrains.kotlin.platform.konan.NativePlatforms
import org.jetbrains.kotlin.storage.LockBasedStorageManager
import org.jetbrains.kotlin.test.backend.ir.DeserializedFromKlibBackendInput
import org.jetbrains.kotlin.test.backend.ir.IrBackendInput
import org.jetbrains.kotlin.test.model.*
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.compilerConfigurationProvider
import org.jetbrains.kotlin.test.services.configuration.nativeEnvironmentConfigurator
import org.jetbrains.kotlin.util.profile
import java.io.File

class NativeDeserializerFacade(
    testServices: TestServices,
) : DeserializerFacade<BinaryArtifacts.KLib, IrBackendInput>(testServices, ArtifactKinds.KLib, BackendKinds.IrBackend) {
    override fun transform(
        module: TestModule,
        inputArtifact: BinaryArtifacts.KLib,
    ): DeserializedFromKlibBackendInput<NativeLoadedIrArtifact> {
        val configuration = testServices.compilerConfigurationProvider.getCompilerConfiguration(module)

        val includes: List<String> = configuration.konanIncludedLibraries
        val includedPath: String? = includes.singleOrNull()?.let { File(it).canonicalPath }

        val mainLibraryPath: String = inputArtifact.outputFile.canonicalPath
        check(mainLibraryPath == includedPath) {
            "The 'main' library ${inputArtifact.outputFile} should be the single library in the list of included libraries: [${includes.joinToString()}]"
        }

        val loadedKlibs = loadNativeKlibs(configuration, testServices.nativeEnvironmentConfigurator.getNativeTarget(module))
        val moduleDescriptors = createModuleDescriptors(loadedKlibs)
        val moduleInfo = createIrModuleFragments(configuration, loadedKlibs, moduleDescriptors)

        return DeserializedFromKlibBackendInput(NativeLoadedIrArtifact(moduleInfo, configuration), klib = inputArtifact.outputFile)
    }

    private fun createDescriptor(moduleName: Name, moduleOrigin: KlibModuleOrigin, builtIns: KotlinBuiltIns): ModuleDescriptorImpl {
        return ModuleDescriptorImpl(
            moduleName,
            LockBasedStorageManager.NO_LOCKS,
            builtIns,
            capabilities = mapOf(KlibModuleOrigin.CAPABILITY to moduleOrigin),
            platform = NativePlatforms.unspecifiedNativePlatform
        )
    }

    private fun createModuleDescriptors(loadedKlibs: LoadedNativeKlibs): List<ModuleDescriptorImpl> {
        val moduleDescriptors = mutableListOf<ModuleDescriptorImpl>()

        val builtIns = DefaultBuiltIns(loadBuiltInsFromCurrentClassLoader = false)
        val friendModuleDescriptors = mutableSetOf<ModuleDescriptorImpl>()
        val includedLibraryDescriptors = mutableSetOf<ModuleDescriptorImpl>()
        // Build module descriptors.
        // Note: stdlib goes the first in `LoadedNativeKlibs.all`!
        loadedKlibs.all.forEach { library ->
            profile("Loading ${library.path}") {
                val moduleDescriptor = createDescriptor(
                    Name.special("<${library.uniqueName}>"),
                    DeserializedKlibModuleOrigin(library),
                    builtIns,
                )
                moduleDescriptors.add(moduleDescriptor)

                if (loadedKlibs.friends.any { it.path == library.path })
                    friendModuleDescriptors.add(moduleDescriptor)
                if (loadedKlibs.included.any { it.path == library.path })
                    includedLibraryDescriptors.add(moduleDescriptor)
            }
        }
        val forwardDeclarationsModule = createDescriptor(
            FORWARD_DECLARATIONS_MODULE_NAME,
            SyntheticModulesOrigin,
            builtIns,
        )
        forwardDeclarationsModule.setDependencies(forwardDeclarationsModule)

        // Set inter-dependencies between module descriptors, add forwarding declarations module.
        val allDependencies = moduleDescriptors + forwardDeclarationsModule
        for (module in includedLibraryDescriptors) {
            // Yes, just to all of them.
            module.setDependencies(allDependencies, friendModuleDescriptors)
        }

        return moduleDescriptors
    }

    private fun createIrModuleFragments(
        configuration: CompilerConfiguration,
        loadedKlibs: LoadedNativeKlibs,
        moduleDescriptors: List<ModuleDescriptorImpl>,
    ): IrModuleInfo {
        val libraryToModuleDescriptor: Map<KotlinLibrary, ModuleDescriptorImpl> =
            moduleDescriptors.associateBy { (it.klibModuleOrigin as DeserializedKlibModuleOrigin).library }

        val mainLibrary = loadedKlibs.included.single()

        val friendsMap = mapOf(mainLibrary to loadedKlibs.friends)

        val irDiagnosticReporter = KtDiagnosticReporterWithImplicitIrBasedContext(
            configuration.diagnosticsCollector,
            configuration.languageVersionSettings,
            configuration.parseTreeKind,
        )

        val symbolTable = SymbolTable(IdSignatureDescriptor(KonanManglerDesc), IrFactoryImpl)

        val irLinker = KonanIrLinker(
            configuration = configuration,
            symbolTable = symbolTable,
            friendModules = friendsMap,
            cInteropModuleDeserializerFactory = CInteropModuleDeserializerFactoryMock,
            irDiagnosticReporter = irDiagnosticReporter,
            librariesBeingCached = emptyMap(),
            externalOverridabilityConditions = listOf(IrObjCOverridabilityCondition),
        )

        val moduleDependencies: IrModuleDependencies = deserializeIrModuleFragments(loadedKlibs.all, irLinker, mainLibrary, libraryToModuleDescriptor::getValue)

        irLinker.finalizeInitialization()

        @OptIn(InternalSymbolFinderAPI::class)
        val irBuiltIns = IrBuiltInsForLinker(irLinker, configuration.languageVersionSettings)

        irLinker.drainDeserializationQueue()
        irLinker.finalizeIrLinkage(irBuiltIns)

        val klibDag: KlibDAG = KlibDAGBuilder(
            KlibDAGBuilder.Parameters(
                libraries = loadedKlibs.all,
                onWarning = { message -> configuration.report(PartialLinkageDiagnostics.IR_LINKER_WARNING, message) },
                onError = { message -> error(message) },
                createSignaturesExtractor = ::createSignatureExtractorForKotlinNative,
                isSynthesizedByPlatformIrLinker = ::isSynthesizedByKotlinNativeIrLinker,
                // Every loaded library has been scheduled for deserialization above. So no library can be left out of the DAG.
                isRoot = { true },
            )
        ).build()

        val sortedModuleDependencies = moduleDependencies.reverseTopoSortUsingKlibDAG(klibDag)

        return IrModuleInfo(
            module = sortedModuleDependencies.allDependencies.single { it.kotlinLibrary == mainLibrary },
            dependencies = sortedModuleDependencies,
            bultins = irBuiltIns,
            symbolTable = symbolTable,
            deserializer = irLinker,
        )
    }

    /**
     * Note: [deserializeIrModuleFragments] returns the list of the deserialized [IrModuleFragment]s that has the same
     * order of libraries as in [libraries].
     */
    private inline fun deserializeIrModuleFragments(
        libraries: Collection<KotlinLibrary>,
        irLinker: KonanIrLinker,
        mainModuleLib: KotlinLibrary?,
        mapping: (KotlinLibrary) -> ModuleDescriptor,
    ): IrModuleDependencies = IrModuleDependencies(
        libraries.map { klib: KotlinLibrary ->
            val descriptor: ModuleDescriptor = mapping(klib)
            val deserializationStrategy =
                if (klib != mainModuleLib) DeserializationStrategy.EXPLICITLY_EXPORTED else DeserializationStrategy.ALL

            irLinker.createAndRegisterModuleDeserializer(descriptor, klib, deserializationStrategy).moduleFragment
        }
    )
}

object CInteropModuleDeserializerFactoryMock : CInteropModuleDeserializerFactory<Nothing> {
    override fun createIrModuleDeserializer(
        moduleFragment: IrModuleFragment,
        klib: KotlinLibrary,
        linker: KonanIrLinker,
    ): Nothing {
        TODO("TODO (KT-85312): Implement IR deserialization for C-interop libraries in tests")
    }
}
