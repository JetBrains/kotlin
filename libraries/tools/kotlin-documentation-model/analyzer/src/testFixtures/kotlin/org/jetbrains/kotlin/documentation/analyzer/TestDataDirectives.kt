/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import org.jetbrains.kotlin.analysis.test.framework.services.libraries.CompiledLibraryProvider
import org.jetbrains.kotlin.analysis.test.framework.services.libraries.DispatchingTestModuleCompiler
import org.jetbrains.kotlin.analysis.test.framework.services.libraries.TestModuleCompiler
import org.jetbrains.kotlin.analysis.test.framework.services.libraries.compiledLibraryProvider
import org.jetbrains.kotlin.documentation.KdBundle
import org.jetbrains.kotlin.documentation.KdVisibility
import org.jetbrains.kotlin.platform.CommonPlatforms
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.js.JsPlatforms
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.test.TestInfrastructureInternals
import org.jetbrains.kotlin.test.builders.LanguageVersionSettingsBuilder
import org.jetbrains.kotlin.test.directives.LanguageSettingsDirectives
import org.jetbrains.kotlin.test.directives.ModuleStructureDirectives
import org.jetbrains.kotlin.test.directives.model.ComposedDirectivesContainer
import org.jetbrains.kotlin.test.directives.model.DirectiveApplicability
import org.jetbrains.kotlin.test.directives.model.RegisteredDirectives
import org.jetbrains.kotlin.test.directives.model.SimpleDirectivesContainer
import org.jetbrains.kotlin.test.directives.model.StringDirective
import org.jetbrains.kotlin.test.directives.model.ValueDirective
import org.jetbrains.kotlin.test.directives.model.singleOrZeroValue
import org.jetbrains.kotlin.test.model.ArtifactKind
import org.jetbrains.kotlin.test.model.BackendKind
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.FrontendKind
import org.jetbrains.kotlin.test.model.TestFile
import org.jetbrains.kotlin.test.model.TestModule
import org.jetbrains.kotlin.test.services.AssertionsService
import org.jetbrains.kotlin.test.services.CompilerConfigurationProvider
import org.jetbrains.kotlin.test.services.CompilerConfigurationProviderImpl
import org.jetbrains.kotlin.test.services.DefaultRegisteredDirectivesProvider
import org.jetbrains.kotlin.test.services.DefaultsProvider
import org.jetbrains.kotlin.test.services.JUnit5Assertions
import org.jetbrains.kotlin.test.services.KotlinStandardLibrariesPathProvider
import org.jetbrains.kotlin.test.services.KotlinTestInfo
import org.jetbrains.kotlin.test.services.SourceFileProvider
import org.jetbrains.kotlin.test.services.SourceFileProviderImpl
import org.jetbrains.kotlin.test.services.StandardLibrariesPathProviderForKotlinProject
import org.jetbrains.kotlin.test.services.TargetPlatformProvider
import org.jetbrains.kotlin.test.services.TemporaryDirectoryManager
import org.jetbrains.kotlin.test.services.TestModuleStructure
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.impl.ModuleStructureExtractorImpl
import org.jetbrains.kotlin.test.services.impl.RegisteredDirectivesParser
import org.jetbrains.kotlin.test.services.impl.TemporaryDirectoryManagerImpl
import org.jetbrains.kotlin.test.services.isJavaFile
import org.jetbrains.kotlin.test.services.isKtFile
import org.jetbrains.kotlin.test.services.sourceFileProvider
import org.jetbrains.kotlin.test.services.temporaryDirectoryManager
import org.jetbrains.kotlin.test.services.transitiveRegularDependencies
import org.jetbrains.kotlin.test.utils.TestDisposable
import java.io.File
import java.nio.file.Path
import kotlin.collections.toSet
import kotlin.text.uppercase

/**
 * Wrapper class for test data parsed from a single test data source file.
 */
internal class TestData(
    val testServices: TestServices,
    val testDataModules: List<TestDataModule>,
    val filters: KdAnalyzerFilters,
) {
    /** Names of the modules consumed as binary dependencies; they are compiled, not documented. */
    val consumedAsBinary: Set<String> = testDataModules.flatMapTo(mutableSetOf()) { it.binaryDependencies }
}

/**
 * A single parsed `// MODULE:` block of a test data file, corresponding 1:1 to a [KdAnalyzerSourceSet].
 */
