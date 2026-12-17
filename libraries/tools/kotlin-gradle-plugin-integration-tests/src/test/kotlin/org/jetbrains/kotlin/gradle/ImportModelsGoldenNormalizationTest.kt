/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle

import org.jetbrains.kotlin.gradle.testbase.ImportModelsTextFormat
import org.jetbrains.kotlin.gradle.testbase.JvmGradlePluginTests
import org.jetbrains.kotlin.gradle.testbase.KGPBaseTest
import org.jetbrains.kotlin.gradle.testbase.TestVersions
import org.jetbrains.kotlin.gradle.testbase.normalizeImportModelsResultText
import org.jetbrains.kotlin.importmodels.KotlinImportModelIds
import org.jetbrains.kotlin.importmodels.internal.protobuf.com.google.protobuf.Any
import org.jetbrains.kotlin.importmodels.proto.BaseModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.CompilationUnitModelKt.output
import org.jetbrains.kotlin.importmodels.proto.DependenciesModel
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.classpathEntry
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.projectDependency
import org.jetbrains.kotlin.importmodels.proto.DependenciesModelKt.unresolved
import org.jetbrains.kotlin.importmodels.proto.Error
import org.jetbrains.kotlin.importmodels.proto.ProjectModel
import org.jetbrains.kotlin.importmodels.proto.artifactPath
import org.jetbrains.kotlin.importmodels.proto.baseModel
import org.jetbrains.kotlin.importmodels.proto.binaryDependency
import org.jetbrains.kotlin.importmodels.proto.compilationUnitId
import org.jetbrains.kotlin.importmodels.proto.compilationUnitModel
import org.jetbrains.kotlin.importmodels.proto.dependenciesModel
import org.jetbrains.kotlin.importmodels.proto.mavenCoordinates
import org.jetbrains.kotlin.importmodels.proto.projectModel
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.jetbrains.kotlin.importmodels.proto.error as importModelError
import org.jetbrains.kotlin.importmodels.proto.result as resultModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

@JvmGradlePluginTests
@MustRunOnChangesInGradle
class ImportModelsGoldenNormalizationTest : KGPBaseTest() {
    @Test
    fun `replaces the project dir in its printed escaped form`() {
        // A Windows-style path with an apostrophe, printed by the same printer the harness uses:
        // backslashes double, the apostrophe stays literal, a backslash beside the path keeps its text
        val projectDir = "C:\\work\\it's project"
        val dumpedResult = resultModel {
            error = importModelError {
                errorType = Error.Type.ERROR_TYPE_INTERNAL_ERROR
                errorMessage = "$projectDir\\out.bin regex-keep " + "\\d+"
            }
        }

        val normalized = normalizeImportModelsResultText(dumpedResult, projectDir)

        assertEquals(
            "<PROJECT_DIR>\\out.bin regex-keep \\d+",
            ImportModelsTextFormat.parseResult(normalized).error.errorMessage,
        )
    }

    @Test
    fun `replaces the project dir only at path boundaries`() {
        // Only a whole path component replaces: glued to a neighbouring component on either
        // side, the dir keeps its text
        val projectDir = "/work/app"
        val dumpedResult = resultModel {
            error = importModelError {
                errorType = Error.Type.ERROR_TYPE_INTERNAL_ERROR
                errorMessage = "cache/work/app/out.bin cache+/work/app/out.bin " +
                    "/work/application/out.bin /work/app/out.bin"
            }
        }

        val normalized = normalizeImportModelsResultText(dumpedResult, projectDir)

        assertEquals(
            "cache/work/app/out.bin cache+/work/app/out.bin /work/application/out.bin " +
                "<PROJECT_DIR>/out.bin",
            ImportModelsTextFormat.parseResult(normalized).error.errorMessage,
        )
    }

