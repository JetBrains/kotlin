/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.web.npm

import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinNpmInstallTask
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.installNpmDependenciesTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.npmInstallLifecycleTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.setupSharedNpmProjectTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinInstallNpmDependenciesTask
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinSetupSharedNpmProjectTask
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinSharedNpmProjectsRegistry
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.gradle.utils.named
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class SharedNpmManagerProjectTest {

    @Test
    fun `npm dependency reports of all compilations are collected per platform`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        KotlinSharedNpmProjectsRegistry.registerForSettings(root.gradle)
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        val jsBrowser = buildKotlinProject(parent = root, name = "js-browser") {
            js {
                browser()
            }
        }
        val jsNodejs = buildKotlinProject(parent = root, name = "js-nodejs") {
            js {
                nodejs()
            }
        }
        val wasmJsBrowser = buildKotlinProject(parent = root, name = "wasm-js-browser") {
            wasmJs {
                browser()
            }
        }

        listOf(jsBrowser, jsNodejs, wasmJsBrowser).forEach { project ->
            project.evaluate()
        }

        assertEquals(
            reportFiles(jsBrowser, jsNodejs),
            root.resolvedReports("kotlinNpmDependenciesReportJsResolver"),
        )
        assertEquals(
            reportFiles(wasmJsBrowser),
            root.resolvedReports("kotlinNpmDependenciesReportWasmJsResolver"),
        )
    }

    @Test
    fun `the plugin can be applied to a non-root project`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        KotlinSharedNpmProjectsRegistry.registerForSettings(root.gradle)

        val manager = buildProject(
            projectBuilder = {
                withParent(root)
                withName("npm-manager")
            }
        )
        manager.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        val lib = buildKotlinProject(parent = root, name = "lib") {
            js {
                nodejs()
            }
        }
        lib.evaluate()

        assertEquals(
            reportFiles(lib),
            manager.resolvedReports("kotlinNpmDependenciesReportJsResolver"),
        )

        val setupTask = manager.tasks
            .named<KotlinSetupSharedNpmProjectTask>(setupSharedNpmProjectTaskName(KotlinWebPlatformType.JS))
            .get()

        val expectedOutputDirectory = manager.layout.buildDirectory
            .dir("js/shared-npm-project")
            .get()
            .asFile
        assertEquals(expectedOutputDirectory, setupTask.outputDirectory.get().asFile)

        assertEquals("npm-manager", setupTask.rootPackageName.get())

        val installTask = manager.tasks
            .named<KotlinInstallNpmDependenciesTask>(installNpmDependenciesTaskName(KotlinWebPlatformType.JS))
            .get()
        assertEquals(
            manager.layout.buildDirectory.dir("js/shared-npm-install").get().asFile,
            installTask.installDirectory.get().asFile,
        )
    }

    @Test
    fun `an install npm dependencies task is registered per platform and installs the assembled shared npm project`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        // The locations of the lock files of the legacy NodeJsRootPlugin and WasmNodeJsRootPlugin.
        val storedLockFiles = mapOf(
            KotlinWebPlatformType.JS to "kotlin-js-store/package-lock.json",
            KotlinWebPlatformType.WasmJS to "kotlin-js-store/wasm/package-lock.json",
        )

        for ((platform, storedLockFile) in storedLockFiles) {
            val installTask = root.tasks.named<KotlinInstallNpmDependenciesTask>(installNpmDependenciesTaskName(platform)).get()

            assertEquals(
                setOf(setupSharedNpmProjectTaskName(platform)),
                installTask.taskDependencies.getDependencies(installTask).map { it.name }.toSet(),
            )
            assertEquals(
                root.layout.buildDirectory.dir("${platform.platformName}/shared-npm-install").get().asFile,
                installTask.installDirectory.get().asFile,
            )
            assertEquals(
                installTask.installDirectory.get().asFile.resolve("node_modules"),
                installTask.nodeModulesDirectory.get().asFile,
            )
            assertEquals(
                installTask.installDirectory.get().asFile.resolve("package-lock.json"),
                installTask.lockFileOutput.get().asFile,
            )
            assertEquals(
                listOf(installTask.lockFileOutput.get().asFile),
                installTask.outputs.files.files.toList(),
                "only the lock file is a tracked output, node_modules is not",
            )
            assertEquals(
                root.layout.projectDirectory.file(storedLockFile).asFile,
                installTask.lockFile.get().asFile,
            )
            assertEquals(true, installTask.ignoreScripts.get())
            assertEquals(false, installTask.offline.get())
            assertEquals(emptyList(), installTask.args.get())
        }

        assertEquals(
            emptyList(),
            root.tasks.withType(KotlinInstallNpmDependenciesTask::class.java).names
                .filter { it.contains("wasi", ignoreCase = true) },
        )

        assertNull(
            root.tasks.findByName(npmInstallLifecycleTaskName),
            "when JS and Wasm Isolated Projects support is Off, kotlinNpmInstall is left to the legacy NodeJsRootPlugin",
        )
    }

    @Test
    fun `kotlinNpmInstall installs the npm dependencies of all platforms`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        root.propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_WEB_ISOLATED_PROJECTS_SUPPORT, "Preview")
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        val npmInstall = root.tasks.getByName(npmInstallLifecycleTaskName)
        assertEquals(
            KotlinWebPlatformType.entries.map { installNpmDependenciesTaskName(it) }.toSet(),
            npmInstall.taskDependencies.getDependencies(npmInstall).map { it.name }.toSet(),
        )
    }

    @Test
    @OptIn(ExperimentalNodeJsToolchainDsl::class)
    fun `install npm dependencies tasks can be configured when the root project applies the Kotlin plugin`() {
        val root = buildProjectWithMPP(
            projectBuilder = {
                withName("root")
            }
        )
        root.kotlin {
            js { nodejs() }
        }
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        for (platform in KotlinWebPlatformType.entries) {
            val installTask = root.tasks.named<KotlinInstallNpmDependenciesTask>(installNpmDependenciesTaskName(platform)).get()
            assertEquals(true, installTask.nodeJsToolchainService.isPresent)
        }

        assertIs<KotlinNpmInstallTask>(
            root.tasks.getByName(npmInstallLifecycleTaskName),
            "the legacy NodeJsRootPlugin registers kotlinNpmInstall when JS and Wasm Isolated Projects support is Off",
        )
    }
}

private fun buildKotlinProject(
    parent: Project,
    name: String,
    configure: KotlinMultiplatformExtension.() -> Unit,
): ProjectInternal {
    val project = buildProjectWithMPP(
        projectBuilder = {
            withParent(parent)
            withName(name)
        }
    )
    project.kotlin(configure)
    return project
}

private fun Project.resolvedReports(resolverName: String): List<File> =
    configurations.getByName(resolverName)
        .incoming
        .artifactView { it.lenient(true) }
        .files
        .files
        .sorted()

private fun reportFiles(vararg projects: Project): List<File> =
    projects
        .flatMap { it.multiplatformExtension.targets.filterIsInstance<KotlinJsIrTarget>() }
        .flatMap { it.compilations }
        .map { it.npmDependenciesReportFile() }
        .sorted()
