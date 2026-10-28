/*
 * Copyright 2010-2026 JetBrains s.r.o. and Kotlin Programming Language contributors.
 * Use of this source code is governed by the Apache 2.0 license that can be found in the license/LICENSE.txt file.
 */

package org.jetbrains.kotlin.gradle.targets.js.ir

import org.gradle.api.Action
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.isMain
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBinaryMode
import org.jetbrains.kotlin.gradle.targets.js.internal.jsToolingProject
import org.jetbrains.kotlin.gradle.targets.js.ir.DistributionWithImportMapTask.Companion.VENDORS_FOLDER
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrSubTarget.Companion.DISTRIBUTION_TASK_NAME
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrSubTarget.Companion.RUN_TASK_NAME
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsPlugin.Companion.kotlinNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsRootPlugin.Companion.kotlinNodeJsRootExtension
import org.jetbrains.kotlin.gradle.targets.js.npm.npmProject
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.KotlinImportMapGenerateTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.locateOrRegisterImportMapGenerateTask
import org.jetbrains.kotlin.gradle.targets.js.npm.tasks.npmInstallArtifacts
import org.jetbrains.kotlin.gradle.targets.js.webTargetVariant
import org.jetbrains.kotlin.gradle.targets.web.WebIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.targets.web.checkWebIsolatedProjectsSupportOff
import org.jetbrains.kotlin.gradle.targets.web.webIsolatedProjectsSupport
import org.jetbrains.kotlin.gradle.tasks.KotlinWasmDevServer
import org.jetbrains.kotlin.gradle.tasks.dependsOn
import org.jetbrains.kotlin.gradle.tasks.registerTask
import org.jetbrains.kotlin.gradle.utils.domainObjectSet
import org.jetbrains.kotlin.gradle.utils.withType
import org.jetbrains.kotlin.util.capitalizeDecapitalize.toLowerCaseAsciiOnly
import java.io.File
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsPlugin.Companion.kotlinNodeJsEnvSpec as wasmKotlinNodeJsEnvSpec
import org.jetbrains.kotlin.gradle.targets.wasm.nodejs.WasmNodeJsRootPlugin.Companion.kotlinNodeJsRootExtension as wasmKotlinNodeJsRootExtension