internal data class TestDataModule(
    val testModule: TestModule,
    val platform: KdAnalyzerPlatform,
    val dependsOn: Set<String>,
    val binaryDependencies: List<String>,
    val files: Map<String, String>,
    val sampleRoots: List<String>,
) {
    val name: String get() = testModule.name
}

private object KdmTestDirectives : SimpleDirectivesContainer() {
    val PLATFORM: ValueDirective<KdAnalyzerPlatform> by enumDirective(
        description = "Platform of the documentation analyzer source set (JVM by default).",
        applicability = DirectiveApplicability.Module,
    )

    val VISIBILITIES: StringDirective by stringDirective(
        description = "Set of visibilities to include in the documentation analyzer source set.",
        applicability = DirectiveApplicability.Global,
    )

    val SAMPLE_ROOTS: StringDirective by stringDirective(
        description = """
            Directories (relative to the module) whose files are passed as sample roots (`KdAnalyzerSourceSet.sampleRoots`)
            instead of source roots, e.g. `// SAMPLE_ROOTS: snippets` for `// FILE: snippets/Example.java`.
        """.trimIndent(),
        applicability = DirectiveApplicability.Module,
    )

    val EXCLUDE: StringDirective by stringDirective(
        description = "Set of classes/patterns to exclude from the documentation analyzer source set.",
        applicability = DirectiveApplicability.Global,
    )

    val INCLUDE: StringDirective by stringDirective(
        description = "Set of classes/patterns to include from the documentation analyzer source set.",
        applicability = DirectiveApplicability.Global,
    )

    val EXCLUDE_ANNOTATED_WITH: StringDirective by stringDirective(
        description = "Set of annotations/patterns that exclude all marked declarations from the documentation analyzer source set.",
        applicability = DirectiveApplicability.Global,
    )

    val INCLUDE_ANNOTATED_WITH: StringDirective by stringDirective(
        description = "Set of annotations/patterns that include all marked declarations from the documentation analyzer source set.",
        applicability = DirectiveApplicability.Global,
    )
}

/** Adapts the shared compiler fixture format to documentation analyzer source sets. */
internal fun parseTestData(testDataFile: File): TestData {
    // parseModuleStructureWithoutService() omits KotlinTestInfo, but dependency lookup may request it
    // while computing escaped names even when escaping is disabled (e.g. intermediateSourceSet.kt).
    // Create the services locally so we can supply that metadata without changing the shared extractor.
    val services = TestServices().apply {
        register(AssertionsService::class, JUnit5Assertions)
        // Dependency lookup may compute escaped names even though KDM keeps module names unchanged.
        register(KotlinTestInfo::class, KotlinTestInfo("KdmAnalyzer", testDataFile.nameWithoutExtension, emptySet()))
        register(
            DefaultsProvider::class,
            DefaultsProvider(
                frontendKind = FrontendKind.NoFrontend,
                backendKind = BackendKind.NoBackend,
                defaultLanguageSettingsBuilder = LanguageVersionSettingsBuilder(),
                targetPlatform = CommonPlatforms.defaultCommonPlatform,
                artifactKind = ArtifactKind.NoArtifact,
                targetBackend = null,
                defaultDependencyKind = DependencyKind.Source,
            ),
        )
        register(DefaultRegisteredDirectivesProvider::class, DefaultRegisteredDirectivesProvider(RegisteredDirectives.Empty))
    }

    @OptIn(TestInfrastructureInternals::class)
    val structure = ModuleStructureExtractorImpl(
        services,
        additionalSourceProviders = emptyList(),
        moduleStructureTransformers = emptyList(),
        environmentConfigurators = emptyList(),
    ).splitTestDataByModules(
        testDataFile.canonicalPath,
        ComposedDirectivesContainer(ModuleStructureDirectives, LanguageSettingsDirectives, KdmTestDirectives),
    )

    services.apply {
        register(TestModuleStructure::class, structure)
        register(TargetPlatformProvider::class, KdmTargetPlatformProvider())
        register(KotlinStandardLibrariesPathProvider::class, StandardLibrariesPathProviderForKotlinProject)
        register(TemporaryDirectoryManager::class, TemporaryDirectoryManagerImpl(this))
        register(SourceFileProvider::class, SourceFileProviderImpl(this, emptyList()))
        register(
            CompilerConfigurationProvider::class,
            CompilerConfigurationProviderImpl(this, TestDisposable("KDM analyzer test data"), emptyList()),
        )
        register(TestModuleCompiler::class, DispatchingTestModuleCompiler)
        register(CompiledLibraryProvider::class, CompiledLibraryProvider(this))
    }

    return TestData(
        testServices = services,
        testDataModules = structure.modules.map { module ->
            TestDataModule(
                testModule = module,
                platform = module.directives.singleOrZeroValue(KdmTestDirectives.PLATFORM) ?: KdAnalyzerPlatform.JVM,
                dependsOn = module.dependsOnDependencies.mapTo(linkedSetOf()) { it.dependencyModule.name },
                binaryDependencies = module.transitiveRegularDependencies(reverseOrder = true).map { it.name },
                sampleRoots = module.directives[KdmTestDirectives.SAMPLE_ROOTS].map { it.trim('/') },
                files = module.files.associate { file ->
                    // The shared extractor retains fixture headers and pads files to their original line numbers.
                    // KDM round-trip tests need only the source following those headers.
                    val lines = file.originalContent.lines()
                    val headerEnd = lines.indexOfLast {
                        RegisteredDirectivesParser.parseDirective(it)?.name in setOf("MODULE", "PLATFORM", "FILE", ModuleStructureDirectives.SKIP_FILE_NAME_VALIDATION.name)
                    }
                    file.relativePath to lines.drop(headerEnd + 1).joinToString("\n")
                },
            )
        },
        filters = structure.filters(),
    )
}

