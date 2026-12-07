
package org.jetbrains.kotlin.gradle.unitTests.uklibs

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinSourceDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.FilePathRegex
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.assertMatches
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.dependsOnDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.projectArtifactDependency
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.commonMain
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.iosMain
import org.jetbrains.kotlin.gradle.plugin.KotlinTarget
import org.jetbrains.kotlin.gradle.plugin.ide.kotlinIdeMultiplatformImport
import org.jetbrains.kotlin.gradle.plugin.mpp.resolvableMetadataConfiguration
import org.jetbrains.kotlin.gradle.plugin.sources.internal
import org.jetbrains.kotlin.gradle.testing.*
import org.jetbrains.kotlin.gradle.util.*
import kotlin.test.Test
import java.io.File
import kotlin.test.assertEquals

class UklibInterprojectResolutionTests {

    @Test
    fun `interproject uklib resolution - transitive dependency through jvm library - resolves uklib variants in transitive dependency`() {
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

        val transitiveKmpConsumer = kmpProject(root, "transitiveUklibConsumer") {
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
                    artifacts = mutableListOf(
                        mutableMapOf(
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
                    artifacts = mutableListOf(
                        mutableMapOf(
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
            mutableMapOf(
                /** FIXME: KT-81055 java classes will not be filtered by [org.jetbrains.kotlin.gradle.tasks.canKlibBePassedToCompiler] */
                ":directJavaConsumer" to ResolvedComponentWithArtifacts(
                    artifacts = mutableListOf(
                        mutableMapOf(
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
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.usage" to "kotlin-uklib-api",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "ios_arm64",
                        ),
                    ),
                    configuration = "uklibApiElements",
                ),
            ),
        )

        assertResolvedCompilationArtifactMatchesAttributes(
            transitiveKmpConsumer.multiplatformExtension.jvm(),
            mapOf(
                ":directJavaConsumer" to ResolvedComponentWithArtifacts(
                    artifacts = mutableListOf(
                        mutableMapOf(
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
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "kotlin-uklib-api",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "jvm",
                        ),
                    ),
                    configuration = "uklibApiElements",
                ),
            )
        )
        assertResolvedRuntimeArtifactMatchesAttributes(
            transitiveKmpConsumer.multiplatformExtension.jvm(),
            mapOf(
                ":directJavaConsumer" to ResolvedComponentWithArtifacts(
                    artifacts = mutableListOf(
                        mutableMapOf(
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
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "kotlin-uklib-runtime",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "jvm",
                        ),
                    ),
                    configuration = "uklibRuntimeElements",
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
                        artifacts = mutableListOf(
                            mutableMapOf(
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
                        configuration = "uklibApiElements",
                        artifacts = mutableListOf(
                            mutableMapOf(
                                "artifactType" to "uklibManifest",
                                "org.gradle.category" to "library",
                                "org.gradle.usage" to "kotlin-uklib-api",
                                "org.jetbrains.kotlin.uklib" to "true",
                                "org.jetbrains.kotlin.uklibState" to "decompressed",
                                "org.jetbrains.kotlin.uklibView" to "whole_uklib",
                            ),
                        ),
                    ),
                ).prettyPrinted,
                it.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted,
                it.name,
            )
        }
    }


    @Test
    fun `interproject uklib resolution - direct dependency a uklib producing component - with matching set of targets`() {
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
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.usage" to "kotlin-uklib-api",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "ios_arm64",
                        )
                    ),
                    configuration = "uklibApiElements",
                ),
            ),
        )

        assertResolvedCompilationArtifactMatchesAttributes(
            consumer.multiplatformExtension.jvm(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "kotlin-uklib-api",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "jvm",
                        ),
                    ),
                    configuration = "uklibApiElements",
                ),
            )
        )
        assertResolvedRuntimeArtifactMatchesAttributes(
            consumer.multiplatformExtension.jvm(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "jar",
                            "org.gradle.category" to "library",
                            "org.gradle.libraryelements" to "jar",
                            "org.gradle.usage" to "kotlin-uklib-runtime",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "jvm",
                        ),
                    ),
                    configuration = "uklibRuntimeElements",
                ),
            )
        )

        assertResolvedCompilationArtifactMatchesAttributes(
            consumer.multiplatformExtension.js(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.usage" to "kotlin-uklib-api",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "js_ir",
                        ),
                    ),
                    configuration = "uklibApiElements",
                ),
            )
        )
        assertResolvedRuntimeArtifactMatchesAttributes(
            consumer.multiplatformExtension.js(),
            mapOf(
                ":producer" to ResolvedComponentWithArtifacts(
                    artifacts = mutableListOf(
                        mutableMapOf(
                            "artifactType" to "klib",
                            "org.gradle.category" to "library",
                            "org.gradle.usage" to "kotlin-uklib-runtime",
                            "org.jetbrains.kotlin.cinteropCommonizerArtifactType" to "klib",
                            "org.jetbrains.kotlin.uklib" to "true",
                            "org.jetbrains.kotlin.uklibState" to "decompressed",
                            "org.jetbrains.kotlin.uklibView" to "js_ir",
                        ),
                    ),
                    configuration = "uklibRuntimeElements",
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
                        configuration = "uklibApiElements",
                        artifacts = mutableListOf(
                            mutableMapOf(
                                "artifactType" to "uklibManifest",
                                "org.gradle.category" to "library",
                                "org.gradle.usage" to "kotlin-uklib-api",
                                "org.jetbrains.kotlin.uklib" to "true",
                                "org.jetbrains.kotlin.uklibState" to "decompressed",
                                "org.jetbrains.kotlin.uklibView" to "whole_uklib",
                            ),
                        ),
                    ),
                ).prettyPrinted,
                it.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted,
                it.name,
            )
        }
    }

    // This setup should fail to resolve
    @Test
    fun `interproject uklib resolution - direct dependency on a uklib producing component - with a subset of targets`() {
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
            consumer.multiplatformExtension.iosSimulatorArm64().compilationResolution(),
            consumer.multiplatformExtension.jvm().compilationResolution(),
            consumer.multiplatformExtension.js().compilationResolution(),
        ).forEach {
            assertEquals(
                mapOf(
                    ":producer" to ResolvedComponentWithArtifacts(
                        artifacts = mutableListOf(),
                        configuration = "uklibApiElements",
                    ),
                ).prettyPrinted,
                it.prettyPrinted,
                it.toString(),
            )
        }
        listOf(
            consumer.multiplatformExtension.jvm().runtimeResolution(),
            consumer.multiplatformExtension.js().runtimeResolution(),
        ).forEach {
            assertEquals(
                mapOf(
                    ":producer" to ResolvedComponentWithArtifacts(
                        artifacts = mutableListOf(),
                        configuration = "uklibRuntimeElements",
                    ),
                ).prettyPrinted,
                it.prettyPrinted,
                it.toString(),
            )
        }

        listOf(
            consumer.multiplatformExtension.sourceSets.iosMain.get().internal.resolvableMetadataConfiguration,
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration,
        ).forEach {
            assertEquals(
                mapOf(
                    ":producer" to ResolvedComponentWithArtifacts(
                        configuration = "uklibApiElements",
                        artifacts = mutableListOf(
                            mutableMapOf(
                                "artifactType" to "uklibManifest",
                                "org.gradle.category" to "library",
                                "org.gradle.usage" to "kotlin-uklib-api",
                                "org.jetbrains.kotlin.uklib" to "true",
                                "org.jetbrains.kotlin.uklibState" to "decompressed",
                                "org.jetbrains.kotlin.uklibView" to "whole_uklib",
                            ),
                        ),
                    ),
                ).prettyPrinted,
                it.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted,
                it.name,
            )
        }
    }

    // Maybe remove or keep if don't have Kotlin JVM -> Kotlin Multiplatform JVM IDE resolve test and move to IDE suite of tests
    @Test
    fun `KT-77367 - IDE resolution - doesn't fail due to transforms for interproject dependencies in a clean state`() {
        val root = buildProject { }
        buildProjectWithJvm(
            projectBuilder = {
                withParent(root)
                withName("producer")
            },
            preApplyCode = {
                enableDefaultStdlibDependency(false)
            }
        ).evaluate()

        val consumer = kmpProject(root, "consumer") {
            kotlin {
                jvm()
                dependencies {
                    implementation.add(project(":producer"))
                }
            }
        }.evaluate()

        val dependencies = consumer.kotlinIdeMultiplatformImport.resolveDependencies(
            consumer.multiplatformExtension.sourceSets.getByName("jvmMain")
        )
        dependencies.assertMatches(
            projectArtifactDependency(IdeaKotlinSourceDependency.Type.Regular, ":producer", FilePathRegex(".*/producer/build/libs/producer.jar")),
            dependsOnDependency(":consumer/commonMain"),
        )
    }

    // Probably keep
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
            setOf<File>(
                File("a/build/classes/kotlin/js/main"),
                File("b/build/classes/kotlin/js/main"),
            ).prettyPrinted,
            a.multiplatformExtension.js().compilations.getByName("test").compileDependencyFiles.map {
                it.relativeTo(root.projectDir)
            }.toSet().prettyPrinted
        )
        assertEquals(
            setOf<File>(
                File("a/build/classes/kotlin/wasmJs/main"),
                File("b/build/classes/kotlin/wasmJs/main"),
            ).prettyPrinted,
            a.multiplatformExtension.wasmJs().compilations.getByName("test").compileDependencyFiles.map {
                it.relativeTo(root.projectDir)
            }.toSet().prettyPrinted
        )
        assertEquals(
            setOf<File>(
                File("a/build/classes/kotlin/wasmWasi/main"),
                File("b/build/classes/kotlin/wasmWasi/main"),
            ).prettyPrinted,
            a.multiplatformExtension.wasmWasi().compilations.getByName("test").compileDependencyFiles.map {
                it.relativeTo(root.projectDir)
            }.toSet().prettyPrinted
        )
        assertEquals(
            setOf<File>(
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
