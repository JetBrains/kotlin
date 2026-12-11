/*
 * Copyright 2010-2024 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.util

import java.io.File
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinPublicationFormat
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl
import org.jetbrains.kotlin.gradle.testbase.EnvironmentalVariables
import org.jetbrains.kotlin.gradle.testbase.EnvironmentalVariablesOverride
import org.jetbrains.kotlin.gradle.testbase.GradleProject
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.TestProject
import org.jetbrains.kotlin.gradle.testbase.buildScriptInjection
import org.jetbrains.kotlin.gradle.testbase.compileStubSourceWithSourceSetName
import org.jetbrains.kotlin.gradle.testbase.plugins
import org.jetbrains.kotlin.gradle.testbase.project
import org.jetbrains.kotlin.gradle.testbase.settingsBuildScriptInjection
import org.jetbrains.kotlin.gradle.testing.prettyPrinted
import org.jetbrains.kotlin.gradle.testbase.GradleMetadata
import org.jetbrains.kotlin.gradle.testbase.PublishedProject
import org.jetbrains.kotlin.gradle.testbase.PublisherConfiguration
import org.jetbrains.kotlin.gradle.testbase.Variant
import org.jetbrains.kotlin.gradle.testbase.VariantFile
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.testbase.publish
import org.jetbrains.kotlin.gradle.utils.normalizedAbsolutePath
import kotlin.collections.associate

@OptIn(EnvironmentalVariablesOverride::class)
internal fun GradleProject.swiftExportEmbedAndSignEnvVariables(
    testBuildDir: Path,
    archs: List<String> = listOf("arm64"),
    platform: String = "iphoneos",
    iphoneOsDeploymentTarget: String = "18.0",
    customVariables: Map<String, String> = emptyMap(),
) = EnvironmentalVariables(
    buildMap {
        put("CONFIGURATION", "Debug")
        put("ARCHS", archs.joinToString(" "))
        put("ONLY_ACTIVE_ARCH", "YES")
        put("TARGET_BUILD_DIR", testBuildDir.absolutePathString())
        put("FRAMEWORKS_FOLDER_PATH", "build/xcode-derived")
        put("PLATFORM_NAME", platform)
        put("DEPLOYMENT_TARGET_SETTING_NAME", "IPHONEOS_DEPLOYMENT_TARGET")
        put("IPHONEOS_DEPLOYMENT_TARGET", iphoneOsDeploymentTarget)
        put("BUILT_PRODUCTS_DIR", projectPath.resolve("build/builtProductsDir").absolutePathString())
        putAll(customVariables)
    }
)

internal fun KGPBaseTest.publishMultiplatformLibrary(
    gradleVersion: GradleVersion,
    projectName: String = "multiplatformLibrary",
    libraryVersion: String = "1.0",
    configure: KotlinMultiplatformExtension.() -> Unit = {
        iosArm64()
        sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
    },
): PublishedProject = project("empty", gradleVersion) {
    plugins {
        kotlin("multiplatform")
    }
    settingsBuildScriptInjection {
        settings.rootProject.name = projectName
    }
    buildScriptInjection {
        project.applyMultiplatform(configure)
    }
}.publish(publisherConfiguration = PublisherConfiguration(version = libraryVersion))

/**
 * A library named `producer` with an iosArm64 target, published as a Kotlin Archive, optionally with the
 * Swift Export DSL configured.
 */
@OptIn(ExperimentalKotlinGradlePluginApi::class, ExperimentalSwiftExportDsl::class)
internal fun KGPBaseTest.swiftExportKotlinArchiveProducer(
    gradleVersion: GradleVersion,
    withSwiftExport: Boolean = true,
): TestProject = project("empty", gradleVersion) {
    plugins { kotlin("multiplatform") }
    settingsBuildScriptInjection {
        settings.rootProject.name = "producer"
    }
    buildScriptInjection {
        project.applyMultiplatform {
            iosArm64()
            sourceSets.commonMain.get().compileStubSourceWithSourceSetName()
            publishing {
                publicationFormat.set(KotlinPublicationFormat.KOTLIN_ARCHIVE)
            }
        }
        if (withSwiftExport) {
            export.swift {
                moduleName.set("Foo")
                rootPackage.set("org.bar.foo")
            }
        }
    }
}

internal fun swiftCompile(workingDir: File, libDir: File, source: File, target: String) = runProcess(
    listOf(
        "xcrun", "--sdk", "iphonesimulator", "swiftc", "${source.relativeTo(workingDir).path}",
        "-I", libDir.normalizedAbsolutePath().toString(), "-target", target,
        "-Xlinker", "-L", "-Xlinker", libDir.normalizedAbsolutePath().toString(), "-Xlinker", "-lShared",
        "-framework", "Foundation", "-framework", "UIKit"
    ),
    workingDir
)

