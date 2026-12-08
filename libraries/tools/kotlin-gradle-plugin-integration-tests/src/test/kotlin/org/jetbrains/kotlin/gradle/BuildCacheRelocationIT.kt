/*
 * Copyright 2010-2017 JetBrains s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.jetbrains.kotlin.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.report.BuildReportType
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.test.TestMetadata
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.DisplayName
import java.io.File
import java.nio.file.Path
import kotlin.io.path.*

@MustRunOnChangesInGradle
@DisplayName("Build cache relocation")
class BuildCacheRelocationIT : KGPBaseTest() {

    override val defaultBuildOptions = super.defaultBuildOptions.copy(buildCacheEnabled = true)

    private val localBuildCacheDir get() = workingDir.resolve("remote-jdk-build-cache")

    @TestMetadata("simpleProject")
    @JvmGradlePluginTests
    @DisplayName("works for Kotlin simple project")
    @GradleTest
    fun testRelocationSimpleProject(gradleVersion: GradleVersion) {
        val (firstProject, secondProject) = prepareTestProjects("simpleProject", gradleVersion)

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf(":classes", ":testClasses"),
            listOf(":compileKotlin", ":compileTestKotlin")
        )
    }

    @TestMetadata("kapt/simple")
    @OtherGradlePluginTests
    @DisplayName("works for Kotlin with Kapt simple project")
    @GradleTest
    fun testRelocationSimpleKapt(gradleVersion: GradleVersion) {
        val (firstProject, secondProject) = prepareTestProjects(
            "kapt/simple",
            gradleVersion
        ) {
            it.gradleProperties.append(
                """
                
                kapt.useBuildCache = true
                """.trimIndent()
            )
        }

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf(":classes", ":testClasses"),
            listOf(":kaptKotlin", ":kaptGenerateStubsKotlin", ":compileKotlin", ":compileTestKotlin", ":compileJava")
        )
    }

    @TestMetadata("kotlin-js-dce")
    @JsGradlePluginTests
    @DisplayName("works with JS project")
    @GradleTest
    fun testRelocationKotlinJs(gradleVersion: GradleVersion) {
        val (firstProject, secondProject) = prepareTestProjects(
            "kotlin-js-dce",
            gradleVersion,
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        )

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf("assemble"),
            listOf(
                ":libraryProject:compileKotlinJs",
                ":mainProject:compileKotlinJs",
                ":mainProject:compileProductionExecutableKotlinJs",
                ":mainProject:jsBrowserProductionWebpack"
            )
        )
    }

    @TestMetadata("new-mpp-wasm-wasi-js-test")
    @MppGradlePluginTests
    @DisplayName("works with Wasm project")
    @GradleTest
    fun testRelocationKotlinWasm(gradleVersion: GradleVersion) {
        val (firstProject, secondProject) = prepareTestProjects(
            "new-mpp-wasm-wasi-js-test",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        )

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf("assemble"),
            listOf(
                ":lib:compileKotlinWasmJs",
                ":lib:compileKotlinWasmWasi",
                ":app:compileKotlinWasmJs",
                ":app:compileKotlinWasmWasi",
                ":app:compileProductionExecutableKotlinWasmJs",
                ":app:compileProductionExecutableKotlinWasmWasi",
            )
        )
    }

    @TestMetadata("mpp-wasm-js-browser-nodejs")
    @MppGradlePluginTests
    @DisplayName("works with Wasm Browser project")
    @GradleTest
    fun testRelocationKotlinWasmBrowser(gradleVersion: GradleVersion) {
        val (firstProject, secondProject) = prepareTestProjects(
            "mpp-wasm-js-browser-nodejs",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        )

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf("assemble"),
            listOf(
                ":compileKotlinWasmJs",
                ":compileKotlinWasmJs",
                ":compileProductionExecutableKotlinWasmJs",
                ":wasmJsBrowserProductionWebpack",
            )
        )
    }

    @TestMetadata("new-mpp-lib-with-tests")
    @MppGradlePluginTests
    @DisplayName("works with Multiplatform")
    @GradleTest
    fun testRelocationMultiplatform(gradleVersion: GradleVersion) {
        val (firstProject, secondProject) = prepareTestProjects(
            "new-mpp-lib-with-tests",
            gradleVersion,
            // KT-75899 Support Gradle Project Isolation in KGP JS & Wasm
            buildOptions = defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899(),
        )

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf("build"),
            listOf(
                ":compileCommonMainKotlinMetadata",
                ":compileKotlinJvmWithoutJava",
                ":compileTestKotlinJvmWithoutJava",
                ":compileKotlinJs",
                ":compileTestKotlinJs"
            )
        )
    }

    @TestMetadata("AndroidProject")
    @AndroidGradlePluginTests
    @DisplayName("works with Android project")
    @GradleAndroidTest
    fun testRelocationAndroidProject(
        gradleVersion: GradleVersion,
        agpVersion: String,
        jdkProvider: JdkVersions.ProvidedJdk,
    ) {
        val (firstProject, secondProject) = prepareTestProjects(
            "AndroidProject",
            gradleVersion,
            defaultBuildOptions.copy(androidVersion = agpVersion),
            jdkProvider.location
        )

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf("assembleDebug"),
            listOf(":Lib", ":Android").flatMap { module ->
                listOf("Flavor1", "Flavor2").flatMap { flavor ->
                    listOf("Debug").map { buildType ->
                        "$module:compile$flavor${buildType}Kotlin"
                    }
                }
            },
        )
    }

    @TestMetadata("kapt/android-dagger")
    @AndroidGradlePluginTests
    @DisplayName("Test relocation for Android with dagger project")
    @GradleAndroidTest
    @AndroidTestVersions(maxVersion = TestVersions.AGP.AGP_813)
    fun testRelocationAndroidDagger(
        gradleVersion: GradleVersion,
        agpVersion: String,
        jdkProvider: JdkVersions.ProvidedJdk,
    ) {
        val (firstProject, secondProject) = prepareTestProjects(
            "kapt/android-dagger",
            gradleVersion,
            defaultBuildOptions.copy(androidVersion = agpVersion),
            jdkProvider.location
        ) {
            it.subProject("app").buildGradle.append("\nkapt.useBuildCache = true")
        }

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf("assembleDebug"),
            listOf("Debug").flatMap { buildType ->
                listOf("kapt", "kaptGenerateStubs", "compile").map { kotlinTask ->
                    ":app:$kotlinTask${buildType}Kotlin"
                }
            }
        )
    }

    @TestMetadata("kapt/android-dagger")
    @AndroidGradlePluginTests
    @DisplayName("KT-48617: Kapt ignores empty directories from Android variant")
    @GradleAndroidTest
    @AndroidTestVersions(maxVersion = TestVersions.AGP.AGP_813)
    fun kaptIgnoreEmptyAndroidVariant(
        gradleVersion: GradleVersion,
        agpVersion: String,
        jdkProvider: JdkVersions.ProvidedJdk,
    ) {
        val (firstProject, secondProject) = prepareTestProjects(
            "kapt/android-dagger",
            gradleVersion,
            defaultBuildOptions.copy(androidVersion = agpVersion),
            jdkProvider.location
        ) {
            it.subProject("app").buildGradle.append("\nkapt.useBuildCache = true")
        }

        firstProject.subProject("app").javaSourcesDir()
            .resolve("com/example/dagger/kotlin/fakeempty").createDirectory()

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf("assembleDebug"),
            listOf("Debug").flatMap { buildType ->
                listOf("kapt", "kaptGenerateStubs", "compile").map { kotlinTask ->
                    ":app:$kotlinTask${buildType}Kotlin"
                }
            },
        )
    }

    @TestMetadata("native-build-cache")
    @NativeGradlePluginTests
    @DisplayName("with native project")
    @GradleTest
    fun testRelocationNative(gradleVersion: GradleVersion) {
        val localRepoDir = defaultLocalRepo(gradleVersion)
        val buildOptionsBeforeCaching = defaultBuildOptions.copy(
            nativeOptions = super.defaultBuildOptions.nativeOptions.copy(
                version = TestVersions.Kotlin.STABLE_RELEASE,
                distributionDownloadFromMaven = true
            )
        )
        val (firstProject, secondProject) = prepareTestProjects(
            "native-build-cache",
            gradleVersion,
            buildOptions = buildOptionsBeforeCaching,
            localRepoDir = localRepoDir
        )

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf(":build-cache-lib:publish"),
            listOf(
                ":build-cache-lib:compileKotlinHost",
            )
        )

        checkBuildCacheRelocation(
            firstProject,
            secondProject,
            listOf(":build-cache-app:assemble"),
            listOf(
                ":build-cache-app:compileKotlinHost",
                ":build-cache-app:lib-module:compileKotlinHost",
                ":build-cache-app:linkDebugStaticHost",
                ":build-cache-app:linkDebugSharedHost"
            )
        )
    }

    @TestMetadata("kapt/kaptAvoidance")
    @OtherGradlePluginTests
    @DisplayName("Kapt incremental compilation works with cache")
    @GradleTest
    fun testKaptCachingIncrementalBuildWithoutRelocation(gradleVersion: GradleVersion) {
        project("kapt/kaptAvoidance", gradleVersion) {
            enableLocalBuildCache(localBuildCacheDir)

            checkKaptCachingIncrementalBuild(this, this)
        }
    }

    @TestMetadata("kapt/kaptAvoidance")
    @OtherGradlePluginTests
    @DisplayName("Kapt incremental compilation build does not break relocated build cache")
    @GradleTest
    fun testKaptCachingIncrementalBuildWithRelocation(gradleVersion: GradleVersion) {
        val firstProject = project("kapt/kaptAvoidance", gradleVersion) {
            enableLocalBuildCache(localBuildCacheDir)
        }

        val secondProject = project("kapt/kaptAvoidance", gradleVersion) {
            enableLocalBuildCache(localBuildCacheDir)
        }

        checkKaptCachingIncrementalBuild(firstProject, secondProject)
    }

    private fun prepareTestProjects(
        projectName: String,
        gradleVersion: GradleVersion,
        buildOptions: BuildOptions = defaultBuildOptions,
        buildJdk: File? = null,
        localRepoDir: Path? = null,
        additionalConfiguration: (TestProject) -> Unit = {},
    ): Pair<TestProject, TestProject> {
        val firstProject = project(projectName, gradleVersion, buildOptions, buildJdk = buildJdk, localRepoDir = localRepoDir) {
            enableLocalBuildCache(localBuildCacheDir)
            additionalConfiguration(this)
        }

        val secondProject = project(projectName, gradleVersion, buildOptions, buildJdk = buildJdk, localRepoDir = localRepoDir) {
            enableLocalBuildCache(localBuildCacheDir)
            additionalConfiguration(this)
        }

        return firstProject to secondProject
    }

    private fun checkBuildCacheRelocation(
        firstProject: TestProject,
        secondProject: TestProject,
        tasksToExecute: List<String>,
        cacheableTasks: List<String>,
        additionalAssertions: BuildResult.() -> Unit = {},
    ) {
        firstProject.build(
            *tasksToExecute.toTypedArray(),
        ) {
            assertTasksPackedToCache(*cacheableTasks.toTypedArray())
            additionalAssertions()
        }

        firstProject.build("clean")

        secondProject.build(*tasksToExecute.toTypedArray()) {
            assertTasksFromCache(*cacheableTasks.toTypedArray())
            additionalAssertions()
        }
    }

    private fun checkKaptCachingIncrementalBuild(
        firstProject: TestProject,
        secondProject: TestProject,
    ) {
        val options = defaultBuildOptions.copy(
            kaptOptions = BuildOptions.KaptOptions(
                verbose = true,
                incrementalKapt = true,
                includeCompileClasspath = false
            )
        )

        // First build, should be stored into the build cache:
        firstProject.build("clean", ":app:build", buildOptions = options) {
            assertTasksPackedToCache(":app:kaptGenerateStubsKotlin", ":app:kaptKotlin")
        }

        // A cache hit: a clean build without any changes to the project
        secondProject.build("clean", ":app:build", buildOptions = options) {
            assertTasksFromCache(":app:kaptGenerateStubsKotlin", ":app:kaptKotlin")
        }

        // Make changes to annotated class and check kapt tasks are re-executed
        val appClassKtSourceFile = secondProject.subProject("app").kotlinSourcesDir().resolve("AppClass.kt")
        val appTestClassKtSourceFile = secondProject.subProject("app").kotlinSourcesDir("test").resolve("AppClassTest.kt")
        appClassKtSourceFile.modify {
            it.replace("val testVal: String = \"text\"", "val testVal: Int = 1")
        }
        appTestClassKtSourceFile.modify {
            it.replace("appClass.testVal, \"text\"", "appClass.testVal, 1")
        }
        secondProject.build("build", buildOptions = options) {
            assertTasksExecutedNotFromCache(":app:kaptGenerateStubsKotlin", ":app:kaptKotlin")
        }

        // Revert changes and check kapt tasks are from cache
        appClassKtSourceFile.modify {
            it.replace("val testVal: Int = 1", "val testVal: String = \"text\"")
        }
        appTestClassKtSourceFile.modify {
            it.replace("appClass.testVal, 1", "appClass.testVal, \"text\"")
        }
        secondProject.build("clean", "build", buildOptions = options) {
            assertTasksFromCache(":app:kaptGenerateStubsKotlin", ":app:kaptKotlin")
        }
    }

    @TestMetadata("buildCacheSimple")
    @JvmGradlePluginTests
    @DisplayName("Kotlin incremental compilation should work correctly after cache hint")
    @GradleTest
    fun testKotlinIncrementalCompilationAfterCacheHit(gradleVersion: GradleVersion) {
        checkKotlinIncrementalCompilationAfterCacheHit(gradleVersion)
    }

    @TestMetadata("buildCacheSimple")
    @JvmGradlePluginTests
    @DisplayName("test custom source set and build directory located outside project directory") // Regression test for KT-61852 and KT-58547
    @GradleTest
    fun testCustomSourceSetAndBuildDirectory(gradleVersion: GradleVersion) {
        val projects = mutableListOf<TestProject>()

        checkKotlinIncrementalCompilationAfterCacheHit(
            gradleVersion,
            buildOptions = defaultBuildOptions.copy(useDaemonFallbackStrategy = false)
        ) { project ->
            project.projectPath.toFile().resolve("../SOURCE_SET_OUTSIDE_PROJECT/src/main/kotlin").let {
                it.mkdirs()
                it.resolve("SomeClass.kt").createNewFile()
            }
            project.buildGradle.append("sourceSets { main.java.srcDirs += \"../SOURCE_SET_OUTSIDE_PROJECT/src/main/kotlin\" }")
            project.buildGradle.append("buildDir = \"../BUILD_DIR_OUTSIDE_PROJECT\"")

            projects.add(project)
        }

        // Also check that output files do not contain non-relocatable paths
        val projectPath = projects.first().projectPath
        val outputFilesContainingNonRelocatablePaths =
            projectPath.resolve("../BUILD_DIR_OUTSIDE_PROJECT/kotlin/compileKotlin").walk().filter {
                // Use readText() even for binary files as we don't have a better way for now
                it.isRegularFile() && it.readText().let { text ->
                    text.contains(projectPath.parent.name) || text.contains("BUILD_DIR_OUTSIDE_PROJECT")
                }
            }.toList()
        assert(outputFilesContainingNonRelocatablePaths.isEmpty()) {
            "The following output files contain non-relocatable paths:\n" + outputFilesContainingNonRelocatablePaths.joinToString("\n")
        }
    }

    private fun checkKotlinIncrementalCompilationAfterCacheHit(
        gradleVersion: GradleVersion,
        buildOptions: BuildOptions = defaultBuildOptions,
        configureProject: (TestProject) -> Unit = {},
    ) {
        val (firstProject, secondProject) =
            prepareTestProjects("buildCacheSimple", gradleVersion, buildOptions.copy(buildReport = listOf(BuildReportType.FILE)), buildJdk = null) {
                configureProject(it)
            }

        // Build the first project -- It should be a cache miss
        firstProject.build(":compileKotlin") {
            assertTasksPackedToCache(":compileKotlin")
        }

        // Build the second project -- It should be a cache hit
        secondProject.build(":compileKotlin") {
            assertTasksFromCache(":compileKotlin")
        }

        // Make a change to the second project and build again -- Compilation should be incremental
        secondProject.kotlinSourcesDir().resolve("foo.kt").modify {
            it.replace("Int = 1", "String = \"abc\"")
        }
        secondProject.build("assemble") {
            assertIncrementalCompilationInBuildReport(listOf("src/main/kotlin/foo.kt", "src/main/kotlin/fooUsage.kt").toPaths())
        }
    }
}