private fun TestModuleStructure.filters(): KdAnalyzerFilters {
    val visibilities = when {
        allDirectives.contains(KdmTestDirectives.VISIBILITIES) -> {
            allDirectives[KdmTestDirectives.VISIBILITIES].map {
                KdVisibility.valueOf(it.uppercase())
            }.toSet()
        }
        else -> setOf(KdVisibility.PUBLIC, KdVisibility.PROTECTED, KdVisibility.PACKAGE_PROTECTED)
    }

    val includedClasses = allDirectives.getOrElse(KdmTestDirectives.INCLUDE, emptySet())
    val excludedClasses = allDirectives.getOrElse(KdmTestDirectives.EXCLUDE, emptySet())
    val includedAnnotations = allDirectives.getOrElse(KdmTestDirectives.INCLUDE_ANNOTATED_WITH, emptySet())
    val excludedAnnotations = allDirectives.getOrElse(KdmTestDirectives.EXCLUDE_ANNOTATED_WITH, emptySet())

    return KdAnalyzerFilters(
        visibilities = visibilities,
        includedDeclarations = includedClasses,
        excludedDeclarations = excludedClasses,
        includedAnnotatedWith = includedAnnotations,
        excludedAnnotatedWith = excludedAnnotations
    )
}

private fun RegisteredDirectives.getOrElse(directive: StringDirective, default: Set<String>) = when {
    directive in this -> this[directive].toSet()
    else -> default
}

/**
 * Materializes the modules parsed from [file] on disk and runs [generateDocumentationBundle] over them.
 * Modules consumed as binary dependencies are compiled to libraries and are not documented.
 */
internal fun generateDocumentationBundleFromTestData(file: File): KdBundle {
    val testData = parseTestData(file)
    try {
        val libraries = mutableMapOf<String, List<Path>>()
        val sourceSets = mutableListOf<KdAnalyzerSourceSet>()
        for (module in testData.testDataModules) {
            val classpath = buildList {
                add(stdlibFor(module.platform).toPath())
                module.binaryDependencies.forEach { dependency ->
                    addAll(libraries.getValue(dependency))
                }
            }

            if (module.name in testData.consumedAsBinary) {
                val library = testData.testServices.compiledLibraryProvider.compileToLibrary(
                    module.testModule,
                    dependencyBinaryRoots = classpath,
                )
                libraries[module.name] = library.roots
            } else {
                sourceSets += KdAnalyzerSourceSet(
                    name = module.name,
                    platform = module.platform,
                    sourceRoots = testData.testServices.sourceFileProvider.materializeModuleSources(module),
                    classpath = classpath,
                    dependsOn = module.dependsOn,
                    includes = testData.testServices.sourceFileProvider.materializeModuleIncludes(module),
                    sampleRoots = testData.testServices.materializeModuleSampleRoots(module),
                )
            }
        }

        return generateDocumentationBundle(
            moduleName = file.nameWithoutExtension,
            sourceSets = sourceSets,
            filters = testData.filters
        )
    } finally {
        testData.testServices.temporaryDirectoryManager.cleanupTemporaryDirectories()
    }
}