internal val swiftConsumerSource
    get() = """
    import Shared

    #if arch(arm64)
    iosSimulatorArm64Bar()
    #elseif arch(x86_64)
    iosX64Bar()
    #else
    #error("Not supposed to happen")
    #endif
""".trimIndent()

internal fun JsonObject.getNestedList(key: String): List<JsonObject>? {
    return this[key]?.jsonArray?.map { it.jsonObject }
}

internal fun parseJsonToMap(jsonFile: Path): JsonObject {
    val jsonText = jsonFile.readText()
    return Json.parseToJsonElement(jsonText).jsonObject
}

/**
 * Extracts symbol graph from a Swift module using `swift symbolgraph-extract`.
 */
private fun swiftSymbolgraphExtract(
    workingDir: File,
    moduleName: String,
    target: String,
    sdk: String = "iphoneos",
    searchPaths: List<File> = emptyList(),
    outputDir: File = symbolgraphOutputDir(workingDir, moduleName),
): ProcessRunResult {
    val sdkPathResult = runProcess(
        listOf("xcrun", "--sdk", sdk, "--show-sdk-path"),
        workingDir
    )
    sdkPathResult.assertProcessRunResult { assertTrue(isSuccessful, "Failed to get SDK path") }
    val sdkPath = sdkPathResult.output.trim()

    if (outputDir.exists()) {
        outputDir.deleteRecursively()
    }
    outputDir.mkdirs()

    val command = mutableListOf(
        "xcrun", "swift", "symbolgraph-extract",
        "-module-name", moduleName,
        "-target", target,
        "-output-dir", outputDir.normalizedAbsolutePath().toString(),
        "-sdk", sdkPath,
        "-skip-synthesized-members"
    )
    searchPaths.forEach { path ->
        command.add("-I")
        command.add(path.normalizedAbsolutePath().toString())
    }

    return runProcess(command, workingDir)
}

private fun symbolgraphOutputDir(workingDir: File, moduleName: String): File {
    return workingDir.resolve("symbolgraph-output").resolve(moduleName)
}

/**
 * Parses symbol graph JSON and extracts symbol identifiers.
 */
private object SymbolGraphParsing {
    @Serializable
    data class SymbolGraph(
        val symbols: List<Symbol> = emptyList(),
    )

    @Serializable
    data class Symbol(
        val identifier: SymbolIdentifier? = null,
        val names: SymbolNames? = null,
        val pathComponents: List<String>? = null,
    )

    @Serializable
    data class SymbolIdentifier(
        val precise: String,
        val interfaceLanguage: String? = null,
    )

    @Serializable
    data class SymbolNames(
        val title: String? = null,
    )

    val json = Json { ignoreUnknownKeys = true }
}

/**
 * Swift symbol for symbolgraph-extract assertions.
 *
 * [demangledId] stores the demangled USR (for example, "Shared.foo() -> ()").
 * [pathComponents] are for readable diagnostics and do not participate in equality.
 */
internal data class SwiftSymbol(
    val demangledId: String,
    val pathComponents: List<String>,
) {
    init {
        require(demangledId.isNotBlank()) { "demangledId must not be blank" }
    }

    val displayName: String
        get() = pathComponents.joinToString(".")

    override fun equals(other: Any?): Boolean =
        other is SwiftSymbol && other.demangledId == demangledId

    override fun hashCode(): Int = demangledId.hashCode()

    override fun toString(): String = demangledId
}

/**
 * Demangles a raw USR using `xcrun swift-demangle`.
 *
 * Compound USRs with `::SYNTHESIZED::` represent protocol extension members synthesized for
 * a concrete type. Each part is demangled separately and reassembled for readability.
 */
private fun demangleUsr(rawUsr: String, workingDir: File): String {
    if ("::SYNTHESIZED::" in rawUsr) {
        val parts = rawUsr.split("::SYNTHESIZED::", limit = 2)
        require(parts.size == 2) {
            "Malformed SYNTHESIZED USR (expected 2 parts, got ${parts.size}): $rawUsr"
        }
        val (left, right) = parts
        return "${demangleSingleUsr(left, workingDir)} [SYNTHESIZED for ${demangleSingleUsr(right, workingDir)}]"
    }
    return demangleSingleUsr(rawUsr, workingDir)
}

