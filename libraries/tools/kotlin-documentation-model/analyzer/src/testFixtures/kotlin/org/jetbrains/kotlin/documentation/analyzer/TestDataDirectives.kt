/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.documentation.analyzer

import org.jetbrains.kotlin.cli.common.arguments.K2JVMCompilerArguments
import org.jetbrains.kotlin.cli.common.arguments.cliArgument
import org.jetbrains.kotlin.documentation.KdBundle
import org.jetbrains.kotlin.documentation.KdVisibility
import org.jetbrains.kotlin.platform.CommonPlatforms
import org.jetbrains.kotlin.test.MockLibraryUtil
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
import org.jetbrains.kotlin.test.services.JUnit5Assertions
import org.jetbrains.kotlin.test.model.ArtifactKind
import org.jetbrains.kotlin.test.model.BackendKind
import org.jetbrains.kotlin.test.model.DependencyKind
import org.jetbrains.kotlin.test.model.FrontendKind
import org.jetbrains.kotlin.test.services.AssertionsService
import org.jetbrains.kotlin.test.services.DefaultRegisteredDirectivesProvider
import org.jetbrains.kotlin.test.services.DefaultsProvider
import org.jetbrains.kotlin.test.services.KotlinTestInfo
import org.jetbrains.kotlin.test.services.TestServices
import org.jetbrains.kotlin.test.services.impl.ModuleStructureExtractorImpl
import org.jetbrains.kotlin.test.services.impl.RegisteredDirectivesParser
import org.jetbrains.kotlin.test.services.transitiveRegularDependencies
import java.io.File
import java.nio.file.Path

/**
 * Wrapper class for test data parsed from a single test data source file.
 */
internal data class TestData(
    val testDataModules: List<TestDataModule>,
    val visibilities: Set<KdVisibility>,
) {
    /** Names of the modules consumed as binary dependencies; they are compiled, not documented. */
    val consumedAsBinary: Set<String> = testDataModules.flatMapTo(mutableSetOf()) { it.binaryDependencies }
}

/**
 * A single parsed `// MODULE:` block of a test data file, corresponding 1:1 to a [KdAnalyzerSourceSet].
 */
internal data class TestDataModule(
    val name: String,
    val platform: KdAnalyzerPlatform,
    val dependsOn: Set<String>,
    val binaryDependencies: List<String>,
    val files: Map<String, String>,
)

private object KdmTestDirectives : SimpleDirectivesContainer() {
    val PLATFORM: ValueDirective<KdAnalyzerPlatform> by enumDirective(
        description = "Platform of the documentation analyzer source set (JVM by default).",
        applicability = DirectiveApplicability.Module,
    )

    val VISIBILITIES: StringDirective by stringDirective(
        description = "Set of visibilities to include in the documentation analyzer source set.",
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

    val visibilities = when {
        structure.allDirectives.contains(KdmTestDirectives.VISIBILITIES) -> {
            structure.allDirectives[KdmTestDirectives.VISIBILITIES].map {
                KdVisibility.valueOf(it.uppercase())
            }.toSet()
        }
        else -> setOf(KdVisibility.PUBLIC, KdVisibility.PROTECTED, KdVisibility.PACKAGE_PROTECTED)
    }
    return TestData(
        testDataModules = structure.modules.map { module ->
            TestDataModule(
                name = module.name,
                platform = module.directives.singleOrZeroValue(KdmTestDirectives.PLATFORM) ?: KdAnalyzerPlatform.JVM,
                dependsOn = module.dependsOnDependencies.mapTo(linkedSetOf()) { it.dependencyModule.name },
                binaryDependencies = module.transitiveRegularDependencies(reverseOrder = true).map { it.name },
                files = module.files.associate { file ->
                    // The shared extractor retains fixture headers and pads files to their original line numbers.
                    // KDM round-trip tests need only the source following those headers.
                    val lines = file.originalContent.lines()
                    val headerEnd = lines.indexOfLast {
                        RegisteredDirectivesParser.parseDirective(it)?.name in setOf("MODULE", "PLATFORM", "FILE")
                    }
                    file.relativePath to lines.drop(headerEnd + 1).joinToString("\n")
                },
            )
        },
        visibilities = visibilities
    )
}

/**
 * Materializes the modules parsed from [file] on disk and runs [generateDocumentationBundle] over them.
 * Modules consumed as binary dependencies are compiled to libraries and are not documented.
 */
internal fun generateDocumentationBundleFromTestData(file: File): KdBundle {
    val testData = parseTestData(file)
    val libraries = mutableMapOf<String, Path>()
    val sourceSets = mutableListOf<KdAnalyzerSourceSet>()
    for (module in testData.testDataModules) {
        val root = createTempSourceRoot()
        for ([path, content] in module.files) {
            File(root, path).apply { parentFile.mkdirs() }.writeText(content)
        }
        val classpath = listOf(stdlibFor(module.platform).toPath()) + module.binaryDependencies.map(libraries::getValue)
        if (module.name in testData.consumedAsBinary) {
            libraries[module.name] = compileTestModuleToLibrary(module, root, classpath)
        } else {
            sourceSets += KdAnalyzerSourceSet(
                name = module.name,
                platform = module.platform,
                sourceRoots = setOf(root.toPath()),
                classpath = classpath,
                dependsOn = module.dependsOn,
            )
        }
    }
    return generateDocumentationBundle(
        moduleName = file.nameWithoutExtension,
        sourceSets = sourceSets,
        filters = KdAnalyzerFilters(visibilities = testData.visibilities)
    )
}

/** Compiles [module] into a JAR */
private fun compileTestModuleToLibrary(module: TestDataModule, sourceRoot: File, classpath: List<Path>): Path {
    val outputDir = createTempSourceRoot()
    val classpathPaths = classpath.map { it.toAbsolutePath().toString() }
    return when (module.platform) {
        KdAnalyzerPlatform.JVM -> MockLibraryUtil.compileLibraryToJar(
            sourcesPath = sourceRoot.absolutePath,
            contentDir = outputDir,
            jarName = module.name,
            extraOptions = listOf(K2JVMCompilerArguments::noStdlib.cliArgument, K2JVMCompilerArguments::noReflect.cliArgument),
            extraClasspath = classpathPaths,
        ).toPath()
        else -> error(
            "Module '${module.name}' is consumed as a binary dependency, " +
                    "but compiling ${module.platform} libraries is not supported."
        )
    }
}
