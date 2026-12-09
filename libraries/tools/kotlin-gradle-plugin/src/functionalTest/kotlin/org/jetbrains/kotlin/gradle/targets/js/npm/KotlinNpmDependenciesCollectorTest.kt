/*
 * Copyright 2010-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.npm

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.npm.KotlinNpmDependency
import org.jetbrains.kotlin.gradle.npm.encodedVersionSpec
import org.jetbrains.kotlin.gradle.npm.npmDependenciesCollector
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.enableDefaultJsDomApiDependency
import org.jetbrains.kotlin.gradle.util.enableDefaultStdlibDependency
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.utils.property
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.absolutePathString
import kotlin.io.path.createDirectories
import kotlin.test.assertEquals

/**
 * Test [org.jetbrains.kotlin.gradle.npm.KotlinNpmDependenciesCollector].
 */
class KotlinNpmDependenciesCollectorTest {

    @Test
    fun `npm dependencies declared in the deprecated kotlin DSL are collected`() {
        val project = buildProjectWithNpmDependencies()

        assertEquals(
            listOf(
                "DEV webpack:5.0.0",
                "NORMAL is-even:1.0.0",
                "OPTIONAL is-odd:3.0.0",
                "PEER react:18.0.0",
            ),
            project.collectedNpmDependencies().sorted(),
        )
    }

    @Test
    fun `npm dependencies are collected per source set`() {
        val project = buildProjectWithMPP {
            kotlin {
                js { nodejs() }

                sourceSets.commonMain {
                    dependencies {
                        npmDev("webpack", "5.0.0")
                    }
                }
                sourceSets.jsMain {
                    dependencies {
                        npmPeer("react", "18.0.0")
                    }
                }
            }
        }.evaluate()

        assertEquals(
            listOf("DEV webpack:5.0.0"),
            project.collectedNpmDependencies("commonMain"),
        )
        assertEquals(
            listOf("PEER react:18.0.0"),
            project.collectedNpmDependencies("jsMain"),
        )
    }

    @Test
    fun `npm dependencies declared with providers are resolved lazily`() {
        val project = buildProjectWithMPP {
            val version = project.objects.property<String>()

            kotlin {
                js { nodejs() }

                sourceSets.commonMain {
                    dependencies {
                        npm("is-even", version)
                        npmDev("webpack", version)
                    }
                }
            }

            version.set("5.0.0")
        }.evaluate()

        assertEquals(
            listOf("DEV webpack:5.0.0", "NORMAL is-even:5.0.0"),
            project.collectedNpmDependencies().sorted(),
        )
    }

    @Test
    fun `multiple declarations of an npm package names are collected`() {
        val project = buildProjectWithMPP {
            kotlin {
                js { nodejs() }

                sourceSets.commonMain {
                    dependencies {
                        npmDev("is-even", "2.0.0")
                        npmDev("is-even", project.provider { "3.0.0" })
                    }
                }
            }
        }.evaluate()

        assertEquals(
            listOf("DEV is-even:2.0.0", "DEV is-even:3.0.0"),
            project.collectedNpmDependencies(),
        )
    }

    @Test
    @Suppress("DEPRECATION") // the deprecated npm DSL is tested on purpose
    fun `npm dependency on a directory is collected with a file version`(
        @TempDir tempDir: Path,
    ) {
        val npmPackageDir1 = tempDir.resolve("is-even").createDirectories()
        val npmPackageDir2 = tempDir.resolve("is-odd").createDirectories()

        val project = buildProjectWithMPP {
            kotlin {
                js { nodejs() }

                sourceSets.commonMain {
                    dependencies {
                        implementation(npm(npmPackageDir1.toFile()))
                        npm(npmPackageDir2.toFile())
                    }
                }
            }
        }.evaluate()

        assertEquals(
            listOf(
                "NORMAL is-even:${npmPackageDir1.npmFileVersion()}",
                "NORMAL is-odd:${npmPackageDir2.npmFileVersion()}",
            ),
            project.collectedNpmDependencies(),
        )
    }

    @Test
    fun `package json task inputs contain the collected npm dependencies`() {
        val project = buildProjectWithNpmDependencies()

        assertEquals(
            listOf(
                "NORMAL is-even:1.0.0",
                "OPTIONAL is-odd:3.0.0",
                "PEER react:18.0.0",
                "DEV webpack:5.0.0",
            ),
            project.packageJsonTaskDeclaredNpmDependencies(),
        )
    }

