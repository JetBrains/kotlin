/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.archive

import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinBinaryDependency
import org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinResolvedBinaryDependency
import org.jetbrains.kotlin.gradle.idea.tcs.extras.sourcesClasspath
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.IdeaKotlinDependencyMatcher
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.anyDependsOnDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.assertMatches
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.binaryCoordinates
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.withResolvedSourcesFile
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.withResolvedSourcesFiles
import org.jetbrains.kotlin.gradle.idea.testFixtures.utils.jetbrainsAnnotationDependencies
import org.jetbrains.kotlin.gradle.idea.testFixtures.utils.kotlinNativeDistributionDependencies
import org.jetbrains.kotlin.gradle.idea.testFixtures.utils.kotlinStdlibDependencies
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.PublishedProject
import org.jetbrains.kotlin.gradle.testbase.addPublishedProjectToRepositories
import org.jetbrains.kotlin.gradle.testbase.applyMultiplatform
import org.jetbrains.kotlin.gradle.testbase.publish
import org.jetbrains.kotlin.gradle.util.IdeaKotlinDependenciesContainer
import org.jetbrains.kotlin.gradle.util.resolveIdeDependencies
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import kotlin.test.fail

@MppGradlePluginTests
@MustRunOnChangesInGradle
@DisplayName("IDE dependency resolution of a project published in the Kotlin Archive format")
class KotlinArchiveIdeDependencyResolutionIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions
            .disableIsolatedProjectsBecauseOfJsAndWasmKT75899()

    @GradleTest
    fun ideDependencyResolutionTest(gradleVersion: GradleVersion) {
        val publishedProject = kotlinArchiveProducer(gradleVersion).publish()
        val consumer = kotlinArchiveConsumer(gradleVersion, publishedProject)

        consumer.resolveIdeDependencies { dependencies ->
            dependencies.assertResolvedDependenciesOnly()
            dependencies.assertNoKotlinArchiveOnClasspath()

            expectedDependencies(publishedProject).forEach { (sourceSetName, expected) ->
                dependencies[sourceSetName].assertMatches(expected)
            }
        }
    }

    private fun expectedDependencies(publishedProject: PublishedProject): Map<String, List<Any>> = with(publishedProject) {
        mapOf(
            "commonMain" to listOf(
                kotlinStdlibDependencies,
                metadataDependency("commonMain"),
            ),
            "nativeMain" to listOf(
                kotlinNativeDistributionDependencies,
                metadataDependency("commonMain"),
                metadataDependency("nativeMain"),
                anyDependsOnDependency(),
            ),
            "appleMain" to listOf(
                kotlinNativeDistributionDependencies,
                metadataDependency("commonMain"),
                metadataDependency("nativeMain"),
                metadataDependency("appleMain"),
                anyDependsOnDependency(),
            ),
            "linuxMain" to listOf(
                kotlinNativeDistributionDependencies,
                metadataDependency("commonMain"),
                metadataDependency("nativeMain"),
                metadataDependency("linuxMain"),
                anyDependsOnDependency(),
            ),
            "webMain" to listOf(
                kotlinStdlibDependencies,
                metadataDependency("commonMain"),
                metadataDependency("webMain"),
                anyDependsOnDependency(),
            ),
            "linuxX64Main" to listOf(
                kotlinNativeDistributionDependencies,
                platformDependency("linuxx64"),
                anyDependsOnDependency(),
            ),
            "linuxArm64Main" to listOf(
                kotlinNativeDistributionDependencies,
                platformDependency("linuxarm64"),
                anyDependsOnDependency(),
            ),
            "iosArm64Main" to listOf(
                kotlinNativeDistributionDependencies,
                platformDependency("iosarm64"),
                anyDependsOnDependency(),
            ),
            "macosArm64Main" to listOf(
                kotlinNativeDistributionDependencies,
                platformDependency("macosarm64"),
                anyDependsOnDependency(),
            ),
            "jsMain" to listOf(
                kotlinStdlibDependencies,
                binaryCoordinates(Regex(".*kotlin-dom-api-compat.*")),
                platformDependency("js"),
                anyDependsOnDependency(),
            ),
            "wasmJsMain" to listOf(
                kotlinStdlibDependencies,
                platformDependency("wasm-js"),
                anyDependsOnDependency(),
            ),
            "jvmMain" to listOf(
                kotlinStdlibDependencies,
                jetbrainsAnnotationDependencies,
                binaryCoordinates("$group:$name-jvm:$version")
                    .withResolvedSourcesFile("$name-jvm-$version-sources.jar"),
                anyDependsOnDependency(),
            ),
        )
    }

    /**
     * In fact, that coordinates don't correspond to maven coordinates.
     *
     * They are synthetic ones computed by [org.jetbrains.kotlin.gradle.idea.tcs.IdeaKotlinBinaryCoordinates.displayString]
     *    - For platform dependency, capability becomes part of "coordinates", so we see target name in it.
     *    - For metadata dependency, sourceSet name becomes part of "coordinates".
     *
     * Also, their sources are resolved by two mechanisms, resulting in different names:
     *   - [org.jetbrains.kotlin.gradle.plugin.ide.dependencyResolvers.IdeSourcesVariantsResolver] is aware of Gradle
     *     variants and resolves into the Gradle caches, who use name from Gradle metadata for file name
     *   - [org.jetbrains.kotlin.gradle.plugin.ide.dependencyResolvers.IdeArtifactResolutionQuerySourcesResolver] uses
     *     .m2 directory under the hood, which uses url name as file name
     *
     * A metadata dependency is resolved by both of them, so it ends up with both names of the same file.
     *
     * Having two different names is fine, as content of these files is identical.
     */
    private fun PublishedProject.platformDependency(targetName: String): IdeaKotlinDependencyMatcher =
        binaryCoordinates("$group:$name-$targetName:$version")
            .withResolvedSourcesFile("${name}-kotlin-${version}-sources.jar")

    private fun PublishedProject.metadataDependency(producerSourceSetName: String): IdeaKotlinDependencyMatcher =
        binaryCoordinates("$group:$name:$producerSourceSetName:$version")
            .withResolvedSourcesFiles("${name}-kotlin-${version}-sources.jar", "${name}-${version}-sources.jar")

    private fun IdeaKotlinDependenciesContainer.assertNoKotlinArchiveOnClasspath() {
        val archiveFiles = values.flatten()
            .filterIsInstance<IdeaKotlinResolvedBinaryDependency>()
            .flatMap { dependency -> dependency.classpath }
            .filter { file -> file.name.endsWith(".kar") || file.name.endsWith(".kar.xz") }
        if (archiveFiles.isNotEmpty()) fail("Kotlin Archive files on the IDE classpath: $archiveFiles")
    }

    private fun kotlinArchiveConsumer(
        gradleVersion: GradleVersion,
        publishedProject: PublishedProject,
    ): TestProject = project("empty", gradleVersion) {
        plugins { kotlin("multiplatform") }
        addPublishedProjectToRepositories(publishedProject)
        settingsBuildScriptInjection {
            settings.rootProject.name = "consumer"
        }
        buildScriptInjection {
            project.applyMultiplatform {
                kotlinArchiveTargets()

                sourceSets.commonMain.dependencies {
                    implementation(publishedProject.rootCoordinate)
                }
            }
        }
    }
}
