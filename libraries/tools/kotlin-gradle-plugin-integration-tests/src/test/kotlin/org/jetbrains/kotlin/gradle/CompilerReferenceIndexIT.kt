/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.buildtools.api.ExperimentalBuildToolsApi
import org.jetbrains.kotlin.buildtools.api.KotlinToolchains
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.DATA_PATH
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.FILE_IDS_TO_PATHS_FILENAME
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.LOOKUPS_FILENAME
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.SUBTYPES_FILENAME
import org.jetbrains.kotlin.buildtools.api.cri.CriToolchain.Companion.cri
import org.jetbrains.kotlin.buildtools.api.cri.FileIdToPathEntry
import org.jetbrains.kotlin.buildtools.api.cri.LookupEntry
import org.jetbrains.kotlin.buildtools.api.cri.SubtypeEntry
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilerExecutionStrategy
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInBuildToolsApi
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.io.path.div
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.readBytes
import kotlin.io.path.relativeTo
import kotlin.test.*

@OptIn(ExperimentalBuildToolsApi::class, EnvironmentalVariablesOverride::class)
@DisplayName("Gradle / Compiler Reference Index")
@MustRunOnChangesInGradle
@MustRunOnChangesInBuildToolsApi
class CompilerReferenceIndexIT : KGPDaemonsBaseTest() {

    // Env variables for CI detection are the same as in [org.jetbrains.kotlin.gradle.fus.internal.isCiBuild]
    private val ciEnvironmentVariables = setOf(
        "CI",
        "JENKINS_URL",
        "HUDSON_URL",
        "TEAMCITY_VERSION",
        "CIRCLE_BUILD_URL",
        "bamboo_resultsUrl",
        "GITHUB_ACTIONS",
        "GITLAB_CI",
        "TRAVIS_JOB_ID",
        "BITRISE_BUILD_URL",
        "GO_SERVER_URL",
        "TF_BUILD",
        "BUILDKITE",
    )

    private val localEnvironment = EnvironmentalVariables { it - ciEnvironmentVariables }
    private val ciEnvironment = EnvironmentalVariables { it - ciEnvironmentVariables + ("CI" to "true") }

    override val defaultBuildOptions: BuildOptions = super.defaultBuildOptions.copy(
        runViaBuildToolsApi = true,
    )

    private val defaultInProcessBuildOptions: BuildOptions = defaultBuildOptions.copy(
        compilerExecutionStrategy = KotlinCompilerExecutionStrategy.IN_PROCESS,
    )

    private val defaultDaemonBuildOptions: BuildOptions = defaultBuildOptions.copy(
        compilerExecutionStrategy = KotlinCompilerExecutionStrategy.DAEMON,
    )

    @TestMetadata("kotlinProject")
    @GradleTest
    @DisplayName("Smoke test for Gradle / CRI data generation and deserialization")
    @GradleTestExtraStringArguments("in-process", "daemon")
    fun smokeTestCriDataGeneration(gradleVersion: GradleVersion, strategy: String) {
        project(
            "kotlinProject",
            gradleVersion,
            buildOptions = when (strategy) {
                "in-process" -> defaultInProcessBuildOptions
                "daemon" -> defaultDaemonBuildOptions
                else -> return
            },
            environmentVariables = localEnvironment,
        ) {
            addSubtypeHierarchySource()

            build("assemble") {
                if (strategy == "in-process") assertOutputContains("Generating Compiler Reference Index...")
            }

            val (lookups, fileIdsToPaths, subtypes) = deserializeCriData()
            assertTrue(lookups.isNotEmpty(), "Expected non-empty CRI lookup entries")
            assertTrue(fileIdsToPaths.isNotEmpty(), "Expected non-empty CRI fileIdToPath entries")
            assertTrue(subtypes.isNotEmpty(), "Expected non-empty CRI subtype entries")
        }
    }

