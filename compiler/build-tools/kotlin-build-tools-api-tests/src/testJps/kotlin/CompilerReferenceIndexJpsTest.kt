/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */
@file:OptIn(InternalBuildToolsApi::class, ExperimentalBuildToolsApi::class)

package org.jetbrains.kotlin.buildtools.tests.compilation.jps

import org.jetbrains.kotlin.buildtools.api.BaseCompilationOperation
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.arguments.CommonCompilerArguments.Companion.LANGUAGE_VERSION
import org.jetbrains.kotlin.buildtools.api.arguments.enums.KotlinVersion
import org.jetbrains.kotlin.buildtools.api.compilerRefIndexConfiguration
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.FILE_IDS_TO_PATHS_FILENAME
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.LOOKUPS_FILENAME
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.SUBTYPES_FILENAME
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.cri
import org.jetbrains.kotlin.buildtools.api.jps.InternalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.jps.jvm.JvmJpsManagedIncrementalCompilationConfiguration
import org.jetbrains.kotlin.buildtools.api.jvm.operations.JvmCompilationOperation
import org.jetbrains.kotlin.buildtools.tests.CompilerExecutionStrategyConfiguration
import org.jetbrains.kotlin.buildtools.tests.compilation.assertions.expectFailWithError
import org.jetbrains.kotlin.buildtools.tests.compilation.model.BtaV2StrategyAgnosticCompilationTest
import org.jetbrains.kotlin.buildtools.tests.compilation.model.jvmProject
import org.jetbrains.kotlin.test.TestMetadata
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.notExists
import kotlin.io.path.readBytes
import kotlin.io.path.writeText

@DisplayName("The compiler reference index of a JPS-managed compilation")
class CompilerReferenceIndexJpsTest : BaseJpsTest() {

    @DisplayName("A second compilation into the same directory appends its data")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata(FIXTURE)
    fun secondCompilationAppends(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = toolchain
        jvmProject(strategyConfig) {
            val module = module(FIXTURE)
            val criDirectory = module.buildDirectory.resolve("cri")
            module.compile(compilationConfigAction = { it.withCompilerReferenceIndex(criDirectory) })

            // derived.kt is empty in the second compilation, so the data about it can come only from the first one
            val derived = module.sourcesDirectory.resolve("derived.kt")
            derived.writeText("")
            val derived2 = module.sourcesDirectory.resolve("derived2.kt")
            derived2.writeText("class Derived2 : Base() { fun derived2() = base() }")
            module.compile(compilationConfigAction = { it.withCompilerReferenceIndex(criDirectory) }) {
                val index = toolchain.readIndex(criDirectory)
                assertTrue(derived.toRealPath() in index.filesLookingUp("base")) {
                    "${derived.toRealPath()} is not among files looking up 'base': ${index.filesLookingUp("base").joinToString(", ")}"
                }
                assertTrue(derived2.toRealPath() in index.filesLookingUp("base")) {
                    "${derived2.toRealPath()} is not among files looking up 'base': ${index.filesLookingUp("base").joinToString(", ")}"
                }
                assertEquals(setOf("Derived", "Derived2"), index.subtypesOf("Base"))
            }
        }
    }

    @DisplayName("The index uses fully qualified names and lists only direct subtypes")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata(HIERARCHY_FIXTURE)
    fun indexHasQualifiedNamesAndDirectSubtypes(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = toolchain
        jvmProject(strategyConfig) {
            val module = module(HIERARCHY_FIXTURE)
            val criDirectory = module.buildDirectory.resolve("cri")
            module.compile(compilationConfigAction = { it.withCompilerReferenceIndex(criDirectory) }) {
                val index = toolchain.readIndex(criDirectory)
                assertTrue(module.sourcesDirectory.resolve("Bar.kt").toRealPath() in index.filesLookingUp("org.example.Foo")) {
                    "Bar.kt is missing from the files looking up org.example.Foo: ${index.filesLookingUp("org.example.Foo")}"
                }
                assertEquals(setOf("org.example.Bar"), index.subtypesOf("org.example.Foo"))
                assertEquals(setOf("org.example.Baz"), index.subtypesOf("org.example.Bar"))
            }
        }
    }

    @DisplayName("Subtypes are written for an experimental language version, whose metadata is newer than the default")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata(FIXTURE)
    fun subtypesAreWrittenForExperimentalLanguageVersion(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = toolchain
        jvmProject(strategyConfig) {
            val module = module(FIXTURE)
            val criDirectory = module.buildDirectory.resolve("cri")
            module.compile(compilationConfigAction = {
                it.compilerArguments[LANGUAGE_VERSION] = KotlinVersion.entries.last()
                it.withCompilerReferenceIndex(criDirectory)
            }) {
                assertEquals(setOf("Derived"), toolchain.readIndex(criDirectory).subtypesOf("Base"))
            }
        }
    }