@ExperimentalWasmDsl
internal class NoBundleConfigurator(
    private val subTarget: KotlinBrowserJsIr,
) : SubTargetConfigurator<KotlinWasmDevServer, KotlinWasmDevServer> {

    private val project = subTarget.project

    private val nodeJsRoot by lazy {
        project.checkWebIsolatedProjectsSupportOff { "${subTarget.target.name} no-bundle distribution" }
        subTarget.target.webTargetVariant(
            { project.jsToolingProject().kotlinNodeJsRootExtension },
            { project.jsToolingProject().wasmKotlinNodeJsRootExtension },
        )
    }

    private val nodeJs = subTarget.target.webTargetVariant(
        { project.kotlinNodeJsEnvSpec },
        { project.wasmKotlinNodeJsEnvSpec },
    )

    private val runTaskConfigurations = project.objects.domainObjectSet<Action<KotlinWasmDevServer>>()

    /**
     * Configures production distribution with an import map.
     *
     * Unlike the development import map ([importMapTask]), which resolves dependencies directly from local `node_modules`,
     * production builds use [importMapDistTaskHolder] with flattened paths prefixed with `./vendors`.
     * [DistributionWithImportMapTask] then copies the required npm dependencies into the `vendors` directory for standalone deployment.
     *
     * In development, resolving directly from `node_modules` avoids the overhead of copying dependencies for multiple dev tasks (run, test)
     * For production distributions, copying into `vendors` is performed once to produce a self-contained bundle.
     */
    override fun setupBuild(compilation: KotlinJsIrCompilation) {
        val npmProject = compilation.npmProject

        val importMapTaskHolder = compilation.locateOrRegisterImportMapGenerateTask()

        compilation.binaries
            .withType<Executable>()
            .configureEach { binary ->
                val mode = binary.mode
                if (mode != KotlinJsBinaryMode.PRODUCTION) return@configureEach

                val importMapDistTaskHolder = project.registerTask<KotlinImportMapGenerateTask>(npmProject.generateImportMapDistTaskName) {
                    it.nodeModulesDirectory.set(npmProject.nodeModulesDir)
                    it.rootDirectory.set(project.rootDir)
                    it.installArtifacts.from(compilation.npmInstallArtifacts())
                    it.inputDirectory.set(npmProject.dir)
                    it.dependsOn(binary.linkSyncTask)
                    it.importMapFile.set(project.layout.buildDirectory.file("kotlin/${it.name}/importmap.json"))
                    it.importMapLoaderFile.set(project.layout.buildDirectory.file("kotlin/${it.name}/importmap-loader.js"))
                    it.flattenPaths.set(true)
                    it.pathPrefix.set("./$VENDORS_FOLDER")
                    it.getIsWindows.set(nodeJs.env.map { it.isWindows })
                }

                val distributionTask = subTarget.registerSubTargetTask<DistributionWithImportMapTask>(
                    subTarget.disambiguateCamelCased(
                        if (binary.mode == KotlinJsBinaryMode.PRODUCTION && binary.compilation.isMain())
                            ""
                        else
                            binary.name,
                        DISTRIBUTION_TASK_NAME,
                    )
                ) {
                    it.mainDirectory.fileProvider(binary.linkSyncTask.flatMap { it.destinationDirectory })
                    it.importMapLoader.set(importMapDistTaskHolder.flatMap { it.importMapLoaderFile })
                    it.importMapFile.set(importMapTaskHolder.flatMap { it.importMapFile })
                    it.outputDirectory.set(binary.distribution.outputDirectory)
                    if (project.webIsolatedProjectsSupport == WebIsolatedProjectsSupport.Off) {
                        it.dependsOn(nodeJsRoot.packageManagerExtension.map { it.postInstallTasks })
                    }
                }

                val assembleTaskProvider = project.tasks.named(LifecycleBasePlugin.ASSEMBLE_TASK_NAME)
                assembleTaskProvider.dependsOn(distributionTask)
            }
    }

    override fun setupRun(compilation: KotlinJsIrCompilation) {

        val importMapTaskHolder = compilation.locateOrRegisterImportMapGenerateTask()
        val rootDirectory = project.rootDir

        compilation.binaries
            .withType<Executable>()
            .configureEach { binary ->
                val mode = binary.mode
                if (mode != KotlinJsBinaryMode.DEVELOPMENT) return@configureEach

                val linkSyncTask = binary.linkSyncTask

                subTarget.registerSubTargetTask<KotlinWasmDevServerTaskImpl>(
                    subTarget.disambiguateCamelCased(
                        binary.executeTaskBaseName,
                        RUN_TASK_NAME
                    )
                ) { task ->
                    task.description = "start a simple development server serving ${mode.name.toLowerCaseAsciiOnly()} files"

                    task.contentDirectory.fileProvider(
                        linkSyncTask.flatMap { it.destinationDirectory }
                    )
                    val npmRootPackageDirectory = compilation.npmRootPackageDirectory()
                    task.npmRootPackageDirectory.set(npmRootPackageDirectory)
                    task.npmRootPackagePrefix.set(
                        npmRootPackageDirectory.map { urlPrefixOf(it.asFile, rootDirectory) }
                    )

                    runTaskConfigurations.all {
                        it.execute(task)
                    }

                    if (project.webIsolatedProjectsSupport == WebIsolatedProjectsSupport.Off) {
                        task.dependsOn(nodeJsRoot.packageManagerExtension.map { it.postInstallTasks })
                    }
                }

                binary.linkSyncTask.configure { syncTask ->
                    syncTask.from.from(importMapTaskHolder.map { it.importMapLoaderFile })
                }
            }
    }

    /**
     * Returns the URL prefix the development server must serve [directory] at.
     *
     * The development import map refers to npm dependencies by their path relative to the Gradle root directory,
     * see [KotlinImportMapGenerateTask.rootDirectory] in [locateOrRegisterImportMapGenerateTask].
     * A browser resolves such a path as a URL against the development server,
     * which drops its leading `..` segments.
     * They appear when [directory] is outside of the root directory,
     * for example, when the build directory is moved out of the project.
     */
    private fun urlPrefixOf(directory: File, rootDirectory: File): String =
        directory.relativeTo(rootDirectory)
            .invariantSeparatorsPath
            .split('/')
            .dropWhile { it == ".." }
            .joinToString("/")

    override fun configureBuild(body: Action<KotlinWasmDevServer>) {
        // Dev server doesn't produce build artifacts
    }

    override fun configureRun(body: Action<KotlinWasmDevServer>) {
        runTaskConfigurations.add(body)
    }
}