/**
 * Demangles a single USR by converting the `s:` prefix to `$s` (Swift mangled symbol format).
 * USRs without the `s:` prefix are passed through unchanged.
 */
private fun demangleSingleUsr(rawUsr: String, workingDir: File): String {
    val mangled = if (rawUsr.startsWith("s:")) rawUsr.replaceFirst("s:", "\$s") else rawUsr
    val result = runProcess(listOf("xcrun", "swift-demangle", "--compact", mangled), workingDir)
    val output = result.output.trim()
    assert(result.isSuccessful) {
        "swift-demangle failed for USR '$rawUsr' (mangled: '$mangled'): ${result.output}"
    }
    assert(output.isNotEmpty()) {
        "swift-demangle returned empty output for USR '$rawUsr' (mangled: '$mangled')"
    }
    return output
}

private fun extractModuleSymbols(
    workingDir: File,
    moduleName: String,
    target: String,
    sdk: String,
    searchPaths: List<File>,
): Set<SwiftSymbol> {
    val outputDir = symbolgraphOutputDir(workingDir, moduleName)
    val result = swiftSymbolgraphExtract(workingDir, moduleName, target, sdk, searchPaths, outputDir)
    assert(result.isSuccessful) {
        "symbolgraph-extract failed for module $moduleName: ${result.output}"
    }

    val allSymbolGraphFiles = outputDir.listFiles()?.filter { it.name.endsWith(".symbols.json") }.orEmpty()

    return allSymbolGraphFiles.flatMap { symbolGraphFile ->
        val graph = SymbolGraphParsing.json.decodeFromString<SymbolGraphParsing.SymbolGraph>(symbolGraphFile.readText())
        graph.symbols.mapNotNull { symbol ->
            val precise = symbol.identifier?.precise ?: return@mapNotNull null
            val pathComponents = symbol.pathComponents ?: return@mapNotNull null
            SwiftSymbol(
                demangledId = demangleUsr(precise, workingDir),
                pathComponents = pathComponents
            )
        }
    }.toSet()
}

/**
 * Asserts that a Swift module contains exactly the expected symbols.
 */
internal fun assertSwiftModuleSymbols(
    workingDir: File,
    moduleName: String,
    target: String,
    sdk: String = "iphoneos",
    searchPaths: List<File>,
    expectedSymbols: Set<SwiftSymbol>,
) {
    val actualSymbols = extractModuleSymbols(workingDir, moduleName, target, sdk, searchPaths)
    assertEquals(
        expectedSymbols,
        actualSymbols,
        "Symbol mismatch in module $moduleName"
    )
}

/**
 * Asserts that Swift modules contain exactly the expected symbols.
 *
 * This function discovers all `.swiftmodule` directories in the built products directory,
 * extracts their symbols using `swift symbolgraph-extract`, and verifies that:
 * 1. All expected modules are present
 * 2. No unexpected modules are present
 * 3. Each module contains exactly the expected symbols (no more, no less)
 *
 * @param workingDir The working directory where symbolgraph-extract output will be written
 * @param builtProductsDir The directory containing `.swiftmodule` directories
 * @param target The target triple (e.g., "arm64-apple-ios14.1")
 * @param sdk The SDK name (e.g., "iphoneos")
 * @param expectedSymbolsByModule Map of module name to expected symbols. Modules not in this map
 *        will cause the assertion to fail if discovered.
 */
internal fun assertAllSwiftModuleSymbols(
    workingDir: File,
    builtProductsDir: File,
    target: String,
    sdk: String = "iphoneos",
    expectedSymbolsByModule: Map<String, Set<SwiftSymbol>>,
    ignoreModulesNamed: Set<String>,
) {
    val allDirEntries = builtProductsDir.listFiles() ?: emptyArray()
    val swiftModuleDirs = allDirEntries
        .filter { it.isDirectory && it.name.endsWith(".swiftmodule") && it.name.removeSuffix(".swiftmodule") !in ignoreModulesNamed }

    assert(swiftModuleDirs.isNotEmpty()) {
        "No .swiftmodule directories found in: ${builtProductsDir.normalizedAbsolutePath().toString()}\n" +
                "Directory contents: ${allDirEntries.map { it.name }}"
    }

    val actualSymbolsByModule = swiftModuleDirs.associate { moduleDir ->
        val moduleName = moduleDir.name.removeSuffix(".swiftmodule")
        moduleName to extractModuleSymbols(
            workingDir = workingDir,
            moduleName = moduleName,
            target = target,
            sdk = sdk,
            searchPaths = listOf(builtProductsDir)
        )
    }

    assertEquals(expectedSymbolsByModule, actualSymbolsByModule)
}

