/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests

import org.gradle.api.Project
import org.gradle.internal.component.resolution.failure.exception.VariantSelectionByAttributesException
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.commonMain
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.iosMain
import org.jetbrains.kotlin.gradle.plugin.mpp.resolvableMetadataConfiguration
import org.jetbrains.kotlin.gradle.plugin.sources.internal
import org.jetbrains.kotlin.gradle.testing.ResolvedComponentWithArtifacts
import org.jetbrains.kotlin.gradle.testing.compilationResolution
import org.jetbrains.kotlin.gradle.testing.findMatchingExceptions
import org.jetbrains.kotlin.gradle.testing.prettyPrinted
import org.jetbrains.kotlin.gradle.testing.resolveProjectDependencyComponentsWithArtifacts
import org.jetbrains.kotlin.gradle.testing.runtimeResolution
import org.jetbrains.kotlin.gradle.unitTests.GradleMetadataComponent.Variant
import org.jetbrains.kotlin.gradle.unitTests.MavenComponent.MockArtifactType
import org.jetbrains.kotlin.gradle.util.*
import org.jetbrains.kotlin.gradle.util.kotlin
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResolutionTestsWithMockComponents {
    @field:TempDir
    lateinit var tmpDir: File

    @Test
    fun `direct dependency on a kmp jvm only component - fails to resolve in non-jvm compilations`() {
        val repo = generateMockRepository(
            tmpDir,
            listOf(
                GradleComponent(
                    GradleMetadataComponent(
                        component = directGradleComponent,
                        variants = listOf(
                            kmpJvmApiVariant,
                            kmpJvmRuntimeVariant,
                        ),
                    ),
                    directMavenComponent(),
                ),
            )
        )
        val consumer = kmpConsumer {
            repositories.maven { it.setUrl(repo) }
            kotlin {
                iosArm64()
                // fixme: KT-89587 Clean up tests after iosX64 target deprecation
                iosX64()
                js()
                sourceSets.commonMain.dependencies { implementation("foo:direct:1.0") }
            }
        }

        listOf(
            { consumer.multiplatformExtension.iosArm64().compilationResolution() },
            { consumer.multiplatformExtension.js().compilationResolution() },
            { consumer.multiplatformExtension.js().runtimeResolution() },
        ).forEach {
            val resolutionException = runCatching { it() }.exceptionOrNull() ?: error("Expect a failure")
            assertTrue(
                findMatchingExceptions(resolutionException, VariantSelectionByAttributesException::class.java).isNotEmpty(),
                "Expected a VariantSelectionByAttributesException, but was: $resolutionException",
            )
        }

        assertEquals(
            mapOf(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmApiVariant.name,
                    artifacts = mutableListOf(kmpJvmApiVariant.attributes + jarArtifact)
                ),
            ).prettyPrinted,
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal
                .resolvableMetadataConfiguration.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted,
        )
    }

    @Test
    fun `direct dependency on a KMP component`() {
        val repo = generateMockRepository(
            tmpDir,
            listOf(
                GradleComponent(
                    GradleMetadataComponent(
                        component = directGradleComponent,
                        variants = listOf(
                            kmpMetadataJarVariant,
                            kmpIosArm64MetadataJarVariant,
                            kmpIosArm64KlibVariant,
                            kmpJvmApiVariant,
                            kmpJvmRuntimeVariant,
                        ),
                    ),
                    directMavenComponent(),
                ),
            )
        )

        val consumer = kmpConsumer {
            kotlin {
                iosArm64()
                jvm()
                sourceSets.commonMain.dependencies { implementation("foo:direct:1.0") }
            }
            repositories.maven { it.setUrl(repo) }
        }

        assertEquals(
            mapOf(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpIosArm64KlibVariant.name,
                    artifacts = mutableListOf(
                        kmpIosArm64KlibVariant.attributes + klibArtifact + klibCinteropCommonizerType,
                    )
                ),
            ).prettyPrinted, consumer.multiplatformExtension.iosArm64().compilationResolution().prettyPrinted
        )
        assertEquals(
            mapOf(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmApiVariant.name,
                    artifacts = mutableListOf(
                        kmpJvmApiVariant.attributes + jarArtifact,
                    )
                ),
            ).prettyPrinted, consumer.multiplatformExtension.jvm().compilationResolution().prettyPrinted
        )
        assertEquals(
            mapOf(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmRuntimeVariant.name,
                    artifacts = mutableListOf(
                        kmpJvmRuntimeVariant.attributes + jarArtifact,
                    )
                ),
            ).prettyPrinted, consumer.multiplatformExtension.jvm().runtimeResolution().prettyPrinted
        )
        assertEquals(
            mapOf(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpMetadataJarVariant.name,
                    artifacts = mutableListOf(
                        kmpMetadataJarVariant.attributes + jarArtifact + libraryElementsJar,
                    )
                ),
            ).prettyPrinted,
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted
        )
    }

    @Test
    fun `all configurations can resolve direct POM-only JVM dependencies`() {
        val repo = generateMockRepository(
            tmpDir,
            mavenComponents = listOf(
                directMavenComponent()
            )
        )

        val consumer = kmpConsumer {
            repositories.maven { it.setUrl(repo) }
            kotlin {
                iosArm64()
                // fixme: KT-89587 Clean up tests after iosX64 target deprecation
                iosX64()
                jvm()
                js()
                sourceSets.commonMain.dependencies { implementation("foo:direct:1.0") }
            }
        }

        listOf(
            consumer.multiplatformExtension.iosArm64().compilationResolution(),
            consumer.multiplatformExtension.jvm().compilationResolution(),
            consumer.multiplatformExtension.js().compilationResolution(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "compile",
                        artifacts = mutableListOf(
                            jvmApiAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.prettyPrinted
            )
        }

        listOf(
            consumer.multiplatformExtension.sourceSets.iosMain.get().internal.resolvableMetadataConfiguration.resolveProjectDependencyComponentsWithArtifacts(),
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration.resolveProjectDependencyComponentsWithArtifacts(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "compile",
                        artifacts = mutableListOf(
                            jvmApiAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.prettyPrinted,
            )
        }

        listOf(
            consumer.multiplatformExtension.jvm().runtimeResolution(),
            consumer.multiplatformExtension.js().runtimeResolution(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "runtime",
                        artifacts = mutableListOf(
                            jvmRuntimeAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.prettyPrinted
            )
        }
    }

    @Test
    fun `all configurations can resolve classified POM dependencies - KT-81467`() {
        val repo = generateMockRepository(
            tmpDir,
            mavenComponents = listOf(
                directMavenComponent(
                    mocks = listOf(
                        MockArtifactType.EmptyJar(),
                        MockArtifactType.EmptyJar(classifier = "foo"),
                    )
                )
            )
        )

        val consumer = kmpConsumer {
            repositories.maven { it.setUrl(repo) }
            kotlin {
                iosArm64()
                // fixme: KT-89587 Clean up tests after iosX64 target deprecation
                iosX64()
                jvm()
                js()
                sourceSets.commonMain.dependencies { implementation("foo:direct:1.0:foo") }
            }
        }

        listOf(
            consumer.multiplatformExtension.iosArm64(),
            consumer.multiplatformExtension.jvm(),
            consumer.multiplatformExtension.js(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "compile",
                        artifacts = mutableListOf(
                            jvmRuntimeClassifiedAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.compilationResolution().prettyPrinted,
                message = it.name
            )
        }

        listOf(
            consumer.multiplatformExtension.sourceSets.iosMain.get().internal.resolvableMetadataConfiguration,
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration,
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "compile",
                        artifacts = mutableListOf(
                            jvmRuntimeClassifiedAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.resolveProjectDependencyComponentsWithArtifacts().prettyPrinted,
                message = it.name,
            )
        }

        listOf(
            consumer.multiplatformExtension.jvm(),
            consumer.multiplatformExtension.js(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "runtime",
                        artifacts = mutableListOf(
                            jvmRuntimeClassifiedAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.runtimeResolution().prettyPrinted,
                message = it.name,
            )
        }
    }

    @Test
    fun `all configurations can resolve direct Gradle JVM dependencies`() {
        val repo = generateMockRepository(
            tmpDir,
            gradleComponents = listOf(
                GradleComponent(
                    GradleMetadataComponent(
                        component = directGradleComponent,
                        variants = listOf(
                            jvmApiVariant,
                            jvmRuntimeVariant,
                        ),
                    ),
                    directMavenComponent("jar"),
                )
            ),
        )

        val consumer = kmpConsumer {
            repositories.maven { it.setUrl(repo) }
            kotlin {
                iosArm64()
                // fixme: KT-89587 Clean up tests after iosX64 target deprecation
                iosX64()
                jvm()
                js()
                sourceSets.commonMain.dependencies { implementation("foo:direct:1.0") }
            }
        }

        listOf(
            consumer.multiplatformExtension.iosArm64().compilationResolution(),
            consumer.multiplatformExtension.jvm().compilationResolution(),
            consumer.multiplatformExtension.js().compilationResolution(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "jvmApiElements",
                        artifacts = mutableListOf(
                            jvmApiAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.prettyPrinted,
            )
        }

        listOf(
            consumer.multiplatformExtension.sourceSets.iosMain.get().internal.resolvableMetadataConfiguration.resolveProjectDependencyComponentsWithArtifacts(),
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration.resolveProjectDependencyComponentsWithArtifacts(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "jvmApiElements",
                        artifacts = mutableListOf(
                            jvmApiAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.prettyPrinted,
            )
        }

        listOf(
            consumer.multiplatformExtension.jvm().runtimeResolution(),
            consumer.multiplatformExtension.js().runtimeResolution(),
        ).forEach {
            assertEquals(
                mapOf(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = "jvmRuntimeElements",
                        artifacts = mutableListOf(
                            jvmRuntimeAttributes + jarArtifact,
                        )
                    )
                ).prettyPrinted,
                it.prettyPrinted,
            )
        }
    }

    @Test
    fun `resolvable configuration without attributes prefers JVM variants over fallback - KT-81488`() {
        val repo = generateMockRepository(
            tmpDir,
            listOf(
                GradleComponent(
                    GradleMetadataComponent(
                        component = directGradleComponent,
                        variants = listOf(
                            kmpPreHmppAndWithoutCategoryJvmApiVariant,
                            kmpPreHmppAndWithoutCategoryJvmRuntimeVariant,
                        ),
                    ),
                    directMavenComponent(),
                ),
            )
        )

        val consumer = kmpConsumer {
            kotlin {
                jvm()
            }
            repositories.maven { it.setUrl(repo) }
            configurations.create("empty") {
                it.isCanBeConsumed = false
                it.dependencies.add(dependencies.create("foo:direct:1.0"))
            }
        }

        assertEquals(
            listOf("empty", "jvmRuntimeElements-published"),
            consumer.configurations.getByName("empty").incoming.resolutionResult.allComponents.map {
                it.variants.single().displayName
            }
        )
    }

    /**
     * FIXME: Figure out a set of tests for AGP dependencies. Take into account:
     * - KMP style AGP publication vs pure AGP library publication. "libraryelements" is only used in pure AGP and "jvm.environment" + "kotlin.platform.type" only in KMP
     * - Flavors and build types
     * - publishLibraryVariantsGroupedByFlavor
     */

    private fun kmpConsumer(
        code: Project.() -> Unit = {},
    ): Project {
        return buildProjectWithMPP(
            preApplyCode = {
                // Test stdlib in a separate test
                enableDefaultStdlibDependency(false)
                enableDefaultJsDomApiDependency(false)
            },
            code = code,
        ).evaluate()
    }

    private val directGradleComponent = GradleMetadataComponent.Component(
        group = "foo",
        module = "direct",
        version = "1.0",
    )

    private fun directMavenComponent(
        packaging: String? = null,
        mocks: List<MockArtifactType> = listOf(MockArtifactType.EmptyJar())
    ) = MavenComponent(
        directGradleComponent.group, directGradleComponent.module, directGradleComponent.version,
        packaging = packaging,
        dependencies = listOf(),
        true,
        mocks = mocks,
    )

    private val jvmJarMock = GradleMetadataComponent.MockVariantFile(
        artifactId = "bar",
        version = "1.0",
        extension = "jar",
        classifier = "jvm"
    )
    private val jvmApiVariant = Variant(
        name = "jvmApiElements",
        attributes = jvmApiAttributes,
        files = listOf(jvmJarMock),
        dependencies = listOf()
    )
    private val jvmRuntimeVariant = Variant(
        name = "jvmRuntimeElements",
        attributes = jvmRuntimeAttributes,
        files = listOf(jvmJarMock),
        dependencies = listOf()
    )

    private val kmpMetadataJarVariant = kmpMetadataJarVariant()
    private fun kmpMetadataJarVariant(dependencies: List<GradleMetadataComponent.Dependency> = listOf()) = Variant(
        name = "metadataApiElements",
        attributes = kmpMetadataVariantAttributes,
        files = listOf(
            GradleMetadataComponent.MockVariantFile(
                artifactId = "bar",
                version = "1.0",
                extension = "jar",
                type = GradleMetadataComponent.MockVariantType.MetadataJar,
            )
        ),
        dependencies = dependencies
    )

    private val kmpIosArm64MetadataJarVariant = kmpIosArm64MetadataJarVariant()
    private fun kmpIosArm64MetadataJarVariant(dependencies: List<GradleMetadataComponent.Dependency> = listOf()) = Variant(
        name = "iosArm64MetadataElements-published",
        attributes = kmpIosArm64MetadataVariantAttributes,
        files = listOf(
            GradleMetadataComponent.MockVariantFile(
                artifactId = "bar",
                version = "1.0",
                extension = "jar",
                classifier = "ios_arm64",
                type = GradleMetadataComponent.MockVariantType.MetadataJar,
            )
        ),
        dependencies = dependencies
    )

    private val kmpIosArm64KlibVariant = Variant(
        name = "iosArm64ApiElements-published",
        attributes = kmpIosArm64VariantAttributes,
        files = listOf(
            GradleMetadataComponent.MockVariantFile(
                artifactId = "bar",
                version = "1.0",
                extension = "klib",
                classifier = "ios_arm64",
            )
        ),
        dependencies = listOf()
    )

    private val kmpJvmMock = GradleMetadataComponent.MockVariantFile(
        artifactId = "bar",
        version = "1.0",
        extension = "jar",
        classifier = "jvm",
    )
    private val kmpJvmApiVariant = Variant(
        name = "jvmApiElements-published",
        attributes = kmpJvmApiVariantAttributes,
        files = listOf(kmpJvmMock),
        dependencies = listOf()
    )
    private val kmpJvmRuntimeVariant = Variant(
        name = "jvmRuntimeElements-published",
        attributes = kmpJvmRuntimeVariantAttributes,
        files = listOf(kmpJvmMock),
        dependencies = listOf()
    )

    private val kmpPreHmppAndWithoutCategoryJvmApiVariant = Variant(
        name = "jvmApiElements-published",
        attributes = kmpPreHmppAndWithoutCategoryJvmApiVariantAttributes,
        files = listOf(kmpJvmMock),
        dependencies = listOf()
    )
    private val kmpPreHmppAndWithoutCategoryJvmRuntimeVariant = Variant(
        name = "jvmRuntimeElements-published",
        attributes = kmpPreHmppAndWithoutCategoryJvmRuntimeVariantAttributes,
        files = listOf(kmpJvmMock),
        dependencies = listOf()
    )
}
