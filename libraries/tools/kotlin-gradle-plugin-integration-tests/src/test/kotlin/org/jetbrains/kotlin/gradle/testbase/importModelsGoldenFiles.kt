/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.testbase

import org.jetbrains.kotlin.importmodels.internal.protobuf.com.google.protobuf.Any
import org.jetbrains.kotlin.importmodels.proto.ArtifactPath
import org.jetbrains.kotlin.importmodels.proto.BaseModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.ProjectModel
import org.jetbrains.kotlin.importmodels.proto.Result
import org.jetbrains.kotlin.importmodels.proto.version
import org.jetbrains.kotlin.test.util.trimTrailingWhitespacesAndAddNewlineAtEOF
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.div
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.jetbrains.kotlin.importmodels.proto.error as importModelError
import org.jetbrains.kotlin.importmodels.proto.result as resultModel

internal val GOLDEN_FILES_ROOT = Path.of("src/test/resources/importModels")

/**
 * Returns the path of the serialized `Result` bytes checked in beside the golden file [golden].
 */
internal fun resultBytesFile(golden: Path): Path =
    golden.resolveSibling(golden.fileName.toString().removeSuffix(".txt") + ".bin")

private fun importModelsDumpRoot(projectPath: Path): Path = projectPath.resolve("build/kotlin/import-models")

/**
 * Compares the models the dump wrote for [projectName] with the golden files at [goldenRoot],
 * the checked-in ones by default: every model with a golden file must be dumped, with its
 * `.bin` beside its `.txt` and its text the printed form of its bytes, and the dump must hold
 * nothing without a golden file. All mismatches are reported in one failure, and the
 * `-Pkotlin.test.update.test.data=true` flag regenerates the golden files instead of failing.
 */
internal fun assertExpectedImportModelsPresentInDump(
    projectPath: Path,
    projectName: String,
    goldenRoot: Path = GOLDEN_FILES_ROOT / projectName,
) {
    val dumpRoot = importModelsDumpRoot(projectPath)
    // listDirectoryEntries fails on a missing directory, so an update run cannot pass without a dump
    val dumpEntryNames = dumpRoot.listDirectoryEntries().map { it.name }.sorted()
    val dumpedFileKeys = dumpEntryNames
        .filter { it.endsWith(".txt") || it.endsWith(".bin") }
        .map { it.substringBeforeLast('.') }
        .distinct()
        .sorted()
    // A golden file's name is its request's file key, so the golden files are the expected request set
    val goldenFileKeys = if (goldenRoot.isDirectory()) importModelGoldenFileKeys(goldenRoot) else emptyList()
    // Gradle prints canonical paths, so the placeholder targets the project's real path
    val projectDir = projectPath.toRealPath().toString()
    val mismatches = buildList {
        if (dumpedFileKeys.isEmpty() && goldenFileKeys.isEmpty()) {
            add("Nothing to assert: no requests in the dump and no golden files")
        }
        for (fileName in dumpEntryNames.filter { !it.endsWith(".txt") && !it.endsWith(".bin") }) {
            add("Unexpected file '$fileName' in the dump")
        }
        for (fileKey in goldenFileKeys) {
            if (fileKey !in dumpedFileKeys) {
                add("Request '$fileKey' has a golden file, but the dump does not contain it: delete the golden file if the request is gone")
            }
        }
        for (fileKey in dumpedFileKeys) {
            if (!updateTestData && fileKey !in goldenFileKeys) {
                add("Request '$fileKey' is in the dump but has no golden file: run with -Pkotlin.test.update.test.data=true to generate it")
            }
            val txtFile = dumpRoot / "$fileKey.txt"
            val binFile = dumpRoot / "$fileKey.bin"
            if (!txtFile.isRegularFile()) add("The dump has no '$fileKey.txt'")
            if (!binFile.isRegularFile()) add("The dump has no '$fileKey.bin' beside '$fileKey.txt'")
            // An incomplete pair produces no golden file on an update run
            if (!txtFile.isRegularFile() || !binFile.isRegularFile()) continue
            val fromBin = try {
                Result.parseFrom(binFile.readBytes())
            } catch (e: IOException) {
                add("The binary leg of '$fileKey' does not parse: ${e.message}")
                continue
            }
            val dumpedText = txtFile.readText().removeSuffix("\n")
            val printedText = ImportModelsTextFormat.printResult(fromBin).removeSuffix("\n")
            if (printedText != dumpedText) {
                add("The text leg of '$fileKey' is not the printed form of its binary leg")
            }
            val actual = normalizeImportModelsResultText(fromBin, projectDir)
                .trimTrailingWhitespacesAndAddNewlineAtEOF()
            val goldenFile = goldenRoot / "$fileKey.txt"
            if (updateTestData) {
                goldenFile.parent.createDirectories()
                goldenFile.writeText(actual)
                // The Result bytes beside the golden file are the fixture for IDEA-side tests
                // that do not run Gradle, written from the normalized result so the fixture stays portable
                resultBytesFile(goldenFile).writeBytes(ImportModelsTextFormat.parseResult(actual).toByteArray())
            } else if (fileKey in goldenFileKeys) {
                val expected = goldenFile.readText().trimTrailingWhitespacesAndAddNewlineAtEOF()
                if (expected != actual) {
                    add("Dumped request '$fileKey' differs from its golden file $goldenFile")
                }
            }
        }
    }
    if (mismatches.isNotEmpty()) throw AssertionError(mismatches.joinToString("\n"))
}