private val gradleMetadataJson = Json { ignoreUnknownKeys = true }

private const val SWIFT_EXPORT_METADATA_ELEMENTS = "swiftExportMetadataElements"

private fun PublishedProject.rootComponentVariants(): Set<Variant> = gradleMetadataJson
    .decodeFromString<GradleMetadata>(rootComponent.gradleMetadata.readText())
    .variants

/**
 * Asserts that the published root component declares the Swift Export metadata variant with the attributes
 * consumers match on, and that it carries the metadata artifact.
 */
internal fun PublishedProject.assertSwiftExportMetadataVariantExistsInRootComponent() {
    assertEquals(
        Variant(
            name = SWIFT_EXPORT_METADATA_ELEMENTS,
            attributes = mapOf(
                "org.gradle.category" to "library",
                "org.gradle.usage" to "swiftExportMetadata",
            ),
            availableAt = null,
            files = listOf(
                VariantFile(
                    name = "swiftExportMetadata",
                    url = "$name-$version-swift-export-metadata.json",
                )
            ),
        ).prettyPrinted,
        rootComponentVariants().single { it.name == SWIFT_EXPORT_METADATA_ELEMENTS }.prettyPrinted
    )
}

/**
 * Stronger than checking that the artifact is missing, which also passes when the variant is published with a
 * different file.
 */
internal fun PublishedProject.assertSwiftExportMetadataVariantMissingInRootComponent() {
    assertNull(
        rootComponentVariants().find { it.name == SWIFT_EXPORT_METADATA_ELEMENTS },
        "The root component should not declare a $SWIFT_EXPORT_METADATA_ELEMENTS variant"
    )
}

/**
 * Under the Kotlin Archive format the variant is replaced by the archive, so it has the `-published` suffix
 * and the compression attribute.
 */
internal fun PublishedProject.assertSwiftExportMetadataKarVariantExistsInRootComponent() {
    assertEquals(
        Variant(
            name = "$SWIFT_EXPORT_METADATA_ELEMENTS-published",
            attributes = mapOf(
                "org.gradle.category" to "library",
                "org.gradle.usage" to "swiftExportMetadata",
                "org.jetbrains.kotlin.kar.compression.method" to "xz",
            ),
            availableAt = null,
            files = listOf(
                VariantFile(
                    name = "$name.kar.xz",
                    url = "$name-$version.kar.xz",
                )
            ),
        ).prettyPrinted,
        rootComponentVariants().single { it.name == "$SWIFT_EXPORT_METADATA_ELEMENTS-published" }.prettyPrinted
    )
    assertNull(
        rootComponentVariants().find { it.name == SWIFT_EXPORT_METADATA_ELEMENTS },
        "Under the Kotlin Archive format only the -published variant must be declared"
    )
}

/**
 * The lines of a generated Swift file without their indentation, so that a test can look for a whole
 * declaration line.
 */
internal fun Path.swiftSourceLines(): List<String> = readLines().map { it.trim() }

/** The typealiases a generated Swift file declares, as name to target. */
internal fun Path.swiftTypealiases(): Map<String, String> = swiftSourceLines()
    .mapNotNull { swiftTypealiasDeclaration.matchEntire(it) }
    .associate { it.groupValues[1] to it.groupValues[2] }

/** The names of the functions a generated Swift file declares. */
internal fun Path.swiftFunctionNames(): Set<String> = swiftSourceLines()
    .mapNotNull { swiftFunctionDeclaration.find(it)?.groupValues?.get(1) }
    .toSet()

/** The names of the classes a generated Swift file declares. */
internal fun Path.swiftClassNames(): Set<String> = swiftSourceLines()
    .mapNotNull { swiftClassDeclaration.find(it)?.groupValues?.get(1) }
    .toSet()

private val swiftTypealiasDeclaration = Regex("""public typealias (\w+) = (.+)""")
private val swiftFunctionDeclaration = Regex("""^public (?:static )?func (\w+)\(""")
private val swiftClassDeclaration = Regex("""^public (?:final |open )?class (\w+)""")

/** The names of the symbols that `nm` lists for [library], a file in [workingDir]. */
internal fun nmSymbols(library: String, workingDir: File): Set<String> {
    val nm = runProcess(listOf("nm", library), workingDir)
    assertTrue(nm.isSuccessful, "nm $library failed:\n${nm.output}")
    return nm.output.lines().map { it.substringAfterLast(' ') }.filter { it.isNotBlank() }.toSet()
}
