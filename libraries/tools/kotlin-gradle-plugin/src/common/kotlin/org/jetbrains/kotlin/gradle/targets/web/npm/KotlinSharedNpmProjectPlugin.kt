/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

@file:OptIn(ExperimentalNodeJsToolchainDsl::class)

package org.jetbrains.kotlin.gradle.targets.web.npm

import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.ProjectLayout
import org.gradle.api.plugins.BasePlugin
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.DelicateKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.DelicateKotlinGradlePluginApiKind.REQUIRES_KNOWLEDGE
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalNodeJsToolchainDsl
import org.jetbrains.kotlin.gradle.dsl.toolchain.nodejs.NodeJsRequest
import org.jetbrains.kotlin.gradle.plugin.diagnostics.kotlinToolingDiagnosticsCollectorProvider
import org.jetbrains.kotlin.gradle.plugin.diagnostics.setupKotlinToolingDiagnosticsParameters
import org.jetbrains.kotlin.gradle.targets.js.npm.LockCopyTask
import org.jetbrains.kotlin.gradle.targets.js.npm.LockFileMismatchReport
import org.jetbrains.kotlin.gradle.targets.js.npm.LockStoreTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinNpmInstallTask
import org.jetbrains.kotlin.gradle.targets.web.KotlinWebPlatformType
import org.jetbrains.kotlin.gradle.targets.web.WebIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.registerIfAbsent
import org.jetbrains.kotlin.gradle.targets.web.nodejs.toolchain.requestDefaultNodeJs
import org.jetbrains.kotlin.gradle.targets.web.npm.shared.*
import org.jetbrains.kotlin.gradle.targets.web.webIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.tasks.registerTask
import org.jetbrains.kotlin.gradle.utils.lowerCamelCaseName
import javax.inject.Inject

/**
 * Creates one shared npm project per platform, JS and WasmJS independently,
 * used to resolve the npm dependencies declared in the subprojects.
 */