/** The request file keys the checked-in goldens of [directory] cover, in order. */
internal fun importModelGoldenFileKeys(directory: Path): List<String> =
    directory.listDirectoryEntries("*.txt").map { it.name.removeSuffix(".txt") }.sorted()

private val updateTestData: Boolean
    get() = System.getProperty("kotlin.test.update.test.data")?.toBoolean() == true

/**
 * Compares the normalized TextFormat of a `Result` served through the Tooling API with the
 * checked-in golden file for [projectName]. No update mode: the dump task owns the goldens.
 */
internal fun assertImportModelsGoldenResult(
    resultBytes: ByteArray,
    projectPath: Path,
    projectName: String,
    goldenFileName: String,
) {
    val actual = normalizeImportModelsResultText(
        Result.parseFrom(resultBytes),
        projectPath.toRealPath().toString(),
    ).trimTrailingWhitespacesAndAddNewlineAtEOF()
    assertMatchesGoldenFile(
        GOLDEN_FILES_ROOT / projectName / goldenFileName,
        actual,
        "add the model to KotlinImportModelsDumpIT and run that test with -Pkotlin.test.update.test.data=true",
    )
}

/**
 * Asserts the serialized `Result` bytes checked in beside a golden file hold the golden file's
 * model, type URL included. The comparison runs both sides through [normalizeResult], so the
 * embedded plugin and compiler versions and set-like field order are not content; every other
 * difference fails.
 */
internal fun assertFixtureMatchesGolden(golden: Path, bytesFile: Path) {
    val result = Result.parseFrom(bytesFile.readBytes())
    assertEquals(
        Result.ResultCase.MODEL,
        result.resultCase,
        "The fixture beside the golden file $golden holds no model",
    )
    val goldenResult = ImportModelsTextFormat.parseResult(golden.readText())
    assertEquals(
        goldenResult.model.typeUrl,
        result.model.typeUrl,
        "The fixture beside the golden file $golden holds a different type URL",
    )
    assertEquals(
        ImportModelsTextFormat.printResult(normalizeResult(goldenResult)),
        ImportModelsTextFormat.printResult(normalizeResult(result)),
        "The fixture beside the golden file $golden holds a different model",
    )
}

private fun assertMatchesGoldenFile(goldenFile: Path, actual: String, missingGoldenHint: String) {
    if (!goldenFile.isRegularFile()) {
        throw AssertionError(
            "Missing golden file $goldenFile: $missingGoldenHint",
        )
    }
    assertEquals(goldenFile.readText().trimTrailingWhitespacesAndAddNewlineAtEOF(), actual)
}

/**
 * Normalizes a dumped `Result` for comparison as readable TextFormat: the KGP and compiler
 * versions become sentinels, set-like fields sort, and the project's absolute path becomes a
 * placeholder; order-significant content is left as the dump wrote it.
 */
internal fun normalizeImportModelsResultText(result: Result, projectDir: String): String {
    // The dir is replaced in its escaped form and only as a whole path component,
    // so escaped paths still match and a longer path containing the dir keeps its text
    val printedDir = Regex.escape(printedPath(projectDir))
    return ImportModelsTextFormat.printResult(normalizeResult(result))
        .replace(Regex("(?<![^\"\\s])$printedDir(?=[\"/\\\\])"), "<PROJECT_DIR>")
}

/**
 * Returns the string as the TextFormat printer writes it, escaped, by printing it as an
 * error message and reading the printed value back out.
 */
private fun printedPath(value: String): String {
    val printed = ImportModelsTextFormat.printResult(
        resultModel { error = importModelError { errorMessage = value } },
    )
    return printed.substringAfter("error_message: \"").substringBeforeLast('"')
}

