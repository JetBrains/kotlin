/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.konan.test.klib

import org.jetbrains.kotlin.backend.common.*
import org.jetbrains.kotlin.backend.konan.library.createSignatureExtractorForKotlinNative
import org.jetbrains.kotlin.backend.konan.library.deserialize
import org.jetbrains.kotlin.backend.konan.library.isSynthesizedByKotlinNativeIrLinker
import org.jetbrains.kotlin.backend.konan.library.serialize
import org.jetbrains.kotlin.io.readProperties
import org.jetbrains.kotlin.io.writeProperties
import org.jetbrains.kotlin.konan.library.KlibNativeDistributionLibraryProvider
import org.jetbrains.kotlin.konan.library.SerializedKlibDAG
import org.jetbrains.kotlin.konan.library.isExplicitlySpecifiedByUserInCLIArgument
import org.jetbrains.kotlin.konan.target.KonanTarget
import org.jetbrains.kotlin.konan.test.blackbox.AbstractNativeSimpleTest
import org.jetbrains.kotlin.konan.test.blackbox.buildDir
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeHome
import org.jetbrains.kotlin.konan.test.blackbox.support.settings.KotlinNativeTargets
import org.jetbrains.kotlin.konan.test.blackbox.support.util.mapToSet
import org.jetbrains.kotlin.library.KLIB_PROPERTY_DEPENDS
import org.jetbrains.kotlin.library.KLIB_PROPERTY_UNIQUE_NAME
import org.jetbrains.kotlin.library.KlibMockDSL.Companion.generateRandomName
import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.isNativeStdlib
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.library.loader.reportLoadingProblemsIfAny
import org.jetbrains.kotlin.library.metadata.isCInteropLibrary
import org.jetbrains.kotlin.library.uniqueName
import org.jetbrains.kotlin.utils.StringUtilsKt.convertLineSeparators
import org.jetbrains.kotlin.utils.addToStdlib.runIf
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.fail
import org.junit.jupiter.api.parallel.Execution
import org.junit.jupiter.api.parallel.ExecutionMode
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import java.nio.file.Path
import kotlin.io.path.*

@Tag("klib")
@Execution(ExecutionMode.SAME_THREAD)
class KlibDAGBuilderTest : AbstractNativeSimpleTest() {
    @ParameterizedTest
    @EnumSource
    fun `stdlib does not depend on anything`(mode: KlibDAGBuildingMode) = context(mode) {
        val libraries = loadLibraries()
        assertEquals(1, libraries.size)

        val stdlib = libraries[0]
        assertTrue(stdlib.isNativeStdlib)

        val dag = KlibDAGBuilder(buildParams(libraries)).build()
        assertEquals(1, dag.librariesReverseTopoSorted.size)
        assertEquals(stdlib, dag.librariesReverseTopoSorted.single())

        val stdlibNode = dag[dag.librariesReverseTopoSorted.single()]
        assertEquals(stdlib, stdlibNode.library)
        assertTrue(stdlibNode.directDependencies.isEmpty())
        assertTrue(stdlibNode.allDependencies.isEmpty())

        // Check serialization/deserialization.
        assertLosslessDeserialization(dag)
    }

    @ParameterizedTest
    @EnumSource
    fun `dependencies of platform libs correlate to what is written in their manifest (unique_name, depends)`(
        mode: KlibDAGBuildingMode,
    ) = context(mode) {
        val libraries = loadLibraries(platformLibs = true)
        assertTrue(libraries.size > 1)

        val stdlib = libraries[0]
        assertTrue(stdlib.isNativeStdlib)
        libraries.drop(1).forEach { platformLib -> assertTrue(platformLib.isCInteropLibrary()) }

        // Compute direct dependencies set using the data from manifest (unique_name, depends).
        val directDependenciesByManifest: Map<KotlinLibrary, Set<KotlinLibrary>> = computeDirectDependenciesSetByManifest(libraries)

        // Compute all dependencies set using the data from manifest (unique_name, depends).
        val allDependenciesByManifest: Map<KotlinLibrary, Set<KotlinLibrary>> = computeFullDependenciesSet(directDependenciesByManifest)

        // Sanity check:
        assertDependenciesCorrelate(
            denseDependenciesSet = allDependenciesByManifest,
            looseDependenciesSet = directDependenciesByManifest
        )

        // Now, compute the DAG of dependencies by signatures.
        val dag = KlibDAGBuilder(buildParams(libraries)).build()

        // Direct dependencies computed by signatures.
        val directDependenciesByDAGBuilder: Map<KotlinLibrary, Set<KotlinLibrary>> = dag.librariesReverseTopoSorted.associateWith {
            dag[it].directDependencies
        }

        // All dependencies computed by signatures.
        val allDependenciesByDAGBuilder: Map<KotlinLibrary, Set<KotlinLibrary>> = dag.librariesReverseTopoSorted.associateWith {
            dag[it].allDependencies
        }

        // Sanity check:
        assertDependenciesCorrelate(
            denseDependenciesSet = allDependenciesByDAGBuilder,
            looseDependenciesSet = directDependenciesByDAGBuilder
        )

        // Main checks (yes, it is expected that DAG computed by signatures shows a looser graph of depenencies):
        assertDependenciesCorrelate(
            denseDependenciesSet = directDependenciesByManifest,
            looseDependenciesSet = directDependenciesByDAGBuilder
        )
        assertDependenciesCorrelate(
            denseDependenciesSet = allDependenciesByManifest,
            looseDependenciesSet = allDependenciesByDAGBuilder
        )

        // Check serialization/deserialization.
        assertLosslessDeserialization(dag)
    }

    @ParameterizedTest
    @EnumSource
    fun `dependencies of user libraries are computed correctly (full DAG)`(mode: KlibDAGBuildingMode) =
        doTestDependenciesOfUserLibrariesComputedCorrectly(contractedDag = false, mode) { fail("Should not be called") }

    @ParameterizedTest
    @EnumSource
    fun `dependencies of user libraries are computed correctly (contracted DAG, roots = passed via CLI args)`(mode: KlibDAGBuildingMode) =
        doTestDependenciesOfUserLibrariesComputedCorrectly(contractedDag = true, mode) { isExplicitlySpecifiedByUserInCLIArgument }

    @ParameterizedTest
    @EnumSource
    fun `dependencies of user libraries are computed correctly (contracted DAG, root = test module)`(mode: KlibDAGBuildingMode) =
        doTestDependenciesOfUserLibrariesComputedCorrectly(contractedDag = true, mode) { path.last().toString() == "Test" }