    @TestMetadata("kotlinProject")
    @GradleTest
    @DisplayName("Incremental CRI data generation appends new entries without invalidation, rebuild removes stale entries")
    fun testIncrementalCriDataGeneration(gradleVersion: GradleVersion) {
        project(
            "kotlinProject",
            gradleVersion,
            buildOptions = defaultInProcessBuildOptions,
            environmentVariables = localEnvironment,
        ) {
            val source1Filename = "file1.kt"
            val source2Filename = "file2.kt"
            kotlinSourcesDir().source(source1Filename) {
                //language=kotlin
                """
                open class Base
                class Derived : Base()
                fun use(d: Derived) = d.toString()
                """.trimIndent()
            }

            build("assemble")

            val (initialLookups, initialFileIdsToPaths, initialSubtypes) = deserializeCriData()

            val requiredSource1Path = (kotlinSourcesDir() / source1Filename).relativeTo(projectPath).invariantSeparatorsPathString
            val source1FileIdToPath = assertNotNull(initialFileIdsToPaths.singleOrNull { it.path == requiredSource1Path })
            val baseHash = hashCode("Base")
            val derivedHash = hashCode("Derived")
            val derived2Hash = hashCode("Derived2")

            val derivedLookupEntry = assertNotNull(
                initialLookups.singleOrNull { it.fqNameHashCode == derivedHash }
            )
            assertContains(derivedLookupEntry.fileIds, source1FileIdToPath.fileId)

            val baseSubtypeEntry = assertNotNull(
                initialSubtypes.singleOrNull { it.fqNameHashCode == baseHash }
            )
            assertEquals(listOf("Derived"), baseSubtypeEntry.subtypes)

            // adding new subtype and lookup entries to another source file
            kotlinSourcesDir().source(source2Filename) {
                //language=kotlin
                """
                class Derived2 : Base()
                fun use(d: Derived2) = d.toString()
                """.trimIndent()
            }
            // and removing old subtype and lookup entries from the first source file
            kotlinSourcesDir().source(source1Filename) {
                //language=kotlin
                """
                open class Base
                """.trimIndent()
            }

            build("assemble")

            val (modifiedLookups, modifiedFileIdsToPaths, modifiedSubtypes) = deserializeCriData()

            // TODO KT-82000 Find better approach for generating CRI data with IC instead of appending new data
            // after the incremental compilation there will be 2 entries for the same source file
            // they should have the same (hash-based) id
            val source1FileIdsToPaths = modifiedFileIdsToPaths.filter { it.path == requiredSource1Path }
            assertEquals(2, source1FileIdsToPaths.size)
            assertEquals(source1FileIdsToPaths.first().fileId, source1FileIdsToPaths.last().fileId)

            val requiredSource2Path = (kotlinSourcesDir() / source2Filename).relativeTo(projectPath).invariantSeparatorsPathString
            val source2FileIdToPath = assertNotNull(modifiedFileIdsToPaths.singleOrNull { it.path == requiredSource2Path })

            val oldDerivedLookupEntry = assertNotNull(modifiedLookups.singleOrNull { it.fqNameHashCode == derivedHash })
            assertContains(oldDerivedLookupEntry.fileIds, source1FileIdToPath.fileId)
            val derived2LookupEntry = assertNotNull(modifiedLookups.singleOrNull { it.fqNameHashCode == derived2Hash })
            assertContains(derived2LookupEntry.fileIds, source2FileIdToPath.fileId)

            val baseSubtypeEntries = modifiedSubtypes.filter { it.fqNameHashCode == baseHash }
            assertEquals(2, baseSubtypeEntries.size)
            assertEquals(listOf("Derived"), baseSubtypeEntries.first().subtypes)
            assertEquals(listOf("Derived2"), baseSubtypeEntries.last().subtypes)

            // force rebuild to clean stale CRI data
            build("assemble", "--rerun-tasks")

            val (afterRebuildLookups, afterRebuildFileIdsToPaths, afterRebuildSubtypes) = deserializeCriData()

            assertNotNull(afterRebuildFileIdsToPaths.singleOrNull { it.path == requiredSource2Path })

            // make sure that the stale lookup entries are gone
            assertNull(afterRebuildLookups.firstOrNull { it.fqNameHashCode == derivedHash })
            val afterRebuildDerived2LookupEntry = assertNotNull(afterRebuildLookups.singleOrNull { it.fqNameHashCode == derived2Hash })
            assertContains(afterRebuildDerived2LookupEntry.fileIds, source2FileIdToPath.fileId)

            val afterRebuildBaseSubtypeEntry = assertNotNull(afterRebuildSubtypes.singleOrNull { it.fqNameHashCode == baseHash })
            // stale `Derived` entry should not be there anymore
            assertEquals(listOf("Derived2"), afterRebuildBaseSubtypeEntry.subtypes)
        }
    }