    @Test
    fun `sorts set-like compilation unit ids for the golden`() {
        val dumpedResult = resultModel {
            model = Any.pack(
                projectModel {
                    id = KotlinImportModelIds.PROJECT_INFORMATION
                    compilationUnitIds += listOf(
                        compilationUnitId { value = ":|:|jvm|test" },
                        compilationUnitId { value = ":|:|jvm|main" },
                        compilationUnitId { value = ":|:|jvm|deploy" },
                    )
                },
            )
        }

        val normalized = normalizeImportModelsResultText(dumpedResult, "/work/app")

        assertEquals(
            listOf(":|:|jvm|deploy", ":|:|jvm|main", ":|:|jvm|test"),
            ImportModelsTextFormat.parseResult(normalized)
                .model.unpack(ProjectModel::class.java).compilationUnitIdsList.map { it.value },
        )
    }

    @Test
    fun `sorts the outputs of one path by kind for the golden`() {
        // The dump's order at a shared path is not content: the golden compares by path and kind
        val dumpedResult = resultModel {
            model = Any.pack(
                compilationUnitModel {
                    outputs += output {
                        path = "build/kotlin/cri"
                        kind = CompilationUnitModel.Output.Kind.OUTPUT_KIND_CRI
                    }
                    outputs += output {
                        path = "build/kotlin/cri"
                        kind = CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES
                    }
                },
            )
        }

        val normalized = normalizeImportModelsResultText(dumpedResult, "/work/app")

        assertEquals(
            listOf(
                CompilationUnitModel.Output.Kind.OUTPUT_KIND_CLASSES,
                CompilationUnitModel.Output.Kind.OUTPUT_KIND_CRI,
            ),
            ImportModelsTextFormat.parseResult(normalized)
                .model.unpack(CompilationUnitModel::class.java).outputsList.map { it.kind },
        )
    }