@ExperimentalKotlinGradlePluginApi
@DelicateKotlinGradlePluginApi(REQUIRES_KNOWLEDGE)
abstract class KotlinSharedNpmProjectPlugin
@Inject
internal constructor(
    private val providers: ProviderFactory,
    private val layout: ProjectLayout,
) : Plugin<Project> {
    override fun apply(project: Project) {
        // TODO KT-91824 Warn when several projects apply this plugin.

        // base plugin: adds `clean` task for `build/<platform>/shared-npm-project`
        project.plugins.apply(BasePlugin::class.java)

        // The same name and group as the npm install task of the legacy NodeJsRootPlugin, so existing build scripts and CI keep working.
        // This plugin is normally applied only with Preview, but it is public and can be applied directly.
        val isPreview = project.webIsolatedProjectsSupport == WebIsolatedProjectsSupport.Preview
        val npmInstallLifecycleTask = if (isPreview) {
            project.registerTask<DefaultTask>(npmInstallLifecycleTaskName) { task ->
                task.group = KOTLIN_NPM_TASK_GROUP
                task.description = "Installs the npm dependencies of the shared npm projects of all platforms"
            }
        } else {
            null
        }

        val upgradePackageLockLifecycleTask = if (isPreview) {
            project.registerTask<DefaultTask>(upgradePackageLockLifecycleTaskName) { task ->
                task.group = KOTLIN_NPM_TASK_GROUP
                task.description = "Updates the stored package-lock.json files of the shared npm projects of all platforms"
            }
        } else {
            null
        }

        KotlinWebPlatformType.entries.forEach { platform ->
            setupSharedNpmProject(project, platform, npmInstallLifecycleTask, upgradePackageLockLifecycleTask)
        }
    }

    /**
     * Sets up the consumer side of the shared-npm-project flow on the root project for [platform].
     */
    private fun setupSharedNpmProject(
        project: Project,
        platform: KotlinWebPlatformType,
        npmInstallLifecycleTask: TaskProvider<DefaultTask>?,
        upgradePackageLockLifecycleTask: TaskProvider<DefaultTask>?,
    ) {
        val npmDependenciesReportResolver = project.createNpmDependenciesReportResolver(platform)
        addSharedNpmProjectsFromRegistry(
            project,
            project.configurations.getByName(platform.npmSharedDependenciesConfigurationName),
            platform,
        )

        val rootDirectoryName = platform.platformName

        val setupSharedNpmProjectTask: TaskProvider<KotlinSetupSharedNpmProjectTask> =
            registerSharedNpmProjectSetupTask(
                project = project,
                platform = platform,
                rootDirectoryName = rootDirectoryName,
                npmDependenciesReportResolver = npmDependenciesReportResolver,
            )

        val nodeJsRequest = project.requestDefaultNodeJs()

        // The same locations as the lock files of the legacy NodeJsRootPlugin and WasmNodeJsRootPlugin,
        // so the lock files users have committed keep working.
        val storedLockFilePath = when (platform) {
            KotlinWebPlatformType.JS -> "${LockCopyTask.KOTLIN_JS_STORE}/${LockCopyTask.PACKAGE_LOCK}"
            KotlinWebPlatformType.WasmJS -> "${LockCopyTask.KOTLIN_JS_STORE}/wasm/${LockCopyTask.PACKAGE_LOCK}"
        }

        val platformNpmInstallTask: TaskProvider<KotlinInstallNpmDependenciesTask> =
            registerSharedNpmInstallTask(
                project = project,
                platform = platform,
                rootDirectoryName = rootDirectoryName,
                setupSharedNpmProjectTask = setupSharedNpmProjectTask,
                storedLockFilePath = storedLockFilePath,
                nodeJsRequest = nodeJsRequest,
            )

        npmInstallLifecycleTask?.configure { it.dependsOn(platformNpmInstallTask) }

        setupPackageLockTasks(project, platform, platformNpmInstallTask, upgradePackageLockLifecycleTask)

        createSharedNpmProjectElements(
            project = project,
            platform = platform,
            installDirectory = platformNpmInstallTask.flatMap { it.sharedNpmProjectDirectory },
            lockFile = platformNpmInstallTask.flatMap { it.lockFileOutput },
            npmInstallTask = platformNpmInstallTask,
        )

        project.registerAsCollectorProject(platform)
    }

    private fun registerSharedNpmProjectSetupTask(
        project: Project,
        platform: KotlinWebPlatformType,
        rootDirectoryName: String,
        npmDependenciesReportResolver: Configuration,
    ): TaskProvider<KotlinSetupSharedNpmProjectTask> {
        val setupSharedNpmProjectTask = project.registerTask<KotlinSetupSharedNpmProjectTask>(
            setupSharedNpmProjectTaskName(platform)
        ) { task ->
            task.description =
                "Assembles the '$rootDirectoryName' shared npm project from the projects declared on '${platform.npmSharedDependenciesConfigurationName}'"
            task.reportFiles.from(
                npmDependenciesReportResolver.incoming.artifactView { it.lenient(true) }.files
            )
            task.group = KOTLIN_NPM_TASK_GROUP
            task.rootPackageName.convention(project.name)
            task.rootPackageVersion.convention(providers.provider { project.version.toString() })
            task.sharedNpmProjectDirectory.convention(layout.buildDirectory.dir("$rootDirectoryName/shared-npm-project"))
            task.usesService(project.kotlinToolingDiagnosticsCollectorProvider)
            task.setupKotlinToolingDiagnosticsParameters(project)
        }
        return setupSharedNpmProjectTask
    }

    private fun registerSharedNpmInstallTask(
        project: Project,
        platform: KotlinWebPlatformType,
        rootDirectoryName: String,
        setupSharedNpmProjectTask: TaskProvider<KotlinSetupSharedNpmProjectTask>,
        storedLockFilePath: String,
        nodeJsRequest: Provider<NodeJsRequest>,
    ): TaskProvider<KotlinInstallNpmDependenciesTask> {
        val platformNpmInstallTask: TaskProvider<KotlinInstallNpmDependenciesTask> = project.registerTask<KotlinInstallNpmDependenciesTask>(
            installNpmDependenciesTaskName(platform)
        ) { task ->
            // When the Kotlin plugin is applied to this project too, it has already set the toolchain service
            // of every UsesNodeJsToolchainService task, and disallowed changing it.
            if (!task.nodeJsToolchainService.isPresent) {
                // The toolchain service is selected lazily: selecting it may report diagnostics,
                // which require the Kotlin plugin variant, applied by the subprojects, not by this plugin.
                val nodeJsToolchainService = registerIfAbsent(project)
                task.nodeJsToolchainService.convention(nodeJsToolchainService)
                task.usesService(nodeJsToolchainService)
            }
            task.group = KOTLIN_NPM_TASK_GROUP
            task.description = "Installs the npm dependencies of the '$rootDirectoryName' shared npm project"

            // An explicit dependsOn is required: KotlinSetupSharedNpmProjectTask.sharedNpmProjectDirectory is @Internal,
            // so `flatMap` does not carry the dependency on the setup task (only its packageJsonFiles are tracked outputs).
            task.sharedNpmProjectDirectory.convention(setupSharedNpmProjectTask.flatMap { it.sharedNpmProjectDirectory })
            task.dependsOn(setupSharedNpmProjectTask)

            task.storedLockFile.convention(layout.projectDirectory.file(storedLockFilePath))
            task.args.convention(emptyList())
            task.ignoreScripts.convention(true)
            task.nodeJsRequest.convention(nodeJsRequest)
            task.offline.convention(project.gradle.startParameter.isOffline)
            task.usesService(project.kotlinToolingDiagnosticsCollectorProvider)
            task.setupKotlinToolingDiagnosticsParameters(project)
        }
        return platformNpmInstallTask
    }

    /**
     * Registers the tasks that keep the stored `package-lock.json` of [platform] in sync with the one npm writes,
     * like the `storePackageLock` and `upgradePackageLock` tasks of the legacy NodeJsRootPlugin.
     *
     * - The store task finalizes the install task: it stores a new lock file, and by default fails when the lock file was changed.
     * - The upgrade task overwrites the stored lock file. The store task runs after it, so it does not fail on the change.
     *
     * The install task restores the stored lock file itself, see [KotlinInstallNpmDependenciesTask.storedLockFile].
     */
    private fun setupPackageLockTasks(
        project: Project,
        platform: KotlinWebPlatformType,
        installTask: TaskProvider<KotlinInstallNpmDependenciesTask>,
        upgradePackageLockLifecycleTask: TaskProvider<DefaultTask>?,
    ) {
        val rootDirectoryName = platform.platformName
        val storedLockFile = installTask.flatMap { it.storedLockFile }

        fun LockStoreTask.configureLockFiles() {
            // Carries the dependency on the install task, as lockFileOutput is its output property.
            inputFile.set(installTask.flatMap { it.lockFileOutput })
            outputDirectory.fileProvider(storedLockFile.map { it.asFile.parentFile })
            fileName.set(storedLockFile.map { it.asFile.name })
        }

        val upgradeTask = project.registerTask<LockStoreTask>(upgradePackageLockTaskName(platform)) { task ->
            task.description = "Updates the stored package-lock.json of the '$rootDirectoryName' shared npm project"
            task.group = KOTLIN_NPM_TASK_GROUP
            task.configureLockFiles()
            task.lockFileMismatchReport.value(LockFileMismatchReport.NONE).disallowChanges()
            task.reportNewLockFile.value(false).disallowChanges()
            task.lockFileAutoReplace.value(true).disallowChanges()
        }

        val storeTask = project.registerTask<LockStoreTask>(storePackageLockTaskName(platform)) { task ->
            task.description = "Stores the package-lock.json of the '$rootDirectoryName' shared npm project, " +
                    "and checks that it matches the stored one"
            task.group = KOTLIN_NPM_TASK_GROUP
            task.configureLockFiles()
            task.lockFileMismatchReport.convention(LockFileMismatchReport.FAIL)
            task.reportNewLockFile.convention(false)
            task.lockFileAutoReplace.convention(false)
            task.mismatchMessage.convention(LockCopyTask.packageLockMismatchMessage(upgradeTask.name))
            // When the lock file is upgraded in the same build, the store task must check the upgraded lock file.
            task.mustRunAfter(upgradeTask)
        }

        installTask.configure { it.finalizedBy(storeTask) }
        upgradePackageLockLifecycleTask?.configure { it.dependsOn(upgradeTask) }
    }

    internal companion object {
        internal const val KOTLIN_NPM_TASK_GROUP = "kotlin npm"

        /**
         * The name of the subdir within the shared npm project.
         * The dir contains npm workspaces (one workspace for each subproject's compilation.
         */
        internal const val SHARED_NPM_PACKAGES_DIRECTORY = "packages"

        internal fun installNpmDependenciesTaskName(platform: KotlinWebPlatformType): String =
            lowerCamelCaseName("kotlinInstall", platform.platformName, "npmDependencies")

        internal fun setupSharedNpmProjectTaskName(platform: KotlinWebPlatformType) =
            lowerCamelCaseName("kotlin", platform.platformName, "setupSharedNpmProject")

        internal val npmInstallLifecycleTaskName: String =
            lowerCamelCaseName("kotlin", KotlinNpmInstallTask.BASE_NAME)

        internal fun storePackageLockTaskName(platform: KotlinWebPlatformType): String =
            lowerCamelCaseName("kotlinStore", platform.platformName, "packageLock")

        internal fun upgradePackageLockTaskName(platform: KotlinWebPlatformType): String =
            lowerCamelCaseName("kotlinUpgrade", platform.platformName, "packageLock")

        internal val upgradePackageLockLifecycleTaskName: String =
            lowerCamelCaseName("kotlin", LockCopyTask.UPGRADE_PACKAGE_LOCK_BASE_NAME)
    }
}