private fun normalizeResult(result: Result): Result = when {
    result.resultCase != Result.ResultCase.MODEL -> result
    result.model.`is`(BaseModel::class.java) -> resultModel {
        model = Any.pack(normalizeBaseModel(result.model.unpack(BaseModel::class.java)))
    }
    result.model.`is`(ProjectModel::class.java) -> resultModel {
        model = Any.pack(normalizeProjectModel(result.model.unpack(ProjectModel::class.java)))
    }
    result.model.`is`(CompilationUnitModel::class.java) -> resultModel {
        model = Any.pack(normalizeCompilationUnitModel(result.model.unpack(CompilationUnitModel::class.java)))
    }
    result.model.`is`(DependenciesModel::class.java) -> resultModel {
        model = Any.pack(normalizeDependenciesModel(result.model.unpack(DependenciesModel::class.java)))
    }
    else -> result
}

private fun normalizeBaseModel(model: BaseModel): BaseModel {
    val builder = BaseModel.newBuilder(model)
        .clearCapabilities()
        .addAllCapabilities(model.capabilitiesList.sorted())
    // A dropped plugin version stays dropped
    if (model.hasPluginVersion()) builder.pluginVersion = version { classifier = "KGP_VERSION" }
    return builder.build()
}

private fun normalizeProjectModel(model: ProjectModel): ProjectModel = ProjectModel.newBuilder(model)
    .clearCompilationUnitIds()
    .addAllCompilationUnitIds(model.compilationUnitIdsList.sortedBy { it.value })
    .build()

private fun normalizeCompilationUnitModel(model: CompilationUnitModel): CompilationUnitModel {
    val builder = CompilationUnitModel.newBuilder(model)
        .clearSourceRoots()
        .addAllSourceRoots(model.sourceRootsList.sortedWith(compareBy({ it.path }, { it.kindValue })))
        .clearOutputs()
        .addAllOutputs(model.outputsList.sortedWith(compareBy({ it.path }, { it.kindValue })))
    // The compiler version moves with the build, like the base model's plugin version
    if (model.hasCompilerVersion()) builder.compilerVersion = version { classifier = "COMPILER_VERSION" }
    return builder.build()
}

private fun normalizeDependenciesModel(model: DependenciesModel): DependenciesModel {
    val builder = DependenciesModel.newBuilder(model)
        .clearArtifactRoots()
        .clearClasspathEntries()
    // Artifact paths vary across machines, so the comparison replaces them with placeholders.
    // Adding a placeholder to an empty root list would invent a root
    if (model.artifactRootsCount > 0) {
        builder.addArtifactRoots("<ARTIFACT_ROOTS>")
    }
    val placeholderArtifactPath = ArtifactPath.newBuilder().setRootIndex(0).setRelativePath("<ARTIFACT>").build()
    // The entries keep their order: classpath order is part of the model's contract
    model.classpathEntriesList.forEach { entry ->
        val artifactPath = when {
            entry.hasBinary() && entry.binary.hasArtifactPath() -> entry.binary.artifactPath
            entry.hasProject() && entry.project.hasArtifactPath() -> entry.project.artifactPath
            else -> error("Classpath entry carries no artifact path: $entry")
        }
        // An unusable artifact reference is a malformed model: fail rather than repair it
        require(artifactPath.rootIndex in model.artifactRootsList.indices) {
            "Classpath entry names artifact root ${artifactPath.rootIndex} outside the ${model.artifactRootsList.size} roots: $entry"
        }
        builder.addClasspathEntries(
            DependenciesModel.ClasspathEntry.newBuilder(entry).apply {
                if (hasBinary()) binaryBuilder.artifactPath = placeholderArtifactPath
                if (hasProject()) projectBuilder.artifactPath = placeholderArtifactPath
            }
        )
    }
    return builder.build()
}

/**
 * Asserts the model of a served [response] answers its request's parameters: the parameterized
 * models echo them, and a model without parameters serves only a request that carries none.
 */
internal fun assertImportModelParametersEchoed(response: KotlinImportModelResponse) {
    val result = Result.parseFrom(response.resultBytes)
    assertEquals(Result.ResultCase.MODEL, result.resultCase)
    if (result.model.`is`(CompilationUnitModel::class.java)) {
        val echoedParameters = result.model.unpack(CompilationUnitModel::class.java).parameters
        val requestedParameters = CompilationUnitModel.Parameters.parseFrom(requireNotNull(response.request.parameters))
        assertEquals(requestedParameters, echoedParameters)
        return
    }
    if (result.model.`is`(DependenciesModel::class.java)) {
        val echoedParameters = result.model.unpack(DependenciesModel::class.java).parameters
        val requestedParameters = DependenciesModel.Parameters.parseFrom(requireNotNull(response.request.parameters))
        assertEquals(requestedParameters, echoedParameters)
        return
    }
    assertNull(response.request.parameters)
}
