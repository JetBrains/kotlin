/*
 * Copyright 2010-2023 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.android.externalAndroidTarget

import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.kotlin
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.cli.common.arguments.*
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.KOTLIN_VERSION
import org.jetbrains.kotlin.gradle.dsl.ParcelizeExtension
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.assertMatches
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.binaryCoordinates
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.dependsOnDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.tcs.friendSourceDependency
import org.jetbrains.kotlin.gradle.idea.testFixtures.utils.*
import org.jetbrains.kotlin.gradle.plugin.AndroidGradlePluginVersion
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testbase.include
import org.jetbrains.kotlin.gradle.util.resolveIdeDependencies
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInCompilerPlugins
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.io.path.moveTo
import kotlin.io.path.readText
import kotlin.test.fail

// We are using the latest available AGP in this test suite as a max version
// to ensure AGP and MPP integration is not broken.
// This integration allows AGP to configure android target in MPP.
@AndroidTestVersions(
    maxVersion = TestVersions.AGP.AGP_813,
    additionalVersions = [
        TestVersions.AGP.AGP_88,
        TestVersions.AGP.AGP_89,
        TestVersions.AGP.AGP_810,
        TestVersions.AGP.AGP_811,
        TestVersions.AGP.AGP_812,
    ],
)
@AndroidGradlePluginTests
@MustRunOnChangesInGradle
class ExternalAndroidTargetIT : KGPBaseTest() {

    // Uses `com.android.kotlin.multiplatform.library`, requires AGP new DSL.
    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.copy(enableLegacyAgpDsl = false)

    @TestMetadata("externalAndroidTarget-simple")
    @GradleAndroidTest
    fun `test - simple project - build`(
        gradleVersion: GradleVersion,
        androidVersion: String,
        jdkVersion: JdkVersions.ProvidedJdk,
    ) {
        project(
            "externalAndroidTarget-simple",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(androidVersion = androidVersion),
            buildJdk = jdkVersion.location
        ) {
            modifyProjectForAGPVersion(androidVersion)

            build("assemble") {
                assertTasksExecuted(":bundleAndroidMainAar")
                assertFileInProjectExists("build/outputs/aar/externalAndroidTarget-simple.aar")
            }
        }
    }

    @TestMetadata("externalAndroidTarget-simple")
    @GradleAndroidTest
    fun `test - simple project - testOnJvm`(
        gradleVersion: GradleVersion, androidVersion: String, jdkVersion: JdkVersions.ProvidedJdk,
    ) {
        project(
            "externalAndroidTarget-simple",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(androidVersion = androidVersion),
            buildJdk = jdkVersion.location
        ) {
            modifyProjectForAGPVersion(androidVersion)

            // Use different task name based on the AGP version
            val agpVersion = TestVersions.AgpCompatibilityMatrix.fromVersion(androidVersion)
            val taskName = when {
                agpVersion >= TestVersions.AgpCompatibilityMatrix.AGP_88 -> "testAndroidHostTest"
                else -> "testAndroidTestOnJvm"
            }

            build(taskName, forwardBuildOutput = true) {
                // Check for different output text based on the AGP version
                when {
                    agpVersion >= TestVersions.AgpCompatibilityMatrix.AGP_88 ->
                        assertOutputContains("AndroidHostTest")
                    else ->
                        assertOutputContains("AndroidTestOnJvm")
                }
                assertOutputContains("useCommonMain: CommonMain")
            }
        }
    }

    @TestMetadata("externalAndroidTarget-simple")
    @GradleAndroidTest
    fun `test - simple project - ide dependency resolution`(
        gradleVersion: GradleVersion, androidVersion: String, jdkVersion: JdkVersions.ProvidedJdk,
    ) {
        project(
            "externalAndroidTarget-simple",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(androidVersion = androidVersion),
            buildJdk = jdkVersion.location,
        ) {
            modifyProjectForAGPVersion(androidVersion)
            resolveIdeDependencies { dependencies ->
                dependencies["androidMain"].assertMatches(
                    kotlinStdlibDependencies,
                    jetbrainsAnnotationDependencies,
                    dependsOnDependency(":/commonMain")
                )

                // Use different source set name based on the AGP version
                val agpVersion = TestVersions.AgpCompatibilityMatrix.fromVersion(androidVersion)
                val sourceSetName = when {
                    agpVersion >= TestVersions.AgpCompatibilityMatrix.AGP_88 -> "androidHostTest"
                    else -> "androidTestOnJvm"
                }

                dependencies[sourceSetName].assertMatches(
                    kotlinStdlibDependencies,
                    jetbrainsAnnotationDependencies,
                    dependsOnDependency(":/commonTest"),
                    binaryCoordinates("junit:junit:4.13.2"),
                    binaryCoordinates("org.hamcrest:hamcrest-core:1.3"),
                    friendSourceDependency(":/commonMain"),
                    friendSourceDependency(":/androidMain"),
                )
            }
        }
    }

    @TestMetadata("externalAndroidTarget-project2project")
    @GradleAndroidTest
    fun `test - simple project - pom dependencies rewritten`(
        gradleVersion: GradleVersion, androidVersion: String, jdkVersion: JdkVersions.ProvidedJdk, @TempDir localRepoDir: Path,
    ) {
        val lowestAGPVersion = AndroidGradlePluginVersion(TestVersions.AGP.AGP_810)
        val currentAGPVersion = AndroidGradlePluginVersion(androidVersion)
        val buildOptions = if (currentAGPVersion < lowestAGPVersion) {
            // https://issuetracker.google.com/issues/389951197
            defaultBuildOptions.disableIsolatedProjects()
        } else {
            defaultBuildOptions
        }
        project(
            "externalAndroidTarget-project2project",
            gradleVersion,
            buildOptions = buildOptions
                .copy(androidVersion = androidVersion),
            buildJdk = jdkVersion.location,
            localRepoDir = localRepoDir
        ) {
            modifyProjectForAGPVersion(androidVersion)

            build("publish") {
                val pomFile = localRepoDir.resolve("app/app-android/1.0/app-android-1.0.pom")
                assertFileExists(pomFile)

                fun String.removeWhiteSpaces() = replace("\\s+".toRegex(), "")
                val pomText = pomFile.readText()
                val expectedDependency = """
                    <dependency>
                      <groupId>sample</groupId>
                      <artifactId>tcs-android</artifactId>
                      <version>2.0</version>
                      <scope>compile</scope>
                    </dependency>
                """.trimIndent()

                if (expectedDependency.removeWhiteSpaces() !in pomText.removeWhiteSpaces())
                    fail("Expected to find\n$expectedDependency\nIn POM file\n$pomText")
            }
        }
    }

    @TestMetadata("android-multiplatorm-library-with-parcelize")
    @AndroidTestVersions(minVersion = TestVersions.AGP.AGP_811)
    @GradleAndroidTest
    @MustRunOnChangesInCompilerPlugins
    fun `KT-81249 - works with parcelize`(
        gradleVersion: GradleVersion, androidVersion: String, jdkVersion: JdkVersions.ProvidedJdk,
    ) {
        project(
            "android-multiplatorm-library-with-parcelize",
            gradleVersion,
            buildOptions = defaultBuildOptions
                .copy(androidVersion = androidVersion)
                .copy(compilerArgumentsLogLevel = "warning")
                .disableBuildCache(TEST_READS_TASK_OUTPUT),
            buildJdk = jdkVersion.location,
        ) {
            build("assemble") {
                val parcelizeJar = "kotlin-parcelize-compiler-$KOTLIN_VERSION.jar"

                assertTasksExecuted(":compileAndroidMain")
                @Suppress("DEPRECATION")
                val compileAndroidArguments = extractTaskCompilerArguments<K2JVMCompilerArguments>(":compileAndroidMain")
                if (compileAndroidArguments.pluginClasspaths.orEmpty().none { File(it).name == parcelizeJar }) {
                    fail("Expected '$parcelizeJar' to be passed as a plugin classpath to the Kotlin compiler for :compileAndroidMain")
                }

                assertTasksExecuted(":compileKotlinJvm")
                @Suppress("DEPRECATION")
                val compileJvmArguments = extractTaskCompilerArguments<K2JVMCompilerArguments>(":compileKotlinJvm")
                if (compileJvmArguments.pluginClasspaths.orEmpty().any { File(it).name == parcelizeJar }) {
                    fail("Expected '$parcelizeJar' to NOT be passed as a plugin classpath to the Kotlin compiler for :compileKotlinJvm")
                }
            }
        }
    }

    @TestMetadata("android-multiplatorm-library-with-parcelize")
    @AndroidTestVersions(minVersion = TestVersions.AGP.AGP_811)
    @GradleAndroidTest
    @MustRunOnChangesInCompilerPlugins
    fun `parcelize runtime annotations are available in commonMain`(
        gradleVersion: GradleVersion, androidVersion: String, jdkVersion: JdkVersions.ProvidedJdk,
    ) {
        project(
            "android-multiplatorm-library-with-parcelize",
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(androidVersion = androidVersion),
            buildJdk = jdkVersion.location,
        ) {
            kotlinSourcesDir("commonMain").source("com/example/shared/model/CommonParcelized.kt") {
                """
                    package com.example.shared.model

                    import com.example.shared.Parcelable
                    import kotlinx.parcelize.DataClass
                    import kotlinx.parcelize.Experimental
                    import kotlinx.parcelize.IgnoredOnParcel
                    import kotlinx.parcelize.Parcelize
                    import kotlinx.parcelize.RawValue

                    @OptIn(Experimental::class)
                    @Parcelize
                    data class CommonParcelized(
                        val rawValue: @RawValue Any? = null,
                        val nested: @DataClass Nested = Nested(),
                    ) : Parcelable {
                        @IgnoredOnParcel
                        val ignored: String
                            get() = "ignored"
                    }

                    data class Nested(val value: String = "")
                """.trimIndent()
            }

            build("assemble") {
                assertTasksExecuted(":compileAndroidMain", ":compileKotlinJvm")
            }
        }
    }

    @AndroidTestVersions(minVersion = TestVersions.AGP.AGP_811)
    @GradleAndroidTest
    @MustRunOnChangesInCompilerPlugins
    fun `parcelize implicitlyAddParcelableSupertype makes common classes Parcelable on Android and for consumers`(
        gradleVersion: GradleVersion, androidVersion: String, jdkVersion: JdkVersions.ProvidedJdk,
    ) {
        // `js()` makes `commonMain` a source set with a metadata compilation.
        val library = externalAndroidLibraryProject(
            gradleVersion,
            androidVersion,
            jdkVersion,
            namespace = "org.jetbrains.sample.library",
            additionalPlugins = { kotlin("plugin.parcelize") },
        ) {
            buildScriptInjection {
                @OptIn(ExperimentalKotlinGradlePluginApi::class)
                project.extensions.getByType<ParcelizeExtension>().implicitlyAddParcelableSupertype.set(true)
                kotlinMultiplatform.apply {
                    jvm()
                    js()
                    sourceSets.getByName("commonMain").compileSource(
                        """
                        package library

                        import kotlinx.parcelize.Parcelize

                        @Parcelize
                        class CommonParcelized(val id: Int)
                        """.trimIndent()
                    )
                    sourceSets.getByName("androidMain").compileSource(
                        """
                        package library

                        val parcelable: android.os.Parcelable = CommonParcelized(1)
                        """.trimIndent()
                    )
                }
            }
        }

        // The consumer does not apply the Parcelize plugin. It sees the supertypes of the library classes only through
        // the dependencies that the library exposes as `api`.
        externalAndroidLibraryProject(
            gradleVersion,
            androidVersion,
            jdkVersion,
            namespace = "org.jetbrains.sample.consumer",
        ) {
            buildScriptInjection {
                kotlinMultiplatform.sourceSets.getByName("androidMain").apply {
                    dependencies {
                        implementation(project(":library"))
                    }
                    compileSource(
                        """
                        package consumer

                        val parcelable: android.os.Parcelable = library.CommonParcelized(1)
                        """.trimIndent()
                    )
                }
            }
        }.apply {
            include(library, "library")

            build(":library:compileCommonMainKotlinMetadata", ":library:compileKotlinJvm", ":compileAndroidMain") {
                assertTasksExecuted(
                    ":library:compileCommonMainKotlinMetadata",
                    ":library:compileKotlinJvm",
                    ":library:compileAndroidMain",
                    ":compileAndroidMain",
                )
            }
        }
    }

    @GradleAndroidTest
    @AndroidTestVersions(minVersion = TestVersions.AGP.AGP_90)
    fun `KT-81060_transform_metadata_dependencies_doesnt_fail_on_configuration_cache_deserialization`(
        gradleVersion: GradleVersion, androidVersion: String, jdkVersion: JdkVersions.ProvidedJdk,
    ) {

        // value source is always executed even with Configuration Cache
        abstract class ClassLoaderHashCode : ValueSource<String, ValueSourceParameters.None> {
            override fun obtain(): String {
                val hash = this.javaClass.classLoader.hashCode()
                println("ClassLoader hash code: #$hash.")
                return """¯\_(ツ)_/¯""" // returned string shouldn't change to not invalidate the configuration cache
            }
        }

        val testProject = project(
            "kt-81060_agp_configuration_cache_class_not_found",
            gradleVersion,
            buildOptions = defaultBuildOptions
                .copy(androidVersion = androidVersion)
                .enableIsolatedProjects(),
            buildJdk = jdkVersion.location,
        ) {
            subProject("composeShared").buildScriptInjection {
                val vs = project.providers.of(ClassLoaderHashCode::class.java) {}
                // this will make value source part of Configuration Cache key -> it will be always executed
                vs.get()
            }
        }

        var hashCode = ""
        testProject.build(":composeShared:transformCommonMainDependenciesMetadata", "--dry-run") {
            hashCode = output.substringAfter("ClassLoader hash code: #").substringBefore(".")
            assertConfigurationCacheStored()
        }

        // This drops previous project Class Loader from cache
        project("empty", gradleVersion) {
            build("help")
            build("help")
        }

        testProject.build(":composeShared:transformCommonMainDependenciesMetadata", "--dry-run") {
            val newHashCode = output.substringAfter("ClassLoader hash code: #").substringBefore(".")
            if (hashCode == newHashCode) {
                fail("ClassLoader hash code is not changed. It seems that Gradle Daemon didn't drop the Classloader Cache, and Heuristic didn't work. Please find another way to verify this issue.")
            }
            assertConfigurationCacheReused()
        }
    }

    private fun TestProject.modifyProjectForAGPVersion(androidVersion: String) {
        val agpVersion = TestVersions.AgpCompatibilityMatrix.fromVersion(androidVersion)
        buildGradleKts.modify {
            val withAndroidTestMethod = when {
                agpVersion >= TestVersions.AgpCompatibilityMatrix.AGP_88 -> "withHostTest {}"
                else -> "withAndroidTestOnJvm {}"
            }
            val androidTestSourceSetName = when {
                agpVersion >= TestVersions.AgpCompatibilityMatrix.AGP_88 -> "androidHostTest"
                else -> "androidTestOnJvm"
            }
            it.replace("<host-test-dsl>", withAndroidTestMethod)
                .replace("<host-test-source-set-name>", androidTestSourceSetName)
        }

        if (agpVersion >= TestVersions.AgpCompatibilityMatrix.AGP_88) {
            projectPath.resolve("src/androidTestOnJvm")
                .moveTo(projectPath.resolve("src/androidHostTest"))
        }
    }
}