    @TestMetadata("kotlinProject")
    @GradleTest
    @DisplayName("TeamCity system property no longer disables implicit CRI generation")
    fun testTeamCitySystemPropertyCriDefault(gradleVersion: GradleVersion) {
        project("kotlinProject", gradleVersion, environmentVariables = localEnvironment) {
            val lookups = projectPath / "build/kotlin/compileKotlin/cacheable" / DATA_PATH / LOOKUPS_FILENAME

            build("assemble", "-DTEAMCITY_VERSION=1.0.0")
            assertFileExists(lookups)
        }
    }

    @TestMetadata("kotlinProject")
    @GradleTest
    @DisplayName("Kotlin compile task stored by a CI build is reused by a local build")
    fun testCompileKotlinStoredByCiIsReusedByLocalBuild(gradleVersion: GradleVersion) {
        val buildCacheDir = workingDir.resolve("ci-local-build-cache")
        val buildOptions = defaultBuildOptions.copy(buildCacheEnabled = true)

        project("kotlinProject", gradleVersion, buildOptions = buildOptions, environmentVariables = ciEnvironment) {
            enableLocalBuildCache(buildCacheDir)
            build("assemble")
        }

        project("kotlinProject", gradleVersion, buildOptions = buildOptions, environmentVariables = localEnvironment) {
            enableLocalBuildCache(buildCacheDir)
            build("assemble") { assertTasksFromCache(":compileKotlin") }

            val criDir = projectPath / "build/kotlin/compileKotlin/cacheable" / DATA_PATH
            assertFilesExist(criDir / LOOKUPS_FILENAME, criDir / FILE_IDS_TO_PATHS_FILENAME, criDir / SUBTYPES_FILENAME)
        }
    }

    @TestMetadata("kotlinProject")
    @GradleTest
    @DisplayName("Explicitly disabled CRI is not generated")
    fun testExplicitlyDisabledCri(gradleVersion: GradleVersion) {
        project("kotlinProject", gradleVersion, environmentVariables = localEnvironment) {
            val criDir = projectPath / "build/kotlin/compileKotlin/cacheable" / DATA_PATH

            build("assemble", buildOptions = buildOptions.copy(generateCompilerRefIndex = false)) {
                assertTasksExecuted(":compileKotlin")
            }
            assertDirectoryDoesNotExist(criDir)
        }
    }

    @TestMetadata("jvm-and-js-hmpp")
    @GradleTest
    @DisplayName("Default CRI generation works for KMP project with JVM and JS targets")
    fun testDefaultCriInKmpWithJvmAndJs(gradleVersion: GradleVersion) {
        project(
            "jvm-and-js-hmpp",
            gradleVersion,
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
            environmentVariables = localEnvironment,
        ) {
            build("compileKotlinJvm", "compileKotlinJs", "compileJvmAndJsMainKotlinMetadata") {
                assertTasksExecuted(":compileKotlinJvm", ":compileKotlinJs", ":compileJvmAndJsMainKotlinMetadata")
                assertNoDiagnostic(KotlinToolingDiagnostics.GeneratingCompilerRefIndexWithoutBuildToolsApi)
            }
            assertFileExists(projectPath / "build/kotlin/compileKotlinJvm/cacheable" / DATA_PATH / LOOKUPS_FILENAME)
        }
    }