    @Test
    fun `package json task inputs contain the file version of directory npm dependencies`(
        @TempDir tempDir: Path,
    ) {
        val npmPackageDir = tempDir.resolve("is-even")
        npmPackageDir.createDirectories()

        val project = buildProjectWithMPP(preApplyCode = { disableDefaultDependencies() }) {
            kotlin {
                js { nodejs() }

                sourceSets.commonMain {
                    dependencies {
                        npm("is-even", npmPackageDir.toFile())
                    }
                }
            }
        }.evaluate()

        assertEquals(
            listOf("NORMAL is-even:${npmPackageDir.npmFileVersion()}"),
            project.packageJsonTaskDeclaredNpmDependencies(),
        )
    }

    @Test
    fun `npm dependency on a lazy directory is collected with a file version`(
        @TempDir tempDir: Path,
    ) {
        val normalPackageDir = tempDir.resolve("is-even").createDirectories()
        val devPackageDir = tempDir.resolve("webpack").createDirectories()
        val optionalPackageDir = tempDir.resolve("is-odd").createDirectories()

        val project = buildProjectWithMPP {
            val normalDirectory = project.objects.directoryProperty()
            val devDirectory = project.objects.directoryProperty()
            val optionalDirectory = project.objects.directoryProperty()

            kotlin {
                js { nodejs() }

                sourceSets.commonMain {
                    dependencies {
                        npmDirectory("is-even", normalDirectory)
                        npmDevDirectory("webpack", devDirectory)
                        npmOptionalDirectory("is-odd", optionalDirectory)
                    }
                }
            }

            // set after the declarations, to verify the directories are read lazily
            normalDirectory.fileValue(normalPackageDir.toFile())
            devDirectory.fileValue(devPackageDir.toFile())
            optionalDirectory.fileValue(optionalPackageDir.toFile())
        }.evaluate()

        assertEquals(
            listOf(
                "DEV webpack:${devPackageDir.npmFileVersion()}",
                "NORMAL is-even:${normalPackageDir.npmFileVersion()}",
                "OPTIONAL is-odd:${optionalPackageDir.npmFileVersion()}",
            ),
            project.collectedNpmDependencies().sorted(),
        )
    }

    companion object {
        @Suppress("DEPRECATION") // the deprecated npm DSL is tested on purpose
        private fun buildProjectWithNpmDependencies(): Project =
            buildProjectWithMPP(preApplyCode = { disableDefaultDependencies() }) {
                kotlin {
                    js { nodejs() }

                    sourceSets.commonMain {
                        dependencies {
                            implementation(npm("is-even", "1.0.0"))
                            implementation(optionalNpm("is-odd", "3.0.0"))
                            implementation(peerNpm("react", "18.0.0"))
                            implementation(devNpm("webpack", "5.0.0"))
                        }
                    }
                }
            }.evaluate()

        private fun Project.collectedNpmDependencies(
            sourceSetName: String = KotlinSourceSet.COMMON_MAIN_SOURCE_SET_NAME,
        ): List<String> =
            multiplatformExtension.sourceSets
                .getByName(sourceSetName)
                .npmDependenciesCollector
                .npmDependencies.get()
                .map { it.uniqueRepresentation() }

        private fun Project.packageJsonTaskDeclaredNpmDependencies(
            compilationName: String = KotlinCompilation.MAIN_COMPILATION_NAME,
        ): List<String> =
            multiplatformExtension.js()
                .compilations
                .getByName(compilationName)
                .npmProject.packageJsonTask
                .declaredNpmDependencies.get()

        /**
         * The test projects have no repositories,
         * so the default dependencies can't be resolved together with the npm dependencies.
         */
        private fun Project.disableDefaultDependencies() {
            enableDefaultStdlibDependency(false)
            enableDefaultJsDomApiDependency(false)
        }

        private fun KotlinNpmDependency.uniqueRepresentation(): String =
            "$dependencyType $name:${encodedVersionSpec().orNull}"

        /** The `package.json` version KGP writes for an npm dependency on a local directory. */
        private fun Path.npmFileVersion(): String =
            "file:${toAbsolutePath().normalize().absolutePathString()}"


    }
}
