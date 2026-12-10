/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.gradle.internal.component.resolution.failure.exception.VariantSelectionByAttributesException
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.commonMain
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.iosMain
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.resolvableMetadataConfiguration
import org.jetbrains.kotlin.gradle.plugin.sources.internal
import org.jetbrains.kotlin.gradle.testing.ComponentPath
import org.jetbrains.kotlin.gradle.testing.ResolvedComponentWithArtifacts
import org.jetbrains.kotlin.gradle.testing.compilationResolution
import org.jetbrains.kotlin.gradle.testing.findMatchingExceptions
import org.jetbrains.kotlin.gradle.testing.prettyPrinted
import org.jetbrains.kotlin.gradle.testing.resolveProjectDependencyComponentsWithArtifacts
import org.jetbrains.kotlin.gradle.testing.runtimeResolution
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.enableDefaultJsDomApiDependency
import org.jetbrains.kotlin.gradle.util.enableDefaultStdlibDependency
import org.jetbrains.kotlin.gradle.util.kotlin
import java.io.File
import kotlin.io.relativeTo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class InterprojectResolutionTests {

    @Test
    fun `interproject resolution - transitive dependency through jvm library - resolves KMP variants in transitive dependency`() {
        val targets: KotlinMultiplatformExtension.() -> Unit = {
            iosArm64()
            // fixme: KT-89587 Clean up tests after iosX64 target deprecation
            iosX64()
            jvm()
            js()
        }
        val root = buildProject()
        kmpProject(root, "producer") {
            kotlin { targets() }
        }.evaluate()

        val directJavaConsumer = buildProject(
            projectBuilder = {
                withParent(root)
                withName("directJavaConsumer")
            }
        ) {
            plugins.apply("java-library")
            dependencies.add("api", project(":producer"))
        }.evaluate()

        val transitiveKmpConsumer = kmpProject(root, "transitiveKmpConsumer") {
            kotlin {
                targets()
                dependencies {
                    implementation.add(project(":directJavaConsumer"))
                }
            }
        }.evaluate()

        assertEquals(
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "standard-jvm",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-api",
                            "org.jetbrains.kotlin.platform.type" to "jvm",
                        ),
                    ),
                    configuration = "jvmApiElements",
                ),
            ).prettyPrinted,
            directJavaConsumer.configurations.getByName("compileClasspath")
                .resolveProjectDependencyComponentsWithArtifacts()
                .prettyPrinted
        )
        assertEquals(
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "standard-jvm",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-runtime",
                            "org.jetbrains.kotlin.platform.type" to "jvm",
                        ),
                    ),
                    configuration = "jvmRuntimeElements",
                ),
            ).prettyPrinted,
            directJavaConsumer.configurations.getByName("runtimeClasspath")
                .resolveProjectDependencyComponentsWithArtifacts()
                .prettyPrinted
        )

        assertResolvedCompilationArtifactMatchesAttributes(
            transitiveKmpConsumer.multiplatformExtension.iosArm64(),
            mapOf(
                /** FIXME: KT-81055 java classes will not be filtered by [org.jetbrains.kotlin.gradle.tasks.canKlibBePassedToCompiler] */
                ":directJavaConsumer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.dependency.bundling" to "external",
                            "org.gradle.jvm.version" to "21",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-api",
                        ),
                    ),
                    configuration = "apiElements",
                ),
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "non-jvm",
                            "org.gradle.usage" to "kotlin-api",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.klib.packaging" to "non-packed",
                            "org.jetbrains.kotlin.native.target" to "ios_arm64",
                            "org.jetbrains.kotlin.platform.type" to "native",
                        ),
                    ),
                    configuration = "iosArm64ApiElements",
                ),
            ),
        )

        assertResolvedCompilationArtifactMatchesAttributes(
            transitiveKmpConsumer.multiplatformExtension.jvm(),
            mapOf(
                ":directJavaConsumer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.dependency.bundling" to "external",
                            "org.gradle.jvm.version" to "21",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-api",
                        ),
                    ),
                    configuration = "apiElements",
                ),
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "standard-jvm",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-api",
                            "org.jetbrains.kotlin.platform.type" to "jvm",
                        ),
                    ),
                    configuration = "jvmApiElements",
                ),
            )
        )
        assertResolvedRuntimeArtifactMatchesAttributes(
            transitiveKmpConsumer.multiplatformExtension.jvm(),
            mapOf(
                ":directJavaConsumer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.dependency.bundling" to "external",
                            "org.gradle.jvm.version" to "21",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-runtime",
                        ),
                    ),
                    configuration = "runtimeElements",
                ),
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "standard-jvm",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-runtime",
                            "org.jetbrains.kotlin.platform.type" to "jvm",
                        ),
                    ),
                    configuration = "jvmRuntimeElements",
                ),
            )
        )

        listOf(
            transitiveKmpConsumer.multiplatformExtension.sourceSets.iosMain.get().internal.resolvableMetadataConfiguration,
            transitiveKmpConsumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration,
        ).forEach {
            assertEquals(
                mapOf(
                    ":directJavaConsumer" to ResolvedComponentWithArtifacts(
                        artifacts = listOf(
                            mapOf(
                                "artifactType" to "jar",
                                "org.gradle.category" to "library",
                                "org.gradle.dependency.bundling" to "external",
                                "org.gradle.jvm.version" to "21",
                                "org.gradle.libraryelements" to "jar",
                                "org.gradle.usage" to "java-api",
                            ),
                        ),
                        configuration = "apiElements",
                    ),
                    ":producer" to ResolvedComponentWithArtifacts(
                        artifacts = listOf(
                            mapOf(
                                "artifactType" to "jar",
                                "org.gradle.category" to "library",
                                "org.gradle.jvm.environment" to "non-jvm",
                                "org.gradle.libraryelements" to "jar",
                                "org.gradle.usage" to "kotlin-metadata",
                                "org.jetbrains.kotlin.platform.type" to "common",
                            ),
                        ),
                        configuration = "metadataApiElements",
                    ),
                ).prettyPrinted,
                it.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted,
                it.name,
            )
        }
    }


    @Test
    fun `interproject resolution - direct dependency on a KMP component - with a matching set of targets`() {
        val targets: KotlinMultiplatformExtension.() -> Unit = {
            iosArm64()
            // fixme: KT-89587 Clean up tests after iosX64 target deprecation
            iosX64()
            jvm()
            js()
        }
        val root = buildProject()
        kmpProject(root, "producer") {
            kotlin { targets() }
        }.evaluate()

        val consumer = kmpProject(root, "consumer") {
            kotlin {
                targets()
                sourceSets.commonMain.dependencies {
                    implementation(project(":producer"))
                }
            }
        }.evaluate()

        assertResolvedCompilationArtifactMatchesAttributes(
            consumer.multiplatformExtension.iosArm64(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "non-jvm",
                            "org.gradle.usage" to "kotlin-api",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.klib.packaging" to "non-packed",
                            "org.jetbrains.kotlin.native.target" to "ios_arm64",
                            "org.jetbrains.kotlin.platform.type" to "native",
                        ),
                    ),
                    configuration = "iosArm64ApiElements",
                ),
            ),
        )

        assertResolvedCompilationArtifactMatchesAttributes(
            consumer.multiplatformExtension.jvm(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "standard-jvm",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-api",
                            "org.jetbrains.kotlin.platform.type" to "jvm",
                        ),
                    ),
                    configuration = "jvmApiElements",
                ),
            )
        )
        assertResolvedRuntimeArtifactMatchesAttributes(
            consumer.multiplatformExtension.jvm(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "standard-jvm",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "java-runtime",
                            "org.jetbrains.kotlin.platform.type" to "jvm",
                        ),
                    ),
                    configuration = "jvmRuntimeElements",
                ),
            )
        )

        assertResolvedCompilationArtifactMatchesAttributes(
            consumer.multiplatformExtension.js(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "non-jvm",
                            "org.gradle.usage" to "kotlin-api",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.js.compiler" to "ir",
                            "org.jetbrains.kotlin.klib.packaging" to "non-packed",
                            "org.jetbrains.kotlin.platform.type" to "js",
                        ),
                    ),
                    configuration = "jsApiElements",
                ),
            )
        )
        assertResolvedRuntimeArtifactMatchesAttributes(
            consumer.multiplatformExtension.js(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = listOf(
                        mapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.jvm.environment" to "non-jvm",
                            "org.gradle.usage" to "kotlin-runtime",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.js.compiler" to "ir",
                            "org.jetbrains.kotlin.klib.packaging" to "non-packed",
                            "org.jetbrains.kotlin.platform.type" to "js",
                        ),
                    ),
                    configuration = "jsRuntimeElements",
                ),
            )
        )

        listOf(
            consumer.multiplatformExtension.sourceSets.iosMain.get().internal.resolvableMetadataConfiguration,
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration,
        ).forEach {
            assertEquals(
                mapOf(
                    ":producer" to ResolvedComponentWithArtifacts(
                        artifacts = listOf(
                            mapOf(
                                "artifactType" to "jar",
                                "org.gradle.category" to "library",
                                "org.gradle.jvm.environment" to "non-jvm",
                                "org.gradle.libraryelements" to "jar",
                                "org.gradle.usage" to "kotlin-metadata",
                                "org.jetbrains.kotlin.platform.type" to "common",
                            ),
                        ),
                        configuration = "metadataApiElements",
                    ),
                ).prettyPrinted,
                it.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted,
                it.name,
            )
        }
    }

    @Test
    fun `interproject resolution - direct dependency on a KMP component with a subset of targets - fails to resolve`() {
        val root = buildProject()
        kmpProject(root, "producer") {
            kotlin {
                iosArm64()
            }
        }.evaluate()

        val consumer = kmpProject(root, "consumer") {
            kotlin {
                iosArm64()
                iosSimulatorArm64()
                // fixme: KT-89587 Clean up tests after iosX64 target deprecation
                iosX64()
                jvm()
                js()
                sourceSets.commonMain.dependencies {
                    implementation(project(":producer"))
                }
            }
        }.evaluate()

        listOf(
            { consumer.multiplatformExtension.iosSimulatorArm64().compilationResolution() },
            { consumer.multiplatformExtension.jvm().compilationResolution() },
            { consumer.multiplatformExtension.js().compilationResolution() },
        ).forEach {
            val resolutionException = runCatching {
                it()
            }.exceptionOrNull() ?: error("Expect a failure")
            assertTrue(
                findMatchingExceptions(resolutionException, VariantSelectionByAttributesException::class.java).isNotEmpty(),
                "Expected a VariantSelectionByAttributesException, but was: $resolutionException",
            )
        }
    }

    @OptIn(ExperimentalWasmDsl::class)
    @Test
    fun `circular dependency between projects with associated compilation doesn't duplicate klibs in test compilations`() {
        val root = buildProject()
        val conf: KotlinMultiplatformExtension.() -> Unit = {
            js()
            wasmJs()
            wasmWasi()
            jvm()
            linuxArm64()
        }
        val a = kmpProject(root, "a") {
            kotlin {
                conf()
            }
        }
        val b = kmpProject(root, "b") {
            kotlin {
                conf()
            }
        }
        a.kotlin {
            dependencies {
                testImplementation.add(project(":b"))
            }
        }
        b.kotlin {
            dependencies {
                api.add(project(":a"))
            }
        }
        a.evaluate()
        b.evaluate()

        assertEquals(
            setOf(
                File("a/build/classes/kotlin/js/main"),
                File("b/build/classes/kotlin/js/main"),
            ).prettyPrinted,
            a.multiplatformExtension.js().compilations.getByName("test").compileDependencyFiles.map {
                it.relativeTo(root.projectDir)
            }.toSet().prettyPrinted
        )
        assertEquals(
            setOf(
                File("a/build/classes/kotlin/wasmJs/main"),
                File("b/build/classes/kotlin/wasmJs/main"),
            ).prettyPrinted,
            a.multiplatformExtension.wasmJs().compilations.getByName("test").compileDependencyFiles.map {
                it.relativeTo(root.projectDir)
            }.toSet().prettyPrinted
        )
        assertEquals(
            setOf(
                File("a/build/classes/kotlin/wasmWasi/main"),
                File("b/build/classes/kotlin/wasmWasi/main"),
            ).prettyPrinted,
            a.multiplatformExtension.wasmWasi().compilations.getByName("test").compileDependencyFiles.map {
                it.relativeTo(root.projectDir)
            }.toSet().prettyPrinted
        )
        assertEquals(
            setOf(
                // FIXME: KT-81375 the "a-jvm.jar" is a duplicate of "a/classes"
                File("a/build/classes/java/jvmMain"),
                File("a/build/classes/kotlin/jvm/main"),
                File("a/build/libs/a-jvm.jar"),
                File("b/build/libs/b-jvm.jar"),
            ).prettyPrinted,
            a.multiplatformExtension.jvm().compilations.getByName("test").compileDependencyFiles.map {
                it.relativeTo(root.projectDir)
            }.toSet().prettyPrinted
        )
    }

    private fun kmpProject(
        root: Project,
        name: String,
        preApplyCode: Project.() -> Unit = {},
        code: Project.() -> Unit
    ) = buildProjectWithMPP(
        projectBuilder = {
            withName(name)
            withParent(root)
        },
        preApplyCode = {
            preApplyCode()
            enableDefaultStdlibDependency(false)
            enableDefaultJsDomApiDependency(false)
        },
        code = code,
    )

    fun assertResolvedCompilationArtifactMatchesAttributes(
        target: KotlinTarget,
        resolvedComponents: Map<ComponentPath, ResolvedComponentWithArtifacts>,
    ) {
        assertEquals(
            resolvedComponents.prettyPrinted,
            target.compilationResolution().prettyPrinted,
            target.name,
        )
    }

    fun assertResolvedRuntimeArtifactMatchesAttributes(
        target: KotlinTarget,
        resolvedComponents: Map<ComponentPath, ResolvedComponentWithArtifacts>,
    ) {
        assertEquals(
            resolvedComponents.prettyPrinted,
            target.runtimeResolution().prettyPrinted,
            target.name,
        )
    }

}
