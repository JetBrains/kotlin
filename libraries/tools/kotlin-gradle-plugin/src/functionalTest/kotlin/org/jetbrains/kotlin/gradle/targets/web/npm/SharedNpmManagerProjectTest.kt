/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(
    ExperimentalNodeJsToolchainDsl::class,
)

package org.jetbrains.kotlin.gradle.targets.web.npm

import org.gradle.api.Project
import org.gradle.api.internal.project.ProjectInternal
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.ExperimentalNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.multiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.npm.JsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.dsl.npm.WasmJsNpmDependencyManagementDsl
import org.jetbrains.kotlin.gradle.plugin.PropertiesProvider
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.js.npm.LockFileMismatchReport
import org.jetbrains.kotlin.gradle.targets.js.npm.LockStoreTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinNpmInstallTask
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.installNpmDependenciesTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.npmInstallLifecycleTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.setupSharedNpmProjectTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.storePackageLockTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.upgradePackageLockLifecycleTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.KotlinSharedNpmProjectPlugin.Companion.upgradePackageLockTaskName
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinInstallNpmDependenciesTask
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinSetupSharedNpmProjectTask
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.KotlinSharedNpmProjectsRegistry
import org.jetbrains.kotlin.gradle.tasks.withType
import org.jetbrains.kotlin.gradle.util.buildProject
import org.jetbrains.kotlin.gradle.util.buildProjectWithMPP
import org.jetbrains.kotlin.gradle.util.kotlin
import org.jetbrains.kotlin.gradle.util.propertiesExtension
import org.jetbrains.kotlin.gradle.utils.named
import org.jetbrains.kotlin.internal.KgpBuildConstants
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
        assertEquals(expectedOutputDirectory, setupTask.sharedNpmProjectDirectory.get().asFile)

        assertEquals("npm-manager", setupTask.rootPackageName.get())

        val installTask = manager.tasks
            .named<KotlinInstallNpmDependenciesTask>(installNpmDependenciesTaskName(KotlinWebPlatformType.JS))
            .get()
        assertEquals(
            expectedOutputDirectory,
            installTask.sharedNpmProjectDirectory.get().asFile,
            "the npm dependencies are installed into the assembled shared npm project",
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
            val sharedNpmProjectDirectory = root.layout.buildDirectory.dir("${platform.platformName}/shared-npm-project").get().asFile
            assertEquals(sharedNpmProjectDirectory, installTask.sharedNpmProjectDirectory.get().asFile)
            assertEquals(sharedNpmProjectDirectory.resolve("node_modules"), installTask.nodeModulesDirectory.get().asFile)
            assertEquals(sharedNpmProjectDirectory.resolve("package-lock.json"), installTask.lockFileOutput.get().asFile)
            assertEquals(
                listOf(installTask.lockFileOutput.get().asFile),
                installTask.outputs.files.files.toList(),
                "only the lock file is a tracked output, node_modules is not",
            )
            assertEquals(
                root.layout.projectDirectory.file(storedLockFile).asFile,
                installTask.storedLockFile.get().asFile,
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
        assertNull(
            root.tasks.findByName(upgradePackageLockLifecycleTaskName),
            "when JS and Wasm Isolated Projects support is Off, kotlinUpgradePackageLock is left to the legacy NodeJsRootPlugin",
        )
    }

    @TestFactory
    fun `store and upgrade package lock tasks are registered per platform and write the stored lock file`(): List<DynamicTest> {
        val expectedTaskNames = mapOf(
            KotlinWebPlatformType.JS to ("kotlinStoreJsPackageLock" to "kotlinUpgradeJsPackageLock"),
            KotlinWebPlatformType.WasmJS to ("kotlinStoreWasmJsPackageLock" to "kotlinUpgradeWasmJsPackageLock"),
        )

        return expectedTaskNames.map { (platform, taskNames) ->
            dynamicTest("for ${platform.platformName} platform") {
                val (storeTaskName, upgradeTaskName) = taskNames

                val root = buildProject(
                    projectBuilder = {
                        withName("root")
                    }
                )
                root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

                assertEquals(storeTaskName, storePackageLockTaskName(platform))
                assertEquals(upgradeTaskName, upgradePackageLockTaskName(platform))

                val installTask = root.tasks.named<KotlinInstallNpmDependenciesTask>(installNpmDependenciesTaskName(platform)).get()
                val storeTask = root.tasks.named<LockStoreTask>(storeTaskName).get()
                val upgradeTask = root.tasks.named<LockStoreTask>(upgradeTaskName).get()

                assertEquals(
                    setOf(storeTaskName),
                    installTask.finalizedBy.getDependencies(installTask).map { it.name }.toSet(),
                    "the stored lock file is checked after each install",
                )
                // this is done intentionally, so upgrade writes first, then store 'double checks'.
                // this is redundant, but it is not easy with gradle to not invoke store. so we just expect it to double check
                assertEquals(
                    setOf(upgradeTaskName),
                    storeTask.mustRunAfter.getDependencies(storeTask).map { it.name }.toSet(),
                    "the store task checks the lock file upgraded in the same build",
                )

                assertEquals(LockFileMismatchReport.FAIL, storeTask.lockFileMismatchReport.get())
                assertEquals(false, storeTask.reportNewLockFile.get())
                assertEquals(false, storeTask.lockFileAutoReplace.get())
                assertEquals(
                    "Lock file was changed. Run the `$upgradeTaskName` task to actualize lock file",
                    storeTask.mismatchMessage.get(),
                )

                assertEquals(LockFileMismatchReport.NONE, upgradeTask.lockFileMismatchReport.get())
                assertEquals(false, upgradeTask.reportNewLockFile.get())
                assertEquals(true, upgradeTask.lockFileAutoReplace.get())
            }
        }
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
    fun `kotlinUpgradePackageLock upgrades the lock files of all platforms`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        root.propertiesExtension.set(PropertiesProvider.PropertyNames.KOTLIN_WEB_ISOLATED_PROJECTS_SUPPORT, "Preview")
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        val upgradePackageLock = root.tasks.getByName(upgradePackageLockLifecycleTaskName)
        assertEquals("kotlinUpgradePackageLock", upgradePackageLock.name)
        assertEquals(
            KotlinWebPlatformType.entries.map { upgradePackageLockTaskName(it) }.toSet(),
            upgradePackageLock.taskDependencies.getDependencies(upgradePackageLock).map { it.name }.toSet(),
        )
    }

    @Test
    fun `store and upgrade package lock tasks depend on the install task of their platform`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        for (platform in KotlinWebPlatformType.entries) {
            for (taskName in listOf(storePackageLockTaskName(platform), upgradePackageLockTaskName(platform))) {
                val task = root.tasks.getByName(taskName)
                assertEquals(
                    setOf(installNpmDependenciesTaskName(platform)),
                    task.taskDependencies.getDependencies(task).map { it.name }.toSet(),
                    taskName,
                )
            }
        }
    }

    @Test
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

    @Test
    fun `without settings DSL KotlinInstallNpmDependenciesTasks use default NodeJS version`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)

        val actualNodeJsVersions = root.tasks.withType<KotlinInstallNpmDependenciesTask>()
            .map { t -> t.path to t.nodeJsRequest.get().version.get() }
            .map { (k, v) -> "$k = $v" }
            .sorted()
            .joinToString("\n")

        assertEquals(
            """
                :kotlinInstallJsNpmDependencies = NodeJsVersion(version=${KgpBuildConstants.DEFAULT_NODE_JS_VERSION})
                :kotlinInstallWasmJsNpmDependencies = NodeJsVersion(version=${KgpBuildConstants.DEFAULT_NODE_JS_VERSION})
            """.trimIndent(),
            actualNodeJsVersions
        )
    }

    @Test
    @OptIn(ExperimentalNpmDependencyManagementDsl::class)
    fun `the settings DSL cannot be passed to the plugin after the plugin has read its npm dependency management`() {
        val root = buildProject(
            projectBuilder = {
                withName("root")
            }
        )
        root.plugins.apply(KotlinSharedNpmProjectPlugin::class.java)
            .npmDependencyManagement(KotlinWebPlatformType.JS)

        assertFailsWith<IllegalStateException> {
            applyKotlinSharedNpmProjectPlugin(
                root,
                js = root.objects.newInstance(JsNpmDependencyManagementDsl::class.java),
                wasmJs = root.objects.newInstance(WasmJsNpmDependencyManagementDsl::class.java),
            )
        }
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