    @Test
    fun `sorts the unresolved dependencies for the golden, keeping the classpath order`() {
        // The dump's failure order is not content: the golden compares by coordinates and
        // message; the classpath order is, and an external module's path compares by file name
        val dumpedResult = resultModel {
            model = Any.pack(
                dependenciesModel {
                    artifactRoots += listOf("/work/app", "/root/cache")
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "com.google.code.findbugs"
                                module = "jsr305"
                                version = "1.3.9"
                            }
                            artifactPath = artifactPath {
                                rootIndex = 1
                                relativePath = "modules-2/files-2.1/jsr305-1.3.9.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            artifactPath = artifactPath {
                                rootIndex = 0
                                relativePath = "first.jar"
                            }
                        }
                    }
                    unresolvedDependencies += unresolved {
                        coordinates = mavenCoordinates {
                            group = "org.example"
                            module = "late"
                            version = "1.0"
                        }
                        failureMessage = "late failure"
                    }
                    unresolvedDependencies += unresolved {
                        coordinates = mavenCoordinates {
                            group = "com.example"
                            module = "early"
                            version = "1.0"
                        }
                        failureMessage = "early failure"
                    }
                },
            )
        }

        val normalizedModel = ImportModelsTextFormat.parseResult(normalizeImportModelsResultText(dumpedResult, "/work/app"))
            .model.unpack(DependenciesModel::class.java)

        assertEquals(
            listOf("jsr305-1.3.9.jar", "first.jar"),
            normalizedModel.classpathEntriesList.map { it.binary.artifactPath.relativePath },
        )
        assertEquals(
            listOf("early" to "early failure", "late" to "late failure"),
            normalizedModel.unresolvedDependenciesList.map { it.coordinates.module to it.failureMessage },
        )
    }

    @Test
    fun `labels the artifact roots for the golden, collapsing and deduplicating them`() {
        val projectDir = "/work/app"
        val gradleUserHome = "/root/gradle-home"
        val dumpedResult = resultModel {
            model = Any.pack(
                dependenciesModel {
                    artifactRoots += listOf(projectDir, gradleUserHome, "/root/cache", "/root/repo", "/root/other-repo")
                    classpathEntries += classpathEntry {
                        project = projectDependency {
                            artifactPath = artifactPath {
                                rootIndex = 0
                                relativePath = "build/classes/kotlin/main"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            artifactPath = artifactPath {
                                rootIndex = 1
                                relativePath = "caches/modules-2/first.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            artifactPath = artifactPath {
                                rootIndex = 2
                                relativePath = "misc.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "org.example"
                                module = "shared"
                                version = "1.0"
                            }
                            artifactPath = artifactPath {
                                rootIndex = 3
                                relativePath = "repo/org/example/shared/1.0/shared-1.0.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "org.example"
                                module = "other"
                                version = "1.0"
                            }
                            artifactPath = artifactPath {
                                rootIndex = 4
                                relativePath = "other-repo/org/example/other/1.0/other-1.0.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            artifactPath = artifactPath {
                                rootIndex = 3
                                relativePath = "extra.jar"
                            }
                        }
                    }
                },
            )
        }

        val normalizedModel = ImportModelsTextFormat.parseResult(
            normalizeImportModelsResultText(dumpedResult, projectDir, gradleUserHome),
        ).model.unpack(DependenciesModel::class.java)

        assertEquals(
            listOf("binary-root", "gradle-home", "non-default-root", "project-root"),
            normalizedModel.artifactRootsList,
        )
        assertEquals(
            listOf(3, 1, 2, 0, 0, 2),
            normalizedModel.classpathEntriesList.map { entry ->
                if (entry.hasBinary()) entry.binary.artifactPath.rootIndex else entry.project.artifactPath.rootIndex
            },
        )
        assertEquals(
            listOf(
                "build/classes/kotlin/main",
                "caches/modules-2/first.jar",
                "misc.jar",
                "shared-1.0.jar",
                "other-1.0.jar",
                "extra.jar",
            ),
            normalizedModel.classpathEntriesList.map { entry ->
                if (entry.hasBinary()) entry.binary.artifactPath.relativePath else entry.project.artifactPath.relativePath
            },
        )
    }

    @Test
    fun `replaces the current Kotlin version with a sentinel for the golden`() {
        val stdlibVersion = TestVersions.Kotlin.CURRENT
        val dumpedResult = resultModel {
            model = Any.pack(
                dependenciesModel {
                    artifactRoots += listOf("/root/gradle-home", "/root/repo")
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "org.jetbrains.kotlin"
                                module = "kotlin-stdlib"
                                version = stdlibVersion
                            }
                            artifactPath = artifactPath {
                                rootIndex = 0
                                relativePath = "caches/modules-2/files-2.1/kotlin-stdlib-$stdlibVersion.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "com.example"
                                module = "custom"
                                version = "$stdlibVersion-custom"
                            }
                            artifactPath = artifactPath {
                                rootIndex = 1
                                relativePath = "repo/com/example/custom-$stdlibVersion-custom.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "org.jetbrains.kotlin"
                                module = "kotlin-stdlib"
                                version = stdlibVersion
                            }
                            artifactPath = artifactPath {
                                rootIndex = 0
                                relativePath = "caches/modules-2/kotlin-stdlib-$stdlibVersion-classifier.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "com.example"
                                module = "compat-$stdlibVersion.api"
                                version = stdlibVersion
                            }
                            artifactPath = artifactPath {
                                rootIndex = 1
                                relativePath = "repo/com/example/compat-$stdlibVersion.api-$stdlibVersion.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "com.example"
                                module = "foo"
                                version = stdlibVersion
                            }
                            artifactPath = artifactPath {
                                rootIndex = 1
                                relativePath = "repo/com/example/foo-$stdlibVersion-for-$stdlibVersion.jar"
                            }
                        }
                    }
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "com.example"
                                module = "compat-$stdlibVersion.api"
                                version = stdlibVersion
                            }
                            artifactPath = artifactPath {
                                rootIndex = 1
                                relativePath = "repo/com/example/compat-$stdlibVersion.api.jar"
                            }
                        }
                    }
                    // Two failures of one module: the sentinel keeps their order stable across version bumps
                    unresolvedDependencies += unresolved {
                        coordinates = mavenCoordinates {
                            group = "org.example"
                            module = "shared"
                            version = stdlibVersion
                        }
                        failureMessage = "the moving failure"
                    }
                    unresolvedDependencies += unresolved {
                        coordinates = mavenCoordinates {
                            group = "org.example"
                            module = "shared"
                            version = "5.0"
                        }
                        failureMessage = "the fixed failure"
                    }
                },
            )
        }

        val normalizedModel = ImportModelsTextFormat.parseResult(
            normalizeImportModelsResultText(dumpedResult, "/work/app", "/root/gradle-home"),
        ).model.unpack(DependenciesModel::class.java)

        assertEquals(listOf("binary-root"), normalizedModel.artifactRootsList)
        val entries = normalizedModel.classpathEntriesList
        assertEquals("<KOTLIN_VERSION>", entries[0].binary.coordinates.version)
        assertEquals("kotlin-stdlib-<KOTLIN_VERSION>.jar", entries[0].binary.artifactPath.relativePath)
        assertEquals("$stdlibVersion-custom", entries[1].binary.coordinates.version)
        assertEquals("custom-$stdlibVersion-custom.jar", entries[1].binary.artifactPath.relativePath)
        assertEquals("<KOTLIN_VERSION>", entries[2].binary.coordinates.version)
        assertEquals("kotlin-stdlib-<KOTLIN_VERSION>-classifier.jar", entries[2].binary.artifactPath.relativePath)
        assertEquals("<KOTLIN_VERSION>", entries[3].binary.coordinates.version)
        assertEquals("compat-$stdlibVersion.api-<KOTLIN_VERSION>.jar", entries[3].binary.artifactPath.relativePath)
        assertEquals("<KOTLIN_VERSION>", entries[4].binary.coordinates.version)
        assertEquals("foo-<KOTLIN_VERSION>-for-$stdlibVersion.jar", entries[4].binary.artifactPath.relativePath)
        assertEquals("<KOTLIN_VERSION>", entries[5].binary.coordinates.version)
        assertEquals("compat-$stdlibVersion.api.jar", entries[5].binary.artifactPath.relativePath)
        assertEquals(
            listOf("5.0" to "the fixed failure", "<KOTLIN_VERSION>" to "the moving failure"),
            normalizedModel.unresolvedDependenciesList.map { it.coordinates.version to it.failureMessage },
        )
    }

    @Test
    fun `drops a root no entry references from the golden`() {
        val dumpedResult = resultModel {
            model = Any.pack(
                dependenciesModel {
                    artifactRoots += listOf("/work/app", "/root/repo")
                    classpathEntries += classpathEntry {
                        binary = binaryDependency {
                            coordinates = mavenCoordinates {
                                group = "org.example"
                                module = "shared"
                                version = "1.0"
                            }
                            artifactPath = artifactPath {
                                rootIndex = 1
                                relativePath = "repo/org/example/shared/1.0/shared-1.0.jar"
                            }
                        }
                    }
                },
            )
        }

        val normalizedModel = ImportModelsTextFormat.parseResult(
            normalizeImportModelsResultText(dumpedResult, "/work/app", "/root/gradle-home"),
        ).model.unpack(DependenciesModel::class.java)

        // No entry names the project dir, so its root drops out instead of holding a label
        assertEquals(listOf("binary-root"), normalizedModel.artifactRootsList)
        assertEquals(0, normalizedModel.classpathEntriesList.single().binary.artifactPath.rootIndex)
    }

    @Test
    fun `fails on a classpath entry naming an artifact root outside the list`() {
        val entry = classpathEntry {
            binary = binaryDependency {
                artifactPath = artifactPath {
                    rootIndex = 1
                    relativePath = "first.jar"
                }
            }
        }
        val dumpedResult = resultModel {
            model = Any.pack(
                dependenciesModel {
                    artifactRoots += listOf("/work/app")
                    classpathEntries += entry
                },
            )
        }

        val failure = assertFailsWith<IllegalArgumentException> {
            normalizeImportModelsResultText(dumpedResult, "/work/app", "/root/gradle-home")
        }

        assertEquals("Classpath entry names artifact root 1 outside the 1 roots: $entry", failure.message)
    }

    @Test
    fun `keeps a missing plugin version out of the golden`() {
        val dumpedResult = resultModel {
            model = Any.pack(baseModel { id = KotlinImportModelIds.BASE })
        }

        val normalized = normalizeImportModelsResultText(dumpedResult, "/work/app")

        assertFalse(
            ImportModelsTextFormat.parseResult(normalized)
                .model.unpack(BaseModel::class.java).hasPluginVersion(),
        )
    }
}
