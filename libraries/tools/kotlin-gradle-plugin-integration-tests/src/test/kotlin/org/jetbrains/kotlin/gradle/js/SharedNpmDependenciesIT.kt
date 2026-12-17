/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    DelicateKotlinGradlePluginApi::class,
    ExperimentalKotlinGradlePluginApi::class,
    ExperimentalNodeJsToolchainDsl::class,
    ExperimentalNpmDependencyManagementDsl::class,
    ExperimentalWasmDsl::class,
)

package org.jetbrains.kotlin.gradle.js

import kotlinx.serialization.json.Json
import org.gradle.api.attributes.Attribute
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.kotlin
import org.gradle.kotlin.dsl.withType
import org.gradle.util.GradleVersion
import org.jetbrains.kotlin.gradle.*
import org.jetbrains.kotlin.gradle.dsl.npm.NpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.NpmLockFileMismatchReport
import org.jetbrains.kotlin.gradle.dsl.npm.SharedNpmDependenciesMode
import org.jetbrains.kotlin.gradle.dsl.npm.internal.KotlinSharedNpmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsVersion
import org.jetbrains.kotlin.gradle.ecosystem.KotlinEcosystemExtension
import org.jetbrains.kotlin.gradle.plugin.diagnostics.KotlinToolingDiagnostics
import org.jetbrains.kotlin.gradle.targets.js.NpmVersions
import org.jetbrains.kotlin.gradle.targets.js.npm.LockCopyTask
import org.jetbrains.kotlin.gradle.targets.js.npm.LockStoreTask
import org.jetbrains.kotlin.gradle.targets.js.npm.PackageJson
import org.jetbrains.kotlin.gradle.targets.js.npm.fromSrcPackageJson
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.*
import org.jetbrains.kotlin.gradle.testbase.*
import org.jetbrains.kotlin.gradle.testing.js.PackageLockJson
import org.jetbrains.kotlin.internal.KgpBuildConstants
import org.jetbrains.kotlin.testFederation.MustRunOnChangesInGradle
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DisplayName
import java.io.File
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.*
import kotlin.test.assertEquals
import kotlin.test.assertNull

@JsGradlePluginTests
@MustRunOnChangesInGradle
class SharedNpmDependenciesIT : KGPBaseTest() {

    override val defaultBuildOptions: BuildOptions
        get() = super.defaultBuildOptions.disableIsolatedProjectsBecauseOfJsAndWasmKT75899()

    private val versions = NpmVersions()

    private val karmaTools = mapOf(
        versions.karma.name to versions.karma.version,
        versions.webpack.name to versions.webpack.version,
    )

    private val mochaTools = mapOf(
        versions.mocha.name to versions.mocha.version,
    )

    private val nodeJsToolchainDownload = "-Pkotlin.js.nodeJsToolchainMode=download"