    @DisplayName("The JPS trackers still receive everything when the index is collected")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata(FIXTURE)
    fun jpsTrackersStillReceiveEverything(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = toolchain
        jvmProject(strategyConfig) {
            val module = module(FIXTURE)
            val criDirectory = module.buildDirectory.resolve("cri")
            val lookupTracker = RecordingLookupTracker()
            val fileMappingTracker = RecordingFileMappingTracker()
            module.compile(compilationConfigAction = {
                it.withCompilerReferenceIndex(criDirectory) {
                    this[JvmJpsManagedIncrementalCompilationConfiguration.LOOKUP_TRACKER] = lookupTracker
                    this[JvmJpsManagedIncrementalCompilationConfiguration.FILE_MAPPING_TRACKER] = fileMappingTracker
                }
            }) {
                assertTrue(lookupTracker.lookups.any { it.filePath.endsWith("derived.kt") && it.name == "base" }) {
                    "The JPS lookup tracker didn't receive the base() lookup from derived.kt: ${lookupTracker.lookups}"
                }
                assertTrue(fileMappingTracker.sourcesToOutput.any { it.second.endsWith("Derived.class") }) {
                    "The JPS file mapping tracker didn't receive Derived.class: ${fileMappingTracker.sourcesToOutput}"
                }
                val index = toolchain.readIndex(criDirectory)
                assertTrue(module.sourcesDirectory.resolve("derived.kt").toRealPath() in index.filesLookingUp("base")) {
                    "derived.kt is missing from the files looking up base(): ${index.filesLookingUp("base")}"
                }
                assertEquals(setOf("Derived"), index.subtypesOf("Base"))
            }
        }
    }

    @DisplayName("KT-92000: A compilation without JPS trackers writes the index")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata(FIXTURE)
    fun indexIsWritten(strategyConfig: CompilerExecutionStrategyConfiguration) {
        val toolchain = toolchain
        jvmProject(strategyConfig) {
            val module = module(FIXTURE)
            val criDirectory = module.buildDirectory.resolve("cri")
            module.compile(compilationConfigAction = { it.withCompilerReferenceIndex(criDirectory) }) {
                val written = if (criDirectory.notExists()) emptySet() else criDirectory.listDirectoryEntries().map { it.name }.toSet()
                assertEquals(setOf(FILE_IDS_TO_PATHS_FILENAME, LOOKUPS_FILENAME, SUBTYPES_FILENAME), written) {
                    "The compilation succeeded but did not write the compiler reference index to $criDirectory"
                }
                val index = toolchain.readIndex(criDirectory)
                assertTrue(module.sourcesDirectory.resolve("derived.kt").toRealPath() in index.filesLookingUp("base")) {
                    "derived.kt is missing from the files looking up base(): ${index.filesLookingUp("base")}"
                }
                assertEquals(setOf("Derived"), index.subtypesOf("Base"))
            }
        }
    }

    @DisplayName("A compilation with a source error leaves the index empty")
    @BtaV2StrategyAgnosticCompilationTest
    @TestMetadata(FIXTURE)
    fun sourceErrorWritesNoIndex(strategyConfig: CompilerExecutionStrategyConfiguration) {
        jvmProject(strategyConfig) {
            val module = module(FIXTURE)
            val criDirectory = module.buildDirectory.resolve("cri")
            module.sourcesDirectory.resolve("broken.kt").writeText("fun broken() = undefinedSymbol")
            module.compile(compilationConfigAction = { it.withCompilerReferenceIndex(criDirectory) }) {
                expectFailWithError(".*[Uu]nresolved reference.*undefinedSymbol.*".toRegex())
                assertTrue(criDirectory.notExists() || criDirectory.listDirectoryEntries().isEmpty()) {
                    "The failed build left index files behind: ${criDirectory.listDirectoryEntries()}"
                }
            }
        }
    }

    private companion object {
        const val FIXTURE = "jps-compiler-reference-index"
        const val HIERARCHY_FIXTURE = "sealed-hierarchy"
    }
}

private fun JvmCompilationOperation.Builder.withCompilerReferenceIndex(
    criDirectory: Path,
    configure: JvmJpsManagedIncrementalCompilationConfiguration.Builder.() -> Unit = {},
) {
    this[BaseCompilationOperation.COMPILER_REF_INDEX] = compilerRefIndexConfiguration(criDirectory)
    withJpsIc(configure = configure)
}

private class CompilerReferenceIndex(
    private val lookups: Map<Int, Set<Int>>,
    private val filePaths: Map<Int, String>,
    private val subtypes: Map<Int, Set<String>>,
) {
    /** Returns the real paths of the files that looked up [fqName], so that symlinked temporary directories compare equal. */
    fun filesLookingUp(fqName: String): Set<Path> =
        lookups[fqName.hashCode()].orEmpty().map { Paths.get(filePaths.getValue(it)).toRealPath() }.toSet()

    fun subtypesOf(fqName: String): Set<String> = subtypes[fqName.hashCode()].orEmpty()
}

private fun KotlinToolchains.readIndex(criDirectory: Path): CompilerReferenceIndex = createBuildSession().use { session ->
    val lookups = session.executeOperation(
        cri.createCriLookupDataDeserializationOperation(criDirectory.resolve(LOOKUPS_FILENAME).readBytes())
    )
    val filePaths = session.executeOperation(
        cri.createCriFileIdToPathDataDeserializationOperation(criDirectory.resolve(FILE_IDS_TO_PATHS_FILENAME).readBytes())
    )
    val subtypes = session.executeOperation(
        cri.createCriSubtypeDataDeserializationOperation(criDirectory.resolve(SUBTYPES_FILENAME).readBytes())
    )
    CompilerReferenceIndex(
        lookups = lookups.groupBy({ it.fqNameHashCode!! }, { it.fileIds }).mapValues { it.value.flatten().toSet() },
        filePaths = filePaths.associate { it.fileId!! to it.path!! },
        subtypes = subtypes.groupBy({ it.fqNameHashCode!! }, { it.subtypes }).mapValues { it.value.flatten().toSet() },
    )
}