    @TestMetadata("kotlinProject")
    @GradleTest
    @DisplayName("Enabling CRI invalidates compileKotlin UP-TO-DATE state. KT-86118")
    fun testEnablingCriInvalidatesCompileKotlinUpToDate(gradleVersion: GradleVersion) {
        project("kotlinProject", gradleVersion, environmentVariables = ciEnvironment) {
            val lookups = projectPath / "build/kotlin/compileKotlin/cacheable" / DATA_PATH / LOOKUPS_FILENAME

            build("assemble", buildOptions = buildOptions.copy(generateCompilerRefIndex = false)) {
                assertTasksExecuted(":compileKotlin")
            }
            assertFileNotExists(lookups)

            build("assemble", buildOptions = buildOptions.copy(generateCompilerRefIndex = true)) {
                assertTasksExecuted(":compileKotlin")
            }
            assertFilesExist(lookups)
        }
    }

    @TestMetadata("native-simple-project")
    @GradleTest
    @DisplayName("Enabling CRI does not fail Kotlin/Native compile tasks. KT-86118")
    fun testEnablingCriDoesNotFailNativeCompile(gradleVersion: GradleVersion) {
        nativeProject("native-simple-project", gradleVersion) {
            build("assemble", buildOptions = buildOptions.copy(generateCompilerRefIndex = true)) {
                assertNoDiagnostic(KotlinToolingDiagnostics.GeneratingCompilerRefIndexWithoutBuildToolsApi)
            }
        }
    }

    @TestMetadata("jvm-and-js-hmpp")
    @GradleTest
    @DisplayName("CRI warning without BTA is only emitted for JVM targets in KMP")
    fun testCriWarningWithoutBtaOnlyForJvmInKmp(gradleVersion: GradleVersion) {
        val options = defaultBuildOptions.copy(
            runViaBuildToolsApi = false,
            generateCompilerRefIndex = true,
        ).disableIsolatedProjectsBecauseOfJsAndWasmKT75899()
        project("jvm-and-js-hmpp", gradleVersion, buildOptions = options) {
            build("compileKotlinJvm")
            build("compileKotlinJs") {
                assertNoDiagnostic(KotlinToolingDiagnostics.GeneratingCompilerRefIndexWithoutBuildToolsApi)
            }
        }
    }

    private fun hashCode(fqName: String): Int = FqName(fqName).hashCode()

    // The kotlinProject fixture has no class hierarchy, so its subtypes.table is empty; give the test sources a hierarchy
    private fun TestProject.addSubtypeHierarchySource() {
        kotlinSourcesDir().source("main.kt") {
            //language=kotlin
            """
            open class Base
            class Derived: Base()
            fun use(d: Derived) = d.toString()
            """.trimIndent()
        }
    }

    private fun TestProject.deserializeCriData(): Triple<List<LookupEntry>, List<FileIdToPathEntry>, List<SubtypeEntry>> {
        val criDir = projectPath.resolve("build/kotlin/compileKotlin/cacheable").resolve(DATA_PATH)
        val lookups = criDir.resolve(LOOKUPS_FILENAME)
        val fileIdsToPaths = criDir.resolve(FILE_IDS_TO_PATHS_FILENAME)
        val subtypes = criDir.resolve(SUBTYPES_FILENAME)

        assertFilesExist(lookups, fileIdsToPaths, subtypes)

        val toolchain = KotlinToolchains.loadImplementation(this::class.java.classLoader)
        return toolchain.createBuildSession().use { session ->
            val lookupEntries = session.executeOperation(
                toolchain.cri.createCriLookupDataDeserializationOperation(lookups.readBytes())
            ).toList()

            val fileIdToPathEntries = session.executeOperation(
                toolchain.cri.createCriFileIdToPathDataDeserializationOperation(fileIdsToPaths.readBytes())
            ).toList()

            val subtypeEntries = session.executeOperation(
                toolchain.cri.createCriSubtypeDataDeserializationOperation(subtypes.readBytes())
            ).toList()

            Triple(lookupEntries, fileIdToPathEntries, subtypeEntries)
        }
    }
}