    @DisplayName("Shared npm projects contain a package.json per compilation of the declared JS and WasmJS projects")
    @GradleTest
    fun testSharedNpmProjectContent(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            applyKotlinEcosystemSettingsPlugin()
            plugins {
                kotlin("multiplatform").apply(false)
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-a") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                        sourceSets.getByName("jsMain").dependencies {
                            npm("is-even", "1.0.0")
                            implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.6.0")
                        }
                    }
                }
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-b") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { browser() }
                        wasmJs { browser() }
                        sourceSets.getByName("commonMain").dependencies {
                            npm("cowsay", "9.9.9")
                        }
                        sourceSets.getByName("jsMain").dependencies {
                            implementation(project(":lib-a"))
                        }
                    }
                }
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-web") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { browser() }
                        sourceSets.getByName("jsMain").dependencies {
                            implementation(project(":lib-b"))
                        }
                    }
                }
            }

            val libADependencies = mapOf(
                "is-even" to "1.0.0",
                "@js-joda/core" to "3.2.0",
                "format-util" to "^1.0.5",
            )
            val libBJsDependencies = mapOf("cowsay" to "9.9.9") + libADependencies
            val libBWasmDependencies = mapOf("cowsay" to "9.9.9")
            val libWebDependencies = libBJsDependencies

            build("kotlinJsSetupSharedNpmProject", "kotlinWasmJsSetupSharedNpmProject") {
                assertTasksExecuted(
                    ":lib-a:jsNpmDependenciesReport",
                    ":lib-a:jsTestNpmDependenciesReport",
                    ":lib-b:jsNpmDependenciesReport",
                    ":lib-b:jsTestNpmDependenciesReport",
                    ":lib-b:wasmJsNpmDependenciesReport",
                    ":lib-b:wasmJsTestNpmDependenciesReport",
                    ":lib-web:jsNpmDependenciesReport",
                    ":lib-web:jsTestNpmDependenciesReport",
                )
                assertTasksAreNotInTaskGraph(
                    ":lib-a:compileKotlinJs",
                    ":lib-b:compileKotlinJs",
                    ":lib-b:compileKotlinWasmJs",
                    ":lib-web:compileKotlinJs",
                )

                val js = projectPath.resolve("build/js/shared-npm-project")
                val wasm = projectPath.resolve("build/wasmJs/shared-npm-project")

                assertRootPackageJson(
                    js.resolve("package.json"),
                    workspaces = listOf(
                        "packages/emptyKts-lib-a",
                        "packages/emptyKts-lib-a-test",
                        "packages/emptyKts-lib-b",
                        "packages/emptyKts-lib-b-test",
                        "packages/emptyKts-lib-web",
                        "packages/emptyKts-lib-web-test",
                    ),
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-a/package.json"),
                    name = "emptyKts-lib-a",
                    dependencies = libADependencies,
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-a-test/package.json"),
                    name = "emptyKts-lib-a-test",
                    dependencies = libADependencies,
                    requiredDevDependencies = mochaTools,
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-b/package.json"),
                    name = "emptyKts-lib-b",
                    dependencies = libBJsDependencies,
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-b-test/package.json"),
                    name = "emptyKts-lib-b-test",
                    dependencies = libBJsDependencies,
                    requiredDevDependencies = karmaTools,
                )

                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-web/package.json"),
                    name = "emptyKts-lib-web",
                    dependencies = libWebDependencies,
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-web-test/package.json"),
                    name = "emptyKts-lib-web-test",
                    dependencies = libWebDependencies,
                    requiredDevDependencies = karmaTools,
                )

                assertRootPackageJson(
                    wasm.resolve("package.json"),
                    workspaces = listOf("packages/emptyKts-lib-b", "packages/emptyKts-lib-b-test"),
                )
                assertWorkspacePackageJson(
                    wasm.resolve("packages/emptyKts-lib-b/package.json"),
                    name = "emptyKts-lib-b",
                    dependencies = libBWasmDependencies,
                )
                assertWorkspacePackageJson(
                    wasm.resolve("packages/emptyKts-lib-b-test/package.json"),
                    name = "emptyKts-lib-b-test",
                    dependencies = libBWasmDependencies,
                    requiredDevDependencies = karmaTools,
                )
            }

            build("kotlinJsSetupSharedNpmProject", "kotlinWasmJsSetupSharedNpmProject") {
                assertConfigurationCacheReused()
                assertTasksUpToDate(
                    ":lib-a:jsNpmDependenciesReport",
                    ":lib-a:jsTestNpmDependenciesReport",
                    ":lib-b:jsNpmDependenciesReport",
                    ":lib-b:jsTestNpmDependenciesReport",
                    ":lib-b:wasmJsNpmDependenciesReport",
                    ":lib-b:wasmJsTestNpmDependenciesReport",
                    ":lib-web:jsNpmDependenciesReport",
                    ":lib-web:jsTestNpmDependenciesReport",
                    ":kotlinJsSetupSharedNpmProject",
                    ":kotlinWasmJsSetupSharedNpmProject",
                )
            }
        }
    }

    @DisplayName("KT-90085 - npm dependency report of a dependent project picks up npm changes of its dependency project")
    @GradleTest
    fun testNpmDependenciesReportPicksUpDependencyNpmChanges(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            applyKotlinEcosystemSettingsPlugin()
            plugins {
                kotlin("multiplatform").apply(false)
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-a") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                        sourceSets.getByName("jsMain").dependencies {
                            npm("is-even", "1.0.0")
                            if (project.hasProperty("addLeftPad")) {
                                npm("left-pad", "1.3.0")
                            }
                        }
                    }
                }
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-b") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                        sourceSets.getByName("jsMain").dependencies {
                            implementation(project(":lib-a"))
                        }
                    }
                }
            }

            fun TestProject.libBNpmDependenciesReport(): NpmDependencyReport =
                projectPath.resolve("lib-b/build/kotlin-npm/js/npm-dep-reports/emptyKts-lib-b/npm-dep-report.json").toFile()
                    .let { readNpmDependencyReport(it) }

            build(":lib-b:jsNpmDependenciesReport") {
                assertTasksExecuted(":lib-a:jsNpmDependenciesReport")
                assertNull(libBNpmDependenciesReport().dependencies["left-pad"])
            }

            build(":lib-b:jsNpmDependenciesReport", "-PaddLeftPad=true") {
                assertTasksExecuted(":lib-a:jsNpmDependenciesReport")
                assertEquals("1.3.0", libBNpmDependenciesReport().dependencies["left-pad"])
            }

            build(":lib-b:jsNpmDependenciesReport", "-PaddLeftPad=true") {
                assertTasksUpToDate(":lib-a:jsNpmDependenciesReport", ":lib-b:jsNpmDependenciesReport")
            }
        }
    }

    @DisplayName("Test compilation depending on a project that depends on the main compilation has no circular npm dependency report")
    @GradleTest
    fun testNoCircularNpmDependenciesReportBetweenTestAndMainCompilations(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            applyKotlinEcosystemSettingsPlugin()
            plugins {
                kotlin("multiplatform").apply(false)
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "core") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                        sourceSets.getByName("jsMain").dependencies {
                            npm("is-even", "1.0.0")
                        }
                        sourceSets.getByName("jsTest").dependencies {
                            implementation(project(":test-utils"))
                        }
                    }
                }
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "test-utils") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                        sourceSets.getByName("jsMain").dependencies {
                            implementation(project(":core"))
                            npm("left-pad", "1.3.0")
                        }
                    }
                }
            }

            val coreDependencies = mapOf("is-even" to "1.0.0")
            val testUtilsDependencies = mapOf("left-pad" to "1.3.0") + coreDependencies

            // core:jsTest needs test-utils main, which needs core main: a separate task, so no cycle.
            build("kotlinJsSetupSharedNpmProject") {
                assertTasksExecuted(
                    ":core:jsNpmDependenciesReport",
                    ":core:jsTestNpmDependenciesReport",
                    ":test-utils:jsNpmDependenciesReport",
                    ":test-utils:jsTestNpmDependenciesReport",
                )

                val js = projectPath.resolve("build/js/shared-npm-project")
                assertRootPackageJson(
                    js.resolve("package.json"),
                    workspaces = listOf(
                        "packages/emptyKts-core",
                        "packages/emptyKts-core-test",
                        "packages/emptyKts-test-utils",
                        "packages/emptyKts-test-utils-test",
                    ),
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-core/package.json"),
                    name = "emptyKts-core",
                    dependencies = coreDependencies,
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-core-test/package.json"),
                    name = "emptyKts-core-test",
                    dependencies = testUtilsDependencies,
                    requiredDevDependencies = mochaTools,
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-test-utils/package.json"),
                    name = "emptyKts-test-utils",
                    dependencies = testUtilsDependencies,
                )
            }
        }
    }

    @DisplayName("npm dependencies of klibs, unpacked klibs and package.json files without a report reach the npm dependency report")
    @GradleTest
    // KT-89806 Remove once klibs no longer contain package.json.
    fun testNpmDependenciesOfKlibsWithoutReport(gradleVersion: GradleVersion) {
        val published = project("empty", gradleVersion) {
            settingsBuildScriptInjection {
                settings.rootProject.name = "publishedKlib"
            }
            addKgpToBuildScriptCompilationClasspath()
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs() }
                    sourceSets.getByName("jsMain").dependencies {
                        npm("published-klib-dep", "3.0.1")
                    }
                }
            }
        }.publish(publisherConfiguration = PublisherConfiguration(group = "producer", version = "1.0.0"))

        val publishedKlib = published.jsComponent.klib
        val publishedKlibPackageJson = publishedKlib.readPackageJsonDependencies() ?: error("No package.json in $publishedKlib")
        assertEquals("3.0.1", publishedKlibPackageJson.dependencies["published-klib-dep"])

        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("multiplatform").apply(false)
            }
            addPublishedProjectToRepositories(published)

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                        sourceSets.getByName("jsMain").dependencies {
                            implementation(project.files("localKlib.klib"))
                            implementation(project.files("unpackedKlib"))
                            implementation(project.files("bare/package.json"))
                            implementation(published.rootCoordinate)
                        }
                    }
                }
            }

            ZipOutputStream(projectPath.resolve("lib/localKlib.klib").toFile().outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("package.json"))
                zip.write("""{"name": "localKlib", "dependencies": {"local-klib-dep": "1.3.0"}}""".toByteArray())
            }
            projectPath.resolve("lib/unpackedKlib").toFile().apply { mkdirs() }.resolve("package.json")
                .writeText("""{"name": "unpackedKlib", "dependencies": {"unpacked-klib-dep": "2.0.0"}}""")
            projectPath.resolve("lib/bare").toFile().apply { mkdirs() }.resolve("package.json")
                .writeText("""{"name": "bare", "dependencies": {"bare-package-json-dep": "4.0.0"}}""")

            build(":lib:jsNpmDependenciesReport") {
                val report = readNpmDependencyReport(
                    projectPath.resolve("lib/build/kotlin-npm/js/npm-dep-reports/emptyKts-lib/npm-dep-report.json").toFile()
                )
                assertEquals("emptyKts-lib", report.compilation)
                assertEquals("1.3.0", report.dependencies["local-klib-dep"])
                assertEquals("2.0.0", report.dependencies["unpacked-klib-dep"])
                assertEquals("4.0.0", report.dependencies["bare-package-json-dep"])
                assertEquals("3.0.1", report.dependencies["published-klib-dep"])
            }
        }
    }

    @DisplayName("npm dependencies of klibs and package.json files without a report reach only the report of their platform")
    @GradleTest
    // KT-89806 Remove once klibs no longer contain package.json.
    fun testNpmDependenciesOfKlibsWithoutReportPerPlatform(gradleVersion: GradleVersion) {
        val published = project("empty", gradleVersion) {
            settingsBuildScriptInjection {
                settings.rootProject.name = "publishedKlib"
            }
            addKgpToBuildScriptCompilationClasspath()
            buildScriptInjection {
                project.applyMultiplatform {
                    js { nodejs() }
                    wasmJs { nodejs() }
                    wasmWasi { wasmtime() }
                    sourceSets.getByName("jsMain").dependencies {
                        npm("published-js-dep", "3.0.1")
                    }
                    sourceSets.getByName("wasmJsMain").dependencies {
                        npm("published-wasm-js-dep", "3.0.2")
                    }
                    sourceSets.getByName("wasmWasiMain").dependencies {
                        npm("published-wasm-wasi-dep", "3.0.3")
                    }
                }
            }
        }.publish(publisherConfiguration = PublisherConfiguration(group = "producer", version = "1.0.0"))

        project("emptyKts", gradleVersion) {
            plugins {
                kotlin("multiplatform").apply(false)
            }
            addPublishedProjectToRepositories(published)

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                        wasmJs { nodejs() }
                        wasmWasi { wasmtime() }
                        sourceSets.getByName("commonMain").dependencies {
                            implementation(published.rootCoordinate)
                            implementation(project.files("common/package.json"))
                        }
                        sourceSets.getByName("jsMain").dependencies {
                            implementation(project.files("js/package.json"))
                        }
                        sourceSets.getByName("wasmJsMain").dependencies {
                            implementation(project.files("wasmJs/package.json"))
                        }
                        sourceSets.getByName("wasmWasiMain").dependencies {
                            implementation(project.files("wasmWasi/package.json"))
                        }
                    }
                }
            }

            fun writePackageJson(directory: String, dependency: String, version: String) {
                val packageJson = projectPath.resolve("lib/$directory/package.json")
                packageJson.parent.createDirectories()
                packageJson.writeText("""{"name": "$directory", "dependencies": {"$dependency": "$version"}}""")
            }
            writePackageJson("common", "common-file-dep", "1.0.0")
            writePackageJson("js", "js-file-dep", "2.0.0")
            writePackageJson("wasmJs", "wasm-js-file-dep", "2.0.1")
            writePackageJson("wasmWasi", "wasm-wasi-file-dep", "2.0.2")

            fun readReport(platform: String): NpmDependencyReport =
                readNpmDependencyReport(
                    projectPath.resolve("lib/build/kotlin-npm/$platform/npm-dep-reports/emptyKts-lib/npm-dep-report.json").toFile()
                )

            build(":lib:jsNpmDependenciesReport", ":lib:wasmJsNpmDependenciesReport") {
                assertEquals(
                    mapOf(
                        "common-file-dep" to "1.0.0",
                        "js-file-dep" to "2.0.0",
                        "published-js-dep" to "3.0.1",
                    ),
                    readReport("js").dependencies.toSortedMap(),
                )
                assertEquals(
                    mapOf(
                        "common-file-dep" to "1.0.0",
                        "published-wasm-js-dep" to "3.0.2",
                        "wasm-js-file-dep" to "2.0.1",
                    ),
                    readReport("wasmJs").dependencies.toSortedMap(),
                )
            }
        }
    }

    @DisplayName("Shared npm projects support several JS targets in one project")
    @GradleTest
    fun testSharedNpmProjectWithSeveralJsTargets(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            applyKotlinEcosystemSettingsPlugin()
            plugins {
                kotlin("multiplatform").apply(false)
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-a") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        val targetAttr = Attribute.of("test.attribute", String::class.java)
                        js("first") {
                            attributes.attribute(targetAttr, "first")
                            nodejs()
                        }
                        js("second") {
                            attributes.attribute(targetAttr, "second")
                            browser()
                        }
                        sourceSets.getByName("firstMain").dependencies {
                            npm("is-even", "1.0.0")
                        }
                        sourceSets.getByName("secondMain").dependencies {
                            npm("is-odd", "3.0.1")
                        }
                    }
                }
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-b") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        val targetAttr = Attribute.of("test.attribute", String::class.java)
                        js("first") {
                            attributes.attribute(targetAttr, "first")
                            nodejs()
                        }
                        js("second") {
                            attributes.attribute(targetAttr, "second")
                            browser()
                        }
                        sourceSets.getByName("commonMain").dependencies {
                            implementation(project(":lib-a"))
                        }
                    }
                }
            }

            val firstDependencies = mapOf("is-even" to "1.0.0")
            val secondDependencies = mapOf("is-odd" to "3.0.1")

            build("kotlinJsSetupSharedNpmProject") {
                assertTasksExecuted(
                    ":lib-a:firstNpmDependenciesReport",
                    ":lib-a:secondNpmDependenciesReport",
                    ":lib-b:firstNpmDependenciesReport",
                    ":lib-b:secondNpmDependenciesReport",
                )

                val js = projectPath.resolve("build/js/shared-npm-project")
                assertRootPackageJson(
                    js.resolve("package.json"),
                    workspaces = listOf(
                        "packages/emptyKts-lib-a-first",
                        "packages/emptyKts-lib-a-first-test",
                        "packages/emptyKts-lib-a-second",
                        "packages/emptyKts-lib-a-second-test",
                        "packages/emptyKts-lib-b-first",
                        "packages/emptyKts-lib-b-first-test",
                        "packages/emptyKts-lib-b-second",
                        "packages/emptyKts-lib-b-second-test",
                    ),
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-b-first/package.json"),
                    name = "emptyKts-lib-b-first",
                    dependencies = firstDependencies,
                )
                assertWorkspacePackageJson(
                    js.resolve("packages/emptyKts-lib-b-second/package.json"),
                    name = "emptyKts-lib-b-second",
                    dependencies = secondDependencies,
                )
            }
        }
    }

    @DisplayName("Shared npm projects install the npm dependencies of the declared JS and WasmJS projects")
    @GradleTest
    fun testSharedNpmProjectInstall(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()

            val installTasks = arrayOf(":kotlinInstallJsNpmDependencies", ":kotlinInstallWasmJsNpmDependencies")
            val setupTasks = arrayOf(":kotlinJsSetupSharedNpmProject", ":kotlinWasmJsSetupSharedNpmProject")
            val storeTasks = arrayOf(":kotlinStoreJsPackageLock", ":kotlinStoreWasmJsPackageLock")

            build(":kotlinNpmInstall", nodeJsToolchainDownload) {
                assertTasksExecuted(*setupTasks, *installTasks, *storeTasks)
                for (platform in listOf("js", "wasmJs")) {
                    val install = projectPath.resolve("build/$platform/shared-npm-project")
                    assertEquals("1.0.0", readPackageJson(install.resolve("node_modules/is-even/package.json")).version)
                    assertEquals("emptyKts-lib-a", readPackageJson(install.resolve("node_modules/emptyKts-lib-a/package.json")).name)
                    assertFileExists(install.resolve("package-lock.json"))
                    assertFileNotExists(install.resolve("node_modules/left-pad"))
                }
            }

            // The lock files were stored after the previous install, which changed its input.
            build(":kotlinNpmInstall", nodeJsToolchainDownload) {
                assertConfigurationCacheReused()
                assertTasksUpToDate(*setupTasks, *storeTasks)
                assertTasksExecuted(*installTasks)
            }

            build(":kotlinNpmInstall", nodeJsToolchainDownload) {
                assertConfigurationCacheReused()
                assertTasksUpToDate(*setupTasks, *installTasks, *storeTasks)
            }

            // The new dependency changes the lock files, so they must be upgraded.
            build(":kotlinUpgradePackageLock", nodeJsToolchainDownload, "-PaddLeftPad=true") {
                assertTasksExecuted(
                    *setupTasks,
                    *installTasks,
                    ":kotlinUpgradeJsPackageLock",
                    ":kotlinUpgradeWasmJsPackageLock",
                    *storeTasks,
                )
                for (platform in listOf("js", "wasmJs")) {
                    val install = projectPath.resolve("build/$platform/shared-npm-project")
                    assertEquals("1.3.0", readPackageJson(install.resolve("node_modules/left-pad/package.json")).version)
                }
            }
        }
    }

    @DisplayName("Shared npm projects keep node_modules installed into workspaces and remove the workspaces that are no longer declared")
    @GradleTest
    fun testSharedNpmProjectInstallKeepsWorkspaceNodeModules(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()
            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-b") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        if (project.hasProperty("withoutLibBJs")) {
                            jvm()
                        } else {
                            js { nodejs() }
                            // Another version than in :lib-a, so npm installs one of them into the workspaces.
                            sourceSets.getByName("jsMain").dependencies {
                                npm("is-even", "0.1.2")
                            }
                        }
                    }
                }
            }

            val tasks = arrayOf(":kotlinJsSetupSharedNpmProject", ":kotlinInstallJsNpmDependencies")
            val sharedNpmProject = projectPath.resolve("build/js/shared-npm-project")
            fun workspaceIsEvenPackages() = sharedNpmProject.resolve("packages").listDirectoryEntries()
                .map { it.resolve("node_modules/is-even/package.json") }
                .filter { it.exists() }

            build(":kotlinInstallJsNpmDependencies", nodeJsToolchainDownload) {
                assertTasksExecuted(*tasks)
                assertEquals(true, workspaceIsEvenPackages().isNotEmpty(), "is-even is installed into a workspace")
            }

            // The lock file was stored after the previous install, which changed its input.
            build(":kotlinInstallJsNpmDependencies", nodeJsToolchainDownload) {
                assertTasksExecuted(":kotlinInstallJsNpmDependencies")
                assertEquals(true, workspaceIsEvenPackages().isNotEmpty(), "is-even is kept in the workspace after install")
            }

            build(":kotlinInstallJsNpmDependencies", nodeJsToolchainDownload) {
                assertTasksUpToDate(*tasks)
                assertEquals(true, workspaceIsEvenPackages().isNotEmpty(), "is-even is kept in the workspace")
            }

            // The removed workspace changes the lock file, so it must be upgraded.
            build(":kotlinUpgradeJsPackageLock", nodeJsToolchainDownload, "-PwithoutLibBJs=true") {
                assertTasksExecuted(*tasks)
                assertDirectoryDoesNotExist(sharedNpmProject.resolve("packages/emptyKts-lib-b"))
                assertEquals(
                    false,
                    sharedNpmProject.resolve("node_modules/emptyKts-lib-b").exists(LinkOption.NOFOLLOW_LINKS),
                    "npm removes the link to the workspace that is no longer declared",
                )
                assertEquals("1.0.0", readPackageJson(sharedNpmProject.resolve("node_modules/is-even/package.json")).version)
            }
        }
    }

    @DisplayName("Shared npm projects are installed again when node_modules is deleted")
    @GradleTest
    fun testSharedNpmProjectReinstallsDeletedNodeModules(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()

            val installTask = ":kotlinInstallJsNpmDependencies"
            val install = projectPath.resolve("build/js/shared-npm-project")

            build(installTask, nodeJsToolchainDownload) {
                assertTasksExecuted(installTask)
            }

            install.resolve("node_modules").toFile().deleteRecursively()

            build(installTask, nodeJsToolchainDownload) {
                assertTasksExecuted(installTask)
                assertEquals("1.0.0", readPackageJson(install.resolve("node_modules/is-even/package.json")).version)
            }
        }
    }

    @DisplayName("Shared npm projects store package-lock.json, fail when it was changed, and upgrade it")
    @GradleTest
    fun testSharedNpmProjectPackageLock(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()

            // Only the JS tasks, so that the failing store task is deterministic.
            val install = ":kotlinInstallJsNpmDependencies"
            val store = ":kotlinStoreJsPackageLock"
            val upgrade = ":kotlinUpgradeJsPackageLock"
            val installedLockFile = projectPath.resolve("build/js/shared-npm-project/package-lock.json")
            val storedLockFile = projectPath.resolve("kotlin-js-store/package-lock.json")
            val mismatchMessage = LockCopyTask.packageLockMismatchMessage("kotlinUpgradeJsPackageLock")

            // No stored lock file, should not fail and store lock file after `npm install`
            build(install, nodeJsToolchainDownload) {
                assertTasksExecuted(install, store)
                assertOutputDoesNotContain(mismatchMessage)
                assertEquals(installedLockFile.readText(), storedLockFile.readText(), "a new lock file is stored")
                assertNull(lockedVersion(storedLockFile, "left-pad"))
            }

            // The lock file was stored after the previous install, which changed its input.
            // TODO: KT-92474 npm install task executed is not up to date after lock file upgrade
            build(install, nodeJsToolchainDownload) {
                assertTasksExecuted(install)
                assertTasksUpToDate(store)
            }

            build(install, nodeJsToolchainDownload) {
                assertTasksUpToDate(install, store)
            }

            // Adding new dependency should fail on store
            buildAndFail(install, nodeJsToolchainDownload, "-PaddLeftPad=true") {
                assertTasksExecuted(install)
                assertTasksFailed(store)
                assertOutputContains(mismatchMessage)
                assertEquals("1.3.0", lockedVersion(installedLockFile, "left-pad"))
                assertNull(lockedVersion(storedLockFile, "left-pad"), "the changed lock file is not stored")
            }

            buildAndFail(install, nodeJsToolchainDownload, "-PaddLeftPad=true") {
                assertTasksUpToDate(install)
                assertTasksFailed(store)
                assertNull(lockedVersion(storedLockFile, "left-pad"), "the changed lock file is still not stored")
            }

            // The store task runs after the upgrade task, and does not fail on the upgraded lock file.
            build(upgrade, nodeJsToolchainDownload, "-PaddLeftPad=true") {
                assertTasksExecuted(upgrade, store)
                assertOutputDoesNotContain(mismatchMessage)
                assertEquals("1.3.0", lockedVersion(storedLockFile, "left-pad"), "the upgraded lock file is stored")
            }

            // The lock file was upgraded after the previous install, which changed its input.
            build(install, nodeJsToolchainDownload, "-PaddLeftPad=true") {
                assertTasksExecuted(install)
                assertTasksUpToDate(store)
            }
        }
    }

    @DisplayName("Shared npm projects install the versions pinned by the stored package-lock.json")
    @GradleTest
    fun testSharedNpmProjectInstallRestoresStoredPackageLock(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()

            val install = ":kotlinInstallJsNpmDependencies"
            val upgrade = ":kotlinUpgradeJsPackageLock"
            val sharedNpmProject = projectPath.resolve("build/js/shared-npm-project")
            val installedLockFile = sharedNpmProject.resolve("package-lock.json")
            val storedLockFile = projectPath.resolve("kotlin-js-store/package-lock.json")
            val mismatchMessage = LockCopyTask.packageLockMismatchMessage("kotlinUpgradeJsPackageLock")
            val pinnedVersion = "-PleftPadVersion=1.2.0"
            val versionRange = "-PleftPadVersion=^1.2.0"
            fun installedLeftPadVersion() = readPackageJson(sharedNpmProject.resolve("node_modules/left-pad/package.json")).version

            // The exact version pins left-pad to 1.2.0 in the new stored lock file.
            build(install, nodeJsToolchainDownload, pinnedVersion) {
                assertTasksExecuted(install)
                assertEquals("1.2.0", lockedVersion(storedLockFile, "left-pad"))
            }

            // npm keeps the locked 1.2.0, as it satisfies the range. Only the declared range of the workspace changes in the lock file.
            build(upgrade, nodeJsToolchainDownload, versionRange) {
                assertTasksExecuted(install, upgrade)
                assertEquals("1.2.0", installedLeftPadVersion())
                assertEquals("1.2.0", lockedVersion(storedLockFile, "left-pad"))
            }

            // After `clean`, only the stored lock file pins left-pad to 1.2.0.
            build("clean")
            assertFileNotExists(installedLockFile)
            build(install, nodeJsToolchainDownload, versionRange) {
                assertTasksExecuted(install)
                assertOutputDoesNotContain(mismatchMessage)
                assertEquals("1.2.0", installedLeftPadVersion())
                assertEquals("1.2.0", lockedVersion(installedLockFile, "left-pad"))
            }

            // Without the stored lock file, npm resolves the range to the latest version.
            storedLockFile.deleteExisting()
            build("clean")
            assertFileNotExists(installedLockFile)
            build(install, nodeJsToolchainDownload, versionRange) {
                assertTasksExecuted(install)
                assertEquals("1.3.0", installedLeftPadVersion())
                assertEquals("1.3.0", lockedVersion(storedLockFile, "left-pad"), "a new lock file is stored")
            }
        }
    }

    /**
     * Reads the configured task values with [buildScriptReturn], without running npm.
     * Runs only the setup tasks, which write the overrides into the root package.json.
     */
    @DisplayName("KT-92506 - The npmDependencyManagement settings DSL configures the shared npm project tasks of each platform")
    @GradleTest
    fun testSettingsDslConfiguresSharedNpmProjectTasks(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()

            settingsBuildScriptInjection {
                settings.extensions.configure<KotlinEcosystemExtension> {
                    js {
                        npmDependencyManagement {
                            ignoreScripts.set(false)
                            nodeJsVersionForDependencyResolution.set(NodeJsVersion("22.0.0"))
                            overrides.add("custom-js-override", "7.0.0")
                            lockFile.directory.set(settings.layout.settingsDirectory.dir("custom-js-store"))
                            lockFile.mismatchReport.set(NpmLockFileMismatchReport.WARNING)
                            lockFile.reportNewLockFile.set(true)
                            lockFile.autoReplace.set(false)
                        }
                    }
                    wasmJs {
                        npmDependencyManagement {
                            ignoreScripts.set(true)
                            nodeJsVersionForDependencyResolution.set(NodeJsVersion("22.1.0"))
                            overrides.add("custom-wasm-override", "3.0.1")
                            lockFile.directory.set(settings.layout.settingsDirectory.dir("custom-wasmjs-store"))
                            lockFile.mismatchReport.set(NpmLockFileMismatchReport.NONE)
                            lockFile.reportNewLockFile.set(false)
                            lockFile.autoReplace.set(true)
                        }
                    }
                }
            }

            val taskValues = buildScriptReturn {
                buildMap {
                    project.tasks.withType<KotlinInstallNpmDependenciesTask>().forEach { t ->
                        put("${t.path} - ignoreScripts", t.ignoreScripts.orNull?.toString())
                        put("${t.path} - nodeJsRequest", t.nodeJsRequest.orNull?.version?.orNull?.version)
                        put("${t.path} - storedLockFile", t.storedLockFile.orNull?.asFile?.relativeTo(project.rootDir)?.invariantSeparatorsPath)
                    }
                    project.tasks.withType<LockStoreTask>().forEach { t ->
                        put("${t.path} - lockFileMismatchReport", t.lockFileMismatchReport.orNull?.name)
                        put("${t.path} - reportNewLockFile", t.reportNewLockFile.orNull?.toString())
                        put("${t.path} - lockFileAutoReplace", t.lockFileAutoReplace.orNull?.toString())
                    }
                }.entries.map { (k, v) -> "$k = $v" }.sorted().joinToString("\n")
            }.buildAndReturn(
                ":kotlinJsSetupSharedNpmProject",
                ":kotlinWasmJsSetupSharedNpmProject",
            )

            assertEquals(
                """
                    :kotlinInstallJsNpmDependencies - ignoreScripts = false
                    :kotlinInstallJsNpmDependencies - nodeJsRequest = 22.0.0
                    :kotlinInstallJsNpmDependencies - storedLockFile = custom-js-store/package-lock.json
                    :kotlinInstallWasmJsNpmDependencies - ignoreScripts = true
                    :kotlinInstallWasmJsNpmDependencies - nodeJsRequest = 22.1.0
                    :kotlinInstallWasmJsNpmDependencies - storedLockFile = custom-wasmjs-store/package-lock.json
                    :kotlinStoreJsPackageLock - lockFileAutoReplace = false
                    :kotlinStoreJsPackageLock - lockFileMismatchReport = WARNING
                    :kotlinStoreJsPackageLock - reportNewLockFile = true
                    :kotlinStoreWasmJsPackageLock - lockFileAutoReplace = true
                    :kotlinStoreWasmJsPackageLock - lockFileMismatchReport = NONE
                    :kotlinStoreWasmJsPackageLock - reportNewLockFile = false
                    :kotlinUpgradeJsPackageLock - lockFileAutoReplace = true
                    :kotlinUpgradeJsPackageLock - lockFileMismatchReport = NONE
                    :kotlinUpgradeJsPackageLock - reportNewLockFile = false
                    :kotlinUpgradeWasmJsPackageLock - lockFileAutoReplace = true
                    :kotlinUpgradeWasmJsPackageLock - lockFileMismatchReport = NONE
                    :kotlinUpgradeWasmJsPackageLock - reportNewLockFile = false
                """.trimIndent(),
                taskValues,
            )

            assertEquals(
                mapOf("custom-js-override" to "7.0.0"),
                readPackageJson(projectPath.resolve("build/js/shared-npm-project/package.json")).overrides,
            )
            assertEquals(
                mapOf("custom-wasm-override" to "3.0.1"),
                readPackageJson(projectPath.resolve("build/wasmJs/shared-npm-project/package.json")).overrides,
            )
        }
    }

    @DisplayName("KT-92506 - Without npmDependencyManagement settings, the shared npm project of the settings plugin uses the defaults")
    @GradleTest
    fun testSharedNpmProjectDefaultsWithSettingsPlugin(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            applyKotlinEcosystemSettingsPlugin()

            val values = buildScriptReturn {
                val extension = project.extensions.getByType(KotlinSharedNpmProjectExtension::class.java)
                buildString {
                    appendLine(extension.js.describe("js", project.rootDir))
                    appendLine(extension.wasmJs.describe("wasmJs", project.rootDir))
                }
            }.buildAndReturn()

            assertEquals(
                """
                |js.ignoreScripts = true
                |js.sharedNpmDependenciesMode = SHARED_IN_ROOT_PROJECT
                |js.nodeJsVersionForDependencyResolution = ${KgpBuildConstants.DEFAULT_NODE_JS_VERSION}
                |js.overrides = {}
                |js.lockFile.directory = kotlin-js-store
                |js.lockFile.mismatchReport = FAIL
                |js.lockFile.reportNewLockFile = false
                |js.lockFile.autoReplace = false
                |wasmJs.ignoreScripts = true
                |wasmJs.sharedNpmDependenciesMode = SHARED_IN_ROOT_PROJECT
                |wasmJs.nodeJsVersionForDependencyResolution = ${KgpBuildConstants.DEFAULT_NODE_JS_VERSION}
                |wasmJs.overrides = {}
                |wasmJs.lockFile.directory = kotlin-js-store/wasm
                |wasmJs.lockFile.mismatchReport = FAIL
                |wasmJs.lockFile.reportNewLockFile = false
                |wasmJs.lockFile.autoReplace = false
                |""".trimMargin(),
                values,
            )
        }
    }

    @DisplayName("KT-92506 - The npmDependencyManagement settings are passed to the shared npm project of the settings plugin")
    @GradleTest
    fun testSharedNpmProjectUsesSettingsValues(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            applyKotlinEcosystemSettingsPlugin()

            settingsBuildScriptInjection {
                settings.extensions.configure<KotlinEcosystemExtension> {
                    listOf(js.npmDependencyManagement, wasmJs.npmDependencyManagement).forEach { npm ->
                        npm.ignoreScripts.set(false)
                        npm.sharedNpmDependenciesMode.set(SharedNpmDependenciesMode.DISABLED)
                        npm.nodeJsVersionForDependencyResolution.set(NodeJsVersion("22.0.0"))
                        npm.overrides.add("left-pad", "1.3.0")
                        npm.lockFile.directory.set(settings.layout.settingsDirectory.dir("custom-lock-files"))
                        npm.lockFile.mismatchReport.set(NpmLockFileMismatchReport.WARNING)
                        npm.lockFile.reportNewLockFile.set(true)
                        npm.lockFile.autoReplace.set(true)
                    }
                }
            }

            val values =
                buildScriptReturn {
                    val extension = project.extensions.getByType(KotlinSharedNpmProjectExtension::class.java)
                    buildString {
                        appendLine(extension.js.describe("js", project.rootDir))
                        appendLine(extension.wasmJs.describe("wasmJs", project.rootDir))
                    }
                }.buildAndReturn()

            assertEquals(
                """
                |js.ignoreScripts = false
                |js.sharedNpmDependenciesMode = DISABLED
                |js.nodeJsVersionForDependencyResolution = 22.0.0
                |js.overrides = {left-pad=1.3.0}
                |js.lockFile.directory = custom-lock-files
                |js.lockFile.mismatchReport = WARNING
                |js.lockFile.reportNewLockFile = true
                |js.lockFile.autoReplace = true
                |wasmJs.ignoreScripts = false
                |wasmJs.sharedNpmDependenciesMode = DISABLED
                |wasmJs.nodeJsVersionForDependencyResolution = 22.0.0
                |wasmJs.overrides = {left-pad=1.3.0}
                |wasmJs.lockFile.directory = custom-lock-files
                |wasmJs.lockFile.mismatchReport = WARNING
                |wasmJs.lockFile.reportNewLockFile = true
                |wasmJs.lockFile.autoReplace = true
                |""".trimMargin(),
                values,
            )
        }
    }

    /**
     * Only a yarn.lock is stored before the switch. After it, the shared npm project stores a new package-lock.json,
     * and the stored yarn.lock is obsolete: it is neither used nor updated.
     *
     * The switch is silent, so users can keep committing the obsolete yarn.lock.
     * TODO: KT-92502 check the diagnostic that warns about kotlin.js.yarn=true with the shared npm project.
     */
    @DisplayName("Switching from the legacy yarn resolution to the shared npm project stores a new package-lock.json and does not use yarn.lock")
    @GradleTest
    fun testSwitchFromLegacyYarnToSharedNpmProjectStoresPackageLock(gradleVersion: GradleVersion) {
        project("emptyKts", gradleVersion) {
            setupSharedNpmProjectForInstall()

            // kotlin.js.yarn is kept after the switch: the shared npm project always uses npm.
            val useYarn = "-Pkotlin.js.yarn=true"
            val legacyResolution = buildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Off)
            val sharedNpmProjectResolution = buildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview)

            val storedYarnLock = projectPath.resolve("kotlin-js-store/yarn.lock")
            val storedPackageLock = projectPath.resolve("kotlin-js-store/package-lock.json")
            val sharedNpmProject = projectPath.resolve("build/js/shared-npm-project")
            val installedPackageLock = sharedNpmProject.resolve("package-lock.json")

            // The legacy store task depends on the legacy install task.
            build(":kotlinStoreYarnLock", useYarn, buildOptions = legacyResolution) {
                assertTasksExecuted(":kotlinNpmInstall", ":kotlinStoreYarnLock")
                assertFileExists(storedYarnLock)
                assertFileNotExists(storedPackageLock, "only yarn.lock is stored by the legacy yarn resolution")
            }
            val legacyYarnLock = storedYarnLock.readText()

            build(":kotlinInstallJsNpmDependencies", nodeJsToolchainDownload, useYarn, buildOptions = sharedNpmProjectResolution) {
                assertTasksExecuted(":kotlinInstallJsNpmDependencies", ":kotlinStoreJsPackageLock")
                assertEquals(installedPackageLock.readText(), storedPackageLock.readText(), "a new package-lock.json is stored")
                assertEquals("1.0.0", lockedVersion(storedPackageLock, "is-even"))

                // yarn.lock is obsolete: yarn is not used, and the stored yarn.lock is neither restored nor updated.
                assertTasksAreNotInTaskGraph(":kotlinYarnSetup", ":kotlinRestoreYarnLock", ":kotlinStoreYarnLock")
                assertFileNotExists(sharedNpmProject.resolve("yarn.lock"), "the stored yarn.lock is not used by the shared npm project")
                assertEquals(legacyYarnLock, storedYarnLock.readText(), "the stored yarn.lock is not updated")
            }
        }
    }

    @DisplayName("Switching from the legacy npm resolution to the shared npm project does not change the stored package-lock.json")
    @GradleTest
    fun testSwitchFromLegacyNpmToSharedNpmProjectKeepsPackageLock(gradleVersion: GradleVersion) {
        project("emptyKts", gradleVersion) {
            setupSharedNpmProjectForInstall()

            val useNpm = "-Pkotlin.js.yarn=false"
            val legacyResolution = buildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Off)
            val sharedNpmProjectResolution = buildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview)

            val storedPackageLock = projectPath.resolve("kotlin-js-store/package-lock.json")
            val installedPackageLock = projectPath.resolve("build/js/shared-npm-project/package-lock.json")

            // The legacy store task depends on the legacy install task.
            build(":kotlinStorePackageLock", useNpm, buildOptions = legacyResolution) {
                assertTasksExecuted(":kotlinNpmInstall", ":kotlinStorePackageLock")
                assertEquals("1.0.0", lockedVersion(storedPackageLock, "is-even"))
            }
            val legacyPackageLock = storedPackageLock.readText()

            // The shared npm project has the same root package and workspaces as the legacy npm project, so npm keeps the restored lock file.
            build(":kotlinInstallJsNpmDependencies", nodeJsToolchainDownload, useNpm, buildOptions = sharedNpmProjectResolution) {
                assertTasksExecuted(":kotlinInstallJsNpmDependencies", ":kotlinStoreJsPackageLock")
                assertEquals("1.0.0", lockedVersion(installedPackageLock, "is-even"))
                assertEquals(legacyPackageLock, storedPackageLock.readText(), "the legacy lock file is not changed")
            }
        }
    }

    @DisplayName("Node.js tests of a project with JS targets run against the shared npm project installed by another project")
    @GradleTest
    fun testNodeJsTestsRunAgainstSharedNpmProject(gradleVersion: GradleVersion) {
        // TODO KT-92513 Mocha runs `node` from the PATH when the Node.js toolchain is enabled, instead of the Node.js the toolchain provisions.
        //       Remove this assumption once Mocha uses the toolchain's Node.js.
        assumeTrue(isNodeJsOnPath(), "Mocha with the Node.js toolchain requires `node` on the PATH")

        project(
            "emptyKts",
            gradleVersion,
            // Proves that projects with targets resolve the shared npm project without accessing the project that installs it.
            buildOptions = defaultBuildOptions.enableIsolatedProjects()
                .withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()
            val libA = subProject("lib-a")
            libA.buildScriptInjection {
                kotlinMultiplatform.sourceSets.getByName("jsTest").dependencies {
                    implementation(kotlin("test"))
                }
            }
            libA.kotlinSourcesDir("jsTest").resolve("IsEvenTest.kt").apply { parent.createDirectories() }.writeText(
                """
                |import kotlin.test.Test
                |import kotlin.test.assertTrue
                |
                |@JsModule("is-even")
                |@JsNonModule
                |external fun isEven(value: Int): Boolean
                |
                |class IsEvenTest {
                |    @Test
                |    fun fourIsEven() {
                |        assertTrue(isEven(4))
                |    }
                |}
                |""".trimMargin()
            )

            build(":lib-a:jsNodeTest", nodeJsToolchainDownload) {
                assertTasksExecuted(":kotlinJsSetupSharedNpmProject", ":kotlinInstallJsNpmDependencies", ":lib-a:jsNodeTest")
                assertConfigurationCacheStored()
            }

            // The lock file was stored after the previous install, which changed its input.
            // TODO: KT-92474 npm install task executed is not up to date after lock file upgrade
            build(":lib-a:jsNodeTest", nodeJsToolchainDownload) {
                assertConfigurationCacheReused()
                assertTasksExecuted(":kotlinInstallJsNpmDependencies")
                assertTasksUpToDate(":kotlinJsSetupSharedNpmProject", ":lib-a:jsNodeTest")
            }

            build(":lib-a:jsNodeTest", nodeJsToolchainDownload) {
                assertConfigurationCacheReused()
                assertTasksUpToDate(":kotlinJsSetupSharedNpmProject", ":kotlinInstallJsNpmDependencies", ":lib-a:jsNodeTest")
            }
        }
    }

    /** Whether a Node.js executable is on the `PATH` of this process, which the builds of the test inherit. */
    private fun isNodeJsOnPath(): Boolean {
        val path = System.getenv().entries.firstOrNull { it.key.equals("PATH", ignoreCase = true) }?.value ?: return false
        return path.split(File.pathSeparator).any { entry -> File(entry, "node").exists() || File(entry, "node.exe").exists() }
    }

    @DisplayName("Installing a shared npm project with an unknown npm package fails")
    @GradleTest
    fun testSharedNpmProjectInstallFailsForUnknownPackage(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()

            buildAndFail(":kotlinInstallJsNpmDependencies", nodeJsToolchainDownload, "-PaddUnknownPackage=true") {
                assertTasksFailed(":kotlinInstallJsNpmDependencies")
            }
        }
    }

    @DisplayName("Installing a shared npm project requires the Node.js toolchain")
    @GradleTest
    fun testSharedNpmProjectInstallRequiresNodeJsToolchain(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            setupSharedNpmProjectForInstall()

            buildAndFail(":kotlinInstallJsNpmDependencies") {
                assertHasDiagnostic(KotlinToolingDiagnostics.SharedNpmProjectNodeJsToolchainDisabled)
            }
        }
    }

    /**
     * Adds `:lib-a`, with the JS and WasmJS targets depending on `is-even`.
     * The settings plugin applies the shared npm project to the root project, and `:lib-a` registers itself with it.
     *
     * `left-pad` is added with the `addLeftPad` Gradle property, or with the version or range of the `leftPadVersion` Gradle property,
     * and an npm package that does not exist with `addUnknownPackage`.
     *
     * The shared npm project is used with [BuildOptions.NpmIsolatedProjectsSupport.Preview],
     * otherwise the legacy npm dependency resolution is used.
     */
    private fun TestProject.setupSharedNpmProjectForInstall() {
        applyKotlinEcosystemSettingsPlugin()
        plugins {
            kotlin("multiplatform").apply(false)
        }

        includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-a") {
            buildScriptInjection {
                project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                kotlinMultiplatform.apply {
                    js { nodejs() }
                    wasmJs { nodejs() }
                    sourceSets.getByName("commonMain").dependencies {
                        npm("is-even", "1.0.0")
                        // Not `project.hasProperty`: it looks up the parent project, which Isolated Projects forbids.
                        if (project.providers.gradleProperty("addLeftPad").isPresent) {
                            npm("left-pad", "1.3.0")
                        }
                        project.providers.gradleProperty("leftPadVersion").orNull?.let { leftPadVersion ->
                            npm("left-pad", leftPadVersion)
                        }
                        if (project.providers.gradleProperty("addUnknownPackage").isPresent) {
                            npm("kotlin-shared-npm-project-unknown-package-kt-91655", "1.0.0")
                        }
                    }
                }
            }
        }
    }

    @DisplayName("An unparsable npm dependency report fails the shared npm project setup")
    @GradleTest
    fun testUnparsableNpmDependencyReportFailsSetup(gradleVersion: GradleVersion) {
        assertInvalidNpmDependencyReportFailsSetup(gradleVersion) { report ->
            report.parent.createDirectories()
            report.writeText("{ not json")
        }
    }

    @DisplayName("With isolatedProjectsSupport=Off the settings plugin does not set up the shared npm project")
    @GradleTest
    fun testSharedNpmProjectNotAppliedWhenOff(gradleVersion: GradleVersion) {
        project(
            "emptyKts",
            gradleVersion,
            // Off is the default: set it explicitly, so the test keeps its meaning if the default changes.
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Off),
        ) {
            applyKotlinEcosystemSettingsPlugin()
            plugins {
                kotlin("multiplatform").apply(false)
            }

            // A JS subproject also exercises KGP's fallback, which must not apply the shared npm project with Off either.
            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib-a") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.js { nodejs() }
                }
            }

            val setupTasks = buildScriptReturn {
                project.tasks.names.filter { it.endsWith("SetupSharedNpmProject") }
            }.buildAndReturn()

            assertEquals(emptyList(), setupTasks)
        }
    }

    @DisplayName("An npm dependency report without a compilation name fails the shared npm project setup")
    @GradleTest
    fun testNpmDependencyReportWithoutCompilationNameFailsSetup(gradleVersion: GradleVersion) {
        assertInvalidNpmDependencyReportFailsSetup(gradleVersion) { report ->
            NpmDependencyReport(target = "js", compilation = "").writeTo(report)
        }
    }

    /**
     * Replaces the npm dependency report of `:lib` with [writeInvalidReport],
     * and excludes its report task so the setup task reads the invalid report.
     */
    private fun assertInvalidNpmDependencyReportFailsSetup(
        gradleVersion: GradleVersion,
        writeInvalidReport: (report: Path) -> Unit,
    ) {
        project(
            "emptyKts",
            gradleVersion,
            buildOptions = defaultBuildOptions.withNpmIsolatedProjectsSupport(BuildOptions.NpmIsolatedProjectsSupport.Preview),
        ) {
            applyKotlinEcosystemSettingsPlugin()
            plugins {
                kotlin("multiplatform").apply(false)
            }

            includeOtherProjectAsSubmodule("emptyKts", newSubmoduleName = "lib") {
                buildScriptInjection {
                    project.plugins.apply("org.jetbrains.kotlin.multiplatform")
                    kotlinMultiplatform.apply {
                        js { nodejs() }
                    }
                }
            }

            val report = projectPath.resolve("lib/build/kotlin-npm/js/npm-dep-reports/emptyKts-lib/npm-dep-report.json")
            writeInvalidReport(report)

            buildAndFail("kotlinJsSetupSharedNpmProject", "-x", ":lib:jsNpmDependenciesReport") {
                assertHasDiagnostic(
                    KotlinToolingDiagnostics.SharedNpmProjectInvalidNpmDependencyReport,
                    withSubstring = report.toString(),
                )
            }
        }
    }

    /**
     * The version of the npm package [name] from [lockFile]
     */
    private fun lockedVersion(lockFile: Path, name: String): String? {
        assertFileExists(lockFile)
        val packageLockJson = lenientJson.decodeFromString<PackageLockJson>(lockFile.readText())
        return packageLockJson.packages["node_modules/$name"]?.version
    }

    private fun readPackageJson(file: Path): PackageJson {
        assertFileExists(file)
        return fromSrcPackageJson(file.toFile()) ?: error("Cannot parse $file")
    }

    private fun assertRootPackageJson(file: Path, workspaces: List<String>) {
        val packageJson = readPackageJson(file)
        assertEquals("emptyKts", packageJson.name, "name of $file")
        assertEquals("unspecified", packageJson.version, "version of $file")
        assertEquals(true, packageJson.private, "private of $file")
        assertEquals(workspaces, packageJson.workspaces?.toList(), "workspaces of $file")
        assertNull(packageJson.overrides, "overrides of $file, when none are configured")
    }

    private fun assertWorkspacePackageJson(
        file: Path,
        name: String,
        dependencies: Map<String, String>,
        requiredDevDependencies: Map<String, String> = emptyMap(),
    ) {
        val packageJson = readPackageJson(file)
        assertEquals(name, packageJson.name, "name of $file")
        assertEquals("0.0.0-unspecified", packageJson.version, "version of $file")
        assertEquals(dependencies.toSortedMap(), packageJson.dependencies.toSortedMap(), "dependencies of $file")
        assertEquals(
            requiredDevDependencies.toSortedMap(),
            packageJson.devDependencies.filterKeys { it in requiredDevDependencies }.toSortedMap(),
            "devDependencies of $file",
        )
    }

    private companion object {
        private val lenientJson = Json { ignoreUnknownKeys = true }
    }
}

/**
 * The values of this [NpmDependencyManagementDsl], one `name.property = value` line each, with paths relative to [rootDir].
 */
private fun NpmDependencyManagementDsl.describe(name: String, rootDir: File): String =
    listOf(
        "$name.ignoreScripts = ${ignoreScripts.orNull}",
        "$name.sharedNpmDependenciesMode = ${sharedNpmDependenciesMode.orNull}",
        "$name.nodeJsVersionForDependencyResolution = ${nodeJsVersionForDependencyResolution.orNull?.version}",
        "$name.overrides = ${overrides.versions.orNull}",
        "$name.lockFile.directory = ${lockFile.directory.orNull?.asFile?.relativeTo(rootDir)?.invariantSeparatorsPath}",
        "$name.lockFile.mismatchReport = ${lockFile.mismatchReport.orNull}",
        "$name.lockFile.reportNewLockFile = ${lockFile.reportNewLockFile.orNull}",
        "$name.lockFile.autoReplace = ${lockFile.autoReplace.orNull}",
    ).joinToString("\n")
