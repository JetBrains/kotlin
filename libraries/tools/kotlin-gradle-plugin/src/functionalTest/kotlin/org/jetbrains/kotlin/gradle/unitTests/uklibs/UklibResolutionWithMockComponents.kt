/*
 * Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.unitTests.uklibs

import org.gradle.api.Project
import org.gradle.api.artifacts.ModuleDependency
import org.gradle.internal.component.resolution.failure.exception.VariantSelectionByAttributesException
import org.gradle.internal.exceptions.MultiCauseException
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.kotlinBuildDeps
import org.jetbrains.kotlin.gradle.dependencyResolutionTests.mavenCentralCacheRedirector
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.commonMain
import org.jetbrains.kotlin.gradle.internal.dsl.KotlinMultiplatformSourceSetConventionsImpl.iosMain
import org.jetbrains.kotlin.gradle.plugin.kotlinToolingVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.internal
import org.jetbrains.kotlin.gradle.plugin.mpp.resolvableMetadataConfiguration
import org.jetbrains.kotlin.gradle.plugin.mpp.uklibs.UklibFragment
import org.jetbrains.kotlin.gradle.plugin.mpp.uklibs.consumption.KmpResolutionStrategy
import org.jetbrains.kotlin.gradle.plugin.sources.internal
import org.jetbrains.kotlin.gradle.testing.ResolvedComponentWithArtifacts
import org.jetbrains.kotlin.gradle.testing.compilationResolution
import org.jetbrains.kotlin.gradle.testing.prettyPrinted
import org.jetbrains.kotlin.gradle.testing.resolveProjectDependencyComponentsWithArtifacts
import org.jetbrains.kotlin.gradle.testing.runtimeResolution
import org.jetbrains.kotlin.gradle.unitTests.uklibs.GradleMetadataComponent.MockVariantType
import org.jetbrains.kotlin.gradle.unitTests.uklibs.GradleMetadataComponent.Variant
import org.jetbrains.kotlin.gradle.unitTests.uklibs.MavenComponent.MockArtifactType
import org.jetbrains.kotlin.gradle.util.*
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.incremental.createDirectory
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalWasmDsl::class)
class UklibResolutionTestsWithMockComponents {
    @field:TempDir
    lateinit var tmpDir: File

    // Keep, maybe but this test will now fail with resolution errors everywhere but in jvm compiler/runtime classpaths
    @Test
    fun `uklib resolution - direct dependency on a kmp jvm only component`() {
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
        val consumer = uklibConsumer(
            resolutionStrategy = KmpResolutionStrategy.InterlibraryUklibAndPSMResolution_PreferUklibs,
        ) {
            repositories.maven { it.setUrl(repo) }
            kotlin {
                iosArm64()
                // fixme: KT-89587 Clean up tests after iosX64 target deprecation
                iosX64()
                js()
                sourceSets.commonMain.dependencies { implementation("foo:direct:1.0") }
            }
        }

        assertEquals(
            mapOf<String, ResolvedComponentWithArtifacts>(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmApiVariant.name,
                    artifacts = mutableListOf(
                        kmpJvmApiVariant.attributes + jarArtifact,
                    )
                ),
            ).prettyPrinted,
            consumer.multiplatformExtension.iosArm64().compilationResolution().prettyPrinted
        )
        assertEquals(
            mapOf<String, ResolvedComponentWithArtifacts>(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmApiVariant.name,
                    artifacts = mutableListOf(
                        kmpJvmApiVariant.attributes + jarArtifact,
                    )
                ),
            ).prettyPrinted,
            consumer.multiplatformExtension.js().compilationResolution().prettyPrinted
        )
        assertEquals(
            mapOf<String, ResolvedComponentWithArtifacts>(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmRuntimeVariant.name,
                    artifacts = mutableListOf(
                        kmpJvmRuntimeVariant.attributes + jarArtifact,
                    )
                ),
            ).prettyPrinted,
            consumer.multiplatformExtension.js().runtimeResolution().prettyPrinted
        )

        listOf(
            consumer.multiplatformExtension.sourceSets.commonMain.get().internal.resolvableMetadataConfiguration.resolveProjectDependencyComponentsWithArtifacts(),
        ).forEach {
            assertEquals(
                mapOf<String, ResolvedComponentWithArtifacts>(
                    "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                        configuration = kmpJvmApiVariant.name,
                        artifacts = mutableListOf(kmpJvmApiVariant.attributes + jarArtifact)
                    ),
                ).prettyPrinted,
                it.prettyPrinted,
            )
        }
    }

    // Keep
    @Test
    fun `uklib resolution - direct dependency on a KMP component`() {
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

        val consumer = uklibConsumer {
            kotlin {
                iosArm64()
                jvm()
                sourceSets.commonMain.dependencies { implementation("foo:direct:1.0") }
            }
            repositories.maven { it.setUrl(repo) }
        }

        assertEquals(
            mapOf<String, ResolvedComponentWithArtifacts>(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpIosArm64KlibVariant.name,
                    artifacts = mutableListOf(
                        kmpIosArm64KlibVariant.attributes + klibArtifact + klibCinteropCommonizerType,
                    )
                ),
            ).prettyPrinted, consumer.multiplatformExtension.iosArm64().compilationResolution().prettyPrinted
        )
        assertEquals(
            mapOf<String, ResolvedComponentWithArtifacts>(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmApiVariant.name,
                    artifacts = mutableListOf(
                        kmpJvmApiVariant.attributes + jarArtifact,
                    )
                ),
            ).prettyPrinted, consumer.multiplatformExtension.jvm().compilationResolution().prettyPrinted
        )
        assertEquals(
            mapOf<String, ResolvedComponentWithArtifacts>(
                "foo:direct:1.0" to ResolvedComponentWithArtifacts(
                    configuration = kmpJvmRuntimeVariant.name,
                    artifacts = mutableListOf(
                        kmpJvmRuntimeVariant.attributes + jarArtifact,
                    )
                ),
            ).prettyPrinted, consumer.multiplatformExtension.jvm().runtimeResolution().prettyPrinted
        )
        assertEquals(
            mapOf<String, ResolvedComponentWithArtifacts>(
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

    // Leave as is, just rename
    // Close KT-77230 since we already have this test and IT is not worth it
    @Test
    fun `uklib resolution - all configurations can resolve direct POM-only JVM dependencies`() {
        val repo = generateMockRepository(
            tmpDir,
            mavenComponents = listOf(
                directMavenComponent()
            )
        )

        val consumer = uklibConsumer {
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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

    // Leave as is, just rename
    @Test
    fun `uklib resolution - all configurations can resolve classified POM dependencies - KT-81467`() {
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

        val consumer = uklibConsumer {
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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

    // Leave as is, just rename
    @Test
    fun `uklib resolution - all configurations can resolve direct Gradle JVM dependencies`() {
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

        val consumer = uklibConsumer {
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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
                mapOf<String, ResolvedComponentWithArtifacts>(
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

    // Leave as is, just rename
    @Test
    fun `uklib resolution - resolvable configuration without attributes prefers JVM variants over fallback - KT-81488`() {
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

        val consumer = uklibConsumer {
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

    private fun <T : Throwable> findMatchingExceptions(
        topLevelException: Throwable,
        targetClass: Class<T>,
    ): Set<T> {
        val exceptionsStack = mutableListOf(topLevelException)
        val walkedExceptions = mutableSetOf<Throwable>()
        val matchingExceptions = mutableSetOf<T>()
        while (exceptionsStack.isNotEmpty()) {
            val current = exceptionsStack.removeLast()
            if (current in walkedExceptions) continue
            walkedExceptions.add(current)
            if (targetClass.isInstance(current)) {
                @Suppress("UNCHECKED_CAST")
                matchingExceptions.add(current as T)
            }
            exceptionsStack.addAll(
                when (current) {
                    is MultiCauseException -> current.causes.mapNotNull { it }
                    else -> listOfNotNull(current.cause)
                }
            )
        }
        return matchingExceptions
    }

    /**
     * FIXME: Figure out a set of tests for AGP dependencies. Take into account:
     * - KMP style AGP publication vs pure AGP library publication. "libraryelements" is only used in pure AGP and "jvm.environment" + "kotlin.platform.type" only in KMP
     * - Flavors and build types
     * - publishLibraryVariantsGroupedByFlavor
     */

    fun `uklib resolution - stdlib-common and other legacy`() {
        // Do we need this?
    }

    fun `uklib resolution - all platform specific configurations can resolve all other platform specific kmp variants`() {
        // Or maybe these should be explicitly unsupported?
    }

    private fun uklibConsumer(
        resolutionStrategy: KmpResolutionStrategy = KmpResolutionStrategy.InterlibraryUklibAndPSMResolution_PreferUklibs,
        code: Project.() -> Unit = {},
    ): Project {
        return buildProjectWithMPP(
            preApplyCode = {
//                when (resolutionStrategy) {
//                    KmpResolutionStrategy.InterlibraryUklibAndPSMResolution_PreferUklibs -> {
//                        setUklibResolutionStrategy(KmpResolutionStrategy.InterlibraryUklibAndPSMResolution_PreferUklibs)
//                    }
//                    KmpResolutionStrategy.StandardKMPResolution -> {}
//                }
                // Test stdlib in a separate test
                enableDefaultStdlibDependency(false)
                enableDefaultJsDomApiDependency(false)
            },
            code = code,
        ).evaluate()
    }

    private val transitiveGradleComponent = GradleMetadataComponent.Component(
        group = "foo",
        module = "transitive",
        version = "1.0",
    )

    private fun transitiveMavenComponent(packaging: String? = null) = MavenComponent(
        transitiveGradleComponent.group, transitiveGradleComponent.module, transitiveGradleComponent.version,
        packaging = packaging,
        dependencies = listOf(),
        true,
    )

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

    private val uklibMock = GradleMetadataComponent.MockVariantFile(
        artifactId = "bar",
        version = "1.0",
        extension = "uklib",
        type = MockVariantType.UklibArchive { temporaryDirectory ->
            setOf(
                UklibFragment(
                    identifier = "iosArm64Main",
                    attributes = setOf("ios_arm64"),
                    file = temporaryDirectory.resolve("iosArm64Main").also {
                        it.createDirectory()
                        it.resolve(".keep").createNewFile()
                    }
                ),
                UklibFragment(
                    identifier = "commonMain",
                    attributes = setOf("ios_arm64", "jvm"),
                    file = temporaryDirectory.resolve("commonMain").also {
                        it.createDirectory()
                        it.resolve(".keep").createNewFile()
                    }
                ),
                UklibFragment(
                    identifier = "jvmMain",
                    attributes = setOf("jvm"),
                    file = temporaryDirectory.resolve("jvmMain").also {
                        it.createDirectory()
                        it.resolve(".keep").createNewFile()
                    }
                ),
            )
        },
    )
    private val uklibApiVariant = Variant(
        name = "uklibApiElements",
        attributes = mapOf(
            "org.gradle.usage" to "kotlin-uklib-api",
            "org.gradle.category" to "library",
            "org.jetbrains.kotlin.uklib" to "true",
        ),
        files = listOf(uklibMock),
        dependencies = listOf()
    )
    private val uklibRuntimeVariant = Variant(
        name = "uklibRuntimeElements",
        attributes = mapOf(
            "org.gradle.usage" to "kotlin-uklib-runtime",
            "org.gradle.category" to "library",
            "org.jetbrains.kotlin.uklib" to "true",
        ),
        files = listOf(uklibMock),
        dependencies = listOf()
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

    private val jsApiVariant = Variant(
        name = "jsApiElements-published",
        attributes = kmpJsApiVariantAttributes,
        files = listOf(jvmJarMock),
        dependencies = listOf()
    )
    private val jsRuntimeVariant = Variant(
        name = "jsRuntimeElements-published",
        attributes = kmpJsRuntimeVariantAttributes,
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

    private val kmpIosX64MetadataJarVariant = kmpIosX64MetadataJarVariant()
    private fun kmpIosX64MetadataJarVariant(dependencies: List<GradleMetadataComponent.Dependency> = listOf()) = Variant(
        name = "iosX64MetadataElements-published",
        attributes = kmpIosX64MetadataVariantAttributes,
        files = listOf(
            GradleMetadataComponent.MockVariantFile(
                artifactId = "bar",
                version = "1.0",
                extension = "jar",
                classifier = "ios_x64",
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

    private val kmpIosX64KlibVariant = Variant(
        name = "iosX64ApiElements-published",
        attributes = kmpIosX64VariantAttributes,
        files = listOf(
            GradleMetadataComponent.MockVariantFile(
                artifactId = "bar",
                version = "1.0",
                extension = "klib",
                classifier = "ios_x64",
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

    private val kmpAndroidApiVariant = Variant(
        name = "androidApiElements-published",
        attributes = kmpAndroidLibraryApiAttributes,
        files = listOf(kmpJvmMock),
        dependencies = listOf()
    )
    private val kmpAndroidRuntimeVariant = Variant(
        name = "androidRuntimeElements-published",
        attributes = kmpAndroidLibraryRuntimeAttributes,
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