/**
 * Writes the files of [dataModule] to disk and returns the source roots containing them.
 *
 * - Files under the module's sample roots ([TestDataModule.sampleRoots]) are skipped: they are written
 *   separately by [materializeModuleSampleRoots]. As sources, they would be documented, and, being often
 *   fragments of code, could fail the analysis.
 * - Files in a `snippet-files` directory (external JavaDoc snippets, which can be in any language,
 *   e.g. `.kt` or `.properties`) are written to the Java source directory, next to the Java sources
 *   referencing them, rather than to the directory chosen by the file type. They are written without
 *   the fixture headers, which would otherwise leak into whole-file snippets. They stay under
 *   a source root, like in the `javadoc` tool; the analyzer excludes them from the documentation.
 * - The other files are written as usual.
 */
private fun SourceFileProvider.materializeModuleSources(dataModule: TestDataModule): Set<Path> {
    val module = dataModule.testModule
    val javaSourceDirectory = getJavaSourceDirectoryForModule(module)
    return module.files
        .filterNot { dataModule.isSampleFile(it.relativePath) }
        .mapTo(linkedSetOf()) { file ->
            when {
                file.isSnippetFile -> javaSourceDirectory.also {
                    // Not `getOrCreateRealFileForSourceFile`: it keeps the fixture headers (`// FILE: ...`, etc.)
                    // and pads the file to its original line numbers, which would leak into whole-file snippets.
                    // `dataModule.files` holds the content without them.
                    it.resolve(file.relativePath)
                        .apply { parentFile.mkdirs() }
                        .writeText(dataModule.files.getValue(file.relativePath))
                }
                else -> {
                    getOrCreateRealFileForSourceFile(file)
                    when {
                        file.isKtFile -> getKotlinSourceDirectoryForModule(module)
                        file.isJavaFile -> javaSourceDirectory
                        else -> getAdditionalFilesDirectoryForModule(module)
                    }
                }
            }.toPath()
        }
}

/** Whether this file is an external JavaDoc snippet file, i.e. is in a `snippet-files` directory. */
private val TestFile.isSnippetFile: Boolean
    get() = "snippet-files/" in relativePath

/**
 * Markdown files of [module] are its module and package documentation (Dokka `includes`).
 * They are written without the fixture headers, which the Markdown format doesn't allow.
 */
private fun SourceFileProvider.materializeModuleIncludes(module: TestDataModule): Set<Path> =
    module.testModule.files
        .filter { it.name.endsWith(".md") }
        .mapTo(linkedSetOf()) { file ->
            getOrCreateRealFileForSourceFile(file)
                .apply { writeText(module.files.getValue(file.relativePath)) }
                .toPath()
        }

private fun TestDataModule.isSampleFile(relativePath: String): Boolean =
    sampleRoots.any { relativePath.startsWith("$it/") }

private fun TestServices.materializeModuleSampleRoots(module: TestDataModule): Set<Path> {
    if (module.sampleRoots.isEmpty()) return emptySet()
    val baseDir = temporaryDirectoryManager.getOrCreateTempDirectory("samples-${module.name}")
    for ([relativePath, content] in module.files) {
        if (!module.isSampleFile(relativePath)) continue
        baseDir.resolve(relativePath).apply { parentFile.mkdirs() }.writeText(content)
    }
    return module.sampleRoots.mapTo(linkedSetOf()) { baseDir.resolve(it).toPath() }
}

private class KdmTargetPlatformProvider : TargetPlatformProvider() {
    override fun getTargetPlatform(module: TestModule): TargetPlatform {
        val platform = module.directives.singleOrZeroValue(KdmTestDirectives.PLATFORM) ?: KdAnalyzerPlatform.JVM
        return when (platform) {
            KdAnalyzerPlatform.COMMON -> CommonPlatforms.defaultCommonPlatform
            KdAnalyzerPlatform.JVM -> JvmPlatforms.defaultJvmPlatform
            KdAnalyzerPlatform.JS -> JsPlatforms.defaultJsPlatform
            KdAnalyzerPlatform.WASM_JS, KdAnalyzerPlatform.WASM_WASI, KdAnalyzerPlatform.NATIVE -> error(
                "Module '${module.name}' is consumed as a binary dependency, but compiling $platform libraries is not supported."
            )
        }
    }
}