    private fun doTestDependenciesOfUserLibrariesComputedCorrectly(
        contractedDag: Boolean,
        mode: KlibDAGBuildingMode,
        isRoot: KotlinLibrary.() -> Boolean,
    ) = context(mode) {
        // Define the user's project structure.
        // Note: stdlib & platform libraries are not reflected in this structure.
        val userProjectModules = newSourceModules {
            // Some regular (prefix 'R') modules:
            addRegularModule("RA")
            addRegularModule("RB") { dependsOn("RA") }
            addRegularModule("RC") { dependsOn("RB") }
            addRegularModule("RD") { dependsOn("RA") }
            addRegularModule("RE") { dependsOn("RC", "RD") }

            // Some C-interop (prefix 'I') modules:
            addCInteropModule("IA")
            addCInteropModule("IB") { dependsOn("IA") }
            addCInteropModule("IC") { dependsOn("IB") }
            addCInteropModule("ID") { dependsOn("IA") }
            addCInteropModule("IE") { dependsOn("IC", "ID") }

            // Few more modules:
            addRegularModule("Main") { dependsOn("RE", "IE") }
            addRegularModule("Test") { dependsOn("Main") }
        }

        // Compile all the KLIBs:
        val userLibraryPathToModuleName: MutableMap</* path of KLIB */ Path, /* name of test module */ String> = mutableMapOf()
        userProjectModules.compileToKlibsViaCli { module, successKlib ->
            userLibraryPathToModuleName[successKlib.resultingArtifact.klibFile.toPath()] = module.name
        }
        assertEquals(userProjectModules.modules.size, userLibraryPathToModuleName.size)

        // Spoil `depends` and `unique_name` in manifests to make this data unreliable:
        for (userLibraryPath in userLibraryPathToModuleName.keys) {
            val manifestPath = userLibraryPath.resolve("default/manifest")

            val manifest = manifestPath.readProperties()
            manifest[KLIB_PROPERTY_UNIQUE_NAME] = generateRandomName(20)
            manifest[KLIB_PROPERTY_DEPENDS] = (0..2).joinToString(separator = " ") { generateRandomName(20) }
            manifestPath.writeProperties(manifest)
        }

        // Load all libraries, including platform libraries:
        val allLibraries: List<KotlinLibrary> = loadLibraries(platformLibs = true, others = userLibraryPathToModuleName.keys)

        // Compute the DAG of dependencies by signatures.
        val dag = KlibDAGBuilder(buildParams(allLibraries) { !contractedDag || isRoot(it) }).build()

        if (contractedDag) {
            // Only the necessary (used) libraries should be present in the DAG.
            assertEquals(userProjectModules.modules.size + /* stdlib */ 1, dag.librariesReverseTopoSorted.size)
        } else {
            // All libraries should be present in the DAG.
            assertEquals(allLibraries.size, dag.librariesReverseTopoSorted.size)
        }

        // Check serialization/deserialization.
        assertLosslessDeserialization(dag)

        val userLibraries: Map</* name of test module */ String, /* use library */ KotlinLibrary> = allLibraries.mapNotNull { library ->
            val moduleName = userLibraryPathToModuleName[library.path] ?: return@mapNotNull null
            moduleName to library
        }.toMap()
        assertEquals(userProjectModules.modules.size, userLibraries.size)

        fun assertUserLibraryDependencies(
            moduleName: String,
            expectedDirectDependencies: /* set of module names */ Set<String> = emptySet(),
            expectedAllDependencies: /* set of module names */ Set<String> = expectedDirectDependencies,
        ) {
            fun Set<KotlinLibrary>.excludeStdlib(): Set<KotlinLibrary> =
                mapNotNullTo(hashSetOf()) { library -> library.takeUnless { it.isNativeStdlib } }

            fun Set<KotlinLibrary>.toUserModuleNames(): Set<String> =
                mapToSet { userLibraryPathToModuleName.getValue(it.path) }

            val userLibrary = userLibraries.getValue(moduleName)
            val dagNode: KlibDAGNode = dag[userLibrary]

            val actualDirectDependencies = dagNode.directDependencies.excludeStdlib().toUserModuleNames()
            assertEquals(expectedDirectDependencies, actualDirectDependencies)

            val actualAllDependencies = dagNode.allDependencies.excludeStdlib().toUserModuleNames()
            assertEquals(expectedAllDependencies, actualAllDependencies)
        }

        assertUserLibraryDependencies(moduleName = "RA")

        assertUserLibraryDependencies(
            moduleName = "RB",
            expectedDirectDependencies = setOf("RA"),
        )

        assertUserLibraryDependencies(
            moduleName = "RC",
            expectedDirectDependencies = setOf("RB"),
            expectedAllDependencies = setOf("RA", "RB"),
        )

        assertUserLibraryDependencies(
            moduleName = "RD",
            expectedDirectDependencies = setOf("RA"),
        )

        assertUserLibraryDependencies(
            moduleName = "RE",
            expectedDirectDependencies = setOf("RC", "RD"),
            expectedAllDependencies = setOf("RA", "RB", "RC", "RD"),
        )

        assertUserLibraryDependencies(moduleName = "IA")

        assertUserLibraryDependencies(
            moduleName = "IB",
            expectedDirectDependencies = setOf("IA"),
        )

        assertUserLibraryDependencies(
            moduleName = "IC",
            expectedDirectDependencies = setOf("IB"),
            expectedAllDependencies = setOf("IB", "IA"),
        )

        assertUserLibraryDependencies(
            moduleName = "ID",
            expectedDirectDependencies = setOf("IA"),
        )

        assertUserLibraryDependencies(
            moduleName = "IE",
            expectedDirectDependencies = setOf("IC", "ID"),
            expectedAllDependencies = setOf("IA", "IB", "IC", "ID"),
        )

        assertUserLibraryDependencies(
            moduleName = "Main",
            expectedDirectDependencies = setOf("RE", "IE"),
            expectedAllDependencies = setOf("RA", "RB", "RC", "RD", "RE", "IA", "IB", "IC", "ID", "IE"),
        )

        assertUserLibraryDependencies(
            moduleName = "Test",
            expectedDirectDependencies = setOf("Main"),
            expectedAllDependencies = setOf("Main", "RA", "RB", "RC", "RD", "RE", "IA", "IB", "IC", "ID", "IE"),
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `cycling dependency is an error`(mode: KlibDAGBuildingMode) = context(mode) {
        /*
         * First compiling:
         * A <-- B <-- C
         *
         * Then adding one more edge between A and C:
         * +-- A <-- B <-- C <--+
         * |                    |
         * +--------------------+
         */
        val moduleNameToLibraryPath = compileModulesWithBackEdges(
            backEdges = listOf("A" to "C"),
        ) {
            addRegularModule("A")
            addRegularModule("B") { dependsOn("A") }
            addRegularModule("C") { dependsOn("B") }
        }

        // A depends on C, C depends on B, B depends on A.
        assertCycleReported(
            moduleNameToLibraryPath,
            loadOrder = listOf("A", "B", "C"),
            expectedCycle = listOf("A", "C", "B"),
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `cycling dependency of two libraries is an error`(mode: KlibDAGBuildingMode) = context(mode) {
        /*
         * First compiling:
         * A <-- B
         *
         * Then adding one more edge between A and B:
         * +-- A <-- B <--+
         * |              |
         * +--------------+
         */
        val moduleNameToLibraryPath = compileModulesWithBackEdges(
            backEdges = listOf("A" to "B"),
        ) {
            addRegularModule("A")
            addRegularModule("B") { dependsOn("A") }
        }

        // A depends on B, B depends on A.
        assertCycleReported(
            moduleNameToLibraryPath,
            loadOrder = listOf("A", "B"),
            expectedCycle = listOf("A", "B"),
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `library that depends on a cycle is not reported as a part of the cycle`(mode: KlibDAGBuildingMode) = context(mode) {
        /*
         * First compiling:
         * A <-- B <-- C
         * ^
         * +---- D
         *
         * Then adding one more edge between A and C:
         * +-- A <-- B <-- C <--+
         * |   ^                |
         * |   +---- D          |
         * +--------------------+
         */
        val moduleNameToLibraryPath = compileModulesWithBackEdges(
            backEdges = listOf("A" to "C"),
        ) {
            addRegularModule("A")
            addRegularModule("B") { dependsOn("A") }
            addRegularModule("C") { dependsOn("B") }
            addRegularModule("D") { dependsOn("A") }
        }

        // D comes first in the load order, so the walk starts from D, but D is not a part of the cycle.
        // A depends on C, C depends on B, B depends on A.
        assertCycleReported(
            moduleNameToLibraryPath,
            loadOrder = listOf("D", "A", "B", "C"),
            expectedCycle = listOf("A", "C", "B"),
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `cycle is chosen by the load order when a library has multiple dependencies in cycles`(
        mode: KlibDAGBuildingMode,
    ) = context(mode) {
        /*
         * First compiling:
         * A <-- B
         * ^
         * +---- C
         *
         * Then making A depend on both B and C:
         * +---> B ---+
         * |          |
         * A <--------+
         * |          |
         * +---> C ---+
         */
        val moduleNameToLibraryPath = compileModulesWithBackEdges(
            backEdges = listOf("A" to "B", "A" to "C"),
        ) {
            addRegularModule("A")
            addRegularModule("B") { dependsOn("A") }
            addRegularModule("C") { dependsOn("A") }
        }

        // A depends on both B and C, so the walk from A proceeds to whichever of them comes first in the load order.
        // Note: Checking both load orders makes it unlikely that the test passes by chance if the choice is not stable.
        assertCycleReported(
            moduleNameToLibraryPath,
            loadOrder = listOf("A", "B", "C"),
            expectedCycle = listOf("A", "B"),
        )
        assertCycleReported(
            moduleNameToLibraryPath,
            loadOrder = listOf("A", "C", "B"),
            expectedCycle = listOf("A", "C"),
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `only the first cycle in the load order is reported`(mode: KlibDAGBuildingMode) = context(mode) {
        /*
         * First compiling:
         * A <-- B
         * C <-- D
         *
         * Then adding one more edge between A and B, and one more edge between C and D:
         * +-- A <-- B <--+
         * |              |
         * +--------------+
         * +-- C <-- D <--+
         * |              |
         * +--------------+
         */
        val moduleNameToLibraryPath = compileModulesWithBackEdges(
            backEdges = listOf("A" to "B", "C" to "D"),
        ) {
            addRegularModule("A")
            addRegularModule("B") { dependsOn("A") }
            addRegularModule("C")
            addRegularModule("D") { dependsOn("C") }
        }

        // C comes first in the load order, so only the cycle of C and D is reported.
        // C depends on D, D depends on C.
        assertCycleReported(
            moduleNameToLibraryPath,
            loadOrder = listOf("C", "A", "D", "B"),
            expectedCycle = listOf("C", "D"),
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `compilation of KLIB with dependency with the same unique_name does not fail (KT-91046)`(mode: KlibDAGBuildingMode) = context(mode) {
            val moduleNameToLibraryPath: MutableMap<String, Path> = mutableMapOf()

            /*
             * A1 <-- A2, both with unique_name=A2
             */
            newSourceModules {
                addRegularModule("A1")
                addRegularModule("A2") { dependsOn("A1") }
            }.compileToKlibsViaCli { module, successKlib ->
                val libraryPath = successKlib.resultingArtifact.klibFile.toPath()
                moduleNameToLibraryPath[module.name] = libraryPath

                if (module.name == "A1") {
                    val manifestPath = libraryPath.resolve("default/manifest")
                    val manifest = manifestPath.readProperties()
                    manifest[KLIB_PROPERTY_UNIQUE_NAME] = "A2"
                    manifestPath.writeProperties(manifest)
                }
            }
            assertEquals(2, moduleNameToLibraryPath.size)

            val a2Manifest = moduleNameToLibraryPath.getValue("A2").resolve("default/manifest").readProperties()
            assertEquals("A2", a2Manifest[KLIB_PROPERTY_UNIQUE_NAME])
            assertTrue("A2" in a2Manifest.getProperty(KLIB_PROPERTY_DEPENDS).split(" "))

            run {
                val libraries = loadLibraries(others = listOf(moduleNameToLibraryPath.getValue("A2")))
                val [stdlib, a2] = libraries

                val dag = KlibDAGBuilder(buildParams(libraries)).build()
                assertEquals(listOf(stdlib, a2), dag.librariesReverseTopoSorted)
                assertEquals(setOf(stdlib), dag[a2].directDependencies)
                assertEquals(setOf(stdlib), dag[a2].allDependencies)

                assertLosslessDeserialization(dag)
            }

            run {
                val libraries =
                    loadLibraries(others = listOf(moduleNameToLibraryPath.getValue("A2"), moduleNameToLibraryPath.getValue("A1")))
                val [stdlib, a2, a1] = libraries

                val dag = KlibDAGBuilder(buildParams(libraries)).build()
                assertEquals(listOf(stdlib, a1, a2), dag.librariesReverseTopoSorted)
                assertEquals(setOf(stdlib, a1), dag[a2].directDependencies)
                assertEquals(setOf(stdlib, a1), dag[a2].allDependencies)
                assertEquals(setOf(stdlib), dag[a1].directDependencies)

                assertLosslessDeserialization(dag)
            }
        }

    @ParameterizedTest
    @EnumSource
    fun `the same KLIB passed several times by absolute and relative paths is a single DAG node`(mode: KlibDAGBuildingMode) =
        context(mode) {
            val moduleNameToLibraryPath: MutableMap<String, Path> = mutableMapOf()

            /*
             * A <-- B, A is passed twice by the absolute path and once by the relative path
             */
            newSourceModules {
                addRegularModule("A")
                addRegularModule("B") { dependsOn("A") }
            }.compileToKlibsViaCli { module, successKlib ->
                moduleNameToLibraryPath[module.name] = successKlib.resultingArtifact.klibFile.toPath()
            }
            assertEquals(2, moduleNameToLibraryPath.size)

            val aAbsolutePath = moduleNameToLibraryPath.getValue("A")
            val aRelativePath = aAbsolutePath.relativeTo(Path(System.getProperty("user.dir")))
            assertNotEquals(aAbsolutePath, aRelativePath)

            val libraries =
                loadLibraries(others = listOf(moduleNameToLibraryPath.getValue("B"), aAbsolutePath, aAbsolutePath, aRelativePath))
            assertEquals(3, libraries.size)
            val [stdlib, b, a] = libraries

            val dag = KlibDAGBuilder(buildParams(libraries)).build()
            assertEquals(listOf(stdlib, a, b), dag.librariesReverseTopoSorted)
            assertEquals(setOf(stdlib, a), dag[b].directDependencies)
            assertEquals(setOf(stdlib), dag[a].directDependencies)

            assertLosslessDeserialization(dag)
        }

    @ParameterizedTest
    @EnumSource
    fun `missing transitive dependency is not added to DAG`(mode: KlibDAGBuildingMode) =
        context(mode) {
            val moduleNameToLibraryPath: MutableMap<String, Path> = mutableMapOf()

            /*
             * A <-- B <-- C, A is not passed
             */
            newSourceModules {
                addRegularModule("A")
                addRegularModule("B") { dependsOn("A") }
                addRegularModule("C") { dependsOn("B") }
            }.compileToKlibsViaCli { module, successKlib ->
                moduleNameToLibraryPath[module.name] = successKlib.resultingArtifact.klibFile.toPath()
            }
            assertEquals(3, moduleNameToLibraryPath.size)

            val bManifest = moduleNameToLibraryPath.getValue("B").resolve("default/manifest").readProperties()
            assertTrue("A" in bManifest.getProperty(KLIB_PROPERTY_DEPENDS).split(" "))

            val libraries = loadLibraries(others = listOf(moduleNameToLibraryPath.getValue("B"), moduleNameToLibraryPath.getValue("C")))
            assertEquals(3, libraries.size)
            val [stdlib, b, c] = libraries

            val dag = KlibDAGBuilder(buildParams(libraries)).build()
            assertEquals(listOf(stdlib, b, c), dag.librariesReverseTopoSorted)
            assertEquals(setOf(stdlib), dag[b].directDependencies)
            assertEquals(setOf(stdlib, b), dag[c].directDependencies)
            assertEquals(setOf(stdlib, b), dag[c].allDependencies)

            assertLosslessDeserialization(dag)
        }

    @ParameterizedTest
    @EnumSource
    fun `only declarations that no library declares are unresolved`(mode: KlibDAGBuildingMode) =
        context(mode) {
            val moduleNameToLibraryPath: MutableMap<String, Path> = mutableMapOf()

            /*
             * A <-- B <-- C
             *
             * Apart from A, B uses stdlib and the declarations the IR linker makes up by itself:
             * function interfaces and built-in operators. None of those is ever unresolved.
             */
            newSourceModules {
                addRegularModule("A")
                addRegularModule("B") {
                    dependsOn("A")
                    sourceFileAddend("fun min(x: Int, y: Int): () -> Int = if (x < y) { { x } } else { { y } }")
                }
                addRegularModule("C") { dependsOn("B") }
            }.compileToKlibsViaCli { module, successKlib ->
                moduleNameToLibraryPath[module.name] = successKlib.resultingArtifact.klibFile.toPath()
            }
            assertEquals(3, moduleNameToLibraryPath.size)
            val [aPath, bPath, cPath] = listOf("A", "B", "C").map(moduleNameToLibraryPath::getValue)

            fun KlibDAG.unresolvedDeclarations(): List<String> = unresolvedSignatures.map { it.substringBefore('|') }

            // A is not passed.
            val dagWithoutA = KlibDAGBuilder(buildParams(loadLibraries(others = listOf(bPath, cPath)))).build()
            assertEquals(listOf("A/A"), dagWithoutA.unresolvedDeclarations())
            assertLosslessDeserialization(dagWithoutA)

            // Neither is B, and it is the only one who uses A.
            val dagWithoutAAndB = KlibDAGBuilder(buildParams(loadLibraries(others = listOf(cPath)))).build()
            assertEquals(listOf("B/B"), dagWithoutAAndB.unresolvedDeclarations())
            assertLosslessDeserialization(dagWithoutAAndB)

            val fullDag = KlibDAGBuilder(buildParams(loadLibraries(others = listOf(aPath, bPath, cPath)))).build()
            assertEquals(emptyList<String>(), fullDag.unresolvedDeclarations())
            assertLosslessDeserialization(fullDag)
        }

    @ParameterizedTest
    @EnumSource
    fun `first library in the load order provides a clashing declaration (full DAG)`(mode: KlibDAGBuildingMode) =
        doTestFirstLibraryProvidesClashingDeclaration(
            contractedDag = false,
            mode,
            extraClashingDeclarations = emptyList(),
        ) { firstAPath, secondAPath ->
            "Libraries $firstAPath and $secondAPath declare 1 top-level declaration with the same signature: 'A/A'. " +
                    "Declarations from $firstAPath are used because it comes first in the load order; the duplicates from $secondAPath are ignored. " +
                    "To avoid ambiguity, remove the duplicate libraries from the dependencies or make sure that the library with the intended declarations is listed first."
        }

    @ParameterizedTest
    @EnumSource
    fun `first library in the load order provides a clashing declaration (contracted DAG, roots = consumers)`(mode: KlibDAGBuildingMode) =
        doTestFirstLibraryProvidesClashingDeclaration(
            contractedDag = true,
            mode,
            extraClashingDeclarations = emptyList(),
        ) { firstAPath, secondAPath ->
            "Libraries $firstAPath and $secondAPath declare 1 top-level declaration with the same signature: 'A/A'. " +
                    "Declarations from $firstAPath are used because it comes first in the load order; the duplicates from $secondAPath are ignored. " +
                    "To avoid ambiguity, remove the duplicate libraries from the dependencies or make sure that the library with the intended declarations is listed first."
        }

    @ParameterizedTest
    @EnumSource
    fun `first library in the load order provides multiple clashing declarations (contracted DAG, roots = consumers)`(
        mode: KlibDAGBuildingMode,
    ) = doTestFirstLibraryProvidesClashingDeclaration(
        contractedDag = true,
        mode,
        extraClashingDeclarations = listOf("fun foo() = 42", "class Bar"),
    ) { firstAPath, secondAPath ->
        "Libraries $firstAPath and $secondAPath declare 3 top-level declarations with the same signatures: " +
                "'A/A', 'A/Bar', 'A/foo'. " +
                "Declarations from $firstAPath are used because it comes first in the load order; the duplicates from $secondAPath are ignored. " +
                "To avoid ambiguity, remove the duplicate libraries from the dependencies or make sure that the library with the intended declarations is listed first."
    }

    @ParameterizedTest
    @EnumSource
    fun `warning truncates the list of clashing declarations`(mode: KlibDAGBuildingMode) =
        doTestFirstLibraryProvidesClashingDeclaration(
            contractedDag = false,
            mode,
            extraClashingDeclarations = List(12) { "fun foo${it.toString().padStart(2, '0')}() = $it" },
        ) { firstAPath, secondAPath ->
            "Libraries $firstAPath and $secondAPath declare 13 top-level declarations with the same signatures: " +
                    "'A/A', 'A/foo00', 'A/foo01', 'A/foo02', 'A/foo03', 'A/foo04', 'A/foo05', 'A/foo06', 'A/foo07', 'A/foo08', ... (and 3 more). " +
                    "Declarations from $firstAPath are used because it comes first in the load order; the duplicates from $secondAPath are ignored. " +
                    "To avoid ambiguity, remove the duplicate libraries from the dependencies or make sure that the library with the intended declarations is listed first."
        }

    /**
     * @param extraClashingDeclarations The declarations that are added to both A1 and A2 in addition to the clashing `A.A()`.
     */
    private fun doTestFirstLibraryProvidesClashingDeclaration(
        contractedDag: Boolean,
        mode: KlibDAGBuildingMode,
        extraClashingDeclarations: List<String>,
        expectedWarning: (firstAPath: String, secondAPath: String) -> String,
    ) = context(mode) {
        /*
         * A1 and A2 are two different libraries with the same package `A`. Both declare the clashing function `A.A()`
         * and the [extraClashingDeclarations]. Each of them also has its own non-clashing function: `a1()` and `a2()`.
         *
         * N <-- A1 <-- B   (B uses only the clashing `A.A()`)
         * M <-- A2 <-- C   (C uses only the non-clashing `a2()`)
         */
        val moduleNameToLibraryPath = compileModulesWithClashingDeclarations(extraClashingDeclarations)

        fun doCheck(
            loadOrder: List</* name of test module */ String>,
            firstA: /* name of test module */ String,
            secondA: /* name of test module */ String,
            usedByFirstA: /* name of test module */ String,
        ) {
            val libraries = loadLibraries(others = loadOrder.map(moduleNameToLibraryPath::getValue))
            val stdlib = libraries[0]
            assertTrue(stdlib.isNativeStdlib)

            val moduleNameToLibrary: Map<String, KotlinLibrary> = moduleNameToLibraryPath.mapValues { [_, path] ->
                libraries.single { it.path == path }
            }
            val b = moduleNameToLibrary.getValue("B")
            val c = moduleNameToLibrary.getValue("C")
            val n = moduleNameToLibrary.getValue("N")
            val m = moduleNameToLibrary.getValue("M")
            val a1 = moduleNameToLibrary.getValue("A1")
            val a2 = moduleNameToLibrary.getValue("A2")

            val warnings = mutableListOf<String>()
            val dag = KlibDAGBuilder(buildParams(libraries, onWarning = warnings::add) { !contractedDag || it == b || it == c }).build()

            // Only the clashing declaration from the first library is used.
            assertEquals(setOf(stdlib, moduleNameToLibrary.getValue(firstA)), dag[b].directDependencies)
            assertEquals(
                setOf(stdlib, moduleNameToLibrary.getValue(firstA), moduleNameToLibrary.getValue(usedByFirstA)),
                dag[b].allDependencies
            )

            // Non-clashing declarations are not affected by the load order.
            assertEquals(setOf(stdlib, a2), dag[c].directDependencies)

            // The second library depends on the first one, because they have clashing declarations.
            if (firstA == "A1") {
                assertEquals(setOf(stdlib, m, a1), dag[a2].directDependencies)
                assertEquals(setOf(stdlib, a2, m, a1, n), dag[c].allDependencies)
            } else {
                assertEquals(setOf(stdlib, m), dag[a2].directDependencies)
                assertEquals(setOf(stdlib, a2, m), dag[c].allDependencies)
            }

            val expectedLibrariesInDag: Set<KotlinLibrary> = if (contractedDag && firstA == "A2") {
                // Nobody uses A1, so neither A1 nor N are in the contracted DAG.
                setOf(stdlib, b, c, a2, m)
            } else {
                setOf(stdlib, b, c, a1, a2, n, m)
            }
            assertEquals(expectedLibrariesInDag, dag.librariesReverseTopoSorted.toSet())
            if (a1 in expectedLibrariesInDag) {
                assertEquals(if (firstA == "A1") setOf(stdlib, n) else setOf(stdlib, n, a2), dag[a1].directDependencies)
            }

            val firstAFullPath = moduleNameToLibrary.getValue(firstA).path
            val secondAFullPath = moduleNameToLibrary.getValue(secondA).path

            val firstARelativePath = convertLineSeparators(firstAFullPath.relativeTo(buildDir.toPath()).pathString)
            val secondARelativePath = convertLineSeparators(secondAFullPath.relativeTo(buildDir.toPath()).pathString)

            val signatureStrippingRegex = Regex("""'([^'|]+)\|[^']*'""")

            val expectedWarning = expectedWarning(firstARelativePath, secondARelativePath)

            val warningsWithStableLibraryLabels = warnings.map { warning ->
                // Library paths are machine-specific; replace them with load-order labels before comparing fixed text.
                warning
                    .replace(firstAFullPath.pathString, firstARelativePath)
                    .replace(secondAFullPath.pathString, secondARelativePath)
                    .replace(signatureStrippingRegex, "'$1'")
            }
            assertEquals(listOf(expectedWarning), warningsWithStableLibraryLabels)

            // Each clashing declaration comes with the libraries declaring it, the one whose declaration is used first.
            assertEquals(1 + extraClashingDeclarations.size, dag.duplicatedSignatures.size)
            assertEquals(
                setOf(listOf(firstA, secondA).map { moduleNameToLibrary.getValue(it).uniqueName }),
                dag.duplicatedSignatures.values.toSet()
            )

            assertLosslessDeserialization(dag)
        }

        // Note: Checking both load orders makes it unlikely that the test passes by chance if the choice is not stable.
        doCheck(
            loadOrder = listOf("B", "C", "A1", "A2", "N", "M"),
            firstA = "A1",
            secondA = "A2",
            usedByFirstA = "N",
        )
        doCheck(
            loadOrder = listOf("B", "C", "A2", "A1", "N", "M"),
            firstA = "A2",
            secondA = "A1",
            usedByFirstA = "M",
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `sort order of libraries with clashing declarations`(mode: KlibDAGBuildingMode) = context(mode) {
        /*
         * X1 and X2 both declare the clashing function `X.X()`.
         *
         * N <-- X1
         */
        val nPath = compileSingleRegularModule("N")
        val x1Path = compileLibraryWithClashingDeclaration("X1", "fun x1() = N.N(0)", dependencies = listOf(nPath))
        val x2Path = compileLibraryWithClashingDeclaration("X2", "fun x2() = 2")

        val libraries = loadLibraries(others = listOf(x1Path, x2Path, nPath))
        val [stdlib, x1, x2, n] = libraries

        val dag = KlibDAGBuilder(buildParams(libraries, onWarning = {})).build()
        assertEquals(setOf(stdlib, n), dag[x1].directDependencies)
        assertEquals(setOf(stdlib, x1), dag[x2].directDependencies)
        assertEquals(setOf(stdlib, x1, n), dag[x2].allDependencies)

        // X1 has to wait for N, which comes the last in the load order. X2 has to wait for X1, because X1 goes first in the load order.
        assertEquals(listOf(stdlib, n, x1, x2), dag.librariesReverseTopoSorted)

        assertLosslessDeserialization(dag)
    }

    @ParameterizedTest
    @EnumSource
    fun `dependencies between three libraries with clashing declarations`(mode: KlibDAGBuildingMode) = context(mode) {
        // X1, X2 and X3 declare the clashing function `X.X()`. None of them uses declarations from the others.
        val x1Path = compileLibraryWithClashingDeclaration("X1", "fun x1() = 1")
        val x2Path = compileLibraryWithClashingDeclaration("X2", "fun x2() = 2")
        val x3Path = compileLibraryWithClashingDeclaration("X3", "fun x3() = 3")

        fun doCheck(loadOrder: List<Path>) {
            val libraries = loadLibraries(others = loadOrder)
            val [stdlib, first, second, third] = libraries
            assertEquals(loadOrder, listOf(first.path, second.path, third.path))

            val dag = KlibDAGBuilder(buildParams(libraries, onWarning = {})).build()
            assertEquals(setOf(stdlib), dag[first].directDependencies)
            assertEquals(setOf(stdlib, first), dag[second].directDependencies)
            assertEquals(setOf(stdlib, first, second), dag[third].directDependencies)
            assertEquals(listOf(stdlib, first, second, third), dag.librariesReverseTopoSorted)

            assertLosslessDeserialization(dag)
        }

        doCheck(loadOrder = listOf(x1Path, x2Path, x3Path))
        doCheck(loadOrder = listOf(x3Path, x1Path, x2Path))
    }

    @ParameterizedTest
    @EnumSource
    fun `dependencies between libraries with clashing declarations (contracted DAG, root goes after non-root)`(
        mode: KlibDAGBuildingMode,
    ) = context(mode) {
        /*
         * X1 and X2 both declare the clashing function `X.X()`.
         *
         * X1 <-- C   (C uses only the non-clashing `x1()`)
         */
        val x1Path = compileLibraryWithClashingDeclaration("X1", "fun x1() = 1")
        val x2Path = compileLibraryWithClashingDeclaration("X2", "fun x2() = 2")
        val cPath = compileSingleRegularModule("C", "fun c() = X.x1()", dependencies = listOf(x1Path))

        val libraries = loadLibraries(others = listOf(x1Path, x2Path, cPath))
        val [stdlib, x1, x2, c] = libraries

        // X1 is not a root, but it goes before X2 in the load order.
        val dag = KlibDAGBuilder(buildParams(libraries, onWarning = {}) { it == x2 || it == c }).build()
        assertEquals(setOf(stdlib), dag[x1].directDependencies)
        assertEquals(setOf(stdlib, x1), dag[x2].directDependencies)
        assertEquals(setOf(stdlib, x1), dag[c].directDependencies)
        assertEquals(listOf(stdlib, x1, x2, c), dag.librariesReverseTopoSorted)

        assertLosslessDeserialization(dag)
    }

    @ParameterizedTest
    @EnumSource
    fun `unused library with a clashing declaration is not added to DAG (contracted DAG)`(mode: KlibDAGBuildingMode) = context(mode) {
        /*
         * X1 and X2 both declare the clashing function `X.X()`.
         *
         * X2 <-- C   (C uses only the non-clashing `x2()`)
         */
        val x1Path = compileLibraryWithClashingDeclaration("X1", "fun x1() = 1")
        val x2Path = compileLibraryWithClashingDeclaration("X2", "fun x2() = 2")
        val cPath = compileSingleRegularModule("C", "fun c() = X.x2()", dependencies = listOf(x2Path))

        val libraries = loadLibraries(others = listOf(x1Path, x2Path, cPath))
        val [stdlib, _, x2, c] = libraries

        // Nobody uses X1, so it should not appear in the DAG, even though it goes before X2 in the load order.
        val dag = KlibDAGBuilder(buildParams(libraries, onWarning = {}) { it == c }).build()
        assertEquals(listOf(stdlib, x2, c), dag.librariesReverseTopoSorted)
        assertEquals(setOf(stdlib), dag[x2].directDependencies)
        assertEquals(setOf(stdlib, x2), dag[c].directDependencies)

        assertLosslessDeserialization(dag)
    }

    @ParameterizedTest
    @EnumSource
    fun `library uses another library with a clashing declaration`(mode: KlibDAGBuildingMode) = context(mode) {
        /*
         * X1 and X2 both declare the clashing function `X.X()`.
         *
         * X2 <-- X1   (X1 uses only the non-clashing `x2()`)
         */
        val x2Path = compileLibraryWithClashingDeclaration("X2", "fun x2() = 2")
        val x1Path = compileLibraryWithClashingDeclaration("X1", "fun x1() = x2()", dependencies = listOf(x2Path))

        // The used library goes first in the load order.
        run {
            val libraries = loadLibraries(others = listOf(x2Path, x1Path))
            val [stdlib, x2, x1] = libraries

            val dag = KlibDAGBuilder(buildParams(libraries, onWarning = {})).build()
            assertEquals(setOf(stdlib), dag[x2].directDependencies)
            assertEquals(setOf(stdlib, x2), dag[x1].directDependencies)
            assertEquals(listOf(stdlib, x2, x1), dag.librariesReverseTopoSorted)

            assertLosslessDeserialization(dag)
        }

        // The used library goes last in the load order.
        // X1 depends on X2, because it uses `x2()`. X2 depends on X1, because they have clashing declarations and X1 goes first.
        assertCycleReported(
            moduleNameToLibraryPath = mapOf("X1" to x1Path, "X2" to x2Path),
            loadOrder = listOf("X1", "X2"),
            expectedCycle = listOf("X1", "X2"),
            onWarning = {},
        )
    }

    @ParameterizedTest
    @EnumSource
    fun `root uses a clashing declaration of a non-root that goes first in the load order (contracted DAG)`(
        mode: KlibDAGBuildingMode,
    ) = context(mode) {
        val x1Path = compileLibraryWithClashingDeclaration("X1", "fun x1() = 1") // not root
        val x2Path = compileLibraryWithClashingDeclaration("X2", "fun x2() = 2")
        val cPath = compileSingleRegularModule("C", "fun c() = X.X(0)", dependencies = listOf(x2Path))

        val libraries = loadLibraries(others = listOf(x1Path, x2Path, cPath))
        val [stdlib, x1, x2, c] = libraries

        val warnings = mutableListOf<String>()
        val dag = KlibDAGBuilder(buildParams(libraries, onWarning = warnings::add) { it == x2 || it == c }).build()

        assertAll(
            { assertEquals(listOf(stdlib, x2, c), dag.librariesReverseTopoSorted) },
            { assertTrue(x1 !in dag.librariesReverseTopoSorted && x1 !in dag[c].allDependencies) { "C should not depend on X1" } },
            { assertEquals(setOf(stdlib), dag[x2].directDependencies) },
            {
                val warning = warnings.single()
                assertTrue("Declarations from ${x2.path} are used" in warning) { warning }
            },
        )

        assertLosslessDeserialization(dag)
    }

    @Test
    fun `SerializedKlibDAG creation sanity test (positive)`() {
        val foo = Path("__foo__")
        val bar = Path("__bar__")
        val baz = Path("__baz__")

        val dag: Map<Path, Set<Path>> = buildMap {
            this[foo] = setOf(bar)
            this[bar] = setOf(baz)
            this[baz] = setOf()
        }

        SerializedKlibDAG(dag)
    }

    @Test
    fun `SerializedKlibDAG creation sanity test (negative)`() {
        val foo = Path("__foo__")
        val bar = Path("__bar__")
        val baz = Path("__baz__")

        val dag: Map<Path, Set<Path>> = buildMap {
            this[foo] = setOf(bar)
            this[bar] = setOf(baz)
            // baz is missing in the graph
        }

        try {
            SerializedKlibDAG(dag)
            fail { "Normally unreachable" }
        } catch (e: Exception) {
            assertEquals(
                "There is a direct dependency __baz__ of library __bar__ that is not in DAG",
                e.message
            )
        }
    }

    @ParameterizedTest
    @EnumSource
    fun `DAG deserialization fails if there are libraries in current compilation that are missing in SerializedKlibDAG`(
        mode: KlibDAGBuildingMode,
    ) = context(mode) {
        val libraries: List<KotlinLibrary> = loadLibraries(platformLibs = true)

        val dag: KlibDAG = KlibDAGBuilder(buildParams(libraries)).build()
        assertEquals(libraries.size, dag.librariesReverseTopoSorted.size)

        val serializedOriginal: SerializedKlibDAG = dag.serialize()
        assertEquals(libraries.size, serializedOriginal.dag.size)

        fun Path.isStdlibOrPosix(): Boolean =
            name == "stdlib" || name.endsWith(".posix")

        val serializedDagWithOnlyStdlibAndPosix = SerializedKlibDAG(
            serializedOriginal.dag.filterKeys { it.isStdlibOrPosix() }
        )
        assertEquals(2, serializedDagWithOnlyStdlibAndPosix.dag.size)

        // Pass the exact number of libraries:
        val deserializedDag: KlibDAG = serializedDagWithOnlyStdlibAndPosix.deserialize(
            librariesUsedInCurrentCompilation = libraries.filter { it.path.isStdlibOrPosix() },
            onError = KlibDAGCyclicDependencyException::createAndThrow,
        )

        assertEquals(2, deserializedDag.librariesReverseTopoSorted.size)
        assertTrue(deserializedDag.librariesReverseTopoSorted.all { it.canonicalPath.isStdlibOrPosix() })

        // Pass more libraries as the input that there are actually required:
        try {
            serializedDagWithOnlyStdlibAndPosix.deserialize(
                libraries,
                onError = KlibDAGCyclicDependencyException::createAndThrow,
            )

            fail { "Normally unreachable" }
        } catch (e: Exception) {
            val message = e.message.orEmpty()
            assertTrue(message.startsWith("There are libraries that are used in the current compilation but are missing in the deserialized DAG:"))

            val libraryPaths = message.substringAfter(':').split(',').mapToSet { Path(it.trim()) }
            assertTrue(libraryPaths.none { it.isStdlibOrPosix() })
            assertEquals(libraries.size - 2, libraryPaths.size)
        }
    }

    /**
     * A helper to avoid boilerplate code for loading KLIBs.
     */
    private fun loadLibraries(
        stdlib: Boolean = true,
        platformLibs: Boolean = false,
        others: Collection<Path> = emptyList(),
    ): List<KotlinLibrary> {
        val loadingResult = KlibLoader {
            libraryProviders(
                KlibNativeDistributionLibraryProvider(nativeHome) {
                    runIf(stdlib) { withStdlib() }
                    runIf(platformLibs) { withPlatformLibs(currentTarget) }
                }
            )
            libraryPaths(others.map { it.pathString })
        }.load()

        loadingResult.reportLoadingProblemsIfAny { _, message -> fail { message } }
        assertFalse(loadingResult.hasProblems)

        return loadingResult.librariesStdlibFirst
    }

    /**
     * Compile the modules defined in [init] to KLIBs. Then, for each `from -> to` pair from [backEdges] recompile
     * the `from` module with one more edge to the `to` module, making a cycle in the graph of dependencies.
     *
     * Note: The `from` module is recompiled with only the new edge, so it should not have any other dependencies in [init].
     *
     * @return The mapping from the name of a module to the path of its KLIB.
     */
    private fun compileModulesWithBackEdges(
        backEdges: List<Pair</* from */ String, /* to */ String>>,
        init: KlibTestSourceModulesBuilder.() -> Unit,
    ): Map</* name of test module */ String, /* path of KLIB */ Path> {
        val moduleNameToLibraryPath: MutableMap<String, Path> = mutableMapOf()

        val modules = newSourceModules(init = init)
        modules.compileToKlibsViaCli { module, successKlib ->
            moduleNameToLibraryPath[module.name] = successKlib.resultingArtifact.klibFile.toPath()
        }
        assertEquals(modules.modules.size, moduleNameToLibraryPath.size)

        // Each module is recompiled only once, with all its back edges at once.
        for ([from, tos] in backEdges.groupBy(keySelector = { it.first }, valueTransform = { it.second })) {
            newSourceModules {
                addRegularModule(from) {
                    sourceFileAddend("fun ${from}2() { ${tos.joinToString("; ") { to -> "$to.$to(0)" }} }")
                }
            }.compileToKlibsViaCli(
                extraCliArgs = tos.flatMap { to -> listOf("-l", moduleNameToLibraryPath.getValue(to).absolutePathString()) }
            ) { module, successKlib ->
                assertEquals(from, module.name)
                moduleNameToLibraryPath[from] = successKlib.resultingArtifact.klibFile.toPath()
            }
        }
        assertEquals(modules.modules.size, moduleNameToLibraryPath.size)

        return moduleNameToLibraryPath
    }

    /**
     * Compile two different libraries, A1 and A2, that have the same package `A` and both declare the clashing function `A.A()`.
     * A1 and A2 have different unique names:
     * - A1 has the non-clashing function `a1()`, and its `A.A()` uses N.
     * - A2 has the non-clashing function `a2()`, and its `A.A()` uses M.
     *
     * Both A1 and A2 also declare the [extraClashingDeclarations].
     *
     * Also compile two consumers:
     * - B is compiled against A1 and uses only the clashing `A.A()`.
     * - C is compiled against A2 and uses only the non-clashing `a2()`.
     *
     * @return The mapping from the name of a module ("A1", "A2", "B", "C", "N", "M") to the path of its KLIB.
     */
    private fun compileModulesWithClashingDeclarations(
        extraClashingDeclarations: List<String>,
    ): Map</* name of test module */ String, /* path of KLIB */ Path> {
        val moduleNameToLibraryPath: MutableMap<String, Path> = mutableMapOf()

        newSourceModules {
            addRegularModule("N")
            addRegularModule("M")
            addRegularModule("A") {
                dependsOn("N")
                sourceFileAddend(
                    buildString {
                        appendLine("fun a1() = A(0)")
                        for (extraClashingDeclaration in extraClashingDeclarations) appendLine(extraClashingDeclaration)
                    }
                )
            }
            addRegularModule("B") { dependsOn("A") }
        }.compileToKlibsViaCli(
            customGeneratedKlibsDir = buildDir.resolve("some/path").toPath(),
        ) { module, successKlib ->
            val moduleName = if (module.name == "A") "A1" else module.name
            moduleNameToLibraryPath[moduleName] = successKlib.resultingArtifact.klibFile.toPath()
        }

        // Use separate directories to not overwrite the sources and the KLIB of A1.
        newSourceModules(customGeneratedSourcesDir = buildDir.resolve("generated-sources-A2").toPath()) {
            addRegularModule("M", moduleNameToLibraryPath.getValue("M"))
            addRegularModule("A") {
                dependsOn("M")
                sourceFileAddend(
                    buildString {
                        appendLine("fun a2() = A(0)")
                        for (extraClashingDeclaration in extraClashingDeclarations) appendLine(extraClashingDeclaration)
                    }
                )
            }
        }.compileToKlibsViaCli(
            extraCliArgs = listOf("-module-name", "A2"),
            customGeneratedKlibsDir = buildDir.resolve("another/path").toPath(),
        ) { module, successKlib ->
            if (module.name == "A") moduleNameToLibraryPath["A2"] = successKlib.resultingArtifact.klibFile.toPath()
        }

        newSourceModules {
            addRegularModule("C") { sourceFileAddend("fun c() = A.a2()") }
        }.compileToKlibsViaCli(
            extraCliArgs = listOf("-l", moduleNameToLibraryPath.getValue("A2").absolutePathString()),
            customGeneratedKlibsDir = buildDir.resolve("some/path").toPath(),
        ) { module, successKlib ->
            moduleNameToLibraryPath[module.name] = successKlib.resultingArtifact.klibFile.toPath()
        }

        assertEquals(setOf("A1", "A2", "B", "C", "N", "M"), moduleNameToLibraryPath.keys)
        assertNotEquals(moduleNameToLibraryPath.getValue("A1"), moduleNameToLibraryPath.getValue("A2"))

        return moduleNameToLibraryPath
    }

    /**
     * Compile a library with the given [uniqueName] that has the package `X`. All such libraries declare the clashing function `X.X()`.
     *
     * @param ownDeclaration The non-clashing declaration to add to the library.
     * @param dependencies The paths of KLIBs to compile the library against.
     * @return The path of the compiled KLIB.
     */
    private fun compileLibraryWithClashingDeclaration(
        uniqueName: String,
        ownDeclaration: String,
        dependencies: List<Path> = emptyList(),
    ): Path = compileSingleRegularModule(
        moduleName = "X",
        sourceFileAddend = ownDeclaration,
        dependencies = dependencies,
        uniqueName = uniqueName,
    )

    /**
     * Compile a single regular module to KLIB.
     *
     * Note: Separate directories are used for every [uniqueName], so it is possible to compile several
     * different libraries with the same [moduleName] (and therefore with the same package).
     *
     * @return The path of the compiled KLIB.
     */
    private fun compileSingleRegularModule(
        moduleName: String,
        sourceFileAddend: String = "",
        dependencies: List<Path> = emptyList(),
        uniqueName: String = moduleName,
    ): Path {
        var libraryPath: Path? = null

        newSourceModules(customGeneratedSourcesDir = buildDir.resolve("generated-sources-$uniqueName").toPath()) {
            addRegularModule(moduleName) { sourceFileAddend(sourceFileAddend) }
        }.compileToKlibsViaCli(
            extraCliArgs = listOf("-module-name", uniqueName) + dependencies.flatMap { listOf("-l", it.absolutePathString()) },
            customGeneratedKlibsDir = buildDir.resolve("klib-files-$uniqueName").toPath(),
        ) { _, successKlib ->
            libraryPath = successKlib.resultingArtifact.klibFile.toPath()
        }

        return checkNotNull(libraryPath)
    }

    /**
     * Load libraries in the [loadOrder] and check that building the DAG fails with exactly the [expectedCycle] reported.
     *
     * Note: The load order matters, as the cycle is reported starting from the first library in the load order.
     */
    context(mode: KlibDAGBuildingMode)
    private fun assertCycleReported(
        moduleNameToLibraryPath: Map</* name of test module */ String, /* path of KLIB */ Path>,
        loadOrder: List</* name of test module */ String>,
        expectedCycle: List</* name of test module */ String>,
        onWarning: (String) -> Unit = ::fail,
    ) {
        val libraries = loadLibraries(stdlib = false, others = loadOrder.map(moduleNameToLibraryPath::getValue))

        val exception = assertThrows<KlibDAGCyclicDependencyException> {
            KlibDAGBuilder(buildParams(libraries, onWarning)).build()
        }

        val expectedMessage = (expectedCycle + expectedCycle.first()).joinToString(
            separator = " ->\n",
            prefix = "Cyclic dependency detected while computing DAG of KLIB dependencies:\n",
        ) { moduleNameToLibraryPath.getValue(it).pathString }

        assertEquals(expectedMessage, exception.message)
    }

    private val nativeHome: File
        get() = testRunSettings.get<KotlinNativeHome>().dir

    private val currentTarget: KonanTarget
        get() = testRunSettings.get<KotlinNativeTargets>().testTarget

    /**
     * Note: This is suitable only for the libraries from the Kotlin/Native distribution,
     * where we can guarantee that `depends` in manifest of one library points exactly to `unique_name` in
     * manifest of another library (and such library exists), and this dependency is valid.
     *
     * We cannot guarantee this for user libraries.
     */
    private fun computeDirectDependenciesSetByManifest(libraries: Collection<KotlinLibrary>): Map<KotlinLibrary, Set<KotlinLibrary>> {
        val resolver = LegacyKlibDependencies(libraries)

        return buildMap {
            for (library in libraries) {
                this[library] = resolver.getDependenciesFor(library).toSet()
            }
        }
    }

    private fun computeFullDependenciesSet(directDependenciesSet: Map<KotlinLibrary, Set<KotlinLibrary>>): Map<KotlinLibrary, Set<KotlinLibrary>> {
        val result = hashMapOf<KotlinLibrary, Set<KotlinLibrary>>()

        fun recurse(library: KotlinLibrary): Set<KotlinLibrary> {
            result[library]?.let { return it }

            val directDependencies = directDependenciesSet.getValue(library)

            return buildSet {
                addAll(directDependencies)
                directDependencies.forEach { directDependency -> addAll(recurse(directDependency)) }
            }
        }

        for (library in directDependenciesSet.keys) {
            result[library] = recurse(library)
        }

        return result
    }

    /**
     * Check that the two sets of dependencies correlate between each other.
     *
     * @param denseDependenciesSet The set of dependencies computed in a more dense way. I.e. there may be excessive dependencies because,
     *   for example, of excessive/unnecessary edges specified in `depends` in manifest files if this set of dependencies was computed
     *   by the manifest data. Or because this set of dependencies includes all transitive dependencies, while [looseDependenciesSet] does not.
     * @param looseDependenciesSet The set of dependencies computed in a more loose way. Normally, there are less dependency libraries for
     *   a library than in [denseDependenciesSet]. However, this set of dependencies should agree (= not contradict) with [denseDependenciesSet].
     */
    private fun assertDependenciesCorrelate(
        denseDependenciesSet: Map<KotlinLibrary, Set<KotlinLibrary>>,
        looseDependenciesSet: Map<KotlinLibrary, Set<KotlinLibrary>>,
    ) {
        assertEquals(denseDependenciesSet.keys, looseDependenciesSet.keys)

        for (library in denseDependenciesSet.keys) {
            val denseDependencies: Set<KotlinLibrary> = denseDependenciesSet.getValue(library)
            val looseDependencies: Set<KotlinLibrary> = looseDependenciesSet.getValue(library)

            assertTrue(denseDependencies.containsAll(looseDependencies)) {
                buildString {
                    appendLine("Uncorrelated dependencies for library ${library.path}:")
                    appendLine()
                    appendLine("Dense dependencies: (${denseDependencies.size}):")
                    denseDependencies.map { it.path.pathString }.sorted().forEach { append("- ").appendLine(it) }
                    appendLine()
                    appendLine("Loose dependencies: (${looseDependencies.size}):")
                    looseDependencies.map { it.path.pathString }.sorted().forEach { append("- ").appendLine(it) }
                }
            }
        }
    }

    private fun assertLosslessDeserialization(dag: KlibDAG) {
        val serializedOnce = dag.serialize()
        val serializedTwice = serializedOnce.deserialize(
            dag.librariesReverseTopoSorted,
            onError = KlibDAGCyclicDependencyException::createAndThrow,
        ).serialize()

        assertEquals(serializedOnce, serializedTwice)
    }

    context(mode: KlibDAGBuildingMode)
    private fun buildParams(
        libraries: List<KotlinLibrary>,
        onWarning: (String) -> Unit = ::fail,
        isRoot: (KotlinLibrary) -> Boolean = { true },
    ) = KlibDAGBuilder.Parameters(
        libraries = libraries,
        onWarning = onWarning,
        onError = KlibDAGCyclicDependencyException::createAndThrow,
        createSignaturesExtractor = ::createSignatureExtractorForKotlinNative,
        isSynthesizedByPlatformIrLinker = ::isSynthesizedByKotlinNativeIrLinker,
        isRoot = isRoot,
    ).apply {
        @OptIn(InternalKlibDAGApi::class)
        useSignatureIndices = mode.useSignatureIndices
    }
}

@Suppress("unused") // Enum entries are not used directly in the source code.
enum class KlibDAGBuildingMode(val useSignatureIndices: Boolean) {
    NO_INDICES(useSignatureIndices = false),
    WITH_INDICES(useSignatureIndices = true);

    override fun toString() = if (useSignatureIndices) "with-indices" else "no-indices"
}

/**
 * This exception is used only in tests.
 */
internal class KlibDAGCyclicDependencyException(override val message: String) : Exception(message) {
    companion object {
        fun createAndThrow(message: String): Nothing = throw KlibDAGCyclicDependencyException(message)
    }
}
